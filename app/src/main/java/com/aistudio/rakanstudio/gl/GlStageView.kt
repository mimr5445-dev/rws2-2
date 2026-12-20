package com.aistudio.rakanstudio.gl

import android.opengl.GLSurfaceView
import android.view.MotionEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aistudio.rakanstudio.data.MotionCatalogRepository
import com.aistudio.rakanstudio.data.model.MotionScenario
import com.aistudio.rakanstudio.data.model.StageLightingRig
import com.aistudio.rakanstudio.engine.EvaluatedFrame
import com.aistudio.rakanstudio.ui.theme.*
import com.aistudio.rakanstudio.ui.viewmodel.TouchTool
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Hardware-accelerated OpenGL ES 3D viewport wrapping [RakanGlRenderer] inside Jetpack Compose.
 * Supports 1-finger orbit, 2-finger pinch zoom, ray-plane ground picking, slow-motion edge glow,
 * cinematic aspect-ratio masks (2.39:1 / 16:9 / 9:16), transitions, and live caption overlay.
 */
@Composable
fun GlStageView(
    scenario: MotionScenario,
    frame: EvaluatedFrame,
    catalogRepo: MotionCatalogRepository,
    selectedCastId: String?,
    showGrid: Boolean,
    showVfxOverlay: Boolean,
    showFireOverlay: Boolean,
    showRigOverlay: Boolean = false,
    sunElevation: Float,
    sunAzimuth: Float,
    stageRig: StageLightingRig? = null,
    touchTool: TouchTool,
    orbitYaw: Float,
    orbitPitch: Float,
    orbitDist: Float,
    panX: Float,
    panZ: Float,
    onSelectCast: (String?) -> Unit,
    onStageTap: (Float, Float) -> Unit,
    onOrbitChange: (dYaw: Float, dPitch: Float, zoomFactor: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val renderer = remember(catalogRepo) { RakanGlRenderer(catalogRepo) }
    val latestOnSelectCast by rememberUpdatedState(onSelectCast)
    val latestOnStageTap by rememberUpdatedState(onStageTap)
    val latestOnOrbitChange by rememberUpdatedState(onOrbitChange)
    val latestTouchTool by rememberUpdatedState(touchTool)
    val latestFrame by rememberUpdatedState(frame)

    val snapshot = remember(
        scenario, frame, selectedCastId, showGrid, showVfxOverlay, showFireOverlay, showRigOverlay,
        sunElevation, sunAzimuth, stageRig, orbitYaw, orbitPitch, orbitDist, panX, panZ,
    ) {
        GlSceneSnapshot(
            scenario = scenario,
            frame = frame,
            selectedCastId = selectedCastId,
            showGrid = showGrid,
            showVfxOverlay = showVfxOverlay,
            showFireOverlay = showFireOverlay,
            showRigOverlay = showRigOverlay,
            sunElevation = sunElevation,
            sunAzimuth = sunAzimuth,
            stageRig = stageRig,
            orbitYaw = orbitYaw,
            orbitPitch = orbitPitch,
            orbitDist = orbitDist,
            panX = panX,
            panZ = panZ,
        )
    }
    renderer.snapshot = snapshot

    val glViewRef = remember { mutableStateOf<GLSurfaceView?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glViewRef.value?.onResume()
                Lifecycle.Event.ON_PAUSE -> glViewRef.value?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Box(modifier = modifier.testTag("gl_stage_viewport")) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                object : GLSurfaceView(ctx) {
                    private var downX = 0f
                    private var downY = 0f
                    private var lastX = 0f
                    private var lastY = 0f
                    private var moved = false
                    private var prevPinchDist = 0f

                    override fun onTouchEvent(event: MotionEvent): Boolean {
                        when (event.actionMasked) {
                            MotionEvent.ACTION_DOWN -> {
                                downX = event.x
                                downY = event.y
                                lastX = event.x
                                lastY = event.y
                                moved = false
                                prevPinchDist = 0f
                                return true
                            }
                            MotionEvent.ACTION_POINTER_DOWN -> {
                                if (event.pointerCount >= 2) {
                                    prevPinchDist = pointerDist(event)
                                }
                                moved = true
                                return true
                            }
                            MotionEvent.ACTION_MOVE -> {
                                if (event.pointerCount >= 2) {
                                    val d = pointerDist(event)
                                    if (prevPinchDist > 12f && d > 12f) {
                                        val ratio = prevPinchDist / d
                                        latestOnOrbitChange(0f, 0f, ratio.coerceIn(0.85f, 1.18f))
                                    }
                                    prevPinchDist = d
                                    moved = true
                                } else {
                                    val dx = event.x - lastX
                                    val dy = event.y - lastY
                                    if (hypot(event.x - downX, event.y - downY) > 12f) {
                                        moved = true
                                    }
                                    if (moved) {
                                        latestOnOrbitChange(-dx * 0.28f, dy * 0.22f, 1f)
                                    }
                                    lastX = event.x
                                    lastY = event.y
                                }
                                return true
                            }
                            MotionEvent.ACTION_UP -> {
                                if (!moved && event.pointerCount == 1) {
                                    val hit = renderer.screenToGround(event.x, event.y)
                                    if (hit != null) {
                                        val (wx, wz) = hit
                                        if (latestTouchTool == TouchTool.ORBIT) {
                                            val nearest = latestFrame.actors.values
                                                .filter { it.member.visible != false }
                                                .minByOrNull { hypot(it.x - wx, it.z - wz) }
                                            if (nearest != null && hypot(nearest.x - wx, nearest.z - wz) < 2.6f) {
                                                latestOnSelectCast(nearest.member.id)
                                            }
                                        } else {
                                            latestOnStageTap(wx, wz)
                                        }
                                    }
                                }
                                return true
                            }
                            MotionEvent.ACTION_POINTER_UP -> {
                                prevPinchDist = 0f
                                return true
                            }
                        }
                        return super.onTouchEvent(event)
                    }

                    private fun pointerDist(e: MotionEvent): Float {
                        val dx = e.getX(0) - e.getX(1)
                        val dy = e.getY(0) - e.getY(1)
                        return sqrt(dx * dx + dy * dy)
                    }
                }.apply {
                    setEGLContextClientVersion(2)
                    preserveEGLContextOnPause = true
                    setRenderer(renderer)
                    renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                    glViewRef.value = this
                }
            },
            update = {
                renderer.snapshot = snapshot
            },
        )

        // Subtle cinematic vignette & slow-motion edge glow
        val isSlowMo = frame.effectiveSpeed < 0.95f
        if (isSlowMo) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(
                        width = 3.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                CyanBright.copy(alpha = 0.55f),
                                Color.Transparent,
                                AmberPrimary.copy(alpha = 0.45f),
                            ),
                        ),
                        shape = androidx.compose.ui.graphics.RectangleShape,
                    ),
            )
        }

        // Transition fade overlay
        if (frame.transitionFade > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = frame.transitionFade.coerceIn(0f, 0.92f))),
            )
        }

        // Optional cinematic framing aspect-ratio masks
        when (frame.activeAspectMask) {
            "cinema_239" -> {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val barH = (maxHeight * 0.145f).coerceAtLeast(36.dp)
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(barH)
                            .background(Color.Black),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(barH)
                            .background(Color.Black),
                    )
                }
            }
            "wide_169" -> {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val barH = (maxHeight * 0.075f).coerceAtLeast(18.dp)
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(barH)
                            .background(Color.Black),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(barH)
                            .background(Color.Black),
                    )
                }
            }
            "vertical_916" -> {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val barW = (maxWidth * 0.19f).coerceAtLeast(42.dp)
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxHeight()
                            .width(barW)
                            .background(Color.Black.copy(alpha = 0.92f)),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .width(barW)
                            .background(Color.Black.copy(alpha = 0.92f)),
                    )
                }
            }
        }

        // Live Subtitle / Caption Pill
        if (!frame.activeCaption.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ObsidianNight.copy(alpha = 0.84f),
                border = BorderStroke(1.dp, AmberBorder),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 24.dp, vertical = 140.dp),
            ) {
                Text(
                    text = frame.activeCaption,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = PaperText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
}
