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
        val t = (System.nanoTime() - startNs) / 1_000_000_000f
        timeSec = t

        GLES20.glClearColor(0.04f, 0.05f, 0.07f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)

        val aspect = viewW.toFloat() / viewH.toFloat()
        Matrix.perspectiveM(projM, 0, 44f, aspect, 1.0f, 900f)

        val yRad = orbitYawDeg * PI.toFloat() / 180f
        val pRad = orbitPitchDeg.coerceIn(6f, 84f) * PI.toFloat() / 180f
        val cx = targetPos.x + cos(pRad) * sin(yRad) * orbitDistCm
        val cy = (targetPos.y + sin(pRad) * orbitDistCm).coerceAtLeast(3f)
        val cz = targetPos.z + cos(pRad) * cos(yRad) * orbitDistCm
        Matrix.setLookAtM(viewM, 0, cx, cy, cz, targetPos.x, targetPos.y, targetPos.z, 0f, 1f, 0f)
        Matrix.multiplyMM(vpM, 0, projM, 0, viewM, 0)

        GLES20.glUniform3f(uLightDir, 0.65f, 0.78f, 0.42f)
        GLES20.glUniform3f(uCamPos, cx, cy, cz)

        // Subtle cm grid floor
        drawWorldGrid()

        val nodes = evaluatedNodes
        val posById = nodes.associate { it.node.id to it.worldPos }

        // 1. Opaque entity rendering
        for (en in nodes) {
            if (!en.effectiveVisible) continue
            val isSel = en.node.id == selectedEntityId
            drawEntity(en, t, isSel)
        }

        // 2. Optional X-Ray Hierarchy Links, Joint Bones & Physics Bounds overlay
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
                    drawXraySkeleton(en, t)
                }
                if (showBoundsOverlay && en.node.physics?.enabled == true) {
                    val b = en.node.physics.boundsHalfCm
                    drawBox(en.worldMatrix, 0f, b.y, 0f, b.x * 2f, b.y * 2f, b.z * 2f, 0x10B981, 0.14f, 0f, 0.9f)
                }
            }
            GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        }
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

    private fun drawEntity(en: EvaluatedWorldNode, t: Float, selected: Boolean) {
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

        // Apply live procedural offset for Jump / Fly
        val baseM = FloatArray(16)
        System.arraycopy(en.worldMatrix, 0, baseM, 0, 16)
        val hopY = when (mode) {
            BehaviorMode.JUMP -> abs(sin(ph * 3.2f)) * 5.2f
            BehaviorMode.FLY -> 9f + sin(ph * 1.8f) * 3.5f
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
                val sc = (r.sizeCm.y / 10f).coerceIn(0.4f, 4f)
                val swing = when (mode) {
                    BehaviorMode.WALK -> sin(ph * 4.2f) * 24f
                    BehaviorMode.RUN -> sin(ph * 8.4f) * 42f
                    else -> 0f
                }
                val nod = when (mode) {
                    BehaviorMode.SPEAK -> sin(ph * 6.5f) * 10f
                    BehaviorMode.EXPRESS -> -28f + sin(ph * 1.4f) * 8f
                    else -> sin(ph * 1.8f) * 2f
                }
                val reach = if (mode == BehaviorMode.INTERACT || mode == BehaviorMode.COMBAT) -62f else swing * 0.8f
                val bodyPitch = if (mode == BehaviorMode.RUN) 16f else if (mode == BehaviorMode.INTERACT) 12f else 0f

                Matrix.setIdentityM(childM, 0)
                Matrix.translateM(childM, 0, 0f, 5.0f * sc, 0f)
                Matrix.rotateM(childM, 0, bodyPitch, 1f, 0f, 0f)
                Matrix.multiplyMM(workM, 0, baseM, 0, childM, 0)

                drawBox(workM, 0f, 1.2f * sc, 0f, 2.7f * sc, 3.0f * sc, 1.6f * sc, r.baseColorRgb, 1f, spec, 0f)
                drawBox(workM, 0f, 1.3f * sc, -1.0f * sc, 1.9f * sc, 2.1f * sc, 0.8f * sc, r.accentColorRgb, 1f, 0.08f, 0f)

                // Head
                Matrix.setIdentityM(childM, 0)
                Matrix.translateM(childM, 0, 0f, 3.4f * sc, 0f)
                Matrix.rotateM(childM, 0, nod, 1f, 0f, 0f)
                Matrix.multiplyMM(mvpM, 0, workM, 0, childM, 0)
                drawSphere(mvpM, 0f, 0f, 0f, 1.55f * sc, 0xC69A7B, 0.12f)
                drawBox(mvpM, 0f, 0.45f * sc, 0f, 1.8f * sc, 0.85f * sc, 1.8f * sc, r.baseColorRgb, 1f, 0.09f, 0f)

                // Secondary spring cloth chain (if enabled!)
                if (n.springChain?.enabled == true) {
                    val sway = sin(ph * 3.1f) * (8f + if (mode == BehaviorMode.RUN) 24f else 6f) * n.springChain.windWeight
                    Matrix.setIdentityM(childM, 0)
                    Matrix.translateM(childM, 0, 0f, 2.5f * sc, -1.2f * sc)
                    Matrix.rotateM(childM, 0, 14f + sway, 1f, 0f, 0f)
                    Matrix.multiplyMM(mvpM, 0, workM, 0, childM, 0)
                    drawBox(mvpM, 0f, -2.1f * sc, -0.2f * sc, 2.4f * sc, 4.2f * sc, 0.25f * sc, r.accentColorRgb, 1f, 0.06f, 0f)
                }

                // Arms
                drawAngledBox(workM, -1.7f * sc, 2.2f * sc, 0f, reach, 0.72f * sc, 3.1f * sc, r.baseColorRgb, spec)
                drawAngledBox(workM, 1.7f * sc, 2.2f * sc, 0f, -swing * 0.8f - (if (mode == BehaviorMode.USE_TOOL || mode == BehaviorMode.COMBAT) 54f else 0f), 0.72f * sc, 3.1f * sc, r.baseColorRgb, spec)
                // Legs
                drawAngledBox(workM, -0.75f * sc, -0.3f * sc, 0f, -swing, 0.92f * sc, 4.6f * sc, r.baseColorRgb, spec)
                drawAngledBox(workM, 0.75f * sc, -0.3f * sc, 0f, swing, 0.92f * sc, 4.6f * sc, r.baseColorRgb, spec)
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

    private fun drawXraySkeleton(en: EvaluatedWorldNode, t: Float) {
        val wp = en.worldPos
        val h = en.node.render.sizeCm.y.coerceAtLeast(6f)
        val col = if (en.node.id == selectedEntityId) 0xFFD166 else 0x22D3EE
        when (en.node.render.archetype) {
            EntityArchetype.HUMANOID_RIG -> {
                drawSegment(wp.x, wp.y + 4.8f, wp.z, wp.x, wp.y + h, wp.z, 0.25f, col, 0.95f, 1f)
                drawSegment(wp.x - 1.7f, wp.y + h * 0.72f, wp.z, wp.x + 1.7f, wp.y + h * 0.72f, wp.z, 0.22f, col, 0.95f, 1f)
                drawSegment(wp.x - 0.8f, wp.y + 0.2f, wp.z, wp.x - 0.8f, wp.y + 4.8f, wp.z, 0.22f, 0xFF5C67, 0.9f, 1f)
                drawSegment(wp.x + 0.8f, wp.y + 0.2f, wp.z, wp.x + 0.8f, wp.y + 4.8f, wp.z, 0.22f, 0x38BDF8, 0.9f, 1f)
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
