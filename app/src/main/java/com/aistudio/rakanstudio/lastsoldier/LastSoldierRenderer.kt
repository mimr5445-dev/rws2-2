package com.aistudio.rakanstudio.lastsoldier

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.aistudio.rakanstudio.data.model.ColorGradeSettings
import com.aistudio.rakanstudio.data.model.PostProcessSettings
import com.aistudio.rakanstudio.film.BedroomEnvironmentSystem
import com.aistudio.rakanstudio.film.Faction
import com.aistudio.rakanstudio.film.FilmOrbitOverride
import com.aistudio.rakanstudio.film.FilmRng
import com.aistudio.rakanstudio.gl.GlMesh
import com.aistudio.rakanstudio.gl.GlMeshes
import com.aistudio.rakanstudio.gl.GlPostProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Dedicated centimeter-scale OpenGL ES 2.0 renderer (1 GL unit = 1 cm) for
 * THE LAST SOLDIER (آخر جندي) — 90s photorealistic miniature war film.
 * Renders:
 *  - Full 400×500×280 cm bedroom + dense foreground carpet fiber tufts
 *  - Matte weathered 10 cm Red & Blue soldiers (Blue injured without graphic gore)
 *  - Realistic articulated Giant Human Hand (no face) & encroaching room shadow
 *  - Hidden Child's Toy Storage Box filled with miniature toys/blocks (revealed Shot 09)
 *  - Deterministic dust motes, battle smoke/tracers/flashes, volumetric window rays
 *  - FBO Post-Processing (Macro DoF, Bloom, ACES Filmic, Cool-to-Warm transition) + Fade-to-Black
 */
class LastSoldierRenderer : GLSurfaceView.Renderer {

    @Volatile var currentFrameState: LastSoldierFrameState? = null
    @Volatile var orbitOverride: FilmOrbitOverride? = null

    private val env = BedroomEnvironmentSystem()

    // Pre-computed deterministic carpet fiber tufts so macro shots read immediately as miniature scale
    private data class FiberTuft(val x: Float, val z: Float, val h: Float, val r: Float, val yaw: Float, val colorRgb: Int)
    private val carpetTufts: List<FiberTuft> = List(135) { i ->
        val s = i * 37 + 11
        val x = FilmRng.range(s, -78f, 68f)
        val z = FilmRng.range(s + 1, -24f, 54f)
        val h = FilmRng.range(s + 2, 0.55f, 1.35f)
        val r = FilmRng.range(s + 3, 0.24f, 0.42f)
        val yaw = FilmRng.range(s + 4, 0f, 360f)
        val shade = if (i % 3 == 0) 0x5A524B else if (i % 3 == 1) 0x4E4741 else 0x675E55
        FiberTuft(x, z, h, r, yaw, shade)
    }

    private var program = 0
    private var aPos = 0; private var aNormal = 0
    private var uMvp = 0; private var uModel = 0; private var uColor = 0
    private var uLightDir = 0; private var uLightColor = 0; private var uKeyIntensity = 0
    private var uBackDir = 0; private var uBackColor = 0; private var uBackIntensity = 0
    private var uAmbientColor = 0; private var uFogColor = 0; private var uFogDensity = 0
    private var uEmissive = 0; private var uSpecStrength = 0; private var uCamPos = 0
    private var uBlastPos = 0; private var uBlastIntensity = 0

    // Dedicated simple screen-space quad shader for exact opening/closing fade-to-black
    private var fadeProgram = 0
    private var fadePosAttr = 0
    private var fadeAlphaUniform = 0
    private var quadBuf: FloatBuffer? = null

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val mRoot = FloatArray(16)
    private val mPart = FloatArray(16)
    private val mHand = FloatArray(16)
    private val projPt = FloatArray(4)
    private val projOut = FloatArray(4)

    private val postProcessor = GlPostProcessor()
    @Volatile private var viewW = 1
    @Volatile private var viewH = 1
    private var camX = 0f; private var camY = 18f; private var camZ = 60f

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
                vec3 ld = normalize(uLightDir);
                float kd = max(dot(n, ld), 0.0);
                vec3 kh = normalize(ld + vd);
                float ks = pow(max(dot(n, kh), 0.0), 22.0) * uSpecStrength * uKeyIntensity;
                vec3 key = uColor.rgb * uLightColor * (kd * 0.90 * uKeyIntensity) + uLightColor * ks;

                vec3 bd = normalize(uBackDir);
                float rd = max(dot(n, bd), 0.0);
                float fres = pow(1.0 - max(dot(n, vd), 0.0), 2.8);
                vec3 rim = uColor.rgb * uBackColor * (rd * 0.42 * uBackIntensity) +
                    uBackColor * (fres * 0.44 * uBackIntensity);

                vec3 blastVec = uBlastPos - vWorldPos;
                float bDist = length(blastVec) + 4.0;
                float bAtt = uBlastIntensity * (1900.0 / (bDist * bDist + 420.0));
                float bDiff = max(dot(n, normalize(blastVec)), 0.0);
                vec3 blastCol = vec3(1.0, 0.58, 0.25) * uColor.rgb * (bDiff * bAtt * 1.4);

                vec3 lit = uColor.rgb * uAmbientColor + key + rim + blastCol;
                vec3 base = mix(lit, uColor.rgb * 1.24, uEmissive);
                float dist = length(uCamPos - vWorldPos);
                float fog = clamp(1.0 - exp(-dist * dist * uFogDensity * uFogDensity), 0.0, 0.72);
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

        // Fade overlay shader
        val fvs = "attribute vec2 aP; void main(){ gl_Position = vec4(aP, 0.0, 1.0); }"
        val ffs = "precision mediump float; uniform float uAlpha; void main(){ gl_FragColor = vec4(0.0, 0.0, 0.0, uAlpha); }"
        fadeProgram = linkProgram(compileShader(GLES20.GL_VERTEX_SHADER, fvs), compileShader(GLES20.GL_FRAGMENT_SHADER, ffs))
        fadePosAttr = GLES20.glGetAttribLocation(fadeProgram, "aP")
        fadeAlphaUniform = GLES20.glGetUniformLocation(fadeProgram, "uAlpha")
        val q = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        quadBuf = ByteBuffer.allocateDirect(q.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(q); position(0)
        }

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
        val fov = if (ov != null) 44f else cam.fovDeg
        Matrix.perspectiveM(projMatrix, 0, fov, aspect, 1.5f, 1200f)

        val lookX: Float; val lookY: Float; val lookZ: Float
        if (ov != null) {
            val yRad = ov.yawDeg * PI.toFloat() / 180f
            val pRad = ov.pitchDeg.coerceIn(4f, 84f) * PI.toFloat() / 180f
            lookX = ov.targetX; lookY = ov.targetY; lookZ = ov.targetZ
            camX = lookX + cos(pRad) * sin(yRad) * ov.distCm
            camY = (lookY + sin(pRad) * ov.distCm).coerceAtLeast(3.0f)
            camZ = lookZ + cos(pRad) * cos(yRad) * ov.distCm
        } else {
            camX = cam.posX; camY = cam.posY; camZ = cam.posZ
            lookX = cam.lookX; lookY = cam.lookY; lookZ = cam.lookZ
        }
        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, lookX, lookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        GLES20.glUseProgram(program)
        GLES20.glUniform3f(uLightDir, lt.keyDirX, lt.keyDirY, lt.keyDirZ)
        GLES20.glUniform3f(uLightColor, lt.keyR, lt.keyG, lt.keyB)
        GLES20.glUniform1f(uKeyIntensity, lt.keyIntensity)
        GLES20.glUniform3f(uBackDir, lt.rimDirX, lt.rimDirY, lt.rimDirZ)
        GLES20.glUniform3f(uBackColor, lt.rimR, lt.rimG, lt.rimB)
        GLES20.glUniform1f(uBackIntensity, lt.rimIntensity)
        GLES20.glUniform3f(uAmbientColor, lt.ambR, lt.ambG, lt.ambB)
        GLES20.glUniform3f(uFogColor, lt.fogR, lt.fogG, lt.fogB)
        GLES20.glUniform1f(uFogDensity, lt.fogDensity)
        GLES20.glUniform3f(uCamPos, camX, camY, camZ)
        GLES20.glUniform3f(uBlastPos, lt.blastPosX, lt.blastPosY, lt.blastPosZ)
        GLES20.glUniform1f(uBlastIntensity, lt.blastIntensity)

        val vib = state.vfx.floorVibrationCm

        // 1. Bedroom room, carpet + fibers, giant furniture, cover props
        renderRoom(state.vfx.curtainWave, lt.warmth01)
        renderFurniture(vib)
        renderCoverProps(vib)
        renderCarpetFibers()

        // 2. Concealed Child's Toy Storage Box (visible from Shot 09 onward!)
        if (state.toyBox.visible) {
            renderToyStorageBox(state.toyBox.revealGlow01)
        }

        // 3. Encroaching Giant Floor Shadow (Shots 07–08)
        if (state.giantHand.roomShadowVisible) {
            drawDisc(
                state.giantHand.roomShadowX, 0.88f, state.giantHand.roomShadowZ,
                state.giantHand.roomShadowRadius * 2f, 0.02f, 0.02f, 0.03f,
                state.giantHand.roomShadowAlpha, spec = 0f,
            )
        }

        // 4. Matte Weathered Red & Blue Miniature Soldiers (10 cm)
        for (s in state.soldiers) {
            if (s.visible) drawSoldier(s)
        }

        // 5. Realistic Articulated Giant Human Hand (no face!)
        if (state.giantHand.visible) {
            drawGiantHumanHand(state.giantHand)
        }

        // 6. Soft Smoke & Additive VFX (tracers, flashes, dust motes, warm window light shafts)
        GLES20.glDepthMask(false)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        for (sm in state.vfx.smoke) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, sm.x, sm.y, sm.z)
            Matrix.scaleM(modelMatrix, 0, sm.radius * 2f, sm.radius * 1.4f, sm.radius * 2f)
            drawMeshRgba(GlMeshes.sphere, modelMatrix, sm.shade, sm.shade * 0.97f, sm.shade * 0.94f, sm.alpha, 0f, 0.05f)
        }

        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
        for (tr in state.vfx.tracers) {
            val col = if (tr.faction == Faction.RED) 0xFF8A4B else 0x72C4FF
            drawSegment(tr.sx, tr.sy, tr.sz, tr.ex, tr.ey, tr.ez, 0.22f, col, tr.alpha, 1f)
        }
        for (fl in state.vfx.flashes) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, fl.x, fl.y, fl.z)
            val sz = 2.6f + fl.intensity * 4.5f
            Matrix.scaleM(modelMatrix, 0, sz, sz, sz)
            val col = if (fl.warm) 0xFFB35C else 0x8ED8FF
            drawMesh(GlMeshes.sphere, modelMatrix, col, fl.intensity * 0.72f, 0f, 1f)
        }
        for (d in state.vfx.dustParticles) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, d.x, d.y, d.z)
            Matrix.scaleM(modelMatrix, 0, d.radius * 2f, d.radius * 2f, d.radius * 2f)
            val r = 0.85f + 0.15f * d.warm01
            val g = 0.84f + 0.08f * d.warm01
            val b = 0.88f - 0.20f * d.warm01
            drawMeshRgba(GlMeshes.sphere, modelMatrix, r, g, b, d.alpha, 0f, 0.85f)
        }
        renderWindowShaft(lt.warmth01, lt.godRayStrength)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthMask(true)

        // 7. Post-Processing Composite (restrained bloom, macro DoF, ACES Filmic, color temperature shift)
        if (postReady) {
            projPt[0] = cam.focusWorldX; projPt[1] = cam.focusWorldY; projPt[2] = cam.focusWorldZ; projPt[3] = 1f
            Matrix.multiplyMV(projOut, 0, vpMatrix, 0, projPt, 0)
            val fU = if (abs(projOut[3]) > 0.01f) ((projOut[0] / projOut[3]) * 0.5f + 0.5f).coerceIn(0.15f, 0.85f) else 0.5f
            val fV = if (abs(projOut[3]) > 0.01f) ((projOut[1] / projOut[3]) * 0.5f + 0.5f).coerceIn(0.15f, 0.85f) else 0.5f

            val post = PostProcessSettings(
                bloom = true,
                bloomStrength = 0.24f + lt.blastIntensity * 0.22f + lt.warmth01 * 0.10f,
                bloomThreshold = 0.78f,
                dof = ov == null,
                dofAperture = (cam.dofBlur * 0.00040f).coerceIn(0.00004f, 0.00040f),
                vignette = true,
                vignetteStrength = 0.34f - lt.warmth01 * 0.12f,
                grain = true,
                grainAmount = 0.06f - lt.warmth01 * 0.02f,
                volumetricLighting = true,
                volumetricIntensity = lt.godRayStrength,
                sunGlareEnabled = true,
                sunGlareIntensity = lt.glareStrength,
                dustMotesEnabled = true,
                dustMotesDensity = 0.45f,
            )
            val grade = ColorGradeSettings(
                lut = "cinematic",
                exposure = lt.exposure,
                contrast = lt.contrast,
                saturation = lt.saturation,
                temperature = lt.temperature,
                tint = 0f,
            )
            postProcessor.applyComposite(post, grade, fU, fV, state.timeSec, 0.78f, 0.72f, 0.55f)
        }

        // 8. Exact opening fade-from-black and closing fade-to-black
        if (state.fadeBlack01 > 0.005f) {
            drawBlackFade(state.fadeBlack01.coerceIn(0f, 1f))
        }
    }

    private fun renderRoom(curtainWave: Float, warmth: Float) {
        // Wooden floor
        drawBox(0f, -1f, 0f, LastSoldierSpecs.ROOM_W, 2f, LastSoldierSpecs.ROOM_D, 0x3F2E22, spec = 0.12f)
        // Subtle floor plank grooves
        for (i in -6..6) {
            drawBox(i * 30f, 0.02f, 0f, 0.6f, 0.06f, LastSoldierSpecs.ROOM_D, 0x241912, spec = 0.04f)
        }

        // Walls (cool muted plaster shifting gently warmer in reveal)
        val wallRgb = if (warmth > 0.5f) 0x8F8578 else 0x5C5F66
        drawBox(0f, 140f, -251f, 404f, 282f, 2f, wallRgb, spec = 0.04f)
        drawBox(-201f, 140f, 0f, 2f, 282f, 504f, wallRgb, spec = 0.04f)
        drawBox(201f, 140f, -145f, 2f, 282f, 210f, wallRgb, spec = 0.04f)
        drawBox(201f, 140f, 140f, 2f, 282f, 220f, wallRgb, spec = 0.04f)
        drawBox(201f, 250f, -10f, 2f, 64f, 130f, wallRgb, spec = 0.04f)
        drawBox(201f, 50f, -10f, 2f, 100f, 130f, wallRgb, spec = 0.04f)

        // Window glass glow + softly swaying curtains
        val winCol = if (warmth > 0.5f) 0xFFE8BD else 0x9BB6D4
        drawBox(200f, 158f, -10f, 0.8f, 118f, 110f, winCol, spec = 0f, emissive = 0.88f)
        drawBox(194f, 158f, -66f + curtainWave * 0.6f, 4f, 132f, 20f, 0x9B948A, spec = 0.06f)
        drawBox(194f, 158f, 46f + curtainWave * 0.6f, 4f, 132f, 20f, 0x9B948A, spec = 0.06f)

        // Giant Woven Carpet base
        drawBox(5f, 0.35f, -5f, 240f, 0.7f, 200f, 0x4E4741, spec = 0.03f)
        drawBox(5f, 0.71f, -5f, 220f, 0.05f, 180f, 0x433D37, spec = 0.02f)

        // Ceiling lamp fixture
        drawBox(0f, 268f, 15f, 24f, 6f, 24f, 0xD4CFC6, spec = 0.2f, emissive = 0.35f + warmth * 0.25f)
    }

    private fun renderCarpetFibers() {
        for (tuft in carpetTufts) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, tuft.x, 0.7f + tuft.h * 0.5f, tuft.z)
            Matrix.rotateM(modelMatrix, 0, tuft.yaw, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, (tuft.yaw % 16f) - 8f, 1f, 0f, 0f)
            Matrix.scaleM(modelMatrix, 0, tuft.r, tuft.h, tuft.r * 0.7f)
            drawMesh(GlMeshes.cube, modelMatrix, tuft.colorRgb, 1f, 0.03f, 0f)
        }
    }

    private fun renderFurniture(vib: Float) {
        // Giant Bed frame & wrinkled blanket folds on left/back
        drawBox(-185f, 20f, -33f, 12f, 40f, 12f, 0x3D2618, spec = 0.16f)
        drawBox(-12f, 20f, -33f, 12f, 40f, 12f, 0x3D2618, spec = 0.16f)
        drawBox(-185f, 20f, -231f, 12f, 40f, 12f, 0x3D2618, spec = 0.16f)
        drawBox(-12f, 20f, -231f, 12f, 40f, 12f, 0x3D2618, spec = 0.16f)
        drawBox(-98f, 44f, -132f, 194f, 12f, 218f, 0x4A2E1E, spec = 0.14f)
        drawBox(-98f, 61f, -132f, 188f, 22f, 210f, 0xD2CCC0, spec = 0.05f)
        // Wrinkled duvet blanket folds hanging naturally near edge
        drawBox(-98f, 70f, -110f, 190f, 8f, 166f, 0x475569, spec = 0.05f)
        drawBox(-8f, 56f, -92f, 12f, 28f, 148f, 0x3B4657, spec = 0.05f)

        // Wardrobe on back-right wall
        drawBox(136f, 112f, -211f, 120f, 224f, 64f, 0x422B1E, spec = 0.14f)
        // Desk & Chair on front-left
        drawBox(-124f, 74f, 157f, 140f, 4f, 80f, 0x523624, spec = 0.16f)
        drawBox(-186f, 37f, 192f, 8f, 74f, 8f, 0x3A2518, spec = 0.12f)
        drawBox(-54f, 37f, 192f, 8f, 74f, 8f, 0x3A2518, spec = 0.12f)
        drawBox(-70f, 23f, 223f, 46f, 46f, 42f, 0x2F3640, spec = 0.12f)
    }

    private fun renderCoverProps(vib: Float) {
        for (b in env.propBoxes) {
            if (b.id.startsWith("shoebox")) continue // Keep right corner clean for Toy Storage Box reveal!
            Matrix.setIdentityM(modelMatrix, 0)
            val dy = vib * b.shakeFactor * 0.4f
            Matrix.translateM(modelMatrix, 0, b.cx, b.bottomY + b.h * 0.5f + dy, b.cz)
            Matrix.rotateM(modelMatrix, 0, b.rotYDeg, 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, b.w, b.h, b.d)
            drawMesh(GlMeshes.cube, modelMatrix, b.colorRgb, 1f, b.spec.coerceAtMost(0.18f), b.emissive)
        }
        for (p in env.pencils) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, p.x, p.y + vib * 0.15f, p.z)
            Matrix.rotateM(modelMatrix, 0, p.yawDeg, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, 90f, 0f, 0f, 1f)
            Matrix.scaleM(modelMatrix, 0, p.radius * 2f, p.length, p.radius * 2f)
            drawMesh(GlMeshes.cylinder, modelMatrix, p.bodyRgb, 1f, 0.18f, 0f)
        }
    }

    private fun renderToyStorageBox(glow01: Float) {
        val bx = LastSoldierSpecs.TOY_BOX_X
        val bz = LastSoldierSpecs.TOY_BOX_Z
        val bw = LastSoldierSpecs.TOY_BOX_W
        val bd = LastSoldierSpecs.TOY_BOX_D
        val bh = LastSoldierSpecs.TOY_BOX_H

        // Warm pastel wooden storage crate (open top so we look directly inside!)
        drawBox(bx, 1.2f, bz, bw, 2.4f, bd, 0xC89F72, spec = 0.08f) // bottom
        drawBox(bx, bh * 0.5f, bz - bd * 0.5f + 1.2f, bw, bh, 2.4f, 0xB8895C, spec = 0.08f) // back wall
        drawBox(bx, bh * 0.5f, bz + bd * 0.5f - 1.2f, bw, bh * 0.62f, 2.4f, 0xC69868, spec = 0.08f) // lower front wall
        drawBox(bx - bw * 0.5f + 1.2f, bh * 0.5f, bz, 2.4f, bh, bd, 0xA87B4F, spec = 0.08f) // left wall
        drawBox(bx + bw * 0.5f - 1.2f, bh * 0.5f, bz, 2.4f, bh, bd, 0xA87B4F, spec = 0.08f) // right wall

        // Raised wooden play block platform where Red & Blue stand side by side!
        drawBox(bx, LastSoldierSpecs.TOY_BOX_FLOOR_Y + 2.9f, bz, 24f, 5.8f, 16f, 0xE2C799, spec = 0.08f)

        // Childhood toys inside & around the box (colorful matte wood blocks, rings, tiny figure silhouettes!)
        drawBox(bx - 18f, 6.2f, bz - 10f, 9f, 9f, 9f, 0xD9534F, spec = 0.08f)
        drawBox(bx - 18f, 13.8f, bz - 10f, 7f, 6.5f, 7f, 0xF0AD4E, spec = 0.08f)
        drawBox(bx + 18f, 6.0f, bz - 9f, 10f, 8f, 8f, 0x5BC0DE, spec = 0.08f)
        drawBox(bx + 16f, 13.2f, bz - 11f, 6.5f, 6.5f, 6.5f, 0x5CB85C, spec = 0.08f)
        // Toy wheel / ring stack
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, bx - 16f, 5.6f, bz + 8f)
        Matrix.scaleM(modelMatrix, 0, 10f, 6f, 10f)
        drawMesh(GlMeshes.cylinder, modelMatrix, 0xE6B84F, 1f, 0.1f, 0f)
        // Cute small wooden toy robot/figurine silhouette tucked inside back
        drawBox(bx + 4f, 6.5f, bz - 13f, 6f, 8f, 4.5f, 0x6F8BA4, spec = 0.08f)
        drawSphere(bx + 4f, 12.6f, bz - 13f, 3.6f, 0xE0C3A4, 0.08f)
        // Extra matte miniature toy soldier resting in corner of box
        drawBox(bx - 9f, 6.0f, bz - 13.5f, 3.2f, 7.2f, 2.6f, 0x4E6B47, spec = 0.06f)
        drawSphere(bx - 9f, 10.6f, bz - 13.5f, 2.0f, 0x4E6B47, 0.06f)

        // Subtle warm reveal rim highlight inside box floor
        if (glow01 > 0.05f) {
            drawDisc(bx, LastSoldierSpecs.TOY_BOX_DISPLAY_Y + 0.04f, bz, 22f, 1f, 0.88f, 0.65f, 0.18f * glow01, spec = 0f)
        }
    }

    private fun drawSoldier(s: HeroSoldierState) {
        val sc = s.heightCm / 10f
        val p = s.pose
        // Ground contact shadow
        if (s.shadowAlpha > 0.02f) {
            drawDisc(s.x, s.y + 0.06f, s.z, 5.2f * sc, 0.03f, 0.03f, 0.04f, s.shadowAlpha, spec = 0f)
        }

        Matrix.setIdentityM(mRoot, 0)
        Matrix.translateM(mRoot, 0, s.x, s.y + (4.5f + p.pelvisY) * sc, s.z)
        Matrix.rotateM(mRoot, 0, s.yawDeg, 0f, 1f, 0f)
        Matrix.rotateM(mRoot, 0, p.torsoRoll, 0f, 0f, 1f)
        Matrix.rotateM(mRoot, 0, p.torsoPitch, 1f, 0f, 0f)

        // Matte weathered clothing (low spec = 0.07 so they read as fabric soldiers, NOT shiny plastic!)
        val fabricSpec = 0.07f

        // Torso & Tactical Backpack
        drawLocalBox(mRoot, 0f, 1.35f * sc, 0f, 2.65f * sc, 2.85f * sc, 1.55f * sc, s.uniformRgb, fabricSpec)
        drawLocalBox(mRoot, 0f, 1.45f * sc, -1.05f * sc, 1.95f * sc, 2.15f * sc, 0.88f * sc, s.gearRgb, 0.08f)
        drawLocalBox(mRoot, 0f, 0.2f * sc, 0f, 2.55f * sc, 0.62f * sc, 1.58f * sc, s.gearRgb, 0.08f) // belt

        // Injury clothing mark on Blue soldier (darker torn fabric patch + bandage wrap — ZERO gore!)
        if (s.injured) {
            drawLocalBox(mRoot, -0.8f * sc, 1.7f * sc, 0.72f * sc, 0.95f * sc, 0.95f * sc, 0.35f * sc, 0xD2CBB8, 0.04f)
            drawLocalBox(mRoot, -1.38f * sc, 1.95f * sc, 0f, 0.62f * sc, 0.75f * sc, 0.95f * sc, 0x1A212B, 0.04f)
        }

        // Head & Matte Helmet
        Matrix.setIdentityM(mPart, 0)
        Matrix.translateM(mPart, 0, 0f, 3.18f * sc, 0f)
        Matrix.rotateM(mPart, 0, p.headYaw, 0f, 1f, 0f)
        Matrix.rotateM(mPart, 0, p.headPitch, 1f, 0f, 0f)
        Matrix.multiplyMM(modelMatrix, 0, mRoot, 0, mPart, 0)
        drawLocalSphere(modelMatrix, 0f, 0.35f * sc, 0f, 1.38f * sc, s.skinRgb, 0.09f)
        drawLocalBox(modelMatrix, 0f, 0.82f * sc, -0.06f * sc, 1.72f * sc, 0.86f * sc, 1.72f * sc, s.uniformRgb, 0.09f) // helmet

        // Legs
        drawLimb(mRoot, -0.72f * sc, 0f, 0f, p.leftHipPitch, 0f, p.leftKneePitch, 2.25f * sc, 2.20f * sc, 0.94f * sc, s.uniformRgb, s.gearRgb, fabricSpec)
        drawLimb(mRoot, 0.72f * sc, 0f, 0f, p.rightHipPitch, 0f, p.rightKneePitch, 2.25f * sc, 2.20f * sc, 0.94f * sc, s.uniformRgb, s.gearRgb, fabricSpec)

        // Arms + Hand
        drawLimb(mRoot, -1.55f * sc, 2.42f * sc, 0f, p.leftShoulderPitch, p.leftShoulderRoll, p.leftElbowPitch, 1.65f * sc, 1.55f * sc, 0.72f * sc, s.uniformRgb, s.skinRgb, fabricSpec)
        drawLimb(mRoot, 1.55f * sc, 2.42f * sc, 0f, p.rightShoulderPitch, p.rightShoulderRoll, p.rightElbowPitch, 1.65f * sc, 1.55f * sc, 0.72f * sc, s.uniformRgb, s.skinRgb, fabricSpec)

        // Matte rifle / weapon lowered smoothly when Red hesitates & helps Blue
        if (s.weaponVisible) {
            Matrix.setIdentityM(mPart, 0)
            Matrix.translateM(mPart, 0, 1.45f * sc, 1.45f * sc, 0.9f * sc - p.recoilBack)
            Matrix.rotateM(mPart, 0, FilmRng.lerp(48f, -4f, s.weaponRaise01), 1f, 0f, 0f)
            Matrix.multiplyMM(modelMatrix, 0, mRoot, 0, mPart, 0)
            drawLocalBox(modelMatrix, 0f, 0f, 1.35f * sc, 0.36f * sc, 0.56f * sc, 3.8f * sc, 0x22262B, 0.22f)
            if (s.firingIntensity > 0.1f) {
                drawLocalSphere(modelMatrix, 0f, 0.05f, 3.6f * sc, 1.0f + s.firingIntensity * 1.4f, 0xFFAE52, 0f, emissive = 1f)
            }
        }
    }

    private fun drawLimb(
        parent: FloatArray, ox: Float, oy: Float, oz: Float,
        pitchDeg: Float, rollDeg: Float, kneePitchDeg: Float,
        upperLen: Float, lowerLen: Float, thick: Float,
        upperRgb: Int, lowerRgb: Int, spec: Float,
    ) {
        Matrix.setIdentityM(mPart, 0)
        Matrix.translateM(mPart, 0, ox, oy, oz)
        Matrix.rotateM(mPart, 0, rollDeg, 0f, 0f, 1f)
        Matrix.rotateM(mPart, 0, pitchDeg, 1f, 0f, 0f)
        Matrix.multiplyMM(modelMatrix, 0, parent, 0, mPart, 0)
        drawLocalBox(modelMatrix, 0f, -upperLen * 0.5f, 0f, thick, upperLen, thick, upperRgb, spec)

        Matrix.translateM(modelMatrix, 0, 0f, -upperLen, 0f)
        Matrix.rotateM(modelMatrix, 0, kneePitchDeg, 1f, 0f, 0f)
        drawLocalBox(modelMatrix, 0f, -lowerLen * 0.5f, 0f, thick * 0.88f, lowerLen, thick * 0.88f, lowerRgb, spec)
    }

    /**
     * Realistic articulated Giant Human Hand (scaled accurately vs. 10 cm soldiers).
     * Features warm skin shading, forearm cuff, palm, thumb (2 segments), and 4 fingers (3 segments each).
     */
    private fun drawGiantHumanHand(h: GiantHandState) {
        val skin = 0xD8AB8C
        val skinShade = 0xC69778
        val nail = 0xEED5C4
        val sleeve = 0x3D4C5E // child's soft cotton sleeve cuff — never shows face!

        Matrix.setIdentityM(mHand, 0)
        Matrix.translateM(mHand, 0, h.palmX, h.palmY, h.palmZ)
        Matrix.rotateM(mHand, 0, h.yawDeg, 0f, 1f, 0f)
        Matrix.rotateM(mHand, 0, h.pitchDeg, 1f, 0f, 0f)
        Matrix.rotateM(mHand, 0, h.rollDeg, 0f, 0f, 1f)

        // Forearm + wrist extending diagonally upward/back
        drawLocalBox(mHand, 0f, 13f, -15f, 10.5f, 7.2f, 26f, skinShade, 0.14f)
        drawLocalBox(mHand, 0f, 18.5f, -26f, 12.2f, 8.8f, 14f, sleeve, 0.05f)

        // Broad palm (~13.5 cm wide, wrapping smoothly around two 10 cm soldiers!)
        drawLocalBox(mHand, 0f, 1.8f, -1.5f, 13.5f, 3.8f, 12.5f, skin, 0.14f)

        // 4 Articulated Fingers curling gently around soldiers when gripOpen01 -> 0
        val curl = FilmRng.lerp(42f, 8f, h.gripOpen01)
        val fingerX = floatArrayOf(-4.8f, -1.6f, 1.6f, 4.7f)
        val fingerLen = floatArrayOf(5.2f, 5.8f, 5.4f, 4.5f)
        for (i in 0 until 4) {
            Matrix.setIdentityM(mPart, 0)
            Matrix.translateM(mPart, 0, fingerX[i], 1.2f, 4.5f)
            Matrix.rotateM(mPart, 0, curl + i * 2f, 1f, 0f, 0f)
            Matrix.multiplyMM(modelMatrix, 0, mHand, 0, mPart, 0)
            drawLocalBox(modelMatrix, 0f, -fingerLen[i] * 0.42f, 0f, 2.3f, fingerLen[i] * 0.85f, 2.3f, skin, 0.14f)

            Matrix.translateM(modelMatrix, 0, 0f, -fingerLen[i] * 0.82f, 0f)
            Matrix.rotateM(modelMatrix, 0, curl * 0.85f, 1f, 0f, 0f)
            drawLocalBox(modelMatrix, 0f, -fingerLen[i] * 0.38f, 0f, 2.0f, fingerLen[i] * 0.78f, 2.0f, skinShade, 0.14f)

            // Fingertip & subtle fingernail
            Matrix.translateM(modelMatrix, 0, 0f, -fingerLen[i] * 0.72f, 0f)
            drawLocalBox(modelMatrix, 0f, -0.5f, 0.7f, 1.55f, 1.0f, 0.35f, nail, 0.25f)
        }

        // Opposing Thumb (2 segments)
        val tCurl = FilmRng.lerp(48f, 10f, h.gripOpen01)
        Matrix.setIdentityM(mPart, 0)
        Matrix.translateM(mPart, 0, -6.8f, 0.8f, 1.2f)
        Matrix.rotateM(mPart, 0, -35f, 0f, 1f, 0f)
        Matrix.rotateM(mPart, 0, tCurl, 0f, 0f, 1f)
        Matrix.multiplyMM(modelMatrix, 0, mHand, 0, mPart, 0)
        drawLocalBox(modelMatrix, -1.6f, -1.8f, 0f, 3.2f, 2.8f, 2.6f, skin, 0.14f)
        drawLocalBox(modelMatrix, -4.0f, -3.2f, 0f, 2.6f, 2.4f, 2.2f, skinShade, 0.14f)
    }

    private fun renderWindowShaft(warmth: Float, strength: Float) {
        val r = FilmRng.lerp(0.55f, 1.0f, warmth)
        val g = FilmRng.lerp(0.68f, 0.86f, warmth)
        val b = FilmRng.lerp(0.88f, 0.62f, warmth)
        val alpha = 0.045f + strength * 0.055f
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, 118f, 88f, 44f)
        Matrix.rotateM(modelMatrix, 0, 42f, 0f, 0f, 1f)
        Matrix.rotateM(modelMatrix, 0, -24f, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, 12f, 210f, 110f)
        drawMeshRgba(GlMeshes.cube, modelMatrix, r, g, b, alpha, 0f, 1f)
    }

    private fun drawBlackFade(alpha: Float) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, viewW, viewH)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glUseProgram(fadeProgram)
        GLES20.glUniform1f(fadeAlphaUniform, alpha)
        val buf = quadBuf ?: return
        buf.position(0)
        GLES20.glEnableVertexAttribArray(fadePosAttr)
        GLES20.glVertexAttribPointer(fadePosAttr, 2, GLES20.GL_FLOAT, false, 0, buf)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(fadePosAttr)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    }

    // === Lightweight Matrix Helpers ===

    private fun drawBox(cx: Float, cy: Float, cz: Float, sx: Float, sy: Float, sz: Float, rgb: Int, spec: Float = 0.1f, emissive: Float = 0f) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, cx, cy, cz)
        Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
        drawMesh(GlMeshes.cube, modelMatrix, rgb, 1f, spec, emissive)
    }

    private fun drawSphere(cx: Float, cy: Float, cz: Float, diameter: Float, rgb: Int, spec: Float = 0.1f, emissive: Float = 0f) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, cx, cy, cz)
        Matrix.scaleM(modelMatrix, 0, diameter, diameter, diameter)
        drawMesh(GlMeshes.sphere, modelMatrix, rgb, 1f, spec, emissive)
    }

    private fun drawDisc(cx: Float, cy: Float, cz: Float, diameter: Float, r: Float, g: Float, b: Float, a: Float, spec: Float) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, cx, cy, cz)
        Matrix.scaleM(modelMatrix, 0, diameter, 0.08f, diameter)
        drawMeshRgba(GlMeshes.cylinder, modelMatrix, r, g, b, a, spec, 0f)
    }

    private fun drawLocalBox(parent: FloatArray, lx: Float, ly: Float, lz: Float, sx: Float, sy: Float, sz: Float, rgb: Int, spec: Float, emissive: Float = 0f) {
        val m = FloatArray(16)
        Matrix.translateM(m, 0, parent, 0, lx, ly, lz)
        Matrix.scaleM(m, 0, sx, sy, sz)
        drawMesh(GlMeshes.cube, m, rgb, 1f, spec, emissive)
    }

    private fun drawLocalSphere(parent: FloatArray, lx: Float, ly: Float, lz: Float, diameter: Float, rgb: Int, spec: Float, emissive: Float = 0f) {
        val m = FloatArray(16)
        Matrix.translateM(m, 0, parent, 0, lx, ly, lz)
        Matrix.scaleM(m, 0, diameter, diameter, diameter)
        drawMesh(GlMeshes.sphere, m, rgb, 1f, spec, emissive)
    }

    private fun drawSegment(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, thick: Float, rgb: Int, alpha: Float, emissive: Float) {
        val dx = x1 - x0; val dy = y1 - y0; val dz = z1 - z0
        val len = kotlin.math.sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.01f)
        val yaw = Math.toDegrees(kotlin.math.atan2(dx.toDouble(), dz.toDouble())).toFloat()
        val horiz = kotlin.math.sqrt(dx * dx + dz * dz)
        val pitch = -Math.toDegrees(kotlin.math.atan2(dy.toDouble(), horiz.toDouble())).toFloat()
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, (x0 + x1) * 0.5f, (y0 + y1) * 0.5f, (z0 + z1) * 0.5f)
        Matrix.rotateM(modelMatrix, 0, yaw, 0f, 1f, 0f)
        Matrix.rotateM(modelMatrix, 0, pitch, 1f, 0f, 0f)
        Matrix.scaleM(modelMatrix, 0, thick, thick, len)
        drawMesh(GlMeshes.cube, modelMatrix, rgb, alpha, 0f, emissive)
    }

    private fun drawMesh(mesh: GlMesh, model: FloatArray, rgb: Int, alpha: Float, spec: Float, emissive: Float) {
        val r = ((rgb shr 16) and 0xFF) / 255f
        val g = ((rgb shr 8) and 0xFF) / 255f
        val b = (rgb and 0xFF) / 255f
        drawMeshRgba(mesh, model, r, g, b, alpha, spec, emissive)
    }

    private fun drawMeshRgba(mesh: GlMesh, model: FloatArray, r: Float, g: Float, b: Float, a: Float, spec: Float, emissive: Float) {
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, model, 0)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
        GLES20.glUniform4f(uColor, r, g, b, a)
        GLES20.glUniform1f(uSpecStrength, spec)
        GLES20.glUniform1f(uEmissive, emissive)
        val buf = mesh.buffer
        buf.position(0)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 24, buf)
        buf.position(3)
        GLES20.glEnableVertexAttribArray(aNormal)
        GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, 24, buf)
        GLES20.glDrawArrays(mesh.drawMode, 0, mesh.vertexCount)
        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aNormal)
    }

    private fun compileShader(type: Int, src: String): Int = GLES20.glCreateShader(type).also {
        GLES20.glShaderSource(it, src)
        GLES20.glCompileShader(it)
    }

    private fun linkProgram(vs: Int, fs: Int): Int = GLES20.glCreateProgram().also {
        GLES20.glAttachShader(it, vs)
        GLES20.glAttachShader(it, fs)
        GLES20.glLinkProgram(it)
    }
}
