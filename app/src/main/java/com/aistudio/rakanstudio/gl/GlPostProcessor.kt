package com.aistudio.rakanstudio.gl

import android.opengl.GLES20
import com.aistudio.rakanstudio.data.model.ColorGradeSettings
import com.aistudio.rakanstudio.data.model.PostProcessSettings
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Lightweight, mobile-first OpenGL ES 2.0 Post-Processing pipeline:
 *  1. Offscreen scene color FBO + 16-bit depth renderbuffer (zero extensions required).
 *  2. Quarter-resolution Bright-Extract + separable 5-tap Gaussian Bloom.
 *  3. Composite pass: Depth-of-Field blur centered on projected focus actor,
 *     additive Bloom, ACES Filmic Tone Mapping, Color Grading (LUT, exposure, contrast,
 *     saturation, temperature, tint), Vignette, and subtle animated Film Grain.
 *
 * Automatically falls back to direct rendering if the GPU refuses FBO allocation.
 */
class GlPostProcessor {

    private var sceneFbo = 0
    private var sceneTex = 0
    private var sceneDepthRb = 0

    private var bloomFboA = 0
    private var bloomTexA = 0
    private var bloomFboB = 0
    private var bloomTexB = 0

    private var curW = 0
    private var curH = 0
    private var bloomW = 0
    private var bloomH = 0
    private var ready = false

    private var brightProg = 0
    private var blurProg = 0
    private var compProg = 0

    private var bPos = 0; private var bUv = 0; private var bTex = 0; private var bThresh = 0
    private var gPos = 0; private var gUv = 0; private var gTex = 0; private var gDir = 0
    private var cPos = 0; private var cUv = 0
    private var cSceneTex = 0; private var cBloomTex = 0
    private var cTexelSize = 0
    private var cBloomStrength = 0
    private var cDofEnabled = 0; private var cDofBlurRadius = 0; private var cFocusUv = 0
    private var cExposure = 0; private var cContrast = 0; private var cSaturation = 0
    private var cTemp = 0; private var cTint = 0; private var cLutMode = 0
    private var cVignette = 0; private var cGrain = 0; private var cTime = 0
    private var cUseAces = 0
    private var cSunUv = 0; private var cSunColor = 0; private var cSunVis = 0
    private var cGodRayStrength = 0; private var cGlareStrength = 0; private var cAspect = 0

    private val quadBuf: FloatBuffer = ByteBuffer
        .allocateDirect(4 * 4 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            // x, y, u, v (TRIANGLE_STRIP)
            put(
                floatArrayOf(
                    -1f, -1f, 0f, 0f,
                    1f, -1f, 1f, 0f,
                    -1f, 1f, 0f, 1f,
                    1f, 1f, 1f, 1f,
                ),
            )
            position(0)
        }

    fun initShaders() {
        val quadVs = """
            attribute vec2 aPos;
            attribute vec2 aUv;
            varying vec2 vUv;
            void main() {
                vUv = aUv;
                gl_Position = vec4(aPos, 0.0, 1.0);
            }
        """.trimIndent()

        val brightFs = """
            precision mediump float;
            uniform sampler2D uTex;
            uniform float uThreshold;
            varying vec2 vUv;
            void main() {
                vec3 c = texture2D(uTex, vUv).rgb;
                float luma = dot(c, vec3(0.2126, 0.7152, 0.0722));
                float soft = clamp((luma - (uThreshold - 0.18)) / 0.36, 0.0, 1.0);
                float contrib = max(luma - uThreshold, 0.0) + soft * soft * 0.12;
                float weight = luma > 0.001 ? clamp(contrib / luma, 0.0, 1.0) : 0.0;
                gl_FragColor = vec4(c * weight, 1.0);
            }
        """.trimIndent()

        val blurFs = """
            precision mediump float;
            uniform sampler2D uTex;
            uniform vec2 uDir;
            varying vec2 vUv;
            void main() {
                vec3 sum = texture2D(uTex, vUv).rgb * 0.227027;
                sum += texture2D(uTex, vUv + uDir * 1.384615).rgb * 0.316216;
                sum += texture2D(uTex, vUv - uDir * 1.384615).rgb * 0.316216;
                sum += texture2D(uTex, vUv + uDir * 3.230769).rgb * 0.070270;
                sum += texture2D(uTex, vUv - uDir * 3.230769).rgb * 0.070270;
                gl_FragColor = vec4(sum, 1.0);
            }
        """.trimIndent()

        val compFs = """
            precision mediump float;
            uniform sampler2D uSceneTex;
            uniform sampler2D uBloomTex;
            uniform vec2 uTexelSize;
            uniform float uBloomStrength;
            uniform float uDofEnabled;
            uniform float uDofBlurRadius;
            uniform vec2 uFocusUv;
            uniform float uExposure;
            uniform float uContrast;
            uniform float uSaturation;
            uniform float uTemp;
            uniform float uTint;
            uniform int uLutMode;
            uniform float uVignette;
            uniform float uGrain;
            uniform float uTime;
            uniform float uUseAces;
            uniform vec2 uSunUv;
            uniform vec3 uSunColor;
            uniform float uSunVis;
            uniform float uGodRayStrength;
            uniform float uGlareStrength;
            uniform float uAspect;
            varying vec2 vUv;

            vec3 acesFilm(vec3 x) {
                float a = 2.51;
                float b = 0.03;
                float c = 2.43;
                float d = 0.59;
                float e = 0.14;
                return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
            }

            float rand(vec2 co) {
                return fract(sin(dot(co, vec2(12.9898, 78.233)) + uTime * 3.7) * 43758.5453);
            }

            void main() {
                vec3 col = texture2D(uSceneTex, vUv).rgb;

                // Lightweight cinematic Depth-of-Field blur focused on projected actor UV
                if (uDofEnabled > 0.5 && uDofBlurRadius > 0.01) {
                    vec2 diff = (vUv - uFocusUv) * vec2(1.0, 1.28);
                    float coc = smoothstep(0.18, 0.78, length(diff));
                    vec2 r = uTexelSize * (uDofBlurRadius * coc);
                    if (coc > 0.02) {
                        vec3 blurCol = col * 0.24;
                        blurCol += texture2D(uSceneTex, vUv + vec2(r.x, 0.0)).rgb * 0.13;
                        blurCol += texture2D(uSceneTex, vUv - vec2(r.x, 0.0)).rgb * 0.13;
                        blurCol += texture2D(uSceneTex, vUv + vec2(0.0, r.y)).rgb * 0.13;
                        blurCol += texture2D(uSceneTex, vUv - vec2(0.0, r.y)).rgb * 0.13;
                        blurCol += texture2D(uSceneTex, vUv + vec2(r.x, r.y) * 0.7).rgb * 0.06;
                        blurCol += texture2D(uSceneTex, vUv + vec2(-r.x, r.y) * 0.7).rgb * 0.06;
                        blurCol += texture2D(uSceneTex, vUv + vec2(r.x, -r.y) * 0.7).rgb * 0.06;
                        blurCol += texture2D(uSceneTex, vUv + vec2(-r.x, -r.y) * 0.7).rgb * 0.06;
                        col = mix(col, blurCol, clamp(coc * 0.92, 0.0, 0.92));
                    }
                }

                // Additive mobile Bloom
                if (uBloomStrength > 0.005) {
                    vec3 bloom = texture2D(uBloomTex, vUv).rgb;
                    col += bloom * uBloomStrength;
                }

                // Screen-space Radial Volumetric God Rays (6-tap lightweight march toward sun/key light)
                if (uSunVis > 0.01 && (uGodRayStrength > 0.005 || uGlareStrength > 0.005)) {
                    vec2 toSun = uSunUv - vUv;
                    vec2 asp = vec2(uAspect, 1.0);
                    float sunDist = length(toSun * asp);

                    if (uGodRayStrength > 0.005) {
                        vec2 deltaUv = toSun * (0.62 / 6.0);
                        vec2 sampleUv = vUv;
                        float decay = 1.0;
                        float rayAccum = 0.0;
                        for (int i = 0; i < 6; i++) {
                            sampleUv += deltaUv;
                            vec2 clamped = clamp(sampleUv, vec2(0.001), vec2(0.999));
                            vec3 sCol = texture2D(uSceneTex, clamped).rgb;
                            float sLum = dot(sCol, vec3(0.2126, 0.7152, 0.0722));
                            rayAccum += smoothstep(0.32, 0.98, sLum) * decay;
                            decay *= 0.80;
                        }
                        float radialMask = exp(-sunDist * 1.15);
                        col += uSunColor * (rayAccum * 0.145 * radialMask * uGodRayStrength * uSunVis);
                    }

                    // Interactive Sun Glare: soft corona halo + core glow + anamorphic horizontal streak + subtle ghosts
                    if (uGlareStrength > 0.005) {
                        float core = exp(-sunDist * sunDist * 68.0) * 0.85;
                        float halo = exp(-sunDist * 3.1) * 0.34;
                        float anamorphicX = exp(-abs(toSun.x) * 2.2) * exp(-abs(toSun.y) * 24.0) * 0.42;
                        float anamorphicThin = exp(-abs(toSun.x) * 1.15) * exp(-abs(toSun.y) * 62.0) * 0.28;

                        // Two delicate mirrored chromatic ghost rings opposite the sun across frame center
                        vec2 ghostAxis = vec2(0.5) - uSunUv;
                        vec2 g1Pos = uSunUv + ghostAxis * 1.28;
                        vec2 g2Pos = uSunUv + ghostAxis * 1.72;
                        float dG1 = length((vUv - g1Pos) * asp);
                        float dG2 = length((vUv - g2Pos) * asp);
                        float ghost1 = smoothstep(0.095, 0.055, dG1) * smoothstep(0.025, 0.055, dG1) * 0.24;
                        float ghost2 = exp(-dG2 * dG2 * 95.0) * 0.22;

                        vec3 glareCol = uSunColor * (core + halo + anamorphicX)
                            + mix(uSunColor, vec3(0.42, 0.84, 1.0), 0.45) * anamorphicThin
                            + mix(uSunColor, vec3(0.35, 0.88, 1.0), 0.55) * ghost1
                            + mix(uSunColor, vec3(1.0, 0.65, 0.30), 0.35) * ghost2;
                        col += glareCol * (uGlareStrength * uSunVis);
                    }
                }

                // Exposure
                col *= pow(2.0, uExposure);

                // Temperature & Tint
                col.r += uTemp * 0.11;
                col.b -= uTemp * 0.11;
                col.g -= uTint * 0.08;
                col.r += uTint * 0.04;
                col.b += uTint * 0.04;

                // ACES Filmic Tone Mapping
                if (uUseAces > 0.5) {
                    col = acesFilm(max(col, vec3(0.0)));
                } else {
                    col = clamp(col, 0.0, 1.0);
                }

                // Contrast around mid-gray
                col = clamp((col - 0.5) * (1.0 + uContrast) + 0.5, 0.0, 1.0);

                // Saturation
                float lum = dot(col, vec3(0.2126, 0.7152, 0.0722));
                col = clamp(mix(vec3(lum), col, uSaturation), 0.0, 1.0);

                // Curated LUT color curves
                if (uLutMode == 1) {
                    // cinematic teal & amber
                    col = mix(col * vec3(0.86, 0.96, 1.08), col * vec3(1.10, 1.02, 0.90), smoothstep(0.22, 0.78, lum));
                } else if (uLutMode == 2) {
                    // warm golden
                    col *= vec3(1.08, 1.01, 0.88);
                } else if (uLutMode == 3) {
                    // cold arctic
                    col *= vec3(0.88, 0.97, 1.12);
                } else if (uLutMode == 4) {
                    // night blue-cyan
                    col *= vec3(0.82, 0.90, 1.14);
                    col = pow(max(col, vec3(0.0)), vec3(1.08));
                } else if (uLutMode == 5) {
                    // high contrast punch
                    col = smoothstep(0.04, 0.96, col);
                }

                // Vignette
                if (uVignette > 0.005) {
                    vec2 vc = vUv - 0.5;
                    float vig = 1.0 - smoothstep(0.32, 0.84, length(vc) * 1.12) * uVignette;
                    col *= vig;
                }

                // Subtle animated film grain
                if (uGrain > 0.002) {
                    float n = (rand(vUv * 512.0) - 0.5) * uGrain;
                    col = clamp(col + vec3(n), 0.0, 1.0);
                }

                gl_FragColor = vec4(col, 1.0);
            }
        """.trimIndent()

        brightProg = linkProgram(compileShader(GLES20.GL_VERTEX_SHADER, quadVs), compileShader(GLES20.GL_FRAGMENT_SHADER, brightFs))
        blurProg = linkProgram(compileShader(GLES20.GL_VERTEX_SHADER, quadVs), compileShader(GLES20.GL_FRAGMENT_SHADER, blurFs))
        compProg = linkProgram(compileShader(GLES20.GL_VERTEX_SHADER, quadVs), compileShader(GLES20.GL_FRAGMENT_SHADER, compFs))

        bPos = GLES20.glGetAttribLocation(brightProg, "aPos")
        bUv = GLES20.glGetAttribLocation(brightProg, "aUv")
        bTex = GLES20.glGetUniformLocation(brightProg, "uTex")
        bThresh = GLES20.glGetUniformLocation(brightProg, "uThreshold")

        gPos = GLES20.glGetAttribLocation(blurProg, "aPos")
        gUv = GLES20.glGetAttribLocation(blurProg, "aUv")
        gTex = GLES20.glGetUniformLocation(blurProg, "uTex")
        gDir = GLES20.glGetUniformLocation(blurProg, "uDir")

        cPos = GLES20.glGetAttribLocation(compProg, "aPos")
        cUv = GLES20.glGetAttribLocation(compProg, "aUv")
        cSceneTex = GLES20.glGetUniformLocation(compProg, "uSceneTex")
        cBloomTex = GLES20.glGetUniformLocation(compProg, "uBloomTex")
        cTexelSize = GLES20.glGetUniformLocation(compProg, "uTexelSize")
        cBloomStrength = GLES20.glGetUniformLocation(compProg, "uBloomStrength")
        cDofEnabled = GLES20.glGetUniformLocation(compProg, "uDofEnabled")
        cDofBlurRadius = GLES20.glGetUniformLocation(compProg, "uDofBlurRadius")
        cFocusUv = GLES20.glGetUniformLocation(compProg, "uFocusUv")
        cExposure = GLES20.glGetUniformLocation(compProg, "uExposure")
        cContrast = GLES20.glGetUniformLocation(compProg, "uContrast")
        cSaturation = GLES20.glGetUniformLocation(compProg, "uSaturation")
        cTemp = GLES20.glGetUniformLocation(compProg, "uTemp")
        cTint = GLES20.glGetUniformLocation(compProg, "uTint")
        cLutMode = GLES20.glGetUniformLocation(compProg, "uLutMode")
        cVignette = GLES20.glGetUniformLocation(compProg, "uVignette")
        cGrain = GLES20.glGetUniformLocation(compProg, "uGrain")
        cTime = GLES20.glGetUniformLocation(compProg, "uTime")
        cUseAces = GLES20.glGetUniformLocation(compProg, "uUseAces")
        cSunUv = GLES20.glGetUniformLocation(compProg, "uSunUv")
        cSunColor = GLES20.glGetUniformLocation(compProg, "uSunColor")
        cSunVis = GLES20.glGetUniformLocation(compProg, "uSunVis")
        cGodRayStrength = GLES20.glGetUniformLocation(compProg, "uGodRayStrength")
        cGlareStrength = GLES20.glGetUniformLocation(compProg, "uGlareStrength")
        cAspect = GLES20.glGetUniformLocation(compProg, "uAspect")
    }

    fun ensureSize(width: Int, height: Int): Boolean {
        if (width < 8 || height < 8) return false
        if (ready && width == curW && height == curH) return true

        releaseFbos()
        curW = width
        curH = height
        bloomW = (width / 4).coerceAtLeast(16)
        bloomH = (height / 4).coerceAtLeast(16)

        val fboArr = IntArray(3)
        val texArr = IntArray(3)
        val rbArr = IntArray(1)
        GLES20.glGenFramebuffers(3, fboArr, 0)
        GLES20.glGenTextures(3, texArr, 0)
        GLES20.glGenRenderbuffers(1, rbArr, 0)

        sceneFbo = fboArr[0]; sceneTex = texArr[0]; sceneDepthRb = rbArr[0]
        bloomFboA = fboArr[1]; bloomTexA = texArr[1]
        bloomFboB = fboArr[2]; bloomTexB = texArr[2]

        // Scene FBO
        setupColorTex(sceneTex, curW, curH)
        GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, sceneDepthRb)
        GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, GLES20.GL_DEPTH_COMPONENT16, curW, curH)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, sceneFbo)
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, sceneTex, 0)
        GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT, GLES20.GL_RENDERBUFFER, sceneDepthRb)
        val sOk = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE

        // Bloom ping-pong FBOs (quarter-res)
        setupColorTex(bloomTexA, bloomW, bloomH)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, bloomFboA)
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, bloomTexA, 0)
        val aOk = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE

        setupColorTex(bloomTexB, bloomW, bloomH)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, bloomFboB)
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, bloomTexB, 0)
        val bOk = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        ready = sOk && aOk && bOk && brightProg != 0 && blurProg != 0 && compProg != 0
        if (!ready) releaseFbos()
        return ready
    }

    fun bindSceneTarget() {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, sceneFbo)
        GLES20.glViewport(0, 0, curW, curH)
    }

    fun applyComposite(
        post: PostProcessSettings,
        grade: ColorGradeSettings,
        focusUvX: Float,
        focusUvY: Float,
        time: Float,
        sunUvX: Float = 0.5f,
        sunUvY: Float = 0.8f,
        sunVis: Float = 0f,
        sunR: Float = 1.0f,
        sunG: Float = 0.88f,
        sunB: Float = 0.65f,
        godRayStrength: Float = 0f,
        glareStrength: Float = 0f,
    ) {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_BLEND)

        val useBloom = post.bloom && post.bloomStrength > 0.01f
        if (useBloom) {
            // 1. Bright extract -> bloomFboA (quarter-res)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, bloomFboA)
            GLES20.glViewport(0, 0, bloomW, bloomH)
            GLES20.glUseProgram(brightProg)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, sceneTex)
            GLES20.glUniform1i(bTex, 0)
            GLES20.glUniform1f(bThresh, post.bloomThreshold.coerceIn(0.2f, 1.0f))
            drawQuad(bPos, bUv)

            // 2. Separable Gaussian blur H -> bloomFboB
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, bloomFboB)
            GLES20.glUseProgram(blurProg)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, bloomTexA)
            GLES20.glUniform1i(gTex, 0)
            GLES20.glUniform2f(gDir, 1.25f / bloomW.toFloat(), 0f)
            drawQuad(gPos, gUv)

            // 3. Separable Gaussian blur V -> bloomFboA
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, bloomFboA)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, bloomTexB)
            GLES20.glUniform2f(gDir, 0f, 1.25f / bloomH.toFloat())
            drawQuad(gPos, gUv)
        }

        // 4. Final Composite -> Default screen framebuffer
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, curW, curH)
        GLES20.glUseProgram(compProg)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, sceneTex)
        GLES20.glUniform1i(cSceneTex, 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, bloomTexA)
        GLES20.glUniform1i(cBloomTex, 1)

        GLES20.glUniform2f(cTexelSize, 1f / curW.toFloat(), 1f / curH.toFloat())
        GLES20.glUniform1f(cBloomStrength, if (useBloom) post.bloomStrength.coerceIn(0f, 1.4f) else 0f)

        // Normalize aperture slider (supports legacy 0.00018..0.008 or normalized values)
        val dofRadius = if (post.dof) (post.dofAperture * 1650f).coerceIn(0.8f, 11f) else 0f
        GLES20.glUniform1f(cDofEnabled, if (post.dof) 1f else 0f)
        GLES20.glUniform1f(cDofBlurRadius, dofRadius)
        GLES20.glUniform2f(cFocusUv, focusUvX.coerceIn(0.15f, 0.85f), focusUvY.coerceIn(0.2f, 0.85f))

        GLES20.glUniform1f(cExposure, grade.exposure.coerceIn(-1.5f, 1.5f))
        GLES20.glUniform1f(cContrast, grade.contrast.coerceIn(-0.4f, 0.65f))
        GLES20.glUniform1f(cSaturation, grade.saturation.coerceIn(0f, 2f))
        GLES20.glUniform1f(cTemp, grade.temperature.coerceIn(-1f, 1f))
        GLES20.glUniform1f(cTint, grade.tint.coerceIn(-1f, 1f))

        val lutMode = when (grade.lut) {
            "cinematic" -> 1
            "warm" -> 2
            "cold" -> 3
            "night" -> 4
            "high_contrast" -> 5
            else -> 0
        }
        GLES20.glUniform1i(cLutMode, lutMode)
        GLES20.glUniform1f(cVignette, if (post.vignette) post.vignetteStrength.coerceIn(0f, 0.9f) else 0f)
        GLES20.glUniform1f(cGrain, if (post.grain) post.grainAmount.coerceIn(0f, 0.16f) else 0f)
        GLES20.glUniform1f(cTime, time % 100f)
        GLES20.glUniform1f(cUseAces, if (post.toneMapping == "none") 0f else 1f)
        GLES20.glUniform2f(cSunUv, sunUvX, sunUvY)
        GLES20.glUniform3f(cSunColor, sunR, sunG, sunB)
        GLES20.glUniform1f(cSunVis, sunVis.coerceIn(0f, 1f))
        GLES20.glUniform1f(cGodRayStrength, godRayStrength.coerceIn(0f, 1.5f))
        GLES20.glUniform1f(cGlareStrength, glareStrength.coerceIn(0f, 1.5f))
        GLES20.glUniform1f(cAspect, (curW.toFloat() / curH.coerceAtLeast(1).toFloat()).coerceIn(0.4f, 3.0f))

        drawQuad(cPos, cUv)

        // Restore GL state for next frame
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
    }

    private fun setupColorTex(texId: Int, w: Int, h: Int) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
    }

    private fun drawQuad(posLoc: Int, uvLoc: Int) {
        quadBuf.position(0)
        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 16, quadBuf)
        quadBuf.position(2)
        GLES20.glEnableVertexAttribArray(uvLoc)
        GLES20.glVertexAttribPointer(uvLoc, 2, GLES20.GL_FLOAT, false, 16, quadBuf)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun releaseFbos() {
        val fbos = intArrayOf(sceneFbo, bloomFboA, bloomFboB).filter { it != 0 }.toIntArray()
        if (fbos.isNotEmpty()) GLES20.glDeleteFramebuffers(fbos.size, fbos, 0)
        val texs = intArrayOf(sceneTex, bloomTexA, bloomTexB).filter { it != 0 }.toIntArray()
        if (texs.isNotEmpty()) GLES20.glDeleteTextures(texs.size, texs, 0)
        if (sceneDepthRb != 0) GLES20.glDeleteRenderbuffers(1, intArrayOf(sceneDepthRb), 0)
        sceneFbo = 0; sceneTex = 0; sceneDepthRb = 0
        bloomFboA = 0; bloomTexA = 0; bloomFboB = 0; bloomTexB = 0
        ready = false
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
