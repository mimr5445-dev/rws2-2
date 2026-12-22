package com.aistudio.rakanstudio.engine

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.aistudio.rakanstudio.gl.GlMesh
import com.aistudio.rakanstudio.gl.GlMeshes
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Live OpenGL ES 2.0 renderer for the Open Universal Engine Workshop.
 * Renders ANY hierarchical Scene Graph (cities, vehicles, squads, rooms, toy boxes,
 * articulated hands, imported GLB/GLTF/OBJ entities) with:
 *  - True parent-child world matrix inheritance
 *  - PBR-calibrated roughness/specular lighting
 *  - Live procedural capability animation (Walk/Run/Jump/Speak/Combat/Grip/Drive/Fly/Cloth)
 *  - Optional X-Ray Skeleton / Parent-Child Hierarchy Links / Physics Bounds overlay
 */
class UniversalEngineRenderer : GLSurfaceView.Renderer {

    @Volatile var evaluatedNodes: List<EvaluatedWorldNode> = emptyList()
    @Volatile var selectedEntityId: String? = null
    @Volatile var showXrayOverlay: Boolean = true
    @Volatile var showBoundsOverlay: Boolean = false
    @Volatile var orbitYawDeg: Float = 32f
    @Volatile var orbitPitchDeg: Float = 26f
    @Volatile var orbitDistCm: Float = 78f
    @Volatile var targetPos: Vec3Data = Vec3Data(0f, 8f, 0f)
    @Volatile var timeSec: Float = 0f

    // Unified Cinema Studio Deck live feeds
    @Volatile var motionDna: MotionDnaProfile = MotionDnaProfile()
    @Volatile var dialogueLines: List<DialogueLine> = emptyList()
    @Volatile var dialoguePlaying: Boolean = false
    @Volatile var dialogueTimeSec: Float = 0f
    @Volatile var cameraConfig: CameraPresetConfig = CameraPresetConfig()
    @Volatile var lodSettings: LodSettings = LodSettings()
    val poseCache: SimulationPoseCache = SimulationPoseCache(512)

    // Live Telemetry read by the unified Studio Deck HUD
    @Volatile var measuredFps: Int = 60
    @Volatile var lastFrameEvalMs: Float = 0f
    @Volatile var lastLodStats: LodStats = LodStats()
    @Volatile var activeCameraShotLabel: String = CameraShotType.FREE_ORBIT.labelAr
    @Volatile var activeVisemeLabel: String = VisemeShape.REST.labelAr

    private var fpsAccumFrames = 0
    private var fpsLastStampNs = System.nanoTime()

    private var program = 0
    private var aPos = 0; private var aNormal = 0
    private var uMvp = 0; private var uModel = 0; private var uColor = 0
    private var uLightDir = 0; private var uSpec = 0; private var uEmissive = 0; private var uCamPos = 0

    private val projM = FloatArray(16)
    private val viewM = FloatArray(16)
    private val vpM = FloatArray(16)
    private val workM = FloatArray(16)
    private val mvpM = FloatArray(16)
    private val childM = FloatArray(16)

    private var viewW = 1
    private var viewH = 1
    private var startNs = System.nanoTime()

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
            varying vec3 vN;
            varying vec3 vWP;
            void main() {
                vec4 wp = uModel * vec4(aPos, 1.0);
                vWP = wp.xyz;
                vN = normalize(mat3(uModel[0].xyz, uModel[1].xyz, uModel[2].xyz) * aNormal);
                gl_Position = uMVP * vec4(aPos, 1.0);
            }
        """.trimIndent()
        val fs = """
            precision mediump float;
            uniform vec4 uColor;
            uniform vec3 uLightDir;
            uniform vec3 uCamPos;
            uniform float uSpec;
            uniform float uEmissive;
            varying vec3 vN;
            varying vec3 vWP;
            void main() {
                vec3 n = normalize(vN);
                vec3 l = normalize(uLightDir);
                vec3 v = normalize(uCamPos - vWP);
                vec3 h = normalize(l + v);
                float diff = max(dot(n, l), 0.0);
                float spec = pow(max(dot(n, h), 0.0), 24.0) * uSpec;
                float rim = pow(1.0 - max(dot(n, v), 0.0), 2.5) * 0.25;
                vec3 col = uColor.rgb * (0.28 + diff * 0.72) + vec3(1.0, 0.94, 0.84) * spec + vec3(0.45, 0.72, 0.95) * rim * uColor.rgb;
                col = mix(col, uColor.rgb * 1.25, uEmissive);
                gl_FragColor = vec4(col, uColor.a);
            }
        """.trimIndent()
        program = GLES20.glCreateProgram().also { p ->
            GLES20.glAttachShader(p, compile(GLES20.GL_VERTEX_SHADER, vs))
            GLES20.glAttachShader(p, compile(GLES20.GL_FRAGMENT_SHADER, fs))
            GLES20.glLinkProgram(p)
        }
        aPos = GLES20.glGetAttribLocation(program, "aPos")
        aNormal = GLES20.glGetAttribLocation(program, "aNormal")
        uMvp = GLES20.glGetUniformLocation(program, "uMVP")
        uModel = GLES20.glGetUniformLocation(program, "uModel")
        uColor = GLES20.glGetUniformLocation(program, "uColor")
        uLightDir = GLES20.glGetUniformLocation(program, "uLightDir")
        uSpec = GLES20.glGetUniformLocation(program, "uSpec")
        uEmissive = GLES20.glGetUniformLocation(program, "uEmissive")
        uCamPos = GLES20.glGetUniformLocation(program, "uCamPos")
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewW = width.coerceAtLeast(1)
        viewH = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewW, viewH)
    }

    override fun onDrawFrame(gl: GL10?) {
        val frameStartNs = System.nanoTime()
        val t = (frameStartNs - startNs) / 1_000_000_000f
        timeSec = t

        // Measure live FPS once per second
        fpsAccumFrames++
        val fpsElapsed = frameStartNs - fpsLastStampNs
        if (fpsElapsed >= 1_000_000_000L) {
            measuredFps = fpsAccumFrames.coerceIn(1, 120)
            fpsAccumFrames = 0
            fpsLastStampNs = frameStartNs
        }

        val exposure = cameraConfig.exposureGain.coerceIn(0.6f, 1.5f)
        GLES20.glClearColor((0.04f * exposure).coerceAtMost(0.14f), (0.05f * exposure).coerceAtMost(0.15f), (0.07f * exposure).coerceAtMost(0.18f), 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)

        val nodes = evaluatedNodes
        val posById = nodes.associate { it.node.id to it.worldPos }
        val activeDialogue = DialogueAndLipSyncEngine.evaluate(dialogueLines, dialogueTimeSec, dialoguePlaying)
        activeVisemeLabel = activeDialogue.activeViseme.labelAr

        // Multi-Camera + Auto Dialogue Coverage resolution
        val autoShot = if (cameraConfig.autoCoverageEnabled && dialoguePlaying && activeDialogue.activeLine != null) {
            CinemaDirectorAndCameraEngine.suggestAutoCoverageShot(activeDialogue)
        } else null
        val computedCam = CinemaDirectorAndCameraEngine.resolveCameraPose(cameraConfig, autoShot, nodes, activeDialogue)

        val yRad = orbitYawDeg * PI.toFloat() / 180f
        val pRad = orbitPitchDeg.coerceIn(6f, 84f) * PI.toFloat() / 180f
        val cx: Float; val cy: Float; val cz: Float
        val fov: Float
        val lookX: Float; val lookY: Float; val lookZ: Float

        if (computedCam != null) {
            cx = computedCam.eyePos.x
            cy = computedCam.eyePos.y.coerceAtLeast(3f)
            cz = computedCam.eyePos.z
            lookX = computedCam.targetPos.x
            lookY = computedCam.targetPos.y
            lookZ = computedCam.targetPos.z
            fov = computedCam.fovDeg
            activeCameraShotLabel = computedCam.shotType.labelAr
        } else {
            cx = targetPos.x + cos(pRad) * sin(yRad) * orbitDistCm
            cy = (targetPos.y + sin(pRad) * orbitDistCm).coerceAtLeast(3f)
            cz = targetPos.z + cos(pRad) * cos(yRad) * orbitDistCm
            lookX = targetPos.x; lookY = targetPos.y; lookZ = targetPos.z
            fov = cameraConfig.fovDeg.coerceIn(22f, 74f)
            activeCameraShotLabel = CameraShotType.FREE_ORBIT.labelAr
        }

        val aspect = viewW.toFloat() / viewH.toFloat()
        Matrix.perspectiveM(projM, 0, fov, aspect, 1.0f, 900f)
        Matrix.setLookAtM(viewM, 0, cx, cy, cz, lookX, lookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpM, 0, projM, 0, viewM, 0)

        GLES20.glUniform3f(uLightDir, 0.65f, 0.78f, 0.42f)
        GLES20.glUniform3f(uCamPos, cx, cy, cz)

        // Subtle cm grid floor
        drawWorldGrid()

        val camWorld = Vec3Data(cx, cy, cz)
        val poses = HashMap<String, ResolvedPose>(nodes.size)
        val dnaMap = HashMap<String, MotionDnaEvalOutput>(nodes.size)
        val lodMap = HashMap<String, LodTier>(nodes.size)
        var l0 = 0; var l1 = 0; var l2 = 0

        // Pre-evaluate LOD, Simulation Cache, Motion DNA, IK, Dialogue & Layered Animation
        for (en in nodes) {
            if (!en.effectiveVisible) continue
            val tier = AdaptiveLodManager.classify(en.worldPos, camWorld, lodSettings)
            lodMap[en.node.id] = tier
            when (tier) {
                LodTier.LOD0 -> l0++
                LodTier.LOD1 -> l1++
                LodTier.LOD2 -> l2++
            }
            if (en.node.render.archetype == EntityArchetype.HUMANOID_RIG || en.node.rig?.hasSkeleton == true) {
                val h = en.node.render.sizeCm.y.coerceAtLeast(6f)
                val eyePos = Vec3Data(en.worldPos.x, en.worldPos.y + h * 0.84f, en.worldPos.z)
                val isSpeaker = activeDialogue.activeLine?.speakerId == en.node.id
                val isListener = activeDialogue.activeLine?.listenerId == en.node.id

                // Override gaze target toward speaker/listener during active dialogue
                val effectiveNode = when {
                    isSpeaker && activeDialogue.activeLine != null -> en.node.copy(
                        eyeTracking = en.node.eyeTracking.copy(enabled = true, targetEntityId = activeDialogue.activeLine.listenerId, trackCamera = false),
                        emotions = en.node.emotions.copy(weights = activeDialogue.activeLine.tone.emotionWeights),
                    )
                    isListener && activeDialogue.activeLine != null -> en.node.copy(
                        eyeTracking = en.node.eyeTracking.copy(enabled = true, targetEntityId = activeDialogue.activeLine.speakerId, trackCamera = false),
                    )
                    else -> en.node
                }

                val cachedPose = poseCache.getOrCompute(en.node.id, t, tier, lodSettings.cacheEnabled && !dialoguePlaying) {
                    LayeredAnimationBlender.evaluate(effectiveNode, eyePos, nodes, camWorld, t)
                }
                poses[en.node.id] = cachedPose

                // Apply Motion DNA + 2-Bone IK (focused on selected actor or active speaker)
                val activeDna = when {
                    isSpeaker && activeDialogue.activeLine != null && activeDialogue.activeLine.interaction != InteractionActionType.NONE ->
                        motionDna.copy(interactionType = activeDialogue.activeLine.interaction, ikTargetEntityId = activeDialogue.activeLine.listenerId)
                    en.node.id == selectedEntityId || (selectedEntityId == null && en.node.render.archetype == EntityArchetype.HUMANOID_RIG) ->
                        motionDna
                    else -> motionDna.copy(interactionType = InteractionActionType.NONE, ikEnabled = false)
                }
                dnaMap[en.node.id] = MotionDnaAndIkEngine.evaluate(activeDna, en.node, en.worldPos, nodes, t, en.node.behavior.speed)
            }
        }
        lastLodStats = LodStats(l0, l1, l2)

        // 1. Opaque entity rendering
        for (en in nodes) {
            if (!en.effectiveVisible) continue
            val isSel = en.node.id == selectedEntityId
            drawEntity(
                en = en,
                t = t,
                selected = isSel,
                pose = poses[en.node.id],
                dna = dnaMap[en.node.id],
                lod = lodMap[en.node.id] ?: LodTier.LOD0,
                activeDialogue = activeDialogue,
            )
        }

        // 2. Optional X-Ray Hierarchy Links, Joint Bones, Eye Gaze Rays, IK Rays & LOD dots
        if (showXrayOverlay || showBoundsOverlay) {
            GLES20.glDisable(GLES20.GL_DEPTH_TEST)
            for (en in nodes) {
                if (!en.effectiveVisible) continue
                if (showXrayOverlay && en.node.parentId != null) {
                    val pp = posById[en.node.parentId]
                    if (pp != null) {
                        drawSegment(pp.x, pp.y + 1f, pp.z, en.worldPos.x, en.worldPos.y + 1f, en.worldPos.z, 0.22f, 0x22D3EE, 0.55f, 1f)
                    }
                }
                if (showXrayOverlay && en.node.rig?.hasSkeleton == true) {
                    drawXraySkeleton(en, poses[en.node.id], dnaMap[en.node.id], lodMap[en.node.id] ?: LodTier.LOD0)
                }
                if (showBoundsOverlay && en.node.physics?.enabled == true) {
                    val b = en.node.physics.boundsHalfCm
                    drawBox(en.worldMatrix, 0f, b.y, 0f, b.x * 2f, b.y * 2f, b.z * 2f, 0x10B981, 0.14f, 0f, 0.9f)
                }
            }
            GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        }

        lastFrameEvalMs = (System.nanoTime() - frameStartNs) / 1_000_000f
    }

    private fun drawWorldGrid() {
        // Dark obsidian stage plate
        Matrix.setIdentityM(workM, 0)
        Matrix.translateM(workM, 0, 0f, -0.3f, 0f)
        Matrix.scaleM(workM, 0, 180f, 0.4f, 180f)
        drawMesh(GlMeshes.cube, workM, 0x11151D, 1f, 0.04f, 0f)

        for (i in -8..8) {
            val v = i * 10f
            val col = if (i == 0) 0x2E3B4E else 0x1B212C
            Matrix.setIdentityM(workM, 0)
            Matrix.translateM(workM, 0, v, -0.05f, 0f)
            Matrix.scaleM(workM, 0, 0.18f, 0.06f, 160f)
            drawMesh(GlMeshes.cube, workM, col, 1f, 0f, 0.15f)
            Matrix.setIdentityM(workM, 0)
            Matrix.translateM(workM, 0, 0f, -0.05f, v)
            Matrix.scaleM(workM, 0, 160f, 0.06f, 0.18f)
            drawMesh(GlMeshes.cube, workM, col, 1f, 0f, 0.15f)
        }
    }

    private fun drawEntity(
        en: EvaluatedWorldNode,
        t: Float,
        selected: Boolean,
        pose: ResolvedPose?,
        dna: MotionDnaEvalOutput?,
        lod: LodTier,
        activeDialogue: ActiveDialogueState,
    ) {
        val n = en.node
        val r = n.render
        val m = n.material
        val mode = n.behavior.mode
        val ph = t * n.behavior.speed + n.behavior.phaseOffset

        // Selection ring on floor
        if (selected) {
            val rad = maxOf(r.sizeCm.x, r.sizeCm.z, 6f) * 0.9f
            Matrix.setIdentityM(workM, 0)
            Matrix.translateM(workM, 0, en.worldPos.x, en.worldPos.y + 0.15f, en.worldPos.z)
            Matrix.scaleM(workM, 0, rad, 0.16f, rad)
            drawMesh(GlMeshes.cylinder, workM, 0xFFB000, 0.36f, 0f, 1f)
        }

        // Apply live procedural offset from ResolvedPose + Motion DNA foot lift / Jump / Fly
        val baseM = FloatArray(16)
        System.arraycopy(en.worldMatrix, 0, baseM, 0, 16)
        val hopY = when {
            pose != null && r.archetype == EntityArchetype.HUMANOID_RIG -> pose.pelvisOffsetYCm + (dna?.footLiftCorrectionCm ?: 0f)
            mode == BehaviorMode.JUMP -> abs(sin(ph * 3.2f)) * 5.2f
            mode == BehaviorMode.FLY -> 9f + sin(ph * 1.8f) * 3.5f
            else -> 0f
        }
        if (hopY != 0f) Matrix.translateM(baseM, 0, 0f, hopY, 0f)

        val spec = m.specStrength.coerceIn(0f, 1f)
        when (r.archetype) {
            EntityArchetype.GROUP_EMPTY -> {
                drawBox(baseM, 0f, 1.5f, 0f, 2.5f, 2.5f, 2.5f, 0x22D3EE, 0.45f, 0f, 0.7f)
            }
            EntityArchetype.ROOM_SHELL -> {
                drawBox(baseM, 0f, 0.35f, 0f, 84f, 0.7f, 68f, r.baseColorRgb, 1f, 0.04f, 0f) // rug
                drawBox(baseM, -26f, 12f, -22f, 34f, 10f, 26f, 0x4A2E1E, 1f, 0.12f, 0f) // giant bed silhouette
                drawBox(baseM, -26f, 18.5f, -22f, 32f, 4f, 24f, 0xD2CCC0, 1f, 0.05f, 0f)
                drawBox(baseM, 34f, 22f, -28f, 18f, 44f, 14f, 0x422B1E, 1f, 0.1f, 0f) // wardrobe
                drawBox(baseM, 42f, 28f, 0f, 1.2f, 24f, 22f, 0x9BB6D4, 0.65f, 0f, 0.7f) // window light
            }
            EntityArchetype.TOY_BOX_ASSEMBLY -> {
                drawBox(baseM, 0f, 1f, 0f, 34f, 2f, 26f, 0xC89F72, 1f, 0.08f, 0f)
                drawBox(baseM, 0f, 7f, -12f, 34f, 14f, 2f, 0xB8895C, 1f, 0.08f, 0f)
                drawBox(baseM, -16f, 7f, 0f, 2f, 14f, 26f, 0xA87B4F, 1f, 0.08f, 0f)
                drawBox(baseM, 16f, 7f, 0f, 2f, 14f, 26f, 0xA87B4F, 1f, 0.08f, 0f)
                drawBox(baseM, -9f, 5f, -5f, 6f, 6f, 6f, 0xD9534F, 1f, 0.1f, 0f)
                drawBox(baseM, 8f, 5f, -4f, 6.5f, 6.5f, 6.5f, 0x5BC0DE, 1f, 0.1f, 0f)
                drawBox(baseM, 0f, 3.5f, 0f, 14f, 3f, 10f, 0xE2C799, 1f, 0.08f, 0f)
            }
            EntityArchetype.BUILDING_BLOCK -> {
                drawBox(baseM, 0f, 0f, 0f, r.sizeCm.x, r.sizeCm.y, r.sizeCm.z, r.baseColorRgb, 1f, spec, 0f)
                drawBox(baseM, 0f, r.sizeCm.y * 0.52f, 0f, r.sizeCm.x * 0.85f, 1.2f, r.sizeCm.z * 0.85f, r.accentColorRgb, 1f, 0.12f, 0.25f)
            }
            EntityArchetype.VEHICLE_RIG -> {
                val bounce = if (mode == BehaviorMode.DRIVE) sin(ph * 14f) * 0.25f else 0f
                drawBox(baseM, 0f, 1.2f + bounce, 0f, 13f, 4.4f, 21f, r.baseColorRgb, 1f, spec, 0f)
                drawBox(baseM, 0f, 4.6f + bounce, -1f, 8.2f, 3.0f, 10f, r.accentColorRgb, 1f, spec, 0f)
                val wx = floatArrayOf(-6.8f, 6.8f, -6.8f, 6.8f)
                val wz = floatArrayOf(6.8f, 6.8f, -6.8f, -6.8f)
                for (i in 0..3) {
                    Matrix.setIdentityM(childM, 0)
                    Matrix.translateM(childM, 0, wx[i], -1.2f, wz[i])
                    if (mode == BehaviorMode.DRIVE) Matrix.rotateM(childM, 0, (ph * 140f) % 360f, 1f, 0f, 0f)
                    Matrix.rotateM(childM, 0, 90f, 0f, 0f, 1f)
                    Matrix.multiplyMM(workM, 0, baseM, 0, childM, 0)
                    Matrix.scaleM(workM, 0, 4.6f, 2.2f, 4.6f)
                    drawMesh(GlMeshes.cylinder, workM, 0x1A1E24, 1f, 0.12f, 0f)
                }
            }
            EntityArchetype.GIANT_HAND_RIG -> {
                val curl = if (mode == BehaviorMode.GRIP_HAND) 22f + sin(ph * 2.2f) * 20f else 10f + sin(ph * 1.1f) * 5f
                drawBox(baseM, 0f, 0f, 0f, 13.5f, 3.8f, 12.5f, r.baseColorRgb, 1f, spec, 0f)
                drawBox(baseM, 0f, 7f, -12f, 10f, 6.5f, 16f, r.accentColorRgb, 1f, 0.06f, 0f)
                val fx = floatArrayOf(-4.8f, -1.6f, 1.6f, 4.7f)
                for (i in 0..3) {
                    Matrix.setIdentityM(childM, 0)
                    Matrix.translateM(childM, 0, fx[i], -0.4f, 5.2f)
                    Matrix.rotateM(childM, 0, curl + i * 2f, 1f, 0f, 0f)
                    Matrix.multiplyMM(workM, 0, baseM, 0, childM, 0)
                    drawBox(workM, 0f, -2.5f, 0f, 2.2f, 5.4f, 2.2f, r.baseColorRgb, 1f, spec, 0f)
                }
                Matrix.setIdentityM(childM, 0)
                Matrix.translateM(childM, 0, -6.8f, -0.5f, 1.2f)
                Matrix.rotateM(childM, 0, curl * 0.9f, 0f, 0f, 1f)
                Matrix.multiplyMM(workM, 0, baseM, 0, childM, 0)
                drawBox(workM, -1.6f, -1.8f, 0f, 2.8f, 4.0f, 2.4f, r.baseColorRgb, 1f, spec, 0f)
            }
            EntityArchetype.HUMANOID_RIG -> {
                val category = n.rig?.rigCategory ?: RigCategory.HUMANOID
                val sc = (r.sizeCm.y / 10f).coerceIn(0.4f, 4f)
                val isSpeaker = activeDialogue.activeLine?.speakerId == n.id
                val isListener = activeDialogue.activeLine?.listenerId == n.id
                val legSwing = pose?.legSwingDeg ?: when (mode) {
                    BehaviorMode.WALK -> sin(ph * 4.2f) * 24f
                    BehaviorMode.RUN -> sin(ph * 8.4f) * 42f
                    else -> 0f
                }
                val armSwing = pose?.armSwingDeg ?: (legSwing * 0.8f)
                val bodyPitch = (pose?.bodyPitchDeg ?: (if (mode == BehaviorMode.RUN) 16f else 0f)) + (dna?.anticipationPitchDeg ?: 0f)
                val bodyRoll = (pose?.bodyRollDeg ?: 0f) + (dna?.proceduralTiltDeg ?: 0f) + (dna?.followThroughSwayDeg ?: 0f) * 0.25f
                val crouch = (pose?.crouchCm ?: 0f) + (dna?.anticipationCrouchCm ?: 0f)
                val headPitch = (pose?.headPitchDeg ?: 0f) + (if (isListener) activeDialogue.listenerNodDeg + activeDialogue.listenerReactionPitchDeg else 0f)
                val headYaw = pose?.headYawDeg ?: 0f
                val headTilt = pose?.headTiltDeg ?: 0f
                val leftArm = dna?.leftHandIk?.shoulderPitchDeg ?: ((pose?.leftArmRaiseDeg ?: 0f) + armSwing)
                val rightArm = dna?.rightHandIk?.shoulderPitchDeg ?: ((pose?.rightArmRaiseDeg ?: 0f) - armSwing)
                val secSway = (pose?.secondarySwayDeg ?: 0f) + (dna?.secondaryLagDeg ?: 0f) * 0.45f
                val wingFlap = pose?.wingFlapDeg ?: 0f
                val emo = pose?.emotionOutput
                val lipOpen = if (isSpeaker) activeDialogue.speakerMouthOpen else 0f
                val lipWidth = if (isSpeaker) activeDialogue.speakerMouthWidth else 1f

                if (category == RigCategory.QUADRUPED) {
                    drawQuadrupedRig(baseM, sc, r.baseColorRgb, r.accentColorRgb, spec, bodyPitch, legSwing, headPitch, headYaw, secSway, pose, lod, lipOpen, lipWidth)
                } else {
                    val isRobot = category == RigCategory.ROBOT
                    val isCreature = category == RigCategory.CREATURE
                    val torsoW = if (isRobot) 3.4f else if (isCreature) 3.1f else 2.7f
                    val skinRgb = if (isRobot) 0x8EA4B8 else if (isCreature) 0x6A8A7B else 0xC69A7B

                    Matrix.setIdentityM(childM, 0)
                    Matrix.translateM(childM, 0, 0f, (5.0f * sc - crouch).coerceAtLeast(1.8f), 0f)
                    Matrix.rotateM(childM, 0, bodyPitch, 1f, 0f, 0f)
                    Matrix.rotateM(childM, 0, bodyRoll, 0f, 0f, 1f)
                    Matrix.multiplyMM(workM, 0, baseM, 0, childM, 0)

                    // Torso + Armor/Backpack
                    drawBox(workM, 0f, 1.2f * sc, 0f, torsoW * sc, 3.0f * sc, 1.6f * sc, r.baseColorRgb, 1f, if (isRobot) 0.55f else spec, 0f)
                    drawBox(workM, 0f, 1.3f * sc, -1.0f * sc, 1.9f * sc, 2.1f * sc, 0.8f * sc, r.accentColorRgb, 1f, 0.08f, 0f)

                    // Head with Eye Tracking + Emotion Blending + Automatic Lip Sync
                    Matrix.setIdentityM(childM, 0)
                    Matrix.translateM(childM, 0, 0f, 3.45f * sc, 0f)
                    Matrix.rotateM(childM, 0, headYaw, 0f, 1f, 0f)
                    Matrix.rotateM(childM, 0, headPitch, 1f, 0f, 0f)
                    Matrix.rotateM(childM, 0, headTilt, 0f, 0f, 1f)
                    Matrix.multiplyMM(mvpM, 0, workM, 0, childM, 0)
                    val headM = FloatArray(16).also { System.arraycopy(mvpM, 0, it, 0, 16) }

                    if (isRobot) {
                        drawBox(headM, 0f, 0f, 0f, 2.0f * sc, 1.5f * sc, 1.7f * sc, r.baseColorRgb, 1f, 0.6f, 0.05f)
                        drawBox(headM, 0f, 0.95f * sc, -0.2f * sc, 0.16f * sc, 1.2f * sc, 0.16f * sc, 0x22D3EE, 1f, 0.4f, 0.7f)
                    } else {
                        drawSphere(headM, 0f, 0f, 0f, 1.55f * sc, skinRgb, 0.12f)
                        drawBox(headM, 0f, 0.48f * sc, 0f, 1.8f * sc, 0.85f * sc, 1.8f * sc, r.baseColorRgb, 1f, 0.09f, 0f)
                    }

                    // Fine face details gated by Adaptive LOD tier
                    if (lod.drawFineFace) {
                        drawExpressiveFace(headM, sc, isRobot, isCreature, emo, pose?.eyeYawDeg ?: 0f, pose?.eyePitchDeg ?: 0f, pose?.blinkClose01 ?: 0f, lipOpen, lipWidth)
                    }

                    // Secondary cloth / cape / tail gated by Adaptive LOD tier
                    if (lod.drawSecondary && (n.springChain?.enabled == true || isCreature || (n.rig?.bones?.any { it.role == SemanticBoneRole.CLOTH_CHAIN } == true))) {
                        Matrix.setIdentityM(childM, 0)
                        Matrix.translateM(childM, 0, 0f, 2.4f * sc, -1.2f * sc)
                        Matrix.rotateM(childM, 0, 14f + secSway, 1f, 0f, 0f)
                        Matrix.multiplyMM(mvpM, 0, workM, 0, childM, 0)
                        drawBox(mvpM, 0f, -2.0f * sc, -0.2f * sc, (if (isCreature) 0.9f else 2.4f) * sc, 4.0f * sc, 0.28f * sc, r.accentColorRgb, 1f, 0.06f, 0f)
                    }

                    // Wings for Creature or custom rigs containing wing bones
                    val hasWings = isCreature || (n.rig?.bones?.any { it.name.contains("wing", ignoreCase = true) } == true)
                    if (hasWings && lod.drawSecondary) {
                        for (side in intArrayOf(-1, 1)) {
                            Matrix.setIdentityM(childM, 0)
                            Matrix.translateM(childM, 0, side * 1.4f * sc, 2.1f * sc, -0.8f * sc)
                            Matrix.rotateM(childM, 0, side * (22f + wingFlap), 0f, 0f, 1f)
                            Matrix.rotateM(childM, 0, -24f, 0f, side * 1f, 0f)
                            Matrix.multiplyMM(mvpM, 0, workM, 0, childM, 0)
                            drawBox(mvpM, side * 2.2f * sc, 0.2f * sc, -0.2f * sc, 4.2f * sc, 1.6f * sc, 0.25f * sc, 0x7C3AED, 0.92f, 0.14f, 0.15f)
                        }
                    }

                    // Extra arms for Creature rigs
                    if (isCreature && lod.drawSecondary) {
                        drawAngledBox(workM, -2.1f * sc, 0.7f * sc, 0.2f * sc, leftArm * 0.7f - 26f, 0.55f * sc, 2.5f * sc, r.accentColorRgb, spec)
                        drawAngledBox(workM, 2.1f * sc, 0.7f * sc, 0.2f * sc, rightArm * 0.7f - 26f, 0.55f * sc, 2.5f * sc, r.accentColorRgb, spec)
                    }

                    // Primary Arms (driven by 2-Bone IK when active!)
                    drawAngledBox(workM, -(torsoW * 0.5f + 0.35f) * sc, 2.2f * sc, 0f, leftArm, (if (isRobot) 0.9f else 0.72f) * sc, 3.1f * sc, r.baseColorRgb, spec)
                    drawAngledBox(workM, (torsoW * 0.5f + 0.35f) * sc, 2.2f * sc, 0f, rightArm, (if (isRobot) 0.9f else 0.72f) * sc, 3.1f * sc, r.baseColorRgb, spec)
                    // Legs
                    drawAngledBox(workM, -0.82f * sc, -0.3f * sc, 0f, -legSwing, (if (isRobot) 1.1f else 0.92f) * sc, 4.6f * sc, r.baseColorRgb, spec)
                    drawAngledBox(workM, 0.82f * sc, -0.3f * sc, 0f, legSwing, (if (isRobot) 1.1f else 0.92f) * sc, 4.6f * sc, r.baseColorRgb, spec)
                }
            }
            else -> {
                val mesh = when (r.primitive) {
                    PrimitiveShape.SPHERE -> GlMeshes.sphere
                    PrimitiveShape.CYLINDER -> GlMeshes.cylinder
                    PrimitiveShape.CUBE -> GlMeshes.cube
                }
                System.arraycopy(baseM, 0, workM, 0, 16)
                Matrix.scaleM(workM, 0, r.sizeCm.x, r.sizeCm.y, r.sizeCm.z)
                drawMesh(mesh, workM, r.baseColorRgb, 1f, spec, m.emissive)
            }
        }
    }

    private fun drawExpressiveFace(
        headM: FloatArray,
        sc: Float,
        isRobot: Boolean,
        isCreature: Boolean,
        emo: EmotionPoseOutput?,
        eyeYawDeg: Float,
        eyePitchDeg: Float,
        blinkClose01: Float,
        lipOpen01: Float,
        lipWidthScale: Float,
    ) {
        val eyeOpen = ((emo?.eyeWide ?: 1f) * (1f - blinkClose01 * 0.92f)).coerceIn(0.08f, 1.35f)
        val browY = 0.24f * sc + (emo?.browLift ?: 0f) * 0.14f * sc
        val browTilt = (emo?.browTiltInner ?: 0f) * 20f
        val pupilOffX = (eyeYawDeg / 35f).coerceIn(-1f, 1f) * 0.08f * sc
        val pupilOffY = -(eyePitchDeg / 25f).coerceIn(-1f, 1f) * 0.05f * sc
        val combinedOpen = maxOf(emo?.mouthOpen ?: 0f, lipOpen01)
        val mouthH = (0.06f + combinedOpen * 0.22f) * sc
        val mouthW = (0.42f * lipWidthScale.coerceIn(0.65f, 1.35f)) * sc
        val mouthY = -0.32f * sc + (emo?.mouthCurve ?: 0f) * 0.05f * sc
        val eyeZ = if (isRobot) 0.90f * sc else 0.72f * sc

        for (side in intArrayOf(-1, 1)) {
            val ex = side * 0.30f * sc
            val eyeCol = if (isRobot) 0x22D3EE else 0xF8FAFC
            drawBox(headM, ex, 0.04f * sc, eyeZ, 0.24f * sc, 0.16f * sc * eyeOpen, 0.10f * sc, eyeCol, 1f, 0.25f, if (isRobot) 0.85f else 0.1f)
            if (eyeOpen > 0.22f) {
                drawBox(headM, ex + pupilOffX, 0.04f * sc + pupilOffY, eyeZ + 0.05f * sc, 0.11f * sc, 0.11f * sc * eyeOpen, 0.06f * sc, 0x0F172A, 1f, 0.4f, 0f)
            }
            // Brows
            val browM = FloatArray(16)
            Matrix.translateM(browM, 0, headM, 0, ex, browY, eyeZ + 0.02f * sc)
            Matrix.rotateM(browM, 0, side * browTilt, 0f, 0f, 1f)
            drawBox(browM, 0f, 0f, 0f, 0.30f * sc, 0.06f * sc, 0.07f * sc, 0x1E293B, 1f, 0.08f, 0f)
        }
        if (isCreature) {
            drawBox(headM, 0f, 0.36f * sc, eyeZ, 0.22f * sc, 0.16f * sc * eyeOpen, 0.10f * sc, 0xFDE047, 1f, 0.3f, 0.7f)
        }
        // Mouth driven by Emotion Blending + Automatic Lip Sync Visemes!
        drawBox(headM, 0f, mouthY, eyeZ - 0.02f * sc, mouthW, mouthH, 0.07f * sc, if (lipOpen01 > 0.15f) 0x7C2D12 else 0x3B1D1E, 1f, 0.06f, 0f)
    }

    private fun drawQuadrupedRig(
        baseM: FloatArray,
        sc: Float,
        baseRgb: Int,
        accentRgb: Int,
        spec: Float,
        bodyPitch: Float,
        legSwing: Float,
        headPitch: Float,
        headYaw: Float,
        tailSway: Float,
        pose: ResolvedPose?,
        lod: LodTier,
        lipOpen01: Float,
        lipWidthScale: Float,
    ) {
        Matrix.setIdentityM(childM, 0)
        Matrix.translateM(childM, 0, 0f, 4.0f * sc, 0f)
        Matrix.rotateM(childM, 0, bodyPitch * 0.6f, 1f, 0f, 0f)
        Matrix.multiplyMM(workM, 0, baseM, 0, childM, 0)

        drawBox(workM, 0f, 0f, 0f, 3.0f * sc, 2.2f * sc, 6.2f * sc, baseRgb, 1f, spec, 0f)
        // Head
        Matrix.setIdentityM(childM, 0)
        Matrix.translateM(childM, 0, 0f, 1.5f * sc, 3.7f * sc)
        Matrix.rotateM(childM, 0, headYaw, 0f, 1f, 0f)
        Matrix.rotateM(childM, 0, headPitch, 1f, 0f, 0f)
        Matrix.multiplyMM(mvpM, 0, workM, 0, childM, 0)
        val hm = FloatArray(16).also { System.arraycopy(mvpM, 0, it, 0, 16) }
        drawBox(hm, 0f, 0f, 0.4f * sc, 2.0f * sc, 1.7f * sc, 2.5f * sc, accentRgb, 1f, spec, 0f)
        if (lod.drawFineFace) {
            drawExpressiveFace(hm, sc * 0.85f, false, false, pose?.emotionOutput, pose?.eyeYawDeg ?: 0f, pose?.eyePitchDeg ?: 0f, pose?.blinkClose01 ?: 0f, lipOpen01, lipWidthScale)
        }
        // Tail
        if (lod.drawSecondary) {
            Matrix.setIdentityM(childM, 0)
            Matrix.translateM(childM, 0, 0f, 0.6f * sc, -3.2f * sc)
            Matrix.rotateM(childM, 0, tailSway * 1.4f, 0f, 1f, 0f)
            Matrix.multiplyMM(mvpM, 0, workM, 0, childM, 0)
            drawBox(mvpM, 0f, 0.3f * sc, -1.6f * sc, 0.65f * sc, 0.65f * sc, 3.2f * sc, accentRgb, 1f, spec, 0f)
        }
        // 4 legs (diagonal trot gait)
        drawAngledBox(workM, -1.2f * sc, -0.6f * sc, 2.1f * sc, legSwing, 0.72f * sc, 3.5f * sc, baseRgb, spec)
        drawAngledBox(workM, 1.2f * sc, -0.6f * sc, 2.1f * sc, -legSwing, 0.72f * sc, 3.5f * sc, baseRgb, spec)
        drawAngledBox(workM, -1.2f * sc, -0.6f * sc, -2.1f * sc, -legSwing, 0.72f * sc, 3.5f * sc, baseRgb, spec)
        drawAngledBox(workM, 1.2f * sc, -0.6f * sc, -2.1f * sc, legSwing, 0.72f * sc, 3.5f * sc, baseRgb, spec)
    }

    private fun drawXraySkeleton(en: EvaluatedWorldNode, pose: ResolvedPose?, dna: MotionDnaEvalOutput?, lod: LodTier) {
        val wp = en.worldPos
        val h = en.node.render.sizeCm.y.coerceAtLeast(6f)
        val col = if (en.node.id == selectedEntityId) 0xFFD166 else 0x22D3EE
        val boneCount = en.node.rig?.boneCount ?: 0
        when (en.node.render.archetype) {
            EntityArchetype.HUMANOID_RIG -> {
                if (lod.drawFullBones) {
                    drawSegment(wp.x, wp.y + 4.8f, wp.z, wp.x, wp.y + h, wp.z, 0.25f, col, 0.95f, 1f)
                    drawSegment(wp.x - 1.9f, wp.y + h * 0.72f, wp.z, wp.x + 1.9f, wp.y + h * 0.72f, wp.z, 0.22f, col, 0.95f, 1f)
                    drawSegment(wp.x - 0.8f, wp.y + 0.2f, wp.z, wp.x - 0.8f, wp.y + 4.8f, wp.z, 0.22f, 0xFF5C67, 0.9f, 1f)
                    drawSegment(wp.x + 0.8f, wp.y + 0.2f, wp.z, wp.x + 0.8f, wp.y + 4.8f, wp.z, 0.22f, 0x38BDF8, 0.9f, 1f)
                    // Custom added bone marker nodes (purple glow)
                    val customCount = en.node.rig?.bones?.count { it.isCustomAdded } ?: 0
                    for (i in 0 until customCount.coerceAtMost(6)) {
                        val ang = i * 1.1f
                        drawSphereAt(wp.x + cos(ang) * 2.1f, wp.y + h * 0.65f - i * 0.35f, wp.z - 1.6f, 0.55f, 0xA855F7, 0.95f)
                    }
                }
                // LOD Tier indicator dot above head
                val lodCol = when (lod) {
                    LodTier.LOD0 -> 0x10B981
                    LodTier.LOD1 -> 0xFBBF24
                    LodTier.LOD2 -> 0xEF4444
                }
                if (boneCount >= 20 || lodSettings.enabled) {
                    drawSphereAt(wp.x, wp.y + h + 0.95f, wp.z, 0.45f, lodCol, 0.95f)
                }
                // Eye Tracking Gaze Ray
                pose?.gazeWorldTarget?.let { gt ->
                    val ey = wp.y + h * 0.84f
                    val dx = gt.x - wp.x; val dy = gt.y - ey; val dz = gt.z - wp.z
                    val len = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.1f)
                    val clamp = 18f / len.coerceAtLeast(18f)
                    val tx = wp.x + dx * clamp
                    val ty = ey + dy * clamp
                    val tz = wp.z + dz * clamp
                    drawSegment(wp.x, ey, wp.z, tx, ty, tz, 0.14f, 0x22D3EE, 0.88f, 1f)
                    drawSphereAt(tx, ty, tz, 0.62f, 0xFFB000, 0.92f)
                }
                // 2-Bone IK Target Ray (emerald when reachable, amber when clamped)
                dna?.rightHandIk?.let { ik ->
                    val sy = wp.y + h * 0.72f
                    val ikCol = if (ik.reachable) 0x10B981 else 0xF59E0B
                    drawSegment(wp.x + 1.6f, sy, wp.z, ik.worldTarget.x, ik.worldTarget.y, ik.worldTarget.z, 0.16f, ikCol, 0.92f, 1f)
                    drawSphereAt(ik.worldTarget.x, ik.worldTarget.y, ik.worldTarget.z, 0.72f, ikCol, 0.95f)
                }
            }
            else -> {
                drawSphereAt(wp.x, wp.y + 2f, wp.z, 1.3f, col, 0.85f)
            }
        }
    }

    private fun drawAngledBox(parent: FloatArray, ox: Float, oy: Float, oz: Float, pitchDeg: Float, thick: Float, len: Float, rgb: Int, spec: Float) {
        Matrix.setIdentityM(childM, 0)
        Matrix.translateM(childM, 0, ox, oy, oz)
        Matrix.rotateM(childM, 0, pitchDeg, 1f, 0f, 0f)
        Matrix.multiplyMM(mvpM, 0, parent, 0, childM, 0)
        drawBox(mvpM, 0f, -len * 0.5f, 0f, thick, len, thick, rgb, 1f, spec, 0f)
    }

    private fun drawBox(parent: FloatArray, lx: Float, ly: Float, lz: Float, sx: Float, sy: Float, sz: Float, rgb: Int, alpha: Float, spec: Float, emissive: Float) {
        val m = FloatArray(16)
        Matrix.translateM(m, 0, parent, 0, lx, ly, lz)
        Matrix.scaleM(m, 0, sx, sy, sz)
        drawMesh(GlMeshes.cube, m, rgb, alpha, spec, emissive)
    }

    private fun drawSphere(parent: FloatArray, lx: Float, ly: Float, lz: Float, d: Float, rgb: Int, spec: Float) {
        val m = FloatArray(16)
        Matrix.translateM(m, 0, parent, 0, lx, ly, lz)
        Matrix.scaleM(m, 0, d, d, d)
        drawMesh(GlMeshes.sphere, m, rgb, 1f, spec, 0f)
    }

    private fun drawSphereAt(x: Float, y: Float, z: Float, d: Float, rgb: Int, alpha: Float) {
        Matrix.setIdentityM(workM, 0)
        Matrix.translateM(workM, 0, x, y, z)
        Matrix.scaleM(workM, 0, d, d, d)
        drawMesh(GlMeshes.sphere, workM, rgb, alpha, 0f, 1f)
    }

    private fun drawSegment(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, thick: Float, rgb: Int, alpha: Float, emissive: Float) {
        val dx = x1 - x0; val dy = y1 - y0; val dz = z1 - z0
        val len = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.05f)
        val yaw = Math.toDegrees(kotlin.math.atan2(dx.toDouble(), dz.toDouble())).toFloat()
        val horiz = sqrt(dx * dx + dz * dz)
        val pitch = -Math.toDegrees(kotlin.math.atan2(dy.toDouble(), horiz.toDouble())).toFloat()
        Matrix.setIdentityM(workM, 0)
        Matrix.translateM(workM, 0, (x0 + x1) * 0.5f, (y0 + y1) * 0.5f, (z0 + z1) * 0.5f)
        Matrix.rotateM(workM, 0, yaw, 0f, 1f, 0f)
        Matrix.rotateM(workM, 0, pitch, 1f, 0f, 0f)
        Matrix.scaleM(workM, 0, thick, thick, len)
        drawMesh(GlMeshes.cube, workM, rgb, alpha, 0f, emissive)
    }

    private fun drawMesh(mesh: GlMesh, model: FloatArray, rgb: Int, alpha: Float, spec: Float, emissive: Float) {
        Matrix.multiplyMM(mvpM, 0, vpM, 0, model, 0)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvpM, 0)
        GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
        GLES20.glUniform4f(
            uColor,
            ((rgb shr 16) and 0xFF) / 255f,
            ((rgb shr 8) and 0xFF) / 255f,
            (rgb and 0xFF) / 255f,
            alpha,
        )
        GLES20.glUniform1f(uSpec, spec)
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

    private fun compile(type: Int, src: String): Int = GLES20.glCreateShader(type).also {
        GLES20.glShaderSource(it, src)
        GLES20.glCompileShader(it)
    }
}
