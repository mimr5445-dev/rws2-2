package com.aistudio.rakanstudio.gl

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.aistudio.rakanstudio.data.MotionCatalogRepository
import com.aistudio.rakanstudio.data.model.CustomSetBlock
import com.aistudio.rakanstudio.data.model.MotionScenario
import com.aistudio.rakanstudio.engine.EvaluatedActor
import com.aistudio.rakanstudio.engine.EvaluatedFrame
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

import com.aistudio.rakanstudio.data.model.ColorGradeSettings
import com.aistudio.rakanstudio.data.model.PostProcessSettings
import com.aistudio.rakanstudio.data.model.StageLightingRig
import com.aistudio.rakanstudio.engine.CharacterRigPose
import com.aistudio.rakanstudio.engine.ClothPhysicsSolver
import com.aistudio.rakanstudio.engine.DominoMotionEngine
import com.aistudio.rakanstudio.engine.StageSurfacePhysics
import kotlin.math.acos
import kotlin.math.sqrt

data class GlSceneSnapshot(
    val scenario: MotionScenario,
    val frame: EvaluatedFrame,
    val selectedCastId: String?,
    val showGrid: Boolean,
    val showVfxOverlay: Boolean,
    val showFireOverlay: Boolean,
    val showRigOverlay: Boolean = false,
    val sunElevation: Float,
    val sunAzimuth: Float,
    val stageRig: StageLightingRig? = null,
    val orbitYaw: Float,
    val orbitPitch: Float,
    val orbitDist: Float,
    val panX: Float,
    val panZ: Float,
)

class RakanGlRenderer(
    private val catalogRepo: MotionCatalogRepository,
) : GLSurfaceView.Renderer {

    @Volatile
    var snapshot: GlSceneSnapshot? = null

    private var program = 0
    private var aPos = 0
    private var aNormal = 0
    private var uMvp = 0
    private var uModel = 0
    private var uColor = 0
    private var uLightDir = 0
    private var uLightColor = 0
    private var uKeyIntensity = 0
    private var uBackDir = 0
    private var uBackColor = 0
    private var uBackIntensity = 0
    private var uAmbientColor = 0
    private var uFogColor = 0
    private var uFogDensity = 0
    private var uEmissive = 0
    private var uSpecStrength = 0
    private var uCamPos = 0

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val invVpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val tempMatrix = FloatArray(16)

    // Pre-allocated matrices for hierarchical skeletal traversal (zero GC per frame)
    private val mRoot = FloatArray(16)
    private val mPelvis = FloatArray(16)
    private val mSpine = FloatArray(16)
    private val mChest = FloatArray(16)
    private val mNeck = FloatArray(16)
    private val mHead = FloatArray(16)
    private val mLSh = FloatArray(16)
    private val mLEl = FloatArray(16)
    private val mLHand = FloatArray(16)
    private val mRSh = FloatArray(16)
    private val mREl = FloatArray(16)
    private val mRHand = FloatArray(16)
    private val mLHip = FloatArray(16)
    private val mLKnee = FloatArray(16)
    private val mLAnkle = FloatArray(16)
    private val mRHip = FloatArray(16)
    private val mRKnee = FloatArray(16)
    private val mRAnkle = FloatArray(16)
    private val mCloak0 = FloatArray(16)
    private val mCloak1 = FloatArray(16)
    private val mCloak2 = FloatArray(16)
    private val mScarf0 = FloatArray(16)
    private val mScarf1 = FloatArray(16)
    private val mScarf2 = FloatArray(16)
    private val mPart = FloatArray(16)
    private val mBone = FloatArray(16)

    // Reusable joint position recorders for X-Ray rig overlay (max 36 joints)
    private val rigJointX = FloatArray(36)
    private val rigJointY = FloatArray(36)
    private val rigJointZ = FloatArray(36)
    private val rigJointIsCloth = BooleanArray(36)
    private var rigJointCount = 0
    private val rigBoneFrom = IntArray(40)
    private val rigBoneTo = IntArray(40)
    private val rigBoneIsCloth = BooleanArray(40)
    private var rigBoneCount = 0

    @Volatile
    private var viewW = 1
    @Volatile
    private var viewH = 1

    private var curCamX = 0f
    private var curCamY = 6f
    private var curCamZ = 16f

    private val postProcessor = GlPostProcessor()
    private val clothSolver = ClothPhysicsSolver()
    private var lastFrameNano = 0L
    private val projPt = FloatArray(4)
    private val projOut = FloatArray(4)
    private val mHairTip = FloatArray(16)
    private val mHemL = FloatArray(16)
    private val mHemR = FloatArray(16)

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
            varying vec3 vNormal;
            varying vec3 vWorldPos;
            void main() {
                vec3 n = normalize(vNormal);
                vec3 vd = normalize(uCamPos - vWorldPos);

                // Key (Main) directional light + Blinn-Phong specular
                vec3 ld = normalize(uLightDir);
                float keyDiff = max(dot(n, ld), 0.0);
                vec3 keyHalf = normalize(ld + vd);
                float keySpec = pow(max(dot(n, keyHalf), 0.0), 28.0) * uSpecStrength * uKeyIntensity;
                vec3 keyContrib = uColor.rgb * uLightColor * (keyDiff * 0.92 * uKeyIntensity) + uLightColor * keySpec;

                // Back / Rim directional light + directional Fresnel edge halo
                vec3 bd = normalize(uBackDir);
                float backDiff = max(dot(n, bd), 0.0);
                vec3 backHalf = normalize(bd + vd);
                float backSpec = pow(max(dot(n, backHalf), 0.0), 20.0) * uSpecStrength * 0.85 * uBackIntensity;
                float fresnel = pow(1.0 - max(dot(n, vd), 0.0), 2.6);
                float rimMask = clamp(dot(n, bd) * 0.65 + 0.55, 0.0, 1.0);
                vec3 backContrib = uColor.rgb * uBackColor * (backDiff * 0.52 * uBackIntensity)
                    + uBackColor * (fresnel * rimMask * 0.68 * uBackIntensity + backSpec);

                vec3 lit = uColor.rgb * uAmbientColor + keyContrib + backContrib;
                vec3 base = mix(lit, uColor.rgb * 1.25, uEmissive);
                float dist = length(uCamPos - vWorldPos);
                float fog = 1.0 - exp(-dist * dist * uFogDensity * uFogDensity);
                fog = clamp(fog, 0.0, 0.92);
                vec3 finalCol = mix(base, uFogColor, fog);
                gl_FragColor = vec4(finalCol, uColor.a);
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
        postProcessor.initShaders()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewW = width.coerceAtLeast(1)
        viewH = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewW, viewH)
    }

    override fun onDrawFrame(gl: GL10?) {
        val snap = snapshot ?: return
        val nowNano = System.nanoTime()
        val frameDt = if (lastFrameNano == 0L) 0.016f else ((nowNano - lastFrameNano) / 1_000_000_000f).coerceIn(0.001f, 0.055f)
        lastFrameNano = nowNano
        val sc = snap.scenario
        val frame = snap.frame
        val tod = sc.timeOfDay ?: catalogRepo.bundle.environments[sc.environment]?.time ?: "night"
        val isNight = tod == "night"
        val isGolden = tod == "golden" || tod == "sunset"

        val (bgR, bgG, bgB) = when {
            sc.environment == "theater_stage" -> Triple(0.05f, 0.04f, 0.07f)
            isNight -> Triple(0.06f, 0.09f, 0.16f)
            tod == "dawn" -> Triple(0.68f, 0.62f, 0.68f)
            isGolden -> Triple(0.76f, 0.45f, 0.28f)
            else -> Triple(0.58f, 0.74f, 0.89f)
        }

        val post = frame.activeShot?.postProcessing ?: PostProcessSettings()
        val grade = frame.activeShot?.colorGrading ?: ColorGradeSettings()
        val wantsPost = post.bloom || post.dof || post.vignette || post.grain ||
            post.colorCorrection || grade.lut != "none" || post.toneMapping != "none"
        val useFbo = wantsPost && postProcessor.ensureSize(viewW, viewH)

        if (useFbo) {
            postProcessor.bindSceneTarget()
        } else {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glViewport(0, 0, viewW, viewH)
        }
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        GLES20.glClearColor(bgR, bgG, bgB, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)

        // Perspective projection from shot focal length (24mm..85mm)
        val focal = frame.activeShot?.camera?.focalLength ?: 35f
        val fovY = (58f * (35f / focal.coerceIn(18f, 95f))).coerceIn(24f, 78f)
        val aspect = viewW.toFloat() / viewH.toFloat()
        Matrix.perspectiveM(projMatrix, 0, fovY, aspect, 0.2f, 160f)

        // Compute dynamic 3D camera rig from active shot's cameraMove + user orbit
        setupCamera(snap)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)
        Matrix.invertM(invVpMatrix, 0, vpMatrix, 0)

        // Lighting synced with shot StageLightingRig (Key + Back/Rim + Ambient) and time of day
        val rig = snap.stageRig ?: frame.activeShot?.lighting?.stageRig
        val keyElev = rig?.keyElevation ?: snap.sunElevation
        val keyAz = rig?.keyAzimuth ?: snap.sunAzimuth
        val keyEnabled = rig?.keyEnabled ?: true
        val keyInt = if (keyEnabled) (rig?.keyIntensity ?: 1.0f).coerceIn(0f, 2.5f) else 0f

        val backElev = rig?.backElevation ?: 38f
        val backAz = rig?.backAzimuth ?: ((keyAz + 165f) % 360f)
        val backEnabled = rig?.backEnabled ?: true
        val backInt = if (backEnabled) (rig?.backIntensity ?: 0.72f).coerceIn(0f, 2.5f) else 0f
        val ambScale = (rig?.ambientIntensity ?: 1.0f).coerceIn(0.1f, 2.2f)

        val radEl = Math.toRadians(keyElev.toDouble())
        val radAz = Math.toRadians(keyAz.toDouble())
        val lx = (cos(radEl) * sin(radAz)).toFloat()
        val ly = sin(radEl).toFloat().coerceAtLeast(0.12f)
        val lz = (cos(radEl) * cos(radAz)).toFloat()
        GLES20.glUniform3f(uLightDir, lx, ly, lz)
        GLES20.glUniform1f(uKeyIntensity, keyInt)

        val bRadEl = Math.toRadians(backElev.toDouble())
        val bRadAz = Math.toRadians(backAz.toDouble())
        val bx = (cos(bRadEl) * sin(bRadAz)).toFloat()
        val by = sin(bRadEl).toFloat().coerceAtLeast(0.12f)
        val bz = (cos(bRadEl) * cos(bRadAz)).toFloat()
        GLES20.glUniform3f(uBackDir, bx, by, bz)
        GLES20.glUniform1f(uBackIntensity, backInt)

        val (defaultKeyRgb, defaultAmbRgb, fogD) = when {
            sc.environment == "theater_stage" -> Triple(
                Triple(1.0f, 0.86f, 0.65f),
                Triple(0.24f, 0.22f, 0.28f),
                0.015f,
            )
            isNight -> Triple(
                Triple(0.58f, 0.72f, 0.98f),
                Triple(0.26f, 0.28f, 0.36f),
                0.018f,
            )
            isGolden -> Triple(
                Triple(1.0f, 0.74f, 0.44f),
                Triple(0.40f, 0.30f, 0.26f),
                0.014f,
            )
            else -> Triple(
                Triple(1.0f, 0.97f, 0.90f),
                Triple(0.44f, 0.48f, 0.54f),
                0.011f,
            )
        }
        val keyRgb = rig?.keyColorHex?.let { parseRgb(it) } ?: defaultKeyRgb
        val backRgb = rig?.backColorHex?.let { parseRgb(it) } ?: Triple(0.28f, 0.82f, 0.95f)

        GLES20.glUniform3f(uLightColor, keyRgb.first, keyRgb.second, keyRgb.third)
        GLES20.glUniform3f(uBackColor, backRgb.first, backRgb.second, backRgb.third)
        GLES20.glUniform3f(
            uAmbientColor,
            (defaultAmbRgb.first * ambScale).coerceIn(0.04f, 1.2f),
            (defaultAmbRgb.second * ambScale).coerceIn(0.04f, 1.2f),
            (defaultAmbRgb.third * ambScale).coerceIn(0.04f, 1.2f),
        )
        GLES20.glUniform1f(uFogDensity, fogD)
        GLES20.glUniform3f(uFogColor, bgR, bgG, bgB)
        GLES20.glUniform3f(uCamPos, curCamX, curCamY, curCamZ)

        // 1. Environment Geometry (Theater Stage, City Block, Desert, Coastal, Mountain, Historic)
        renderEnvironment(sc.environment, isNight, frame.time, keyRgb, keyInt, backRgb, backInt)

        // 2. Custom Modular 3D Set Builder Blocks
        sc.customBlocks?.forEach { blk ->
            renderCustomBlock(blk)
        }

        // 3. Optional Floor Grid
        if (snap.showGrid) {
            drawMesh(GlMeshes.gridLines, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 0.13f, 0.82f, 0.93f, 0.22f, 1f)
        }

        // 4. Depth-rendered 3D Actors (Characters, Vehicles, Props)
        val sortedActors = frame.actors.values.toList()
        for (act in sortedActors) {
            if (act.member.visible == false) continue
            val isSelected = act.member.id == snap.selectedCastId
            val s = act.member.scale ?: 1f

            // Surface-aligned ground/platform contact shadow disc
            val gY = act.groundY
            val airGap = (act.y - gY).coerceAtLeast(0f)
            val shadowAlpha = (0.42f - airGap * 0.14f).coerceIn(0.12f, 0.44f)
            drawMesh(GlMeshes.disc, act.x, gY + 0.03f, act.z, 0f, 1.3f * s, 1f, 1.3f * s, 0f, 0f, 0f, shadowAlpha, 0f)
            if (isSelected) {
                // Amber selection ring halo resting on current surface
                drawMesh(GlMeshes.cylinder, act.x, gY + 0.04f, act.z, 0f, 1.75f * s, 0.08f, 1.75f * s, 1.0f, 0.69f, 0.0f, 0.78f, 1f)
            }

            when (act.member.kind) {
                "character" -> drawCharacter3D(sc, act, s, frame.time, frameDt, snap.showRigOverlay, isSelected)
                "vehicle" -> drawVehicle3D(act, s, frame.time)
                else -> drawProp3D(act, s, frame.time)
            }
        }

        // 5. Fire Tracers & Impact Blasts
        if (snap.showFireOverlay) {
            for (fire in frame.fireEffects) {
                val p = fire.progress
                val fx = fire.fromX + (fire.toX - fire.fromX) * p
                val fy = fire.fromY + 1.15f + (0.4f - (fire.fromY + 1.15f)) * p
                val fz = fire.fromZ + (fire.toZ - fire.fromZ) * p
                drawMesh(GlMeshes.sphere, fx, fy, fz, 0f, 0.45f, 0.45f, 0.45f, 1f, 0.85f, 0.25f, 1f, 1f)
                if (p > 0.72f) {
                    val blast = ((p - 0.72f) / 0.28f) * 2.4f
                    drawMesh(GlMeshes.sphere, fire.toX, 0.6f, fire.toZ, 0f, blast, blast, blast, 1f, 0.42f, 0.14f, 0.78f, 1f)
                }
            }
        }

        // 6. 3D VFX Particles (Explosions, Shockwaves, Smoke, Lightning, Flare)
        if (snap.showVfxOverlay) {
            for (vfx in frame.vfxEffects) {
                val p = vfx.progress
                val a = (1f - p).coerceIn(0f, 1f)
                val r = (1.2f + p * 4.5f) * vfx.scale
                when (vfx.event.effect) {
                    "explosion" -> {
                        drawMesh(GlMeshes.sphere, vfx.x, r * 0.4f, vfx.z, 0f, r, r, r, 1f, 0.36f, 0.08f, a * 0.9f, 1f)
                        drawMesh(GlMeshes.sphere, vfx.x, r * 0.35f, vfx.z, 0f, r * 0.55f, r * 0.55f, r * 0.55f, 1f, 0.92f, 0.48f, a, 1f)
                        drawMesh(GlMeshes.cylinder, vfx.x, 0.08f, vfx.z, 0f, r * 2.1f, 0.12f, r * 2.1f, 1f, 0.7f, 0.1f, a * 0.6f, 1f)
                    }
                    "shockwave" -> drawMesh(GlMeshes.cylinder, vfx.x, 0.12f, vfx.z, 0f, r * 2.4f, 0.14f, r * 2.4f, 1f, 0.72f, 0.0f, a * 0.7f, 1f)
                    "smoke_screen", "fog_bank", "dust_storm" -> drawMesh(GlMeshes.sphere, vfx.x, 1.4f + p * 1.5f, vfx.z, 0f, r * 1.2f, r * 0.8f, r * 1.2f, 0.68f, 0.7f, 0.74f, a * 0.55f, 0f)
                    "lightning" -> drawMesh(GlMeshes.cylinder, vfx.x, 0f, vfx.z, 0f, 0.25f, 18f, 0.25f, 0.85f, 0.95f, 1f, a, 1f)
                    "flare" -> drawMesh(GlMeshes.sphere, vfx.x, 2f + (1f - p) * 7f, vfx.z, 0f, 0.75f, 0.75f, 0.75f, 1f, 0.25f, 0.2f, a, 1f)
                    else -> drawMesh(GlMeshes.sphere, vfx.x, 0.8f + p, vfx.z, 0f, r * 0.6f, r * 0.6f, r * 0.6f, 1f, 0.69f, 0.0f, a * 0.75f, 1f)
                }
            }
        }

        // 7. 3D Weather Streaks (Rain / Snow)
        val weather = sc.weather ?: catalogRepo.bundle.environments[sc.environment]?.weather ?: "clear"
        if (sc.environment != "theater_stage") {
            if (weather == "rain") {
                for (i in 0 until 32) {
                    val rx = ((i * 7.3f) % 24f) - 12f
                    val rz = ((i * 11.1f) % 24f) - 12f
                    val ry = (12f - ((frame.time * 14f + i * 2.1f) % 12f))
                    drawMesh(GlMeshes.cylinder, rx, ry, rz, 0f, 0.03f, 0.9f, 0.03f, 0.72f, 0.86f, 1f, 0.45f, 1f)
                }
            } else if (weather == "snow") {
                for (i in 0 until 28) {
                    val sx = ((i * 6.7f + sin(frame.time + i) * 1.2f) % 22f) - 11f
                    val sz = ((i * 9.3f) % 22f) - 11f
                    val sy = (11f - ((frame.time * 2.5f + i * 1.7f) % 11f))
                    drawMesh(GlMeshes.sphere, sx, sy, sz, 0f, 0.14f, 0.14f, 0.14f, 0.95f, 0.97f, 1f, 0.82f, 1f)
                }
            }
        }

        // 8. Mobile-friendly GLES2 Post-Processing Composite (Bloom, DoF, ACES, Color Grading, Vignette, Grain)
        if (useFbo) {
            var focusUvX = 0.5f
            var focusUvY = 0.52f
            if (post.dof && post.dofAutoFocus) {
                val focusActor = snap.selectedCastId?.let { frame.actors[it] }
                    ?: frame.activeShot?.camera?.target?.let { frame.actors[it] }
                    ?: sortedActors.firstOrNull { it.member.kind == "character" && it.member.visible != false }
                if (focusActor != null) {
                    projPt[0] = focusActor.x
                    projPt[1] = focusActor.y + 1.25f
                    projPt[2] = focusActor.z
                    projPt[3] = 1f
                    Matrix.multiplyMV(projOut, 0, vpMatrix, 0, projPt, 0)
                    if (projOut[3] > 0.01f) {
                        val nx = projOut[0] / projOut[3]
                        val ny = projOut[1] / projOut[3]
                        focusUvX = (nx * 0.5f + 0.5f).coerceIn(0.15f, 0.85f)
                        focusUvY = (ny * 0.5f + 0.5f).coerceIn(0.2f, 0.85f)
                    }
                }
            }
            postProcessor.applyComposite(post, grade, focusUvX, focusUvY, frame.time)
        }
    }

    private fun setupCamera(snap: GlSceneSnapshot) {
        val frame = snap.frame
        val move = frame.activeCameraMove
        val p = frame.shotProgress
        val tgtActor = frame.activeShot?.camera?.target?.let { frame.actors[it] }
            ?: snap.selectedCastId?.let { frame.actors[it] }
        var lookX = (tgtActor?.x ?: 0f) + snap.panX
        var lookY = (tgtActor?.y ?: 0f) + 1.2f
        var lookZ = (tgtActor?.z ?: 0f) + snap.panZ

        var yaw = snap.orbitYaw
        var pitch = snap.orbitPitch.coerceIn(6f, 75f)
        var dist = snap.orbitDist.coerceIn(4f, 38f)
        var upX = 0f
        var upY = 1f
        val upZ = 0f

        when (move) {
            "dolly_in" -> dist = dist * (1.25f - p * 0.55f)
            "dolly_out" -> dist = dist * (0.72f + p * 0.58f)
            "orbit_360" -> yaw = snap.orbitYaw + p * 165f
            "crane_rise" -> {
                pitch = 14f + p * 42f
                dist = dist * (0.85f + p * 0.4f)
            }
            "low_angle" -> {
                pitch = 7f
                dist = 7.8f
                lookY += 0.6f
            }
            "over_shoulder" -> {
                yaw = (tgtActor?.facing ?: 0f) + 158f
                pitch = 18f
                dist = 5.4f
                lookY += 0.35f
            }
            "tracking" -> {
                lookX = (tgtActor?.x ?: 0f)
                lookZ = (tgtActor?.z ?: 0f)
                yaw = snap.orbitYaw + 72f
                dist = 9.5f
            }
            "handheld" -> {
                lookX += sin(frame.time * 13f) * 0.25f
                lookY += cos(frame.time * 10f) * 0.18f
                yaw += sin(frame.time * 5f) * 2.4f
            }
            "whip_pan" -> yaw = snap.orbitYaw + (p - 0.5f) * 140f
            "dutch_tilt" -> {
                upX = sin(0.26f)
                upY = cos(0.26f)
            }
            "drone_top" -> {
                pitch = 70f
                dist = 20f
                yaw += p * 45f
            }
        }

        val rYaw = Math.toRadians(yaw.toDouble())
        val rPitch = Math.toRadians(pitch.toDouble())
        curCamX = lookX + (dist * cos(rPitch) * sin(rYaw)).toFloat()
        curCamY = lookY + (dist * sin(rPitch)).toFloat().coerceAtLeast(0.8f)
        curCamZ = lookZ + (dist * cos(rPitch) * cos(rYaw)).toFloat()

        Matrix.setLookAtM(viewMatrix, 0, curCamX, curCamY, curCamZ, lookX, lookY, lookZ, upX, upY, upZ)
    }

    private fun renderEnvironment(
        envId: String,
        isNight: Boolean,
        time: Float,
        keyRgb: Triple<Float, Float, Float>,
        keyInt: Float,
        backRgb: Triple<Float, Float, Float>,
        backInt: Float,
    ) {
        when (envId) {
            "theater_stage" -> renderTheaterStage(time, keyRgb, keyInt, backRgb, backInt)
            "city_block" -> renderCityBlock(isNight)
            "airport_terminal" -> renderCoastalAirport(isNight)
            "mountain_fort" -> renderMountainFort()
            "aleppo_street" -> renderHistoricAlley(isNight)
            else -> renderDesertCanyon()
        }
    }

    private fun renderTheaterStage(
        time: Float,
        keyRgb: Triple<Float, Float, Float>,
        keyInt: Float,
        backRgb: Triple<Float, Float, Float>,
        backInt: Float,
    ) {
        // Dark theater floor
        drawMesh(GlMeshes.cube, 0f, -0.3f, 0f, 0f, 44f, 0.3f, 40f, 0.08f, 0.08f, 0.10f, 1f, 0f)
        // Raised wooden stage deck (Y top = 0.8f)
        drawMesh(GlMeshes.cube, 0f, 0f, -1.5f, 0f, 16f, 0.8f, 9f, 0.28f, 0.18f, 0.12f, 1f, 0f)
        // Front lip trim colored by Key light
        drawMesh(GlMeshes.cube, 0f, 0.72f, 3.02f, 0f, 16.05f, 0.09f, 0.12f, keyRgb.first, keyRgb.second, keyRgb.third, 1f, (0.4f + keyInt * 0.35f).coerceIn(0.1f, 1f))
        // Stage front steps
        drawMesh(GlMeshes.cube, 0f, 0f, 3.35f, 0f, 3.2f, 0.4f, 0.7f, 0.24f, 0.16f, 0.11f, 1f, 0f)

        // Proscenium Arch Pillars + Top Beam
        drawMesh(GlMeshes.cube, -8.2f, 0f, 2.2f, 0f, 1.4f, 8.6f, 1.4f, 0.12f, 0.12f, 0.15f, 1f, 0f)
        drawMesh(GlMeshes.cube, 8.2f, 0f, 2.2f, 0f, 1.4f, 8.6f, 1.4f, 0.12f, 0.12f, 0.15f, 1f, 0f)
        drawMesh(GlMeshes.cube, 0f, 7.6f, 2.2f, 0f, 18.0f, 1.2f, 1.6f, 0.12f, 0.12f, 0.15f, 1f, 0f)

        // Deep Crimson Velvet Side Curtains & Rear Drape
        drawMesh(GlMeshes.cube, -6.4f, 0.8f, 1.2f, 0f, 2.6f, 6.8f, 0.6f, 0.56f, 0.08f, 0.12f, 1f, 0f)
        drawMesh(GlMeshes.cube, 6.4f, 0.8f, 1.2f, 0f, 2.6f, 6.8f, 0.6f, 0.56f, 0.08f, 0.12f, 1f, 0f)
        drawMesh(GlMeshes.cube, 0f, 0.8f, -5.6f, 0f, 15.2f, 6.8f, 0.45f, 0.11f, 0.12f, 0.19f, 1f, 0f)
        // Rear cinema LED backdrop glow panel synced with Back/Rim light color & intensity
        drawMesh(
            GlMeshes.cube, 0f, 2.0f, -5.3f, 0f, 10.6f, 4.2f, 0.1f,
            backRgb.first * 0.42f, backRgb.second * 0.42f, backRgb.third * 0.42f, 1f,
            (0.25f + backInt * 0.45f).coerceIn(0f, 1f),
        )

        // Overhead Lighting Truss & Glowing Spotlights synced with Key & Back lights
        drawMesh(GlMeshes.cube, 0f, 7.1f, 0f, 0f, 14f, 0.25f, 0.35f, 0.25f, 0.27f, 0.32f, 1f, 0f)
        val spotXs = listOf(-4.5f, -1.5f, 1.5f, 4.5f)
        spotXs.forEachIndexed { i, sx ->
            val useKey = i % 2 == 0
            val col = if (useKey) keyRgb else backRgb
            val inten = if (useKey) keyInt else backInt
            val activeGlow = if (inten > 0.02f) 1f else 0.05f
            drawMesh(GlMeshes.cylinder, sx, 6.6f, 0f, 0f, 0.55f, 0.5f, 0.55f, col.first, col.second, col.third, 1f, activeGlow)
            if (inten > 0.02f) {
                val sway = sin(time * 0.5f + i) * 0.3f
                val beamAlpha = (0.04f + inten * 0.08f).coerceIn(0.03f, 0.22f)
                drawMesh(GlMeshes.cone, sx + sway, 0.8f, -0.5f, 0f, 3.6f, 5.9f, 3.6f, col.first, col.second, col.third, beamAlpha, 1f)
            }
        }

        // Tiered dark audience seat rows
        for (row in 0..3) {
            val rz = 6.2f + row * 1.9f
            drawMesh(GlMeshes.cube, 0f, 0f, rz, 0f, 14f, 0.75f + row * 0.12f, 0.75f, 0.14f, 0.08f, 0.10f, 1f, 0f)
        }
    }

    private fun renderCityBlock(isNight: Boolean) {
        // Wide asphalt boulevard
        drawMesh(GlMeshes.cube, 0f, -0.2f, 0f, 0f, 60f, 0.2f, 60f, 0.11f, 0.12f, 0.14f, 1f, 0f)
        // Dashed glowing road lane lines
        for (x in -20..20 step 4) {
            drawMesh(GlMeshes.cube, x.toFloat(), 0.01f, 0f, 0f, 2.0f, 0.02f, 0.18f, 0.95f, 0.72f, 0.15f, 0.85f, 1f)
        }
        // Raised sidewalks on both sides
        drawMesh(GlMeshes.cube, 0f, 0f, -6.2f, 0f, 56f, 0.26f, 4.2f, 0.20f, 0.22f, 0.26f, 1f, 0f)
        drawMesh(GlMeshes.cube, 0f, 0f, 6.2f, 0f, 56f, 0.26f, 4.2f, 0.20f, 0.22f, 0.26f, 1f, 0f)

        // Flanking skyline buildings & towers
        data class Bldg(val x: Float, val z: Float, val w: Float, val h: Float, val d: Float, val r: Float, val g: Float, val b: Float)
        val buildings = listOf(
            Bldg(-13f, -11.5f, 6.5f, 13f, 6f, 0.14f, 0.17f, 0.24f),
            Bldg(-5.5f, -12f, 6f, 17f, 6.5f, 0.12f, 0.16f, 0.22f),
            Bldg(2.5f, -12.5f, 7f, 11f, 6f, 0.18f, 0.19f, 0.23f),
            Bldg(11f, -11.8f, 7.5f, 19f, 7f, 0.11f, 0.14f, 0.20f),
            Bldg(-16f, 12.5f, 6f, 10f, 6f, 0.15f, 0.18f, 0.23f),
            Bldg(14f, 12.8f, 6.5f, 14f, 6f, 0.13f, 0.17f, 0.24f),
        )
        buildings.forEachIndexed { idx, b ->
            drawMesh(GlMeshes.cube, b.x, 0f, b.z, 0f, b.w, b.h, b.d, b.r, b.g, b.b, 1f, 0f)
            // Rooftop accent beacon bar
            drawMesh(
                GlMeshes.cube, b.x, b.h, b.z, 0f, b.w * 0.7f, 0.22f, b.d * 0.7f,
                if (idx % 2 == 0) 0.08f else 1f, if (idx % 2 == 0) 0.82f else 0.68f, if (idx % 2 == 0) 0.94f else 0.08f, 1f, 1f,
            )
            // Illuminated evening window strips
            val floors = (b.h / 2.6f).toInt().coerceAtMost(6)
            for (fl in 1 until floors) {
                val wy = fl * 2.2f
                val frontZ = if (b.z < 0) b.z + b.d * 0.51f else b.z - b.d * 0.51f
                val glow = if (isNight) 1f else 0.45f
                val winAmber = (fl + idx) % 2 == 0
                drawMesh(
                    GlMeshes.cube, b.x, wy, frontZ, 0f, b.w * 0.76f, 0.55f, 0.06f,
                    if (winAmber) 1f else 0.22f, if (winAmber) 0.78f else 0.82f, if (winAmber) 0.35f else 0.98f,
                    if (isNight) 0.92f else 0.55f, glow,
                )
            }
        }

        // Street Lamps lining the boulevard
        for (lx in listOf(-10f, -3f, 4f, 11f)) {
            drawMesh(GlMeshes.cylinder, lx, 0.2f, -4.8f, 0f, 0.14f, 4.6f, 0.14f, 0.28f, 0.32f, 0.38f, 1f, 0f)
            drawMesh(GlMeshes.sphere, lx, 4.8f, -4.6f, 0f, 0.42f, 0.32f, 0.42f, 1f, 0.84f, 0.44f, 1f, 1f)
            drawMesh(GlMeshes.disc, lx, 0.03f, -3.5f, 0f, 3.8f, 1f, 3.8f, 1f, 0.75f, 0.3f, 0.12f, 1f)
        }
    }

    private fun renderCoastalAirport(isNight: Boolean) {
        drawMesh(GlMeshes.cube, 0f, -0.2f, 0f, 0f, 64f, 0.2f, 30f, 0.17f, 0.19f, 0.22f, 1f, 0f)
        drawMesh(GlMeshes.cube, 0f, -0.22f, -24f, 0f, 74f, 0.2f, 22f, 0.08f, 0.34f, 0.48f, 1f, 0f)
        for (x in -18..18 step 4) {
            drawMesh(GlMeshes.sphere, x.toFloat(), 0.14f, -4.5f, 0f, 0.3f, 0.3f, 0.3f, 1f, 0.74f, 0.1f, if (isNight) 1f else 0.7f, 1f)
            drawMesh(GlMeshes.sphere, x.toFloat(), 0.14f, 4.5f, 0f, 0.3f, 0.3f, 0.3f, 0.15f, 0.85f, 0.96f, if (isNight) 1f else 0.7f, 1f)
        }
        drawMesh(GlMeshes.cube, -12f, 0f, -10f, 0f, 9f, 4.2f, 6f, 0.28f, 0.32f, 0.36f, 1f, 0f)
        drawMesh(GlMeshes.cube, 12f, 0f, -10f, 0f, 3f, 9.5f, 3f, 0.30f, 0.34f, 0.38f, 1f, 0f)
    }

    private fun renderMountainFort() {
        drawMesh(GlMeshes.cube, 0f, -0.2f, 0f, 0f, 60f, 0.2f, 60f, 0.38f, 0.37f, 0.35f, 1f, 0f)
        drawMesh(GlMeshes.cone, -14f, 0f, -12f, 0f, 14f, 14f, 12f, 0.45f, 0.46f, 0.49f, 1f, 0f)
        drawMesh(GlMeshes.cone, 13f, 0f, -14f, 0f, 16f, 16f, 14f, 0.42f, 0.44f, 0.48f, 1f, 0f)
        drawMesh(GlMeshes.cube, 0f, 0f, -10f, 0f, 16f, 4.5f, 2f, 0.56f, 0.49f, 0.39f, 1f, 0f)
        drawMesh(GlMeshes.cylinder, -8f, 0f, -10f, 0f, 3.2f, 6.2f, 3.2f, 0.54f, 0.46f, 0.36f, 1f, 0f)
        drawMesh(GlMeshes.cylinder, 8f, 0f, -10f, 0f, 3.2f, 6.2f, 3.2f, 0.54f, 0.46f, 0.36f, 1f, 0f)
    }

    private fun renderHistoricAlley(isNight: Boolean) {
        drawMesh(GlMeshes.cube, 0f, -0.2f, 0f, 0f, 52f, 0.2f, 52f, 0.42f, 0.35f, 0.26f, 1f, 0f)
        drawMesh(GlMeshes.cube, -9.5f, 0f, -2f, 0f, 5f, 6.8f, 18f, 0.62f, 0.51f, 0.38f, 1f, 0f)
        drawMesh(GlMeshes.cube, 9.5f, 0f, -2f, 0f, 5f, 7.2f, 18f, 0.58f, 0.48f, 0.36f, 1f, 0f)
        drawMesh(GlMeshes.cube, 0f, 5.2f, -6f, 0f, 15f, 1.4f, 1.8f, 0.6f, 0.49f, 0.36f, 1f, 0f)
        if (isNight) {
            drawMesh(GlMeshes.sphere, -6.8f, 3.6f, 2f, 0f, 0.42f, 0.42f, 0.42f, 1f, 0.72f, 0.3f, 1f, 1f)
            drawMesh(GlMeshes.sphere, 6.8f, 3.6f, 2f, 0f, 0.42f, 0.42f, 0.42f, 1f, 0.72f, 0.3f, 1f, 1f)
        }
    }

    private fun renderDesertCanyon() {
        drawMesh(GlMeshes.cube, 0f, -0.2f, 0f, 0f, 68f, 0.2f, 68f, 0.68f, 0.54f, 0.38f, 1f, 0f)
        drawMesh(GlMeshes.cone, -13f, 0f, -11f, 0f, 11f, 7.5f, 9f, 0.58f, 0.38f, 0.24f, 1f, 0f)
        drawMesh(GlMeshes.cone, 12f, 0f, -10f, 0f, 13f, 8.2f, 10f, 0.55f, 0.36f, 0.22f, 1f, 0f)
        drawMesh(GlMeshes.cone, 0f, 0f, -18f, 0f, 18f, 9.5f, 12f, 0.62f, 0.44f, 0.28f, 1f, 0f)
    }

    private fun renderCustomBlock(b: CustomSetBlock) {
        val (r, g, bl) = parseRgb(b.colorHex)
        val em = if (b.emissive) 1f else 0f
        when (b.kind) {
            "tower", "pillar" -> drawMesh(GlMeshes.cylinder, b.x, b.y, b.z, b.rotY, 1.4f * b.scaleX, 5.5f * b.scaleY, 1.4f * b.scaleZ, r, g, bl, 1f, em)
            "street_lamp", "truss_light" -> {
                drawMesh(GlMeshes.cylinder, b.x, b.y, b.z, b.rotY, 0.16f, 4.2f * b.scaleY, 0.16f, 0.3f, 0.32f, 0.36f, 1f, 0f)
                drawMesh(GlMeshes.sphere, b.x, b.y + 4.2f * b.scaleY, b.z, 0f, 0.6f * b.scaleX, 0.5f, 0.6f * b.scaleZ, r, g, bl, 1f, 1f)
            }
            "tree" -> {
                drawMesh(GlMeshes.cylinder, b.x, b.y, b.z, 0f, 0.32f * b.scaleX, 2.2f * b.scaleY, 0.32f * b.scaleZ, 0.36f, 0.24f, 0.14f, 1f, 0f)
                drawMesh(GlMeshes.cone, b.x, b.y + 1.8f * b.scaleY, b.z, 0f, 1.9f * b.scaleX, 2.4f * b.scaleY, 1.9f * b.scaleZ, 0.18f, 0.48f, 0.24f, 1f, 0f)
            }
            "arch" -> {
                drawMesh(GlMeshes.cube, b.x - 1.8f * b.scaleX, b.y, b.z, b.rotY, 0.8f, 4f * b.scaleY, 0.8f, r, g, bl, 1f, em)
                drawMesh(GlMeshes.cube, b.x + 1.8f * b.scaleX, b.y, b.z, b.rotY, 0.8f, 4f * b.scaleY, 0.8f, r, g, bl, 1f, em)
                drawMesh(GlMeshes.cube, b.x, b.y + 3.8f * b.scaleY, b.z, b.rotY, 4.6f * b.scaleX, 0.9f, 0.9f, r, g, bl, 1f, em)
            }
            "stage_platform" -> drawMesh(GlMeshes.cube, b.x, b.y, b.z, b.rotY, 6f * b.scaleX, 0.7f * b.scaleY, 4f * b.scaleZ, r, g, bl, 1f, em)
            "fountain" -> {
                drawMesh(GlMeshes.cylinder, b.x, b.y, b.z, 0f, 3.2f * b.scaleX, 0.6f, 3.2f * b.scaleZ, 0.48f, 0.52f, 0.56f, 1f, 0f)
                drawMesh(GlMeshes.cylinder, b.x, b.y + 0.5f, b.z, 0f, 2.6f * b.scaleX, 0.22f, 2.6f * b.scaleZ, 0.12f, 0.74f, 0.88f, 0.85f, 0.5f)
            }
            else -> drawMesh(GlMeshes.cube, b.x, b.y, b.z, b.rotY, 2.4f * b.scaleX, 3.2f * b.scaleY, 2.4f * b.scaleZ, r, g, bl, 1f, em)
        }
    }

    private fun drawCharacter3D(
        sc: MotionScenario,
        act: EvaluatedActor,
        scale: Float,
        time: Float,
        frameDt: Float,
        showRigOverlay: Boolean,
        isSelected: Boolean,
    ) {
        val spec = catalogRepo.bundle.characters[act.member.asset]
        val app = act.member.appearance
        val matSpec = act.member.material?.takeIf { it != "default" }?.let { catalogRepo.bundle.materials[it] }
        val matTint = (app?.materialTintStrength ?: if (matSpec != null) 0.45f else 0f).coerceIn(0f, 1f)
        val matRgb = matSpec?.let { parseRgb(it.color) }
        val specBoost = matSpec?.let { (it.metalness * 0.75f + (1f - it.roughness) * 0.35f).coerceIn(0f, 0.95f) } ?: 0.14f
        val actorAlpha = (matSpec?.opacity ?: 1f).coerceIn(0.35f, 1f)

        val baseJacket = app?.jacketColor?.let { parseRgb(it) } ?: intToRgb(spec?.jacket ?: 0x2A3140)
        val basePants = app?.pantsColor?.let { parseRgb(it) } ?: intToRgb(spec?.pants ?: 0x1D2129)
        val baseSkin = app?.skinColor?.let { parseRgb(it) } ?: intToRgb(spec?.skin ?: 0xC8966E)
        val baseHair = app?.hairColor?.let { parseRgb(it) } ?: intToRgb(spec?.hair ?: 0x1A1512)
        val baseAccent = app?.accentColor?.let { parseRgb(it) } ?: intToRgb(spec?.accent ?: 0xFFB000)

        val (jr, jg, jb) = blendRgb(baseJacket, matRgb, matTint)
        val (pr, pg, pb) = blendRgb(basePants, matRgb, matTint * 0.85f)
        val (sr, sg, sb) = baseSkin
        val (hr, hg, hb) = baseHair
        val (ar, ag, ab) = baseAccent
        val accentEmissive = (app?.emissiveAccent ?: 0.18f).coerceIn(0f, 1f)

        val hScale = scale * (spec?.height ?: 1f) * (app?.heightScale ?: 1f).coerceIn(0.7f, 1.35f)
        val bScale = scale * (spec?.build ?: 1f) * (app?.buildScale ?: 1f).coerceIn(0.75f, 1.4f)

        val hasCloak = app?.cloak ?: (spec?.cloak == true)
        val hasScarfTail = app?.scarfTail ?: (spec?.scarfTail == true)
        val hasBeard = app?.beard ?: (spec?.beard == true)
        val hasGlasses = app?.glasses ?: (spec?.glasses == true)
        val headgear = app?.headgear ?: (spec?.headgear ?: "none")

        val basePose = DominoMotionEngine.evaluate(
            anim = act.anim,
            prevAnim = act.prevAnim,
            blendFactor = act.animBlend,
            emotion = act.emotion,
            time = time,
            actorSeed = act.member.id.hashCode() and 0x7FFF,
            moveSpeed = act.moveSpeed,
            turnVelocity = act.turnVelocity,
            lookAtDeltaYaw = act.lookAtDeltaYaw,
            rigCfg = act.member.smartRig,
            boneOverrideHeadYaw = act.member.bones?.headYaw,
            boneOverrideHeadPitch = act.member.bones?.headPitch,
            boneOverrideTorsoLean = act.member.bones?.torsoLean,
            boneOverrideArmRaise = act.member.bones?.armRaise,
        )
        val pose = clothSolver.solve(
            actorId = act.member.id,
            scenario = sc,
            act = act,
            basePose = basePose,
            rigCfg = act.member.smartRig,
            frameTime = time,
            frameDt = frameDt,
        )

        val fRad = Math.toRadians(act.facing.toDouble()).toFloat()
        val sinF = sin(fRad)
        val cosF = cos(fRad)

        if (pose.fallen) {
            drawMesh(GlMeshes.cube, act.x, act.y + 0.15f, act.z, act.facing, 0.56f * bScale, 0.28f * hScale, 1.55f * hScale, jr, jg, jb, actorAlpha, 0f, specBoost)
            drawMesh(GlMeshes.sphere, act.x + sinF * 0.85f * hScale, act.y + 0.25f, act.z + cosF * 0.85f * hScale, act.facing, 0.42f * bScale, 0.42f * hScale, 0.42f * bScale, sr, sg, sb, actorAlpha, 0f, 0.08f)
            return
        }

        // Proportions scaled cleanly
        val thighLen = 0.44f * hScale
        val shinLen = 0.42f * hScale
        val pelvisBaseY = 0.86f * hScale
        val spineLen = 0.36f * hScale
        val chestLen = 0.38f * hScale
        val neckLen = 0.14f * hScale
        val upperArmLen = 0.31f * hScale
        val foreArmLen = 0.29f * hScale
        val hipHalfW = 0.16f * bScale
        val shHalfW = 0.36f * bScale

        // Lightweight FK foot-locking anti-penetration solver (keeps feet firmly on floor/platform)
        val surfaceGrounding = act.member.smartRig?.surfaceGrounding ?: true
        val footLock = (act.member.smartRig?.footLockStrength ?: 1.0f).coerceIn(0f, 1f)
        val pelvisRollRad = Math.toRadians(pose.pelvisRoll.toDouble()).toFloat()
        val lHipDrop = -0.02f * hScale - hipHalfW * sin(pelvisRollRad)
        val rHipDrop = -0.02f * hScale + hipHalfW * sin(pelvisRollRad)
        val lAnkleLocalY = pelvisBaseY + pose.pelvisY * hScale + lHipDrop -
            thighLen * cos(Math.toRadians(pose.lHipPitch.toDouble())).toFloat() -
            shinLen * cos(Math.toRadians((pose.lKneePitch - pose.lHipPitch).toDouble())).toFloat()
        val rAnkleLocalY = pelvisBaseY + pose.pelvisY * hScale + rHipDrop -
            thighLen * cos(Math.toRadians(pose.rHipPitch.toDouble())).toFloat() -
            shinLen * cos(Math.toRadians((pose.rKneePitch - pose.rHipPitch).toDouble())).toFloat()
        val footSoleDrop = 0.085f * hScale
        val minFootLocalY = minOf(lAnkleLocalY, rAnkleLocalY) - footSoleDrop
        val footLiftY = if (surfaceGrounding && minFootLocalY < 0f) (-minFootLocalY) * footLock else 0f

        rigJointCount = 0
        rigBoneCount = 0

        // --- 1. Root & Pelvis ---
        Matrix.setIdentityM(mRoot, 0)
        Matrix.translateM(mRoot, 0, act.x, act.y, act.z)
        if (act.facing != 0f) Matrix.rotateM(mRoot, 0, act.facing, 0f, 1f, 0f)
        Matrix.scaleM(mRoot, 0, pose.stretchXZ, pose.squashY, pose.stretchXZ)

        copyMat(mPelvis, mRoot)
        Matrix.translateM(mPelvis, 0, pose.pelvisSwayX * bScale, pelvisBaseY + pose.pelvisY * hScale + footLiftY, 0f)
        applyEuler(mPelvis, pose.pelvisPitch, pose.pelvisYaw, pose.pelvisRoll)
        val jPelvis = recordJoint(mPelvis, false)

        // Pelvis / Hips block + Belt accent
        drawPart(GlMeshes.cube, mPelvis, 0f, -0.06f * hScale, 0f, 0.50f * bScale, 0.18f * hScale, 0.31f * bScale, pr, pg, pb, actorAlpha, 0f, specBoost)
        drawPart(GlMeshes.cube, mPelvis, 0f, 0.04f * hScale, 0f, 0.56f * bScale, 0.08f * hScale, 0.35f * bScale, ar, ag, ab, actorAlpha, accentEmissive * 0.7f, specBoost + 0.22f)

        // --- 2. Spine -> Chest -> Neck -> Head ---
        copyMat(mSpine, mPelvis)
        Matrix.translateM(mSpine, 0, 0f, 0.10f * hScale, 0f)
        applyEuler(mSpine, pose.spinePitch, pose.spineYaw, pose.spineRoll)
        val jSpine = recordJoint(mSpine, false)
        recordBone(jPelvis, jSpine, false)
        drawPart(GlMeshes.cube, mSpine, 0f, 0f, 0f, 0.50f * bScale, spineLen, 0.31f * bScale, jr, jg, jb, actorAlpha, 0f, specBoost)

        copyMat(mChest, mSpine)
        Matrix.translateM(mChest, 0, 0f, spineLen, 0f)
        applyEuler(mChest, pose.chestPitch, pose.chestYaw, pose.chestRoll)
        val jChest = recordJoint(mChest, false)
        recordBone(jSpine, jChest, false)
        val chestBreath = pose.breathScale
        drawPart(GlMeshes.cube, mChest, 0f, -0.02f * hScale, 0f, 0.60f * bScale * chestBreath, chestLen, 0.36f * bScale * chestBreath, jr, jg, jb, actorAlpha, 0f, specBoost)
        // Collar / Scarf accent band on upper chest
        drawPart(GlMeshes.cube, mChest, 0f, chestLen - 0.11f * hScale, 0f, 0.64f * bScale * chestBreath, 0.13f * hScale, 0.39f * bScale * chestBreath, ar, ag, ab, actorAlpha, accentEmissive, specBoost + 0.2f)

        copyMat(mNeck, mChest)
        Matrix.translateM(mNeck, 0, 0f, chestLen, 0f)
        applyEuler(mNeck, pose.neckPitch, pose.neckYaw, 0f)
        val jNeck = recordJoint(mNeck, false)
        recordBone(jChest, jNeck, false)
        drawPart(GlMeshes.cylinder, mNeck, 0f, -0.02f * hScale, 0f, 0.16f * bScale, neckLen + 0.04f * hScale, 0.16f * bScale, sr, sg, sb, actorAlpha, 0f, 0.08f)

        copyMat(mHead, mNeck)
        Matrix.translateM(mHead, 0, 0f, neckLen, 0f)
        applyEuler(mHead, pose.headPitch, pose.headYaw, pose.headRoll)
        Matrix.translateM(mHead, 0, 0f, 0.18f * hScale, 0f)
        val jHead = recordJoint(mHead, false)
        recordBone(jNeck, jHead, false)

        // Head sphere
        drawPart(GlMeshes.sphere, mHead, 0f, 0f, 0f, 0.44f * bScale, 0.46f * hScale, 0.44f * bScale, sr, sg, sb, actorAlpha, 0f, 0.08f)

        // Living facial features (eyes, moving pupils, blinking eyelids, eyebrows, reactive mouth)
        drawLivingFace(mHead, pose, bScale, hScale, sr, sg, sb, hr, hg, hb, actorAlpha)

        // Hair crown + 2-segment articulated spring tail responding to turns, jumps & wind
        if (headgear == "none" || headgear == "cap" || headgear == "beret" || headgear == "crown" || headgear == "hat") {
            copyMat(mPart, mHead)
            Matrix.translateM(mPart, 0, 0f, 0.10f * hScale, -0.02f * bScale)
            applyEuler(mPart, pose.hairLagPitch, 0f, pose.hairLagRoll)
            drawPart(GlMeshes.sphere, mPart, 0f, 0f, 0f, 0.47f * bScale, 0.29f * hScale, 0.47f * bScale, hr, hg, hb, actorAlpha, 0f, 0.12f)
            // Back hair upper tuft + trailing whip tip
            copyMat(mHairTip, mPart)
            Matrix.translateM(mHairTip, 0, 0f, -0.10f * hScale, -0.17f * bScale)
            applyEuler(mHairTip, pose.hairTipPitch * 0.55f, 0f, pose.hairTipRoll * 0.55f)
            val jH0 = recordJoint(mHairTip, true)
            recordBone(jHead, jH0, true)
            drawPart(GlMeshes.cube, mHairTip, 0f, -0.12f * hScale, 0f, 0.34f * bScale, 0.18f * hScale, 0.11f * bScale, hr, hg, hb, actorAlpha, 0f, 0.10f)
            Matrix.translateM(mHairTip, 0, 0f, -0.18f * hScale, -0.02f * bScale)
            applyEuler(mHairTip, (pose.hairTipPitch - pose.hairLagPitch) * 0.85f, 0f, (pose.hairTipRoll - pose.hairLagRoll) * 0.85f)
            val jH1 = recordJoint(mHairTip, true)
            recordBone(jH0, jH1, true)
            drawPart(GlMeshes.cube, mHairTip, 0f, -0.10f * hScale, 0f, 0.26f * bScale, 0.16f * hScale, 0.08f * bScale, hr * 0.92f, hg * 0.92f, hb * 0.92f, actorAlpha, 0f, 0.10f)
        }

        // Beard
        if (hasBeard) {
            drawPart(GlMeshes.cube, mHead, 0f, -0.22f * hScale, 0.15f * bScale, 0.28f * bScale, 0.15f * hScale, 0.18f * bScale, hr, hg, hb, actorAlpha, 0f, 0.06f)
        }

        // Glasses
        if (hasGlasses) {
            drawPart(GlMeshes.cube, mHead, -0.085f * bScale, 0.01f * hScale, 0.21f * bScale, 0.12f * bScale, 0.08f * hScale, 0.045f * bScale, 0.08f, 0.10f, 0.14f, 0.92f, 0.15f, 0.85f)
            drawPart(GlMeshes.cube, mHead, 0.085f * bScale, 0.01f * hScale, 0.21f * bScale, 0.12f * bScale, 0.08f * hScale, 0.045f * bScale, 0.08f, 0.10f, 0.14f, 0.92f, 0.15f, 0.85f)
        }

        // All 12 3D Headgear geometries attached directly to Head bone!
        drawHeadgearMat(headgear, mHead, bScale, hScale, ar, ag, ab, jr, jg, jb, actorAlpha, accentEmissive, specBoost)

        // --- 3. Left Arm (Shoulder -> Elbow -> Hand) ---
        copyMat(mLSh, mChest)
        Matrix.translateM(mLSh, 0, -shHalfW, chestLen - 0.07f * hScale, 0f)
        applyEuler(mLSh, -pose.lShoulderPitch, 0f, -pose.lShoulderRoll)
        val jLSh = recordJoint(mLSh, false)
        recordBone(jChest, jLSh, false)
        drawPart(GlMeshes.sphere, mLSh, 0f, 0f, 0f, 0.17f * bScale, 0.17f * bScale, 0.17f * bScale, jr, jg, jb, actorAlpha, 0f, specBoost)
        drawPart(GlMeshes.cylinder, mLSh, 0f, -upperArmLen, 0f, 0.15f * bScale, upperArmLen, 0.15f * bScale, jr, jg, jb, actorAlpha, 0f, specBoost)

        copyMat(mLEl, mLSh)
        Matrix.translateM(mLEl, 0, 0f, -upperArmLen, 0f)
        Matrix.rotateM(mLEl, 0, -pose.lElbowPitch, 1f, 0f, 0f)
        val jLEl = recordJoint(mLEl, false)
        recordBone(jLSh, jLEl, false)
        drawPart(GlMeshes.sphere, mLEl, 0f, 0f, 0f, 0.14f * bScale, 0.14f * bScale, 0.14f * bScale, jr, jg, jb, actorAlpha, 0f, specBoost)
        drawPart(GlMeshes.cylinder, mLEl, 0f, -foreArmLen, 0f, 0.13f * bScale, foreArmLen, 0.13f * bScale, jr * 0.92f, jg * 0.92f, jb * 0.92f, actorAlpha, 0f, specBoost)

        copyMat(mLHand, mLEl)
        Matrix.translateM(mLHand, 0, 0f, -foreArmLen, 0f)
        Matrix.rotateM(mLHand, 0, -pose.lHandPitch, 1f, 0f, 0f)
        val jLHand = recordJoint(mLHand, false)
        recordBone(jLEl, jLHand, false)
        drawPart(GlMeshes.sphere, mLHand, 0f, -0.04f * hScale, 0f, 0.13f * bScale, 0.14f * bScale, 0.12f * bScale, sr, sg, sb, actorAlpha, 0f, 0.08f)

        // --- 4. Right Arm (Shoulder -> Elbow -> Hand) ---
        copyMat(mRSh, mChest)
        Matrix.translateM(mRSh, 0, shHalfW, chestLen - 0.07f * hScale, 0f)
        applyEuler(mRSh, -pose.rShoulderPitch, 0f, -pose.rShoulderRoll)
        val jRSh = recordJoint(mRSh, false)
        recordBone(jChest, jRSh, false)
        drawPart(GlMeshes.sphere, mRSh, 0f, 0f, 0f, 0.17f * bScale, 0.17f * bScale, 0.17f * bScale, jr, jg, jb, actorAlpha, 0f, specBoost)
        drawPart(GlMeshes.cylinder, mRSh, 0f, -upperArmLen, 0f, 0.15f * bScale, upperArmLen, 0.15f * bScale, jr, jg, jb, actorAlpha, 0f, specBoost)

        copyMat(mREl, mRSh)
        Matrix.translateM(mREl, 0, 0f, -upperArmLen, 0f)
        Matrix.rotateM(mREl, 0, -pose.rElbowPitch, 1f, 0f, 0f)
        val jREl = recordJoint(mREl, false)
        recordBone(jRSh, jREl, false)
        drawPart(GlMeshes.sphere, mREl, 0f, 0f, 0f, 0.14f * bScale, 0.14f * bScale, 0.14f * bScale, jr, jg, jb, actorAlpha, 0f, specBoost)
        drawPart(GlMeshes.cylinder, mREl, 0f, -foreArmLen, 0f, 0.13f * bScale, foreArmLen, 0.13f * bScale, jr * 0.92f, jg * 0.92f, jb * 0.92f, actorAlpha, 0f, specBoost)

        copyMat(mRHand, mREl)
        Matrix.translateM(mRHand, 0, 0f, -foreArmLen, 0f)
        Matrix.rotateM(mRHand, 0, -pose.rHandPitch, 1f, 0f, 0f)
        val jRHand = recordJoint(mRHand, false)
        recordBone(jREl, jRHand, false)
        drawPart(GlMeshes.sphere, mRHand, 0f, -0.04f * hScale, 0f, 0.13f * bScale, 0.14f * bScale, 0.12f * bScale, sr, sg, sb, actorAlpha, 0f, 0.08f)

        // --- 5. Left Leg (Hip -> Knee -> Ankle/Foot) ---
        copyMat(mLHip, mPelvis)
        Matrix.translateM(mLHip, 0, -hipHalfW, -0.02f * hScale, 0f)
        applyEuler(mLHip, -pose.lHipPitch, 0f, -pose.lHipRoll)
        val jLHip = recordJoint(mLHip, false)
        recordBone(jPelvis, jLHip, false)
        drawPart(GlMeshes.cylinder, mLHip, 0f, -thighLen, 0f, 0.19f * bScale, thighLen, 0.19f * bScale, pr, pg, pb, actorAlpha, 0f, specBoost)

        copyMat(mLKnee, mLHip)
        Matrix.translateM(mLKnee, 0, 0f, -thighLen, 0f)
        Matrix.rotateM(mLKnee, 0, pose.lKneePitch, 1f, 0f, 0f)
        val jLKnee = recordJoint(mLKnee, false)
        recordBone(jLHip, jLKnee, false)
        drawPart(GlMeshes.sphere, mLKnee, 0f, 0f, 0f, 0.16f * bScale, 0.16f * bScale, 0.16f * bScale, pr, pg, pb, actorAlpha, 0f, specBoost)
        drawPart(GlMeshes.cylinder, mLKnee, 0f, -shinLen, 0f, 0.16f * bScale, shinLen, 0.16f * bScale, pr * 0.9f, pg * 0.9f, pb * 0.9f, actorAlpha, 0f, specBoost)

        copyMat(mLAnkle, mLKnee)
        Matrix.translateM(mLAnkle, 0, 0f, -shinLen, 0f)
        Matrix.rotateM(mLAnkle, 0, pose.lAnklePitch, 1f, 0f, 0f)
        val jLAnkle = recordJoint(mLAnkle, false)
        recordBone(jLKnee, jLAnkle, false)
        drawPart(GlMeshes.cube, mLAnkle, 0f, -0.04f * hScale, 0.06f * bScale, 0.18f * bScale, 0.09f * hScale, 0.30f * bScale, pr * 0.55f, pg * 0.55f, pb * 0.55f, actorAlpha, 0f, specBoost + 0.12f)

        // --- 6. Right Leg (Hip -> Knee -> Ankle/Foot) ---
        copyMat(mRHip, mPelvis)
        Matrix.translateM(mRHip, 0, hipHalfW, -0.02f * hScale, 0f)
        applyEuler(mRHip, -pose.rHipPitch, 0f, -pose.rHipRoll)
        val jRHip = recordJoint(mRHip, false)
        recordBone(jPelvis, jRHip, false)
        drawPart(GlMeshes.cylinder, mRHip, 0f, -thighLen, 0f, 0.19f * bScale, thighLen, 0.19f * bScale, pr, pg, pb, actorAlpha, 0f, specBoost)

        copyMat(mRKnee, mRHip)
        Matrix.translateM(mRKnee, 0, 0f, -thighLen, 0f)
        Matrix.rotateM(mRKnee, 0, pose.rKneePitch, 1f, 0f, 0f)
        val jRKnee = recordJoint(mRKnee, false)
        recordBone(jRHip, jRKnee, false)
        drawPart(GlMeshes.sphere, mRKnee, 0f, 0f, 0f, 0.16f * bScale, 0.16f * bScale, 0.16f * bScale, pr, pg, pb, actorAlpha, 0f, specBoost)
        drawPart(GlMeshes.cylinder, mRKnee, 0f, -shinLen, 0f, 0.16f * bScale, shinLen, 0.16f * bScale, pr * 0.9f, pg * 0.9f, pb * 0.9f, actorAlpha, 0f, specBoost)

        copyMat(mRAnkle, mRKnee)
        Matrix.translateM(mRAnkle, 0, 0f, -shinLen, 0f)
        Matrix.rotateM(mRAnkle, 0, pose.rAnklePitch, 1f, 0f, 0f)
        val jRAnkle = recordJoint(mRAnkle, false)
        recordBone(jRKnee, jRAnkle, false)
        drawPart(GlMeshes.cube, mRAnkle, 0f, -0.04f * hScale, 0.06f * bScale, 0.18f * bScale, 0.09f * hScale, 0.30f * bScale, pr * 0.55f, pg * 0.55f, pb * 0.55f, actorAlpha, 0f, specBoost + 0.12f)

        // --- 6b. Secondary Physics: Thigh-Responsive Jacket/Coat Hem Flaps (L & R) ---
        val hemLen = 0.24f * hScale
        copyMat(mHemL, mPelvis)
        Matrix.translateM(mHemL, 0, -0.14f * bScale, 0.02f * hScale, 0.11f * bScale)
        applyEuler(mHemL, -pose.hemPitchL, 0f, pose.cloakSway0 * 0.25f)
        val jHemL = recordJoint(mHemL, true)
        recordBone(jPelvis, jHemL, true)
        drawPart(GlMeshes.cube, mHemL, 0f, -hemLen, 0f, 0.23f * bScale, hemLen, 0.055f * bScale, jr * 0.94f, jg * 0.94f, jb * 0.94f, actorAlpha, 0f, specBoost * 0.7f)

        copyMat(mHemR, mPelvis)
        Matrix.translateM(mHemR, 0, 0.14f * bScale, 0.02f * hScale, 0.11f * bScale)
        applyEuler(mHemR, -pose.hemPitchR, 0f, pose.cloakSway0 * 0.25f)
        val jHemR = recordJoint(mHemR, true)
        recordBone(jPelvis, jHemR, true)
        drawPart(GlMeshes.cube, mHemR, 0f, -hemLen, 0f, 0.23f * bScale, hemLen, 0.055f * bScale, jr * 0.94f, jg * 0.94f, jb * 0.94f, actorAlpha, 0f, specBoost * 0.7f)

        // Rear jacket skirt flap for non-cloaked characters
        if (!hasCloak) {
            copyMat(mCloak0, mPelvis)
            Matrix.translateM(mCloak0, 0, 0f, 0.02f * hScale, -0.13f * bScale)
            applyEuler(mCloak0, (pose.cloakPitch0 * 0.7f + maxOf(pose.hemPitchL, pose.hemPitchR) * 0.22f).coerceIn(-12f, 52f), 0f, pose.cloakSway0 * 0.55f)
            drawPart(GlMeshes.cube, mCloak0, 0f, -0.25f * hScale, 0f, 0.48f * bScale * (1f + pose.cloakFlare * 0.18f), 0.25f * hScale, 0.06f * bScale, jr * 0.88f, jg * 0.88f, jb * 0.88f, actorAlpha, 0f, specBoost * 0.65f)
        }

        // --- 7. Secondary Physics: 3-Segment Flowing Cloak Chain with Dynamic Speed Flare ---
        if (hasCloak) {
            val segLen = 0.44f * hScale
            val flareMul = 1f + pose.cloakFlare * 0.30f
            val cR = ar * 0.72f + jr * 0.28f
            val cG = ag * 0.72f + jg * 0.28f
            val cB = ab * 0.72f + jb * 0.28f

            copyMat(mCloak0, mChest)
            Matrix.translateM(mCloak0, 0, 0f, chestLen - 0.04f * hScale, -0.19f * bScale)
            applyEuler(mCloak0, pose.cloakPitch0, 0f, pose.cloakSway0)
            val jC0 = recordJoint(mCloak0, true)
            recordBone(jChest, jC0, true)
            drawPart(GlMeshes.cube, mCloak0, 0f, -segLen, 0f, 0.62f * bScale * (1f + pose.cloakFlare * 0.10f), segLen, 0.07f * bScale, cR, cG, cB, actorAlpha, accentEmissive * 0.2f, specBoost * 0.65f)

            copyMat(mCloak1, mCloak0)
            Matrix.translateM(mCloak1, 0, 0f, -segLen, 0f)
            applyEuler(mCloak1, pose.cloakPitch1 - pose.cloakPitch0, 0f, pose.cloakSway1 - pose.cloakSway0)
            val jC1 = recordJoint(mCloak1, true)
            recordBone(jC0, jC1, true)
            drawPart(GlMeshes.cube, mCloak1, 0f, -segLen, 0f, 0.70f * bScale * (1f + pose.cloakFlare * 0.20f), segLen, 0.065f * bScale, cR * 0.94f, cG * 0.94f, cB * 0.94f, actorAlpha, accentEmissive * 0.24f, specBoost * 0.6f)

            copyMat(mCloak2, mCloak1)
            Matrix.translateM(mCloak2, 0, 0f, -segLen, 0f)
            applyEuler(mCloak2, pose.cloakPitch2 - pose.cloakPitch1, 0f, pose.cloakSway2 - pose.cloakSway1)
            val jC2 = recordJoint(mCloak2, true)
            recordBone(jC1, jC2, true)
            drawPart(GlMeshes.cube, mCloak2, 0f, -segLen * 0.92f, 0f, 0.78f * bScale * flareMul, segLen * 0.92f, 0.055f * bScale, cR * 0.86f, cG * 0.86f, cB * 0.86f, actorAlpha, accentEmissive * (0.28f + pose.clothSpeedResponse * 0.18f), specBoost * 0.55f)
        }

        // --- 8. Secondary Physics: 3-Segment Fluttering Scarf Chain ---
        if (hasScarfTail) {
            val sLen = 0.24f * hScale
            copyMat(mScarf0, mChest)
            Matrix.translateM(mScarf0, 0, 0.08f * bScale, chestLen - 0.02f * hScale, -0.21f * bScale)
            applyEuler(mScarf0, pose.scarfPitch0, 0f, pose.scarfSway0)
            val jS0 = recordJoint(mScarf0, true)
            recordBone(jNeck, jS0, true)
            drawPart(GlMeshes.cube, mScarf0, 0f, -sLen, 0f, 0.16f * bScale, sLen, 0.06f * bScale, ar, ag, ab, actorAlpha, accentEmissive, 0.18f)

            copyMat(mScarf1, mScarf0)
            Matrix.translateM(mScarf1, 0, 0f, -sLen, 0f)
            applyEuler(mScarf1, pose.scarfPitch1 - pose.scarfPitch0, 0f, pose.scarfSway1 - pose.scarfSway0)
            val jS1 = recordJoint(mScarf1, true)
            recordBone(jS0, jS1, true)
            drawPart(GlMeshes.cube, mScarf1, 0f, -sLen, 0f, 0.15f * bScale, sLen, 0.055f * bScale, ar, ag, ab, actorAlpha, accentEmissive, 0.18f)

            copyMat(mScarf2, mScarf1)
            Matrix.translateM(mScarf2, 0, 0f, -sLen, 0f)
            applyEuler(mScarf2, pose.scarfPitch2 - pose.scarfPitch1, 0f, pose.scarfSway2 - pose.scarfSway1)
            val jS2 = recordJoint(mScarf2, true)
            recordBone(jS1, jS2, true)
            drawPart(GlMeshes.cube, mScarf2, 0f, -sLen * 0.9f, 0f, 0.13f * bScale, sLen * 0.9f, 0.045f * bScale, ar, ag, ab, actorAlpha, accentEmissive * 1.1f, 0.22f)
        }

        // --- 9. Interactive Toggleable X-Ray 3D Skeleton, Cloth Chain & Foot-Contact Markers ---
        if (showRigOverlay) {
            drawRigSkeletonOverlay(isSelected)
            if (surfaceGrounding) {
                val lFootSurfY = StageSurfacePhysics.sampleSurfaceHeight(sc, mLAnkle[12], mLAnkle[14], act.y)
                val rFootSurfY = StageSurfacePhysics.sampleSurfaceHeight(sc, mRAnkle[12], mRAnkle[14], act.y)
                val lGrounded = abs((mLAnkle[13] - footSoleDrop) - lFootSurfY) < 0.14f
                val rGrounded = abs((mRAnkle[13] - footSoleDrop) - rFootSurfY) < 0.14f
                drawMesh(
                    GlMeshes.disc, mLAnkle[12], lFootSurfY + 0.045f, mLAnkle[14],
                    0f, 0.34f * bScale, 1f, 0.34f * bScale,
                    if (lGrounded) 0.06f else 0.13f, if (lGrounded) 0.85f else 0.72f, if (lGrounded) 0.56f else 0.95f, 0.88f, 1f,
                )
                drawMesh(
                    GlMeshes.disc, mRAnkle[12], rFootSurfY + 0.045f, mRAnkle[14],
                    0f, 0.34f * bScale, 1f, 0.34f * bScale,
                    if (rGrounded) 0.06f else 0.13f, if (rGrounded) 0.85f else 0.72f, if (rGrounded) 0.56f else 0.95f, 0.88f, 1f,
                )
            }
        }
    }

    private fun drawLivingFace(
        headMat: FloatArray,
        pose: CharacterRigPose,
        bScale: Float,
        hScale: Float,
        sr: Float, sg: Float, sb: Float,
        hr: Float, hg: Float, hb: Float,
        alpha: Float,
    ) {
        val eyeZ = 0.205f * bScale
        val eyeY = 0.028f * hScale
        val eyeOffX = 0.082f * bScale
        val gazeShiftX = pose.eyeGazeX * 0.022f * bScale
        val gazeShiftY = pose.eyeGazeY * 0.014f * hScale
        val openScale = (1f - pose.blinkAmount.coerceIn(0f, 1f) * 0.88f).coerceAtLeast(0.12f)

        // Left & Right sclera (whites)
        drawPart(GlMeshes.sphere, headMat, -eyeOffX, eyeY, eyeZ, 0.075f * bScale, 0.068f * hScale * openScale, 0.032f * bScale, 0.97f, 0.97f, 0.98f, alpha, 0.16f, 0.2f)
        drawPart(GlMeshes.sphere, headMat, eyeOffX, eyeY, eyeZ, 0.075f * bScale, 0.068f * hScale * openScale, 0.032f * bScale, 0.97f, 0.97f, 0.98f, alpha, 0.16f, 0.2f)

        // Moving pupils tracking gaze target
        if (pose.blinkAmount < 0.72f) {
            drawPart(GlMeshes.sphere, headMat, -eyeOffX + gazeShiftX, eyeY + gazeShiftY, eyeZ + 0.014f * bScale, 0.038f * bScale, 0.044f * hScale * openScale, 0.024f * bScale, 0.08f, 0.10f, 0.16f, alpha, 0.05f, 0.65f)
            drawPart(GlMeshes.sphere, headMat, eyeOffX + gazeShiftX, eyeY + gazeShiftY, eyeZ + 0.014f * bScale, 0.038f * bScale, 0.044f * hScale * openScale, 0.024f * bScale, 0.08f, 0.10f, 0.16f, alpha, 0.05f, 0.65f)
        } else {
            // Closed eyelid line on blink peak
            drawPart(GlMeshes.cube, headMat, -eyeOffX, eyeY, eyeZ + 0.014f * bScale, 0.076f * bScale, 0.014f * hScale, 0.022f * bScale, sr * 0.6f, sg * 0.55f, sb * 0.52f, alpha, 0f, 0.05f)
            drawPart(GlMeshes.cube, headMat, eyeOffX, eyeY, eyeZ + 0.014f * bScale, 0.076f * bScale, 0.014f * hScale, 0.022f * bScale, sr * 0.6f, sg * 0.55f, sb * 0.52f, alpha, 0f, 0.05f)
        }

        // Expressive Eyebrows (raise + tilt)
        val browY = eyeY + (0.068f + pose.browRaise * 0.028f) * hScale
        val browAng = pose.browTilt * 22f
        copyMat(mPart, headMat)
        Matrix.translateM(mPart, 0, -eyeOffX, browY, eyeZ + 0.012f * bScale)
        Matrix.rotateM(mPart, 0, -browAng, 0f, 0f, 1f)
        drawPart(GlMeshes.cube, mPart, 0f, 0f, 0f, 0.095f * bScale, 0.020f * hScale, 0.026f * bScale, hr, hg, hb, alpha, 0f, 0.05f)

        copyMat(mPart, headMat)
        Matrix.translateM(mPart, 0, eyeOffX, browY, eyeZ + 0.012f * bScale)
        Matrix.rotateM(mPart, 0, browAng, 0f, 0f, 1f)
        drawPart(GlMeshes.cube, mPart, 0f, 0f, 0f, 0.095f * bScale, 0.020f * hScale, 0.026f * bScale, hr, hg, hb, alpha, 0f, 0.05f)

        // Reactive Mouth (open & smile)
        val mOpen = pose.mouthOpen.coerceIn(0f, 1f)
        val mSmile = pose.mouthSmile.coerceIn(-1f, 1f)
        val mW = (0.10f + mSmile * 0.032f + mOpen * 0.025f) * bScale
        val mH = (0.020f + mOpen * 0.065f) * hScale
        val mY = -0.105f * hScale + mSmile * 0.010f * hScale - mOpen * 0.015f * hScale
        drawPart(GlMeshes.cube, headMat, 0f, mY, eyeZ - 0.008f * bScale, mW, mH, 0.030f * bScale, 0.34f, 0.14f, 0.16f, alpha, 0f, 0.1f)
    }

    private fun drawHeadgearMat(
        headgear: String,
        headMat: FloatArray,
        bScale: Float, hScale: Float,
        ar: Float, ag: Float, ab: Float,
        jr: Float, jg: Float, jb: Float,
        alpha: Float, accentEmissive: Float, specBoost: Float,
    ) {
        when (headgear) {
            "cap" -> {
                drawPart(GlMeshes.cylinder, headMat, 0f, 0.14f * hScale, 0f, 0.46f * bScale, 0.16f * hScale, 0.46f * bScale, ar, ag, ab, alpha, accentEmissive * 0.35f, specBoost)
                drawPart(GlMeshes.cube, headMat, 0f, 0.12f * hScale, 0.24f * bScale, 0.34f * bScale, 0.04f * hScale, 0.26f * bScale, ar * 0.85f, ag * 0.85f, ab * 0.85f, alpha, 0f, specBoost)
            }
            "beret" -> {
                drawPart(GlMeshes.cylinder, headMat, -0.05f * bScale, 0.18f * hScale, 0f, 0.50f * bScale, 0.10f * hScale, 0.44f * bScale, ar, ag, ab, alpha, accentEmissive * 0.2f, 0.12f)
            }
            "helmet" -> {
                drawPart(GlMeshes.sphere, headMat, 0f, 0.08f * hScale, 0f, 0.52f * bScale, 0.38f * hScale, 0.52f * bScale, jr * 0.85f, jg * 0.85f, jb * 0.85f, alpha, 0f, specBoost + 0.25f)
                drawPart(GlMeshes.cube, headMat, 0f, 0.06f * hScale, 0f, 0.50f * bScale, 0.07f * hScale, 0.50f * bScale, ar, ag, ab, alpha, accentEmissive, 0.45f)
            }
            "pilot" -> {
                drawPart(GlMeshes.sphere, headMat, 0f, 0.06f * hScale, 0f, 0.54f * bScale, 0.44f * hScale, 0.54f * bScale, jr, jg, jb, alpha, 0f, 0.55f)
                drawPart(GlMeshes.cube, headMat, 0f, 0.03f * hScale, 0.20f * bScale, 0.36f * bScale, 0.16f * hScale, 0.14f * bScale, ar, ag, ab, 0.92f, accentEmissive.coerceAtLeast(0.45f), 0.9f)
            }
            "turban" -> {
                drawPart(GlMeshes.sphere, headMat, 0f, 0.18f * hScale, 0f, 0.58f * bScale, 0.34f * hScale, 0.58f * bScale, ar, ag, ab, alpha, accentEmissive * 0.15f, 0.08f)
                drawPart(GlMeshes.cylinder, headMat, 0f, 0.12f * hScale, 0f, 0.56f * bScale, 0.12f * hScale, 0.56f * bScale, 0.94f, 0.92f, 0.88f, alpha, 0f, 0.08f)
            }
            "keffiyeh" -> {
                drawPart(GlMeshes.sphere, headMat, 0f, 0.14f * hScale, 0f, 0.50f * bScale, 0.32f * hScale, 0.50f * bScale, 0.95f, 0.94f, 0.90f, alpha, 0f, 0.06f)
                drawPart(GlMeshes.cube, headMat, 0f, -0.10f * hScale, -0.16f * bScale, 0.44f * bScale, 0.42f * hScale, 0.14f * bScale, 0.92f, 0.90f, 0.86f, alpha, 0f, 0.06f)
                drawPart(GlMeshes.cylinder, headMat, 0f, 0.18f * hScale, 0f, 0.49f * bScale, 0.07f * hScale, 0.49f * bScale, 0.08f, 0.08f, 0.10f, alpha, 0f, 0.15f)
            }
            "hijab" -> {
                drawPart(GlMeshes.sphere, headMat, 0f, 0.04f * hScale, -0.04f * bScale, 0.52f * bScale, 0.48f * hScale, 0.50f * bScale, ar, ag, ab, alpha, accentEmissive * 0.15f, 0.08f)
                drawPart(GlMeshes.cube, headMat, 0f, -0.32f * hScale, -0.06f * bScale, 0.56f * bScale, 0.24f * hScale, 0.40f * bScale, ar, ag, ab, alpha, accentEmissive * 0.1f, 0.08f)
            }
            "hood" -> {
                drawPart(GlMeshes.sphere, headMat, 0f, 0.06f * hScale, -0.06f * bScale, 0.55f * bScale, 0.48f * hScale, 0.55f * bScale, jr * 0.9f, jg * 0.9f, jb * 0.9f, alpha, 0f, 0.10f)
                drawPart(GlMeshes.cone, headMat, 0f, 0.02f * hScale, -0.14f * bScale, 0.48f * bScale, 0.42f * hScale, 0.48f * bScale, ar * 0.35f + jr * 0.65f, ag * 0.35f + jg * 0.65f, ab * 0.35f + jb * 0.65f, alpha, accentEmissive * 0.25f, 0.10f)
            }
            "crown" -> {
                drawPart(GlMeshes.cylinder, headMat, 0f, 0.16f * hScale, 0f, 0.46f * bScale, 0.14f * hScale, 0.46f * bScale, ar, ag, ab, alpha, accentEmissive.coerceAtLeast(0.32f), 0.92f)
                for (i in 0..3) {
                    val ang = Math.toRadians((i * 90f).toDouble()).toFloat()
                    drawPart(GlMeshes.cone, headMat, sin(ang) * 0.18f * bScale, 0.28f * hScale, cos(ang) * 0.18f * bScale, 0.11f * bScale, 0.18f * hScale, 0.11f * bScale, 1f, 0.84f, 0.22f, alpha, accentEmissive.coerceAtLeast(0.38f), 0.95f)
                }
            }
            "knight" -> {
                drawPart(GlMeshes.cylinder, headMat, 0f, -0.12f * hScale, 0f, 0.50f * bScale, 0.46f * hScale, 0.50f * bScale, 0.62f, 0.67f, 0.72f, alpha, 0f, 0.85f)
                drawPart(GlMeshes.cube, headMat, 0f, 0.04f * hScale, 0.22f * bScale, 0.34f * bScale, 0.06f * hScale, 0.10f * bScale, 0.06f, 0.07f, 0.09f, alpha, 0f, 0.3f)
                drawPart(GlMeshes.cube, headMat, 0f, 0.32f * hScale, -0.05f * bScale, 0.10f * bScale, 0.22f * hScale, 0.42f * bScale, ar, ag, ab, alpha, accentEmissive * 0.55f, 0.2f)
            }
            "hat" -> {
                drawPart(GlMeshes.cylinder, headMat, 0f, 0.14f * hScale, 0f, 0.78f * bScale, 0.04f * hScale, 0.78f * bScale, ar, ag, ab, alpha, 0f, 0.08f)
                drawPart(GlMeshes.cylinder, headMat, 0f, 0.17f * hScale, 0f, 0.46f * bScale, 0.20f * hScale, 0.46f * bScale, ar * 0.88f, ag * 0.88f, ab * 0.88f, alpha, 0f, 0.08f)
            }
        }
    }

    private fun drawRigSkeletonOverlay(isSelected: Boolean) {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        val boneAlpha = if (isSelected) 0.94f else 0.62f
        val thick = if (isSelected) 0.042f else 0.030f
        val jSize = if (isSelected) 0.092f else 0.068f

        for (i in 0 until rigBoneCount) {
            val a = rigBoneFrom[i]
            val b = rigBoneTo[i]
            val cloth = rigBoneIsCloth[i]
            val r = if (cloth) 0.66f else 0.13f
            val g = if (cloth) 0.33f else 0.84f
            val bl = if (cloth) 0.97f else 0.95f
            drawBoneSegmentWorld(
                rigJointX[a], rigJointY[a], rigJointZ[a],
                rigJointX[b], rigJointY[b], rigJointZ[b],
                thick, r, g, bl, boneAlpha,
            )
        }
        for (i in 0 until rigJointCount) {
            val cloth = rigJointIsCloth[i]
            val r = if (cloth) 0.82f else 1.0f
            val g = if (cloth) 0.45f else 0.69f
            val bl = if (cloth) 1.0f else 0.05f
            drawMesh(
                GlMeshes.sphere,
                rigJointX[i], rigJointY[i], rigJointZ[i],
                0f, jSize, jSize, jSize,
                r, g, bl, boneAlpha, 1f, 0f,
            )
        }
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    }

    private fun drawBoneSegmentWorld(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        thickness: Float,
        r: Float, g: Float, b: Float, a: Float,
    ) {
        val dx = x1 - x0
        val dy = y1 - y0
        val dz = z1 - z0
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (len < 0.005f) return

        val ny = (dy / len).coerceIn(-1f, 1f)
        Matrix.setIdentityM(mBone, 0)
        Matrix.translateM(mBone, 0, x0, y0, z0)
        // Rotate unit +Y vector onto (dx, dy, dz)/len via cross((0,1,0), dir) = (dz, 0, -dx)
        val ax = dz / len
        val az = -dx / len
        val crossLen = sqrt(ax * ax + az * az)
        if (crossLen > 0.0005f) {
            val angleDeg = (acos(ny.toDouble()) * 180.0 / PI).toFloat()
            Matrix.rotateM(mBone, 0, angleDeg, ax / crossLen, 0f, az / crossLen)
        } else if (ny < 0f) {
            Matrix.rotateM(mBone, 0, 180f, 1f, 0f, 0f)
        }
        Matrix.scaleM(mBone, 0, thickness, len, thickness)
        drawMeshMat(GlMeshes.cylinder, mBone, r, g, b, a, 1f, 0f)
    }

    private fun recordJoint(mat: FloatArray, isCloth: Boolean): Int {
        val idx = rigJointCount
        if (idx >= rigJointX.size) return idx - 1
        rigJointX[idx] = mat[12]
        rigJointY[idx] = mat[13]
        rigJointZ[idx] = mat[14]
        rigJointIsCloth[idx] = isCloth
        rigJointCount++
        return idx
    }

    private fun recordBone(fromIdx: Int, toIdx: Int, isCloth: Boolean) {
        if (rigBoneCount >= rigBoneFrom.size || fromIdx < 0 || toIdx < 0) return
        rigBoneFrom[rigBoneCount] = fromIdx
        rigBoneTo[rigBoneCount] = toIdx
        rigBoneIsCloth[rigBoneCount] = isCloth
        rigBoneCount++
    }

    private fun copyMat(dst: FloatArray, src: FloatArray) {
        System.arraycopy(src, 0, dst, 0, 16)
    }

    private fun applyEuler(mat: FloatArray, pitchX: Float, yawY: Float, rollZ: Float) {
        if (yawY != 0f) Matrix.rotateM(mat, 0, yawY, 0f, 1f, 0f)
        if (pitchX != 0f) Matrix.rotateM(mat, 0, pitchX, 1f, 0f, 0f)
        if (rollZ != 0f) Matrix.rotateM(mat, 0, rollZ, 0f, 0f, 1f)
    }

    private fun drawPart(
        mesh: GlMesh,
        parentMat: FloatArray,
        ox: Float, oy: Float, oz: Float,
        sx: Float, sy: Float, sz: Float,
        r: Float, g: Float, b: Float, a: Float,
        emissive: Float,
        specStrength: Float = 0.12f,
    ) {
        copyMat(tempMatrix, parentMat)
        if (ox != 0f || oy != 0f || oz != 0f) Matrix.translateM(tempMatrix, 0, ox, oy, oz)
        Matrix.scaleM(tempMatrix, 0, sx, sy, sz)
        drawMeshMat(mesh, tempMatrix, r, g, b, a, emissive, specStrength)
    }

    private fun drawMeshMat(
        mesh: GlMesh,
        mat: FloatArray,
        r: Float, g: Float, b: Float, a: Float,
        emissive: Float,
        specStrength: Float = 0.12f,
    ) {
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, mat, 0)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(uModel, 1, false, mat, 0)
        GLES20.glUniform4f(uColor, r, g, b, a)
        GLES20.glUniform1f(uEmissive, emissive)
        GLES20.glUniform1f(uSpecStrength, specStrength)

        val buf = mesh.buffer
        buf.position(0)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 24, buf)
        buf.position(3)
        GLES20.glEnableVertexAttribArray(aNormal)
        GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, 24, buf)

        GLES20.glDrawArrays(mesh.drawMode, 0, mesh.vertexCount)
    }

    private fun drawVehicle3D(act: EvaluatedActor, scale: Float, time: Float) {
        val spec = catalogRepo.bundle.vehicles[act.member.asset]
        val app = act.member.appearance
        val matSpec = act.member.material?.takeIf { it != "default" }?.let { catalogRepo.bundle.materials[it] }
        val matTint = (app?.materialTintStrength ?: if (matSpec != null) 0.45f else 0f).coerceIn(0f, 1f)
        val matRgb = matSpec?.let { parseRgb(it.color) }
        val specBoost = matSpec?.let { (it.metalness * 0.75f + (1f - it.roughness) * 0.35f).coerceIn(0f, 0.95f) } ?: 0.28f
        val alpha = (matSpec?.opacity ?: 1f).coerceIn(0.35f, 1f)

        val cls = spec?.cls ?: "support"
        val defaultRgb = when (cls) {
            "armor" -> Triple(0.32f, 0.37f, 0.28f)
            "air" -> Triple(0.34f, 0.42f, 0.52f)
            "sea" -> Triple(0.24f, 0.36f, 0.46f)
            else -> Triple(0.22f, 0.38f, 0.58f)
        }
        val baseRgb = app?.vehicleColor?.let { parseRgb(it) } ?: defaultRgb
        val (r, g, b) = blendRgb(baseRgb, matRgb, matTint)
        val accentEmissive = (app?.emissiveAccent ?: 0.2f).coerceIn(0f, 1f)
        val bx = act.x; val by = act.y; val bz = act.z
        drawMesh(GlMeshes.cube, bx, by + 0.35f * scale, bz, act.facing, 2.0f * scale, 0.72f * scale, 3.6f * scale, r, g, b, alpha, 0f, specBoost)
        drawMesh(GlMeshes.cube, bx, by + 1.05f * scale, bz - 0.15f * scale, act.facing, 1.45f * scale, 0.62f * scale, 1.75f * scale, (r * 1.15f).coerceAtMost(1f), (g * 1.15f).coerceAtMost(1f), (b * 1.15f).coerceAtMost(1f), alpha, 0f, specBoost)
        if (spec?.flying == true) {
            val rotorYaw = time * 680f
            drawMesh(GlMeshes.cube, bx, by + 1.72f * scale, bz, rotorYaw, 4.4f * scale, 0.08f, 0.22f, 1f, 0.7f, 0.05f, 1f, accentEmissive.coerceAtLeast(0.4f), 0.5f)
        } else {
            for (wx in listOf(-0.98f, 0.98f)) {
                for (wz in listOf(-1.1f, 1.1f)) {
                    drawMesh(GlMeshes.cylinder, bx + wx * scale, by, bz + wz * scale, 0f, 0.42f * scale, 0.38f * scale, 0.42f * scale, 0.1f, 0.1f, 0.12f, 1f, 0f, 0.1f)
                }
            }
            val fRad = Math.toRadians(act.facing.toDouble()).toFloat()
            drawMesh(GlMeshes.sphere, bx + sin(fRad) * 1.82f * scale, by + 0.62f * scale, bz + cos(fRad) * 1.82f * scale, 0f, 0.32f * scale, 0.24f * scale, 0.32f * scale, 1f, 0.94f, 0.7f, 1f, 1f, 0.5f)
        }
    }

    private fun drawProp3D(act: EvaluatedActor, scale: Float, time: Float) {
        val app = act.member.appearance
        val matSpec = act.member.material?.takeIf { it != "default" }?.let { catalogRepo.bundle.materials[it] }
        val matTint = (app?.materialTintStrength ?: if (matSpec != null) 0.45f else 0f).coerceIn(0f, 1f)
        val matRgb = matSpec?.let { parseRgb(it.color) }
        val specBoost = matSpec?.let { (it.metalness * 0.75f + (1f - it.roughness) * 0.35f).coerceIn(0f, 0.95f) } ?: 0.14f
        val alpha = (matSpec?.opacity ?: 1f).coerceIn(0.35f, 1f)
        val tintRgb = app?.propColor?.let { parseRgb(it) }
        val glow = (app?.emissiveAccent ?: 0f).coerceIn(0f, 1f)

        when (act.member.asset) {
            "campfire" -> {
                val (r, g, b) = tintRgb ?: Triple(1f, 0.48f, 0.1f)
                drawMesh(GlMeshes.cone, act.x, act.y, act.z, 0f, 0.9f * scale, (0.9f + sin(time * 10f) * 0.15f) * scale, 0.9f * scale, r, g, b, 0.92f, 1f, 0f)
            }
            "street_lamp" -> {
                val (r, g, b) = tintRgb ?: Triple(1f, 0.85f, 0.45f)
                drawMesh(GlMeshes.cylinder, act.x, act.y, act.z, 0f, 0.16f * scale, 4.2f * scale, 0.16f * scale, 0.3f, 0.32f, 0.36f, alpha, 0f, specBoost)
                drawMesh(GlMeshes.sphere, act.x, act.y + 4.2f * scale, act.z, 0f, 0.46f * scale, 0.35f * scale, 0.46f * scale, r, g, b, 1f, 1f, 0.3f)
            }
            "screen" -> {
                val (r, g, b) = blendRgb(tintRgb ?: Triple(0.08f, 0.6f, 0.78f), matRgb, matTint * 0.4f)
                drawMesh(GlMeshes.cube, act.x, act.y + 0.2f, act.z, act.facing, 3.2f * scale, 2.0f * scale, 0.18f, r, g, b, alpha, glow.coerceAtLeast(0.75f), specBoost)
            }
            "palm_tree" -> {
                val (lr, lg, lb) = blendRgb(tintRgb ?: Triple(0.2f, 0.5f, 0.24f), matRgb, matTint)
                drawMesh(GlMeshes.cylinder, act.x, act.y, act.z, 0f, 0.28f * scale, 3.6f * scale, 0.28f * scale, 0.42f, 0.28f, 0.15f, alpha, 0f, 0.08f)
                drawMesh(GlMeshes.sphere, act.x, act.y + 3.6f * scale, act.z, 0f, 2.2f * scale, 1.0f * scale, 2.2f * scale, lr, lg, lb, alpha, glow, 0.1f)
            }
            else -> {
                val (r, g, b) = blendRgb(tintRgb ?: Triple(0.56f, 0.42f, 0.24f), matRgb, matTint)
                drawMesh(GlMeshes.cube, act.x, act.y, act.z, act.facing, 1.1f * scale, 1.1f * scale, 1.1f * scale, r, g, b, alpha, glow, specBoost)
            }
        }
    }

    private fun blendRgb(
        base: Triple<Float, Float, Float>,
        tint: Triple<Float, Float, Float>?,
        amount: Float,
    ): Triple<Float, Float, Float> {
        if (tint == null || amount <= 0.01f) return base
        val t = amount.coerceIn(0f, 1f)
        return Triple(
            base.first * (1f - t) + tint.first * t,
            base.second * (1f - t) + tint.second * t,
            base.third * (1f - t) + tint.third * t,
        )
    }

    private fun drawMesh(
        mesh: GlMesh,
        x: Float, y: Float, z: Float,
        rotY: Float,
        sx: Float, sy: Float, sz: Float,
        r: Float, g: Float, b: Float, a: Float,
        emissive: Float,
        specStrength: Float = 0.12f,
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        if (rotY != 0f) Matrix.rotateM(modelMatrix, 0, rotY, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)
        GLES20.glUniform4f(uColor, r, g, b, a)
        GLES20.glUniform1f(uEmissive, emissive)
        GLES20.glUniform1f(uSpecStrength, specStrength)

        val buf = mesh.buffer
        buf.position(0)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 24, buf)
        buf.position(3)
        GLES20.glEnableVertexAttribArray(aNormal)
        GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, 24, buf)

        GLES20.glDrawArrays(mesh.drawMode, 0, mesh.vertexCount)
    }

    /**
     * Intersects a screen tap ray with the ground plane Y=0 returning world (X, Z).
     */
    fun screenToGround(screenX: Float, screenY: Float): Pair<Float, Float>? {
        val nx = (screenX / viewW.toFloat()) * 2f - 1f
        val ny = 1f - (screenY / viewH.toFloat()) * 2f
        val nearPt = floatArrayOf(nx, ny, -1f, 1f)
        val farPt = floatArrayOf(nx, ny, 1f, 1f)
        val nearWorld = FloatArray(4)
        val farWorld = FloatArray(4)
        Matrix.multiplyMV(nearWorld, 0, invVpMatrix, 0, nearPt, 0)
        Matrix.multiplyMV(farWorld, 0, invVpMatrix, 0, farPt, 0)
        if (abs(nearWorld[3]) < 1e-5f || abs(farWorld[3]) < 1e-5f) return null
        val x0 = nearWorld[0] / nearWorld[3]; val y0 = nearWorld[1] / nearWorld[3]; val z0 = nearWorld[2] / nearWorld[3]
        val x1 = farWorld[0] / farWorld[3]; val y1 = farWorld[1] / farWorld[3]; val z1 = farWorld[2] / farWorld[3]
        val dy = y1 - y0
        if (abs(dy) < 1e-4f) return null
        val t = -y0 / dy
        if (t < 0f) return null
        return ((x0 + (x1 - x0) * t).coerceIn(-16f, 16f)) to ((z0 + (z1 - z0) * t).coerceIn(-16f, 16f))
    }

    private fun intToRgb(rgb: Int): Triple<Float, Float, Float> = Triple(
        ((rgb shr 16) and 0xFF) / 255f,
        ((rgb shr 8) and 0xFF) / 255f,
        (rgb and 0xFF) / 255f,
    )

    private fun parseRgb(hex: String): Triple<Float, Float, Float> {
        return try {
            val clean = hex.trim().removePrefix("#")
            val v = clean.toLong(16).toInt()
            intToRgb(v)
        } catch (_: Exception) {
            Triple(0.35f, 0.42f, 0.52f)
        }
    }

    private fun compileShader(type: Int, src: String): Int {
        val sh = GLES20.glCreateShader(type)
        GLES20.glShaderSource(sh, src)
        GLES20.glCompileShader(sh)
        return sh
    }

    private fun linkProgram(vs: Int, fs: Int): Int {
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        return prog
    }
}
