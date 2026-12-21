package com.aistudio.rakanstudio.ui.screens

import android.opengl.GLSurfaceView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.aistudio.rakanstudio.film.FilmOrbitOverride
import com.aistudio.rakanstudio.lastsoldier.*
import com.aistudio.rakanstudio.ui.components.HudSquareIconButton
import com.aistudio.rakanstudio.ui.components.LastSoldierBatchDialog
import com.aistudio.rakanstudio.ui.components.LastSoldierInspectorCard
import com.aistudio.rakanstudio.ui.components.LastSoldierReportDialog
import com.aistudio.rakanstudio.ui.theme.*
import kotlinx.coroutines.delay

/**
 * Standalone interactive cinema studio for THE LAST SOLDIER (آخر جندي):
 * 90 seconds exact, 2,160 frames @ 24 FPS, 10 shots, Stereo 48 kHz procedural audio,
 * matte Red/Blue soldiers, articulated Giant Human Hand, hidden Toy Storage Box reveal,
 * progressive 10-batch H.264 MP4 rendering pipeline, and honest verification report.
 */
@Composable
fun LastSoldierScreen(
    onBack: () -> Unit,
    onOpenEngineWorkshop: () -> Unit = {},
) {
    val context = LocalContext.current
    val timeline = remember { LastSoldierTimeline() }
    val pipeline = remember { LastSoldierRenderPipeline(context.applicationContext, timeline) }
    val renderer = remember { LastSoldierRenderer() }
    val audioSynth = remember { LastSoldierAudioSynth(timeline) }
    val audioPlayer = remember { LastSoldierAudioPlayer(audioSynth) }

    var currentFrame by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(true) }
    var muted by remember { mutableStateOf(false) }
    var freeOrbit by remember { mutableStateOf(false) }
    var orbitYaw by remember { mutableFloatStateOf(28f) }
    var orbitPitch by remember { mutableFloatStateOf(26f) }
    var orbitDist by remember { mutableFloatStateOf(90f) }

    var showInspector by remember { mutableStateOf(true) }
    var showBatchDialog by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }

    val frameState = remember(currentFrame) { timeline.evaluateFrame(currentFrame) }

    LaunchedEffect(frameState) {
        renderer.currentFrameState = frameState
    }
    LaunchedEffect(freeOrbit, orbitYaw, orbitPitch, orbitDist, frameState) {
        renderer.orbitOverride = if (freeOrbit) {
            val target = if (frameState.shot.number >= 9) {
                Triple(LastSoldierSpecs.TOY_BOX_X, LastSoldierSpecs.TOY_BOX_DISPLAY_Y + 5f, LastSoldierSpecs.TOY_BOX_Z)
            } else {
                Triple(2f, 5f, 16f)
            }
            FilmOrbitOverride(orbitYaw, orbitPitch, orbitDist, target.first, target.second, target.third)
        } else null
    }

    DisposableEffect(Unit) {
        audioPlayer.start()
        onDispose { audioPlayer.release() }
    }
    LaunchedEffect(currentFrame, playing, muted, showBatchDialog) {
        audioPlayer.sync(currentFrame, isPlaying = playing && !showBatchDialog, isMuted = muted)
    }

    // Exact 24 FPS deterministic clock
    LaunchedEffect(playing, showBatchDialog) {
        if (!playing || showBatchDialog) return@LaunchedEffect
        val frameMs = 1000L / LastSoldierSpecs.FPS.toLong()
        while (true) {
            delay(frameMs)
            currentFrame = if (currentFrame >= LastSoldierSpecs.TOTAL_FRAMES - 1) 0 else currentFrame + 1
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianNight)
            .pointerInput(freeOrbit) {
                if (freeOrbit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        orbitYaw = (orbitYaw - pan.x * 0.25f) % 360f
                        orbitPitch = (orbitPitch + pan.y * 0.18f).coerceIn(6f, 82f)
                        orbitDist = (orbitDist / zoom.coerceIn(0.6f, 1.8f)).coerceIn(22f, 220f)
                    }
                }
            },
    ) {
        // Full-bleed live 3D OpenGL viewport
        AndroidView(
            factory = { ctx ->
                GLSurfaceView(ctx).apply {
                    setEGLContextClientVersion(2)
                    setEGLConfigChooser(8, 8, 8, 8, 16, 0)
                    setRenderer(renderer)
                    renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Top Floating Capsule HUD
        Surface(
            color = SurfaceHudSolid,
            border = BorderStroke(1.dp, BorderWarmStrong),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                HudSquareIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "العودة",
                    onClick = onBack,
                    modifier = Modifier.testTag("last_soldier_back_button"),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = "${LastSoldierSpecs.TITLE_AR} · ${LastSoldierSpecs.TITLE_EN}",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = PaperText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${frameState.shot.code}: ${frameState.shot.titleAr} · ${frameState.shot.focalMm}mm",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = IbmPlexArabic, letterSpacing = 0.sp),
                        color = AmberPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                HudSquareIconButton(
                    icon = if (freeOrbit) Icons.Filled.VideocamOff else Icons.Outlined.OpenWith,
                    contentDescription = if (freeOrbit) "العودة لكاميرا الفيلم" else "كاميرا مدار حرة",
                    tint = if (freeOrbit) CyanBright else PaperSoft,
                    containerColor = if (freeOrbit) CyanSurface else SurfaceElevated,
                    borderColor = if (freeOrbit) BorderCyan else BorderWarm,
                    onClick = { freeOrbit = !freeOrbit },
                    modifier = Modifier.testTag("last_soldier_orbit_toggle_button"),
                )
                HudSquareIconButton(
                    icon = Icons.Outlined.Info,
                    contentDescription = "تفاصيل اللقطة",
                    tint = if (showInspector) AmberPrimary else PaperSoft,
                    containerColor = if (showInspector) AmberDim else SurfaceElevated,
                    borderColor = if (showInspector) AmberBorder else BorderWarm,
                    onClick = { showInspector = !showInspector },
                    modifier = Modifier.testTag("last_soldier_inspector_toggle_button"),
                )
                HudSquareIconButton(
                    icon = Icons.Outlined.Hub,
                    contentDescription = "ورشة المحرك المفتوح",
                    tint = AccentPurple,
                    containerColor = AccentPurpleBg,
                    borderColor = AccentPurple.copy(alpha = 0.55f),
                    onClick = onOpenEngineWorkshop,
                    modifier = Modifier.testTag("last_soldier_engine_workshop_button"),
                )
                HudSquareIconButton(
                    icon = Icons.Outlined.PhotoLibrary,
                    contentDescription = "اللقطات والتقرير",
                    onClick = { showReportDialog = true },
                    modifier = Modifier.testTag("last_soldier_report_button"),
                )
                HudSquareIconButton(
                    icon = Icons.Filled.MovieCreation,
                    contentDescription = "تصيير بالدفعات وتصدير MP4",
                    tint = AmberPrimary,
                    containerColor = AmberDim,
                    borderColor = AmberBorder,
                    onClick = { showBatchDialog = true },
                    modifier = Modifier.testTag("last_soldier_export_button"),
                )
            }
        }

        // Optional compact floating director inspector card
        AnimatedVisibility(
            visible = showInspector,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 12.dp, top = 76.dp),
        ) {
            LastSoldierInspectorCard(frameState = frameState)
        }

        // Bottom Floating 10-Shot Timeline Dock
        Surface(
            color = SurfaceHudSolid,
            border = BorderStroke(1.dp, BorderWarmStrong),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Visual 10-shot color-coded segment strip
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(99.dp)),
                ) {
                    val total = LastSoldierSpecs.TOTAL_FRAMES.toFloat()
                    for (s in LastSoldierShot.entries) {
                        val x0 = (s.startFrame / total) * size.width
                        val w = (s.frameCount / total) * size.width
                        drawRect(
                            color = Color(s.accentHex).copy(alpha = if (s == frameState.shot) 0.98f else 0.36f),
                            topLeft = Offset(x0, 0f),
                            size = Size((w - 2f).coerceAtLeast(2f), size.height),
                        )
                    }
                    val playX = (currentFrame / total) * size.width
                    drawRect(
                        color = PaperText,
                        topLeft = Offset((playX - 1.5f).coerceAtLeast(0f), 0f),
                        size = Size(3f, size.height),
                    )
                }

                // Scrubber Slider
                Slider(
                    value = currentFrame.toFloat(),
                    onValueChange = { currentFrame = it.toInt().coerceIn(0, LastSoldierSpecs.TOTAL_FRAMES - 1) },
                    valueRange = 0f..(LastSoldierSpecs.TOTAL_FRAMES - 1).toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = AmberPrimary,
                        activeTrackColor = AmberPrimary,
                        inactiveTrackColor = SurfaceElevated,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp)
                        .testTag("last_soldier_timeline_slider"),
                )

                // Timecode + Transport Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            text = "${formatTime90(frameState.timeSec)} / 01:30",
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = OutfitLatin),
                            color = PaperText,
                        )
                        Text(
                            text = "إطار $currentFrame / ${LastSoldierSpecs.TOTAL_FRAMES - 1} · 24 FPS",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = IbmPlexArabic, letterSpacing = 0.sp),
                            color = MistMuted,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        IconButton(
                            onClick = {
                                val prev = LastSoldierShot.entries.getOrNull(frameState.shot.number - 2) ?: LastSoldierShot.SHOT_01_WORLD
                                currentFrame = prev.startFrame
                            },
                            modifier = Modifier.testTag("last_soldier_prev_shot_button"),
                        ) {
                            Icon(Icons.Filled.SkipPrevious, contentDescription = "اللقطة السابقة", tint = PaperSoft)
                        }
                        IconButton(
                            onClick = { currentFrame = (currentFrame - 1).coerceAtLeast(0) },
                            modifier = Modifier.testTag("last_soldier_prev_frame_button"),
                        ) {
                            Icon(Icons.Outlined.ChevronRight, contentDescription = "إطار سابق", tint = PaperSoft)
                        }
                        FilledIconButton(
                            onClick = { playing = !playing },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = AmberPrimary,
                                contentColor = AmberOnPrimary,
                            ),
                            modifier = Modifier.testTag("last_soldier_play_pause_button"),
                        ) {
                            Icon(
                                imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (playing) "إيقاف مؤقت" else "تشغيل",
                            )
                        }
                        IconButton(
                            onClick = { currentFrame = (currentFrame + 1).coerceAtMost(LastSoldierSpecs.TOTAL_FRAMES - 1) },
                            modifier = Modifier.testTag("last_soldier_next_frame_button"),
                        ) {
                            Icon(Icons.Outlined.ChevronLeft, contentDescription = "إطار تالٍ", tint = PaperSoft)
                        }
                        IconButton(
                            onClick = {
                                val next = LastSoldierShot.entries.getOrNull(frameState.shot.number) ?: LastSoldierShot.SHOT_10_LAST_FRAME
                                currentFrame = next.startFrame
                            },
                            modifier = Modifier.testTag("last_soldier_next_shot_button"),
                        ) {
                            Icon(Icons.Filled.SkipNext, contentDescription = "اللقطة التالية", tint = PaperSoft)
                        }
                        IconButton(
                            onClick = { muted = !muted },
                            modifier = Modifier.testTag("last_soldier_mute_button"),
                        ) {
                            Icon(
                                imageVector = if (muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                                contentDescription = if (muted) "إلغاء كتم الصوت" else "كتم الصوت",
                                tint = if (muted) MistMuted else CyanBright,
                            )
                        }
                    }
                }

                // Quick Jump Pills for all 10 shots
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    LastSoldierShot.entries.forEach { shot ->
                        val active = shot == frameState.shot
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) Color(shot.accentHex).copy(alpha = 0.24f) else SurfaceElevated,
                            border = BorderStroke(1.dp, if (active) Color(shot.accentHex) else BorderWarm),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { currentFrame = shot.startFrame }
                                .testTag("last_soldier_shot_${shot.code.lowercase()}_chip"),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = "${shot.number}. ${shot.titleAr}",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    ),
                                    color = if (active) PaperText else PaperSoft,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBatchDialog) {
        LastSoldierBatchDialog(
            pipeline = pipeline,
            onDismiss = { showBatchDialog = false },
            onOpenReport = {
                showBatchDialog = false
                showReportDialog = true
            },
        )
    }
    if (showReportDialog) {
        LastSoldierReportDialog(
            pipeline = pipeline,
            onDismiss = { showReportDialog = false },
        )
    }
}

private fun formatTime90(sec: Float): String {
    val s = sec.toInt().coerceIn(0, LastSoldierSpecs.DURATION_SEC)
    return String.format("%02d:%02d", s / 60, s % 60)
}
