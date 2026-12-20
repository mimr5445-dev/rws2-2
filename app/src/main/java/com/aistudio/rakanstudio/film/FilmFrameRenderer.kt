package com.aistudio.rakanstudio.film

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.aistudio.rakanstudio.data.model.ColorGradeSettings
import com.aistudio.rakanstudio.data.model.PostProcessSettings
import com.aistudio.rakanstudio.gl.GlMesh
import com.aistudio.rakanstudio.gl.GlMeshes
import com.aistudio.rakanstudio.gl.GlPostProcessor
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class FilmOrbitOverride(
    val yawDeg: Float,
    val pitchDeg: Float,
    val distCm: Float,
    val targetX: Float = 0f,
    val targetY: Float = 8f,
    val targetZ: Float = 0f,
)

/**
 * Dedicated centimeter-scale OpenGL ES 2.0 renderer (1 GL unit = 1 cm) for the
 * 5-minute Giant Bedroom Miniature War Film. Uses zero per-frame mesh allocations
 * and full FBO post-processing (Bloom, Macro DoF, ACES Filmic, Vignette, Window Glare).
 */
class FilmFrameRenderer(
    private val env: BedroomEnvironmentSystem,
) : GLSurfaceView.Renderer {

    @Volatile
    var currentFrameState: FilmFrameState? = null

    @Volatile
    var orbitOverride: FilmOrbitOverride? = null

    private var program = 0
    private var aPos = 0; private var aNormal = 0
    private var uMvp = 0; private var uModel = 0; private var uColor = 0
    private var uLightDir = 0; private var uLightColor = 0; private var uKeyIntensity = 0
    private var uBackDir = 0; private var uBackColor = 0; private var uBackIntensity = 0
    private var uAmbientColor = 0; private var uFogColor = 0; private var uFogDensity = 0
    private var uEmissive = 0; private var uSpecStrength = 0; private var uCamPos = 0
    private var uBlastPos = 0; private var uBlastIntensity = 0

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val mRoot = FloatArray(16)
    private val mPart = FloatArray(16)
    private val mLimb = FloatArray(16)
    private val projPt = FloatArray(4)
    private val projOut = FloatArray(4)

    private val postProcessor = GlPostProcessor()

    @Volatile private var viewW = 1
    @Volatile private var viewH = 1
    private var camX = 148f; private var camY = 146f; private var camZ = 198f

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        val vs = """
            uniform mat4 uMVP;
            uniform mat4 uModel;
            attribute vec3 aPos;
            attribute vec3 aNormal;
            varying vec3 vNormal;
            varying vec3 vWorldPos;
            void main() {
                vec4 wp = uModel * vec4(aPos, 1.0);
                vWorldPos = wp.xyz;
                vNormal = normalize(mat3(uModel[0].xyz, uModel[1].xyz, uModel[2].xyz) * aNormal);
                gl_Position = uMVP * vec4(aPos, 1.0);
            }
        """.trimIndent()

        val fs = """
            precision mediump float;
            uniform vec4 uColor;
            uniform vec3 uLightDir;
            uniform vec3 uLightColor;
            uniform float uKeyIntensity;
            uniform vec3 uBackDir;
            uniform vec3 uBackColor;
            uniform float uBackIntensity;
            uniform vec3 uAmbientColor;
            uniform vec3 uFogColor;
            uniform float uFogDensity;
            uniform float uEmissive;
            uniform float uSpecStrength;
            uniform vec3 uCamPos;
            uniform vec3 uBlastPos;
            uniform float uBlastIntensity;
            varying vec3 vNormal;
            varying vec3 vWorldPos;
            void main() {
                vec3 n = normalize(vNormal);
                vec3 vd = normalize(uCamPos - vWorldPos);

                // Key (ceiling lamp)
                vec3 ld = normalize(uLightDir);
                float kd = max(dot(n, ld), 0.0);
                vec3 kh = normalize(ld + vd);
                float ks = pow(max(dot(n, kh), 0.0), 26.0) * uSpecStrength * uKeyIntensity;
                vec3 key = uColor.rgb * uLightColor * (kd * 0.88 * uKeyIntensity) + uLightColor * ks;

                // Rim (window daylight) + Fresnel edge definition for miniature clarity
                vec3 bd = normalize(uBackDir);
                float rd = max(dot(n, bd), 0.0);
                float fres = pow(1.0 - max(dot(n, vd), 0.0), 2.5);
                float rMask = clamp(dot(n, bd) * 0.6 + 0.55, 0.0, 1.0);
                vec3 rim = uColor.rgb * uBackColor * (rd * 0.45 * uBackIntensity) +
                    uBackColor * (fres * rMask * 0.52 * uBackIntensity);

                // Dynamic local explosion point flash
                vec3 blastVec = uBlastPos - vWorldPos;
                float bDist = length(blastVec) + 4.0;
                float bAtt = uBlastIntensity * (2200.0 / (bDist * bDist + 420.0));
                float bDiff = max(dot(n, normalize(blastVec)), 0.0);
                vec3 blastCol = vec3(1.0, 0.56, 0.22) * uColor.rgb * (bDiff * bAtt * 1.4) +
                    vec3(1.0, 0.72, 0.35) * (bAtt * 0.16);

                vec3 lit = uColor.rgb * uAmbientColor + key + rim + blastCol;
                vec3 base = mix(lit, uColor.rgb * 1.28, uEmissive);
                float dist = length(uCamPos - vWorldPos);
                float fog = clamp(1.0 - exp(-dist * dist * uFogDensity * uFogDensity), 0.0, 0.78);
                gl_FragColor = vec4(mix(base, uFogColor, fog), uColor.a);
            }
        """.trimIndent()

        program = linkProgram(compileShader(GLES20.GL_VERTEX_SHADER, vs), compileShader(GLES20.GL_FRAGMENT_SHADER, fs))
        aPos = GLES20.glGetAttribLocation(program, "aPos")
        aNormal = GLES20.glGetAttribLocation(program, "aNormal")
        uMvp = GLES20.glGetUniformLocation(program, "uMVP")
        uModel = GLES20.glGetUniformLocation(program, "uModel")
        uColor = GLES20.glGetUniformLocation(program, "uColor")
        uLightDir = GLES20.glGetUniformLocation(program, "uLightDir")
        uLightColor = GLES20.glGetUniformLocation(program, "uLightColor")
        uKeyIntensity = GLES20.glGetUniformLocation(program, "uKeyIntensity")
        uBackDir = GLES20.glGetUniformLocation(program, "uBackDir")
        uBackColor = GLES20.glGetUniformLocation(program, "uBackColor")
        uBackIntensity = GLES20.glGetUniformLocation(program, "uBackIntensity")
        uAmbientColor = GLES20.glGetUniformLocation(program, "uAmbientColor")
        uFogColor = GLES20.glGetUniformLocation(program, "uFogColor")
        uFogDensity = GLES20.glGetUniformLocation(program, "uFogDensity")
        uEmissive = GLES20.glGetUniformLocation(program, "uEmissive")
        uSpecStrength = GLES20.glGetUniformLocation(program, "uSpecStrength")
        uCamPos = GLES20.glGetUniformLocation(program, "uCamPos")
        uBlastPos = GLES20.glGetUniformLocation(program, "uBlastPos")
        uBlastIntensity = GLES20.glGetUniformLocation(program, "uBlastIntensity")

        postProcessor.initShaders()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewW = width.coerceAtLeast(1)
        viewH = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewW, viewH)
    }

    override fun onDrawFrame(gl: GL10?) {
        val state = currentFrameState ?: return
        val lt = state.lighting
        val cam = state.camera

        val postReady = postProcessor.ensureSize(viewW, viewH)
        if (postReady) postProcessor.bindSceneTarget()
        else {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glViewport(0, 0, viewW, viewH)
        }

        GLES20.glClearColor(lt.fogR * 0.65f, lt.fogG * 0.65f, lt.fogB * 0.68f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        val aspect = viewW.toFloat() / viewH.toFloat()
        val ov = orbitOverride
        val fov = if (ov != null) 46f else cam.fovDeg
        Matrix.perspectiveM(projMatrix, 0, fov, aspect, 2.0f, 1400f)

        val lookX: Float; val lookY: Float; val lookZ: Float
        if (ov != null) {
            val yRad = ov.yawDeg * PI.toFloat() / 180f
            val pRad = ov.pitchDeg.coerceIn(5f, 82f) * PI.toFloat() / 180f
            lookX = ov.targetX; lookY = ov.targetY; lookZ = ov.targetZ
            camX = lookX + cos(pRad) * sin(yRad) * ov.distCm
            camY = (lookY + sin(pRad) * ov.distCm).coerceAtLeast(3.5f)
            camZ = lookZ + cos(pRad) * cos(yRad) * ov.distCm
        } else {
            camX = cam.posX; camY = cam.posY; camZ = cam.posZ
            lookX = cam.lookX; lookY = cam.lookY; lookZ = cam.lookZ
        }
        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, lookX, lookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        GLES20.glUseProgram(program)
        GLES20.glUniform3f(uLightDir, lt.keyDirX, lt.keyDirY, lt.keyDirZ)
        GLES20.glUniform3f(uLightColor, lt.keyColorR, lt.keyColorG, lt.keyColorB)
        GLES20.glUniform1f(uKeyIntensity, lt.keyIntensity)
        GLES20.glUniform3f(uBackDir, lt.rimDirX, lt.rimDirY, lt.rimDirZ)
        GLES20.glUniform3f(uBackColor, lt.rimColorR, lt.rimColorG, lt.rimColorB)
        GLES20.glUniform1f(uBackIntensity, lt.rimIntensity)
        GLES20.glUniform3f(uAmbientColor, lt.ambientR, lt.ambientG, lt.ambientB)
        GLES20.glUniform3f(uFogColor, lt.fogR, lt.fogG, lt.fogB)
        GLES20.glUniform1f(uFogDensity, lt.fogDensity)
        GLES20.glUniform3f(uCamPos, camX, camY, camZ)
        GLES20.glUniform3f(uBlastPos, lt.blastFlashX, lt.blastFlashY, lt.blastFlashZ)
        GLES20.glUniform1f(uBlastIntensity, lt.blastFlashIntensity)

        // 1. Opaque Room, Furniture & Cover Props
        renderBedroomArchitecture(state.curtainWave, state.curtainBlastBoost)
        renderFurniture(state.propShakeOffset)
        renderCoverProps(state.propShakeOffset)

        // 2. Persistent Scorch Decals on Floor / Rug
        for (sc in state.scorchMarks) {
            drawDisc(sc.x, sc.y, sc.z, sc.radius * 2f, 0.05f, 0.04f, 0.03f, sc.alpha, spec = 0.02f)
        }

        // 3. Flying / Settled Paper Scraps
        for (p in state.flyingPapers) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, p.x, p.y, p.z)
            Matrix.rotateM(modelMatrix, 0, p.rotY, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, p.rotX, 1f, 0f, 0f)
            Matrix.rotateM(modelMatrix, 0, p.rotZ, 0f, 0f, 1f)
            Matrix.scaleM(modelMatrix, 0, p.w, 0.16f, p.d)
            drawMeshMat(GlMeshes.cube, modelMatrix, p.colorRgb, 1f, 0.06f, 0f)
        }

        // 4. All 10 Articulated 10 cm Miniature Soldiers (Red vs Blue)
        for (s in state.soldiers) {
            drawSoldier10cm(s, state.timeSec)
        }

        // 5. Additive VFX Pass (Tracers, Sparks, Explosion Fireballs, Volumetric Window Shafts, Dust)
        GLES20.glDepthMask(false)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)

        renderTracersAndFlashes(state)
        renderExplosionsAndSparks(state)
        renderVolumetricWindowShafts(state)

        // Normal alpha pass for soft smoke plumes
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        for (sm in state.smokePuffs) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, sm.x, sm.y, sm.z)
            Matrix.scaleM(modelMatrix, 0, sm.radius * 2f, sm.radius * 1.55f, sm.radius * 2f)
            val c = sm.shade
            drawMeshMatRgba(GlMeshes.sphere, modelMatrix, c, c * 0.96f, c * 0.92f, sm.alpha, 0.0f, 0.06f)
        }
        GLES20.glDepthMask(true)

        // 6. Post-Processing Composite (Bloom, Macro DoF, ACES, Color Grading, Vignette, Window Glare)
        if (postReady) {
            // Project focus actor position for macro DoF center
            projPt[0] = cam.focusWorldX; projPt[1] = cam.focusWorldY; projPt[2] = cam.focusWorldZ; projPt[3] = 1f
            Matrix.multiplyMV(projOut, 0, vpMatrix, 0, projPt, 0)
            val fU = if (abs(projOut[3]) > 0.01f) ((projOut[0] / projOut[3]) * 0.5f + 0.5f).coerceIn(0.15f, 0.85f) else 0.5f
            val fV = if (abs(projOut[3]) > 0.01f) ((projOut[1] / projOut[3]) * 0.5f + 0.5f).coerceIn(0.15f, 0.85f) else 0.5f

            // Project window daylight hotspot for gentle radial god rays
            projPt[0] = FilmSpecs.WINDOW_X - 4f; projPt[1] = FilmSpecs.WINDOW_Y + 10f; projPt[2] = FilmSpecs.WINDOW_Z; projPt[3] = 1f
            Matrix.multiplyMV(projOut, 0, vpMatrix, 0, projPt, 0)
            val sunInFront = projOut[3] > 1f
            val sU = if (sunInFront) ((projOut[0] / projOut[3]) * 0.5f + 0.5f) else 0.8f
            val sV = if (sunInFront) ((projOut[1] / projOut[3]) * 0.5f + 0.5f) else 0.7f
            val sunVis = if (sunInFront && sU in -0.2f..1.2f && sV in -0.2f..1.2f) 0.85f else 0.15f

            val post = PostProcessSettings(
                bloom = true,
                bloomStrength = 0.42f + lt.blastFlashIntensity * 0.32f,
                bloomThreshold = 0.74f,
                dof = ov == null,
                dofAperture = (cam.dofBlur * 0.00045f).coerceIn(0.00005f, 0.00045f),
                vignette = true,
                vignetteStrength = 0.28f,
                grain = true,
                grainAmount = 0.05f,
                volumetricLighting = true,
                volumetricIntensity = lt.godRayStrength,
                sunGlareEnabled = true,
                sunGlareIntensity = lt.glareStrength,
                dustMotesEnabled = true,
                dustMotesDensity = lt.dustMoteVisibility,
            )
            val grade = ColorGradeSettings(
                lut = "cinematic",
                exposure = lt.exposure,
                contrast = lt.contrast,
                saturation = lt.saturation,
                temperature = lt.temperature,
                tint = 0.0f,
            )
            postProcessor.applyComposite(
                post = post,
                grade = grade,
                focusUvX = fU,
                focusUvY = fV,
                time = state.timeSec,
                sunUvX = sU,
                sunUvY = sV,
                sunVis = sunVis,
                sunR = 1.0f,
                sunG = 0.94f,
                sunB = 0.82f,
                godRayStrength = lt.godRayStrength,
                glareStrength = lt.glareStrength,
            )
        }
    }

    private fun renderBedroomArchitecture(curtainWave: Float, curtainBlast: Float) {
        val hw = FilmSpecs.ROOM_W * 0.5f // 200
        val hd = FilmSpecs.ROOM_D * 0.5f // 250
        val h = FilmSpecs.ROOM_H         // 280

        // Floor base (warm oak wood)
        drawBox(0f, -2f, 0f, FilmSpecs.ROOM_W, 2f, FilmSpecs.ROOM_D, 0x6D4C33, spec = 0.22f)
        // Wood plank seam strips along Z for crisp visual scale!
        var px = -180f
        while (px <= 180f) {
            drawBox(px, 0.02f, 0f, 0.55f, 0.05f, FilmSpecs.ROOM_D, 0x4A311F, spec = 0.08f)
            px += 22f
        }

        // Giant Woven Rug (240 x 200 cm, 0.7 cm thick)
        val rw = env.rugMaxX - env.rugMinX
        val rd = env.rugMaxZ - env.rugMinZ
        val rx = (env.rugMinX + env.rugMaxX) * 0.5f
        val rz = (env.rugMinZ + env.rugMaxZ) * 0.5f
        drawBox(rx, 0f, rz, rw, env.rugThickness, rd, 0x7A6F60, spec = 0.03f)
        // Rug inner woven border + subtle decorative geometric stripes
        drawBox(rx, 0.04f, rz, rw - 18f, env.rugThickness, rd - 18f, 0x5B5146, spec = 0.02f)
        drawBox(rx, 0.08f, rz, rw - 38f, env.rugThickness, rd - 38f, 0x8B7F70, spec = 0.02f)
        drawBox(rx, 0.11f, rz, 56f, env.rugThickness, 44f, 0x633E37, spec = 0.02f)
        // Rug fiber fringe stripes on edges
        var fx = env.rugMinX + 6f
        while (fx <= env.rugMaxX - 6f) {
            drawBox(fx, 0.02f, env.rugMinZ - 3.5f, 1.4f, 0.25f, 6.5f, 0xA89F91, spec = 0.01f)
            drawBox(fx, 0.02f, env.rugMaxZ + 3.5f, 1.4f, 0.25f, 6.5f, 0xA89F91, spec = 0.01f)
            fx += 7.5f
        }

        // Enclosed Walls (warm cream-slate interior tone so Red & Blue pop crisply)
        drawBox(0f, 0f, -hd - 2f, FilmSpecs.ROOM_W, h, 4f, 0x565963, spec = 0.04f) // Back wall
        drawBox(0f, 0f, hd + 2f, FilmSpecs.ROOM_W, h, 4f, 0x4A4E58, spec = 0.04f)  // Front wall
        drawBox(-hw - 2f, 0f, 0f, 4f, h, FilmSpecs.ROOM_D, 0x4F535D, spec = 0.04f) // Left wall
        drawBox(hw + 2f, 0f, 0f, 4f, h, FilmSpecs.ROOM_D, 0x5A5D68, spec = 0.04f)  // Right wall (window wall)
        drawBox(0f, h, 0f, FilmSpecs.ROOM_W, 4f, FilmSpecs.ROOM_D, 0x6A6D77, spec = 0.02f) // Ceiling

        // Baseboards around the room floor perimeter
        drawBox(0f, 0f, -hd + 0.8f, FilmSpecs.ROOM_W, 12f, 1.8f, 0xE2DCD2, spec = 0.14f)
        drawBox(-hw + 0.8f, 0f, 0f, 1.8f, 12f, FilmSpecs.ROOM_D, 0xE2DCD2, spec = 0.14f)
        drawBox(hw - 0.8f, 0f, 0f, 1.8f, 12f, FilmSpecs.ROOM_D, 0xE2DCD2, spec = 0.14f)

        // Bright Daylight Window on Right Wall (+X = 199 cm)
        val wz = FilmSpecs.WINDOW_Z
        val wy = FilmSpecs.WINDOW_Y
        drawBox(hw - 0.4f, wy - 62f, wz, 2.2f, 124f, 132f, 0xDDEBF7, spec = 0.4f, emissive = 0.88f)
        // Window wooden frame & cross mullions
        drawBox(hw - 2.0f, wy - 64f, wz, 4.2f, 5f, 138f, 0x4E3422, spec = 0.2f)
        drawBox(hw - 2.0f, wy + 59f, wz, 4.2f, 5f, 138f, 0x4E3422, spec = 0.2f)
        drawBox(hw - 2.0f, wy - 64f, wz - 68f, 4.2f, 128f, 5f, 0x4E3422, spec = 0.2f)
        drawBox(hw - 2.0f, wy - 64f, wz + 68f, 4.2f, 128f, 5f, 0x4E3422, spec = 0.2f)
        drawBox(hw - 1.6f, wy - 2f, wz, 2.8f, 3.2f, 132f, 0x4E3422, spec = 0.2f)
        drawBox(hw - 1.6f, wy - 62f, wz, 2.8f, 124f, 3.2f, 0x4E3422, spec = 0.2f)

        // Animated Multi-Strip Curtains reacting to draft & explosion shockwaves!
        for (side in listOf(-1f, 1f)) {
            val baseZ = wz + side * 66f
            for (seg in 0 until 4) {
                val frac = seg / 3f
                val waveOffX = -8f - sin(curtainWave + seg * 0.8f) * (3.5f + curtainBlast * 9.5f) * frac
                val segZ = baseZ - side * (seg * 6.5f) + cos(curtainWave * 0.7f + seg) * 1.4f
                drawBox(hw + waveOffX, 26f, segZ, 3.2f, 206f, 11f, 0xB8AE9E, spec = 0.05f)
            }
        }

        // Practical Ceiling Lamp Fixture & glowing diffuser
        drawCyl(FilmSpecs.CEILING_LAMP_X, 268f, FilmSpecs.CEILING_LAMP_Z, 2.5f, 12f, 0x262930, spec = 0.6f)
        drawCyl(FilmSpecs.CEILING_LAMP_X, 258f, FilmSpecs.CEILING_LAMP_Z, 44f, 10f, 0xFFF2D6, spec = 0.1f, emissive = 0.92f)
    }

    private fun renderFurniture(propShake: Float) {
        // === Giant Wooden Bed (left-back side, 38cm under-clearance for Act 3 fight!) ===
        val bx = (env.bedMinX + env.bedMaxX) * 0.5f // -98.5
        val bz = (env.bedMinZ + env.bedMaxZ) * 0.5f // -132
        val bw = env.bedMaxX - env.bedMinX          // 195
        val bd = env.bedMaxZ - env.bedMinZ          // 220

        // 4 massive wooden bed legs
        for ((lx, lz) in listOf(
            -185f to -33f, -12f to -33f,
            -185f to -231f, -12f to -231f,
        )) {
            drawBox(lx, 0f, lz, 12f, 44f, 12f, 0x4E311E, spec = 0.28f)
        }
        // Bed frame & headboard
        drawBox(bx, 38f, bz, bw, 12f, bd, 0x5A3924, spec = 0.24f)
        drawBox(bx, 38f, env.bedMinZ + 4f, bw + 4f, 88f, 10f, 0x442918, spec = 0.22f)
        // Thick Mattress
        drawBox(bx, 50f, bz, bw - 8f, 24f, bd - 10f, 0xDDD8CE, spec = 0.04f)
        // Multi-fold sculpted Duvet Quilt draped across the bed!
        drawBox(bx + 2f, 74f, bz + 18f, bw - 4f, 6.5f, bd - 48f, 0x354F6B, spec = 0.05f)
        for (i in 0 until 5) {
            val fz = bz - 36f + i * 28f
            val hFold = 2.8f + (i % 2) * 1.6f
            drawBox(bx + sin(i * 1.3f) * 6f, 79.5f, fz, bw - 14f, hFold, 14f, if (i % 2 == 0) 0x3E5C7A else 0x2F4760, spec = 0.04f)
        }
        // Side overhang folds of the duvet draping down toward the floor battlefield
        drawBox(env.bedMaxX + 2f, 44f, bz + 20f, 5.5f, 34f, bd - 56f, 0x2E465E, spec = 0.04f)
        drawBox(bx, 48f, env.bedMaxZ + 1f, bw - 8f, 28f, 5.5f, 0x324C66, spec = 0.04f)
        // Two plush pillows at headboard
        drawBox(bx - 42f, 74f, env.bedMinZ + 38f, 68f, 14f, 42f, 0xECE8E1, spec = 0.04f)
        drawBox(bx + 42f, 74f, env.bedMinZ + 38f, 68f, 14f, 42f, 0xE6E1D9, spec = 0.04f)

        // === Giant Wardrobe on back-right wall ===
        drawBox(136f, 0f, -211f, 120f, 224f, 66f, 0x5C3D28, spec = 0.25f)
        drawBox(106f, 6f, -177f, 56f, 210f, 2.5f, 0x4E3220, spec = 0.28f)
        drawBox(166f, 6f, -177f, 56f, 210f, 2.5f, 0x4E3220, spec = 0.28f)
        drawBox(128f, 108f, -174.5f, 2.5f, 18f, 2.5f, 0xD4AF37, spec = 0.85f)
        drawBox(144f, 108f, -174.5f, 2.5f, 18f, 2.5f, 0xD4AF37, spec = 0.85f)

        // === Giant Desk & Chair (front-left) ===
        drawBox(-124f, 72f, 157f, 142f, 4f, 84f, 0x7A5335, spec = 0.30f)
        for ((lx, lz) in listOf(-186f to 192f, -54f to 192f, -186f to 122f, -54f to 122f)) {
            drawBox(lx, 0f, lz, 8f, 72f, 8f, 0x2B2E36, spec = 0.45f)
        }
        // Chair
        drawBox(-70f, 42f, 223f, 50f, 4.5f, 46f, 0x262930, spec = 0.25f)
        drawBox(-70f, 46.5f, 244f, 50f, 56f, 4.5f, 0x262930, spec = 0.22f)
        drawCyl(-70f, 0f, 223f, 6f, 42f, 0x565C66, spec = 0.65f)
        drawBox(-70f, 0f, 223f, 46f, 4f, 6f, 0x3F444E, spec = 0.55f)
        drawBox(-70f, 0f, 223f, 6f, 4f, 46f, 0x3F444E, spec = 0.55f)

        // === Bedside Desk Lamp ===
        drawCyl(FilmSpecs.DESK_LAMP_X, 76f, FilmSpecs.DESK_LAMP_Z, 16f, 3.5f, 0x262930, spec = 0.65f)
        drawCyl(FilmSpecs.DESK_LAMP_X, 79.5f, FilmSpecs.DESK_LAMP_Z, 2.2f, 26f, 0x374151, spec = 0.7f)
        drawCyl(FilmSpecs.DESK_LAMP_X, 102f, FilmSpecs.DESK_LAMP_Z, 20f, 16f, 0xFFE9C2, spec = 0.1f, emissive = 0.85f)

        // Subtle bedside table lamp glow near bed
        drawCyl(18f, 56f, -206f, 12f, 3f, 0x3D2E25, spec = 0.4f)
        drawCyl(18f, 59f, -206f, 14f, 14f, 0xFFE4B5, spec = 0.1f, emissive = 0.82f + propShake * 0.04f)
    }

    private fun renderCoverProps(propShake: Float) {
        // Boxes, books, charger bricks, shoebox fort, papers
        for (b in env.propBoxes) {
            val sx = propShake * b.shakeFactor * 0.8f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, b.cx + sx, b.bottomY, b.cz)
            if (abs(b.rotYDeg) > 0.1f) Matrix.rotateM(modelMatrix, 0, b.rotYDeg, 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, b.w, b.h, b.d)
            drawMeshMat(GlMeshes.cube, modelMatrix, b.colorRgb, 1f, b.spec, b.emissive)

            if (b.isBook) {
                // Crisp cream paper pages inset along edge so giant books read unmistakably!
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, b.cx + sx, b.bottomY + 0.45f, b.cz)
                if (abs(b.rotYDeg) > 0.1f) Matrix.rotateM(modelMatrix, 0, b.rotYDeg, 0f, 1f, 0f)
                Matrix.scaleM(modelMatrix, 0, b.w - 0.6f, b.h - 0.9f, b.d - 1.2f)
                drawMeshMat(GlMeshes.cube, modelMatrix, 0xEDE6D6, 1f, 0.05f, 0f)
            }
        }

        // Giant Horizontal Pencils
        for (p in env.pencils) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, p.x, p.y, p.z)
            Matrix.rotateM(modelMatrix, 0, p.yawDeg, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, 90f, 0f, 0f, 1f)
            Matrix.scaleM(modelMatrix, 0, p.radius * 2f, p.length, p.radius * 2f)
            drawMeshMat(GlMeshes.cylinder, modelMatrix, p.bodyRgb, 1f, 0.25f, 0f)

            // Sharpened wooden cone tip
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, p.x, p.y, p.z)
            Matrix.rotateM(modelMatrix, 0, p.yawDeg, 0f, 1f, 0f)
            Matrix.translateM(modelMatrix, 0, -p.length, 0f, 0f)
            Matrix.rotateM(modelMatrix, 0, 90f, 0f, 0f, 1f)
            Matrix.scaleM(modelMatrix, 0, p.radius * 2f, 4.2f, p.radius * 2f)
            drawMeshMat(GlMeshes.cone, modelMatrix, 0xDEB887, 1f, 0.1f, 0f)
        }

        // Giant Ceramic Mugs
        for (m in env.mugs) {
            val sx = propShake * m.shakeFactor * 0.7f
            drawCyl(m.x + sx, m.y, m.z, m.radius * 2f, m.height, m.colorRgb, spec = 0.58f)
            drawCyl(m.x + sx, m.y + m.height - 0.5f, m.z, m.radius * 1.7f, 0.6f, 0x3D2618, spec = 0.35f) // coffee surface
            drawBox(m.x + sx + m.radius + 1.4f, m.y + m.height * 0.26f, m.z, 3.2f, m.height * 0.52f, 1.8f, m.colorRgb, spec = 0.5f)
        }

        // Coiled Charging Cables on the rug
        for (c in env.cables) {
            drawSegmentWorld(c.x0, 0.9f, c.z0, c.x1, 0.9f, c.z1, c.radius * 2f, c.colorRgb, 1f, 0.36f, 0f)
        }
    }

    private fun drawSoldier10cm(s: SoldierState, timeSec: Float) {
        val spec = s.spec
        val p = s.pose
        val scale = spec.heightCm / 10f
        val bx = spec.buildScale * scale

        // Ground contact shadow disc
        drawDisc(s.x, s.y + 0.08f, s.z, 5.2f * bx, 0f, 0f, 0f, 0.42f, 0f)

        Matrix.setIdentityM(mRoot, 0)
        Matrix.translateM(mRoot, 0, s.x, s.y + 4.3f * scale + p.pelvisY * scale * 0.45f, s.z)
        Matrix.rotateM(mRoot, 0, s.yawDeg, 0f, 1f, 0f)
        if (abs(p.bodyRollX) > 0.2f) Matrix.rotateM(mRoot, 0, p.bodyRollX, 1f, 0f, 0f)
        if (abs(p.bodyRollZ) > 0.2f) Matrix.rotateM(mRoot, 0, p.bodyRollZ, 0f, 0f, 1f)

        val uniformRgb = if (s.hitFlash > 0.4f) 0xFF6B4A else spec.uniformHex
        val armorRgb = spec.armorHex
        val accentRgb = spec.accentHex

        // Pelvis / Belt
        drawLocalBox(mRoot, 0f, -0.45f * scale, 0f, 2.2f * bx, 1.0f * scale, 1.45f * bx, armorRgb, 0.35f)

        // Left & Right Articulated Legs
        for (side in listOf(-1f, 1f)) {
            val hipPitch = if (side < 0) p.leftHipPitch else p.rightHipPitch
            val kneePitch = if (side < 0) p.leftKneePitch else p.rightKneePitch
            System.arraycopy(mRoot, 0, mLimb, 0, 16)
            Matrix.translateM(mLimb, 0, side * 0.62f * bx, -0.2f * scale, 0f)
            Matrix.rotateM(mLimb, 0, hipPitch, 1f, 0f, 0f)
            drawLocalBox(mLimb, 0f, -2.1f * scale, 0f, 0.85f * bx, 2.15f * scale, 0.92f * bx, uniformRgb, 0.16f)
            Matrix.translateM(mLimb, 0, 0f, -2.0f * scale, 0f)
            Matrix.rotateM(mLimb, 0, kneePitch, 1f, 0f, 0f)
            drawLocalBox(mLimb, 0f, -2.05f * scale, 0f, 0.78f * bx, 2.0f * scale, 0.86f * bx, uniformRgb, 0.18f)
            drawLocalBox(mLimb, 0f, -2.3f * scale, 0.38f * scale, 0.86f * bx, 0.65f * scale, 1.55f * scale, armorRgb, 0.42f) // Combat Boot
        }

        // Torso + Tactical Chest Rig
        System.arraycopy(mRoot, 0, mPart, 0, 16)
        Matrix.rotateM(mPart, 0, p.torsoYaw, 0f, 1f, 0f)
        Matrix.rotateM(mPart, 0, p.torsoPitch, 1f, 0f, 0f)
        Matrix.rotateM(mPart, 0, p.torsoRoll, 0f, 0f, 1f)
        drawLocalBox(mPart, 0f, 0.2f * scale, 0f, 2.55f * bx, 2.95f * scale, 1.65f * bx, uniformRgb, 0.18f)
        drawLocalBox(mPart, 0f, 0.7f * scale, 0.1f * scale, 2.68f * bx, 2.0f * scale, 1.82f * bx, armorRgb, 0.38f) // Chest vest
        // Glowing Faction Accent Strip on chest & shoulders (keeps Red/Blue unmistakable even at wide shots!)
        drawLocalBox(mPart, 0f, 1.9f * scale, 0.98f * bx, 1.55f * bx, 0.35f * scale, 0.18f, accentRgb, 0.4f, emissive = 0.62f)
        drawLocalBox(mPart, 0f, 1.0f * scale, -1.05f * bx, 1.7f * bx, 1.8f * scale, 0.8f * bx, armorRgb, 0.3f) // Backpack

        // Flowing Commander Cloak (3 articulated segments driven by velocity & blast shockwave!)
        if (spec.hasCloak) {
            for (seg in 0 until 3) {
                val cPitch = p.cloakPitch + seg * 12f + sin(timeSec * 6f + spec.phaseSeed - seg * 0.9f) * (p.cloakWave * 0.45f)
                System.arraycopy(mPart, 0, mLimb, 0, 16)
                Matrix.translateM(mLimb, 0, 0f, (2.75f - seg * 1.6f) * scale, -0.98f * bx - seg * 0.28f * scale)
                Matrix.rotateM(mLimb, 0, cPitch.coerceIn(4f, 75f), 1f, 0f, 0f)
                drawLocalBox(mLimb, 0f, -1.85f * scale, 0f, (2.9f + seg * 0.65f) * bx, 1.9f * scale, 0.26f, uniformRgb, 0.26f, emissive = 0.08f)
            }
        }

        // Head + Distinct Military Helmet + Glowing Visor
        System.arraycopy(mPart, 0, mLimb, 0, 16)
        Matrix.translateM(mLimb, 0, 0f, 3.35f * scale, 0f)
        Matrix.rotateM(mLimb, 0, p.headYaw, 0f, 1f, 0f)
        Matrix.rotateM(mLimb, 0, p.headPitch, 1f, 0f, 0f)
        Matrix.scaleM(mLimb, 0, 1.75f * scale, 1.85f * scale, 1.75f * scale)
        drawMeshMat(GlMeshes.sphere, mLimb, spec.skinHex, 1f, 0.14f, 0f)

        // Helmet dome & visor
        System.arraycopy(mPart, 0, mLimb, 0, 16)
        Matrix.translateM(mLimb, 0, 0f, 3.75f * scale, 0f)
        Matrix.rotateM(mLimb, 0, p.headYaw, 0f, 1f, 0f)
        Matrix.rotateM(mLimb, 0, p.headPitch, 1f, 0f, 0f)
        drawLocalBox(mLimb, 0f, -0.35f * scale, -0.08f * scale, 2.02f * scale, 1.25f * scale, 2.15f * scale, armorRgb, 0.52f)
        drawLocalBox(mLimb, 0f, -0.25f * scale, 0.92f * scale, 1.48f * scale, 0.36f * scale, 0.22f * scale, accentRgb, 0.65f, emissive = 0.72f)
        if (spec.hasCloak) {
            // Distinct Commander Crest on helmet for instant recognition!
            drawLocalBox(mLimb, 0f, 0.85f * scale, 0f, 0.34f * scale, 0.82f * scale, 1.95f * scale, accentRgb, 0.68f, emissive = 0.52f)
        }

        // Arms & Rifle / Gear
        for (side in listOf(-1f, 1f)) {
            val sp = if (side < 0) p.leftShoulderPitch else p.rightShoulderPitch
            val sr = if (side < 0) p.leftShoulderRoll else p.rightShoulderRoll
            val ep = if (side < 0) p.leftElbowPitch else p.rightElbowPitch
            System.arraycopy(mPart, 0, mLimb, 0, 16)
            Matrix.translateM(mLimb, 0, side * 1.62f * bx, 2.55f * scale, 0f)
            Matrix.rotateM(mLimb, 0, sp, 1f, 0f, 0f)
            Matrix.rotateM(mLimb, 0, sr, 0f, 0f, 1f)
            // Shoulder pauldron
            drawLocalBox(mLimb, 0f, -0.15f * scale, 0f, 1.05f * bx, 0.85f * scale, 1.15f * bx, armorRgb, 0.45f)
            drawLocalBox(mLimb, 0f, -1.55f * scale, 0f, 0.72f * bx, 1.55f * scale, 0.72f * bx, uniformRgb, 0.16f)
            Matrix.translateM(mLimb, 0, 0f, -1.45f * scale, 0f)
            Matrix.rotateM(mLimb, 0, ep, 1f, 0f, 0f)
            drawLocalBox(mLimb, 0f, -1.45f * scale, 0f, 0.66f * bx, 1.45f * scale, 0.66f * bx, armorRgb, 0.25f)

            // Right hand holds tactical miniature rifle / duel energy blade!
            if (side > 0f) {
                if (s.action == SoldierAction.DUEL_CLASH) {
                    drawLocalBox(mLimb, 0f, -1.55f * scale, 2.2f * scale, 0.22f * scale, 0.35f * scale, 4.8f * scale, accentRgb, 0.8f, emissive = 0.9f)
                } else {
                    drawLocalBox(mLimb, 0f, -1.55f * scale, (1.45f - p.recoilBack) * scale, 0.34f * scale, 0.58f * scale, 3.65f * scale, 0x1A1E24, 0.62f)
                    if (s.firingIntensity > 0.45f) {
                        drawLocalBox(mLimb, 0f, -1.48f * scale, 3.45f * scale, 0.95f * scale, 0.95f * scale, 1.4f * scale, 0xFFD970, 0f, emissive = 1.0f)
                    }
                }
            }
        }
    }

    private fun renderTracersAndFlashes(state: FilmFrameState) {
        for (tr in state.activeTracers) {
            val u = ((state.timeSec - tr.startTime) / (tr.endTime - tr.startTime).coerceAtLeast(0.05f)).coerceIn(0f, 1f)
            val tailU = (u - 0.38f).coerceAtLeast(0f)
            val x0 = FilmRng.lerp(tr.startX, tr.endX, tailU)
            val y0 = FilmRng.lerp(tr.startY, tr.endY, tailU)
            val z0 = FilmRng.lerp(tr.startZ, tr.endZ, tailU)
            val x1 = FilmRng.lerp(tr.startX, tr.endX, u)
            val y1 = FilmRng.lerp(tr.startY, tr.endY, u)
            val z1 = FilmRng.lerp(tr.startZ, tr.endZ, u)
            val col = if (tr.faction == Faction.RED) 0xFF8C42 else 0x5CE1FF
            drawSegmentWorld(x0, y0, z0, x1, y1, z1, 0.58f, col, 0.95f, 0f, 1.0f)
        }
    }

    private fun renderExplosionsAndSparks(state: FilmFrameState) {
        for (ex in state.activeExplosions) {
            val dt = (state.timeSec - ex.timeSec).coerceAtLeast(0f)
            val p = (dt / ex.durationSec).coerceIn(0f, 1f)
            val coreR = ex.radiusCm * (0.28f + p * 0.72f)
            val alpha = ((1f - p) * (1f - p)).coerceIn(0f, 0.95f)

            // Outer fiery sphere
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, ex.x, ex.y + coreR * 0.4f, ex.z)
            Matrix.scaleM(modelMatrix, 0, coreR * 1.45f, coreR * 1.2f, coreR * 1.45f)
            drawMeshMatRgba(GlMeshes.sphere, modelMatrix, 1.0f, 0.48f, 0.14f, alpha * 0.85f, 1.0f, 0f)

            // Hot white-gold core
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, ex.x, ex.y + coreR * 0.35f, ex.z)
            Matrix.scaleM(modelMatrix, 0, coreR * 0.85f, coreR * 0.78f, coreR * 0.85f)
            drawMeshMatRgba(GlMeshes.sphere, modelMatrix, 1.0f, 0.92f, 0.62f, (alpha * 1.15f).coerceAtMost(1f), 1.0f, 0f)

            // Expanding ground shockwave ring
            val ringR = ex.radiusCm * (0.6f + p * 2.1f)
            drawDisc(ex.x, ex.y + 0.4f, ex.z, ringR * 2f, 1.0f, 0.74f, 0.38f, (1f - p) * 0.32f, 0f, emissive = 1.0f)
        }

        // Flying Sparks
        for (sp in state.sparks) {
            val a = (1f - sp.life01).coerceIn(0f, 1f)
            val col = if (sp.warm) 0xFFC857 else 0x7CE8FF
            drawSegmentWorld(
                sp.x, sp.y, sp.z,
                sp.x - sp.vx * 0.03f, sp.y - sp.vy * 0.03f, sp.z - sp.vz * 0.03f,
                0.42f, col, a, 0f, 1.0f,
            )
        }
    }

    private fun renderVolumetricWindowShafts(state: FilmFrameState) {
        val strength = state.lighting.godRayStrength
        if (strength < 0.05f) return

        // 3 diagonal sunlight beam curtains streaming from the right window onto the rug battlefield
        val aBase = (strength * 0.075f).coerceIn(0f, 0.09f)
        for (i in 0 until 3) {
            val zOff = FilmSpecs.WINDOW_Z - 32f + i * 32f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, 122f, 82f, zOff)
            Matrix.rotateM(modelMatrix, 0, 38f, 0f, 0f, 1f)
            Matrix.scaleM(modelMatrix, 0, 22f, 235f, 26f)
            drawMeshMatRgba(GlMeshes.cube, modelMatrix, 1.0f, 0.94f, 0.80f, aBase, 1.0f, 0f)
        }

        // Floating dust motes shimmering inside the sunlit window beams
        val moteAlpha = (state.lighting.dustMoteVisibility * 0.42f).coerceIn(0f, 0.55f)
        for (i in 0 until 32) {
            val seed = i * 97 + 13
            val mx = FilmRng.range(seed, -40f, 185f) + sin(state.timeSec * 0.45f + i) * 6f
            val my = FilmRng.range(seed + 1, 14f, 175f) + cos(state.timeSec * 0.35f + i * 1.4f) * 5f
            val mz = FilmRng.range(seed + 2, -98f, 48f) + sin(state.timeSec * 0.3f + i * 0.8f) * 4f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, mx, my, mz)
            val sz = FilmRng.range(seed + 3, 0.45f, 0.95f)
            Matrix.scaleM(modelMatrix, 0, sz, sz, sz)
            drawMeshMatRgba(GlMeshes.sphere, modelMatrix, 1.0f, 0.95f, 0.82f, moteAlpha, 1.0f, 0f)
        }
    }

    // === Low-level zero-allocation draw helpers ===
    private fun drawBox(cx: Float, bottomY: Float, cz: Float, w: Float, h: Float, d: Float, rgb: Int, spec: Float = 0.14f, emissive: Float = 0f) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, cx, bottomY, cz)
        Matrix.scaleM(modelMatrix, 0, w, h, d)
        drawMeshMat(GlMeshes.cube, modelMatrix, rgb, 1f, spec, emissive)
    }

    private fun drawLocalBox(parent: FloatArray, lx: Float, ly: Float, lz: Float, w: Float, h: Float, d: Float, rgb: Int, spec: Float, emissive: Float = 0f) {
        System.arraycopy(parent, 0, modelMatrix, 0, 16)
        Matrix.translateM(modelMatrix, 0, lx, ly, lz)
        Matrix.scaleM(modelMatrix, 0, w, h, d)
        drawMeshMat(GlMeshes.cube, modelMatrix, rgb, 1f, spec, emissive)
    }

    private fun drawCyl(cx: Float, bottomY: Float, cz: Float, diameter: Float, h: Float, rgb: Int, spec: Float = 0.25f, emissive: Float = 0f) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, cx, bottomY, cz)
        Matrix.scaleM(modelMatrix, 0, diameter, h, diameter)
        drawMeshMat(GlMeshes.cylinder, modelMatrix, rgb, 1f, spec, emissive)
    }

    private fun drawDisc(cx: Float, y: Float, cz: Float, diameter: Float, r: Float, g: Float, b: Float, a: Float, spec: Float, emissive: Float = 0f) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, cx, y, cz)
        Matrix.scaleM(modelMatrix, 0, diameter, 1f, diameter)
        drawMeshMatRgba(GlMeshes.disc, modelMatrix, r, g, b, a, emissive, spec)
    }

    private fun drawSegmentWorld(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, thickness: Float, rgb: Int, alpha: Float, spec: Float, emissive: Float) {
        val dx = x1 - x0; val dy = y1 - y0; val dz = z1 - z0
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (len < 0.05f) return
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x0, y0, z0)
        val dot = (dy / len).coerceIn(-1f, 1f)
        val angleDeg = (acos(dot) * 180.0 / PI).toFloat()
        val ax = dz; val az = -dx
        val aLen = sqrt(ax * ax + az * az)
        if (aLen > 0.0005f) Matrix.rotateM(modelMatrix, 0, angleDeg, ax / aLen, 0f, az / aLen)
        else if (dot < 0f) Matrix.rotateM(modelMatrix, 0, 180f, 1f, 0f, 0f)
        Matrix.scaleM(modelMatrix, 0, thickness, len, thickness)
        drawMeshMat(GlMeshes.cylinder, modelMatrix, rgb, alpha, spec, emissive)
    }

    private fun drawMeshMat(mesh: GlMesh, model: FloatArray, rgb: Int, alpha: Float, spec: Float, emissive: Float) {
        val r = ((rgb shr 16) and 0xFF) / 255f
        val g = ((rgb shr 8) and 0xFF) / 255f
        val b = (rgb and 0xFF) / 255f
        drawMeshMatRgba(mesh, model, r, g, b, alpha, emissive, spec)
    }

    private fun drawMeshMatRgba(mesh: GlMesh, model: FloatArray, r: Float, g: Float, b: Float, a: Float, emissive: Float, spec: Float) {
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, model, 0)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
        GLES20.glUniform4f(uColor, r, g, b, a)
        GLES20.glUniform1f(uEmissive, emissive)
        GLES20.glUniform1f(uSpecStrength, spec)

        mesh.buffer.position(0)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 24, mesh.buffer)

        mesh.buffer.position(3)
        GLES20.glEnableVertexAttribArray(aNormal)
        GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, 24, mesh.buffer)

        GLES20.glDrawArrays(mesh.drawMode, 0, mesh.vertexCount)
    }

    private fun compileShader(type: Int, src: String): Int {
        val sh = GLES20.glCreateShader(type)
        GLES20.glShaderSource(sh, src)
        GLES20.glCompileShader(sh)
        return sh
    }

    private fun linkProgram(vs: Int, fs: Int): Int {
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, vs)
        GLES20.glAttachShader(p, fs)
        GLES20.glLinkProgram(p)
        return p
    }
}
