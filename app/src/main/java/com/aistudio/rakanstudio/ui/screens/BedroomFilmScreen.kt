package com.aistudio.rakanstudio.ui.screens

import android.opengl.GLSurfaceView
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
import com.aistudio.rakanstudio.film.*
import com.aistudio.rakanstudio.ui.components.BedroomFilmExportDialog
import com.aistudio.rakanstudio.ui.components.BedroomFilmReportDialog
import com.aistudio.rakanstudio.ui.components.FilmFactionsPanel
import com.aistudio.rakanstudio.ui.components.HudSquareIconButton
import com.aistudio.rakanstudio.ui.theme.*
import kotlinx.coroutines.delay

/**
 * Dedicated interactive cinema viewer & director console for the 5-minute (7,200 frame)
 * Giant Bedroom Miniature War Film. Plays deterministically at 24 FPS with live procedural audio,
 * supports scrubbing directly to any frame 0..7199, free orbit inspection, keyframe report,
 * and hardware H.264 + AAC MP4 export.
 */
@Composable
fun BedroomFilmScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val controller = remember { FilmTimelineController() }
    val exporter = remember { FilmVideoExporter(context.applicationContext, controller) }
    val renderer = remember { FilmFrameRenderer(controller.sceneManager.environment) }
    val audioSynth = remember { BattleAudioSynth(controller.combatSystem.explosions, controller.combatSystem.tracers) }
    val audioPlayer = remember { LiveBattleAudioPlayer(audioSynth) }

    var currentFrame by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(true) }
    var muted by remember { mutableStateOf(false) }
    var freeOrbit by remember { mutableStateOf(false) }
    var orbitYaw by remember { mutableFloatStateOf(36f) }
    var orbitPitch by remember { mutableFloatStateOf(28f) }
    var orbitDist by remember { mutableFloatStateOf(165f) }

    var showExportDialog by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    var showFactionsPanel by remember { mutableStateOf(false) }
    var rigOptions by remember { mutableStateOf(FilmRigVisualOptions()) }

    val frameState = remember(currentFrame, rigOptions.selectedSoldierId, rigOptions.actionOverride) {
        controller.evaluateFrame(
            rawFrameIndex = currentFrame,
            selectedSoldierId = rigOptions.selectedSoldierId,
            actionOverride = rigOptions.actionOverride,
        )
    }

    LaunchedEffect(frameState) {
        renderer.currentFrameState = frameState
    }
    LaunchedEffect(rigOptions) {
        renderer.rigVisualOptions = rigOptions
    }
    LaunchedEffect(freeOrbit, orbitYaw, orbitPitch, orbitDist, rigOptions.selectedSoldierId, frameState) {
        val focused = rigOptions.selectedSoldierId?.let { id -> frameState.soldiers.find { it.spec.id == id } }
        renderer.orbitOverride = when {
            focused != null && freeOrbit -> FilmOrbitOverride(
                yawDeg = orbitYaw,
                pitchDeg = orbitPitch,
                distCm = orbitDist.coerceIn(18f, 95f),
                targetX = focused.x,
                targetY = focused.y + focused.spec.heightCm * 0.52f,
                targetZ = focused.z,
            )
            freeOrbit -> FilmOrbitOverride(orbitYaw, orbitPitch, orbitDist)
            else -> null
        }
    }
    DisposableEffect(Unit) {
        audioPlayer.start()
        onDispose { audioPlayer.release() }
    }
    LaunchedEffect(currentFrame, playing, muted, showExportDialog) {
        audioPlayer.sync(currentFrame, isPlaying = playing && !showExportDialog, isMuted = muted)
    }

    // Exact 24 FPS playback clock (deterministic frame advance)
    LaunchedEffect(playing, showExportDialog) {
        if (!playing || showExportDialog) return@LaunchedEffect
        val frameMs = 1000L / FilmSpecs.FPS.toLong()
        while (true) {
            delay(frameMs)
            currentFrame = if (currentFrame >= FilmSpecs.TOTAL_FRAMES - 1) 0 else currentFrame + 1
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianNight),
    ) {
        // 1. Full-Bleed Live OpenGL ES 2.0 Viewport
        AndroidView(
            factory = { ctx ->
                GLSurfaceView(ctx).apply {
                    setEGLContextClientVersion(2)
                    setEGLConfigChooser(8, 8, 8, 8, 16, 0)
                    preserveEGLContextOnPause = true
                    setRenderer(renderer)
                    renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(freeOrbit) {
                    if (!freeOrbit) return@pointerInput
                    detectTransformGestures { _, pan, zoom, _ ->
                        orbitYaw = (orbitYaw - pan.x * 0.28f) % 360f
                        orbitPitch = (orbitPitch + pan.y * 0.22f).coerceIn(6f, 82f)
                        orbitDist = (orbitDist / zoom.coerceIn(0.6f, 1.6f)).coerceIn(24f, 310f)
                    }
                },
        )

        // 2. Top Cinematic Control Capsule
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = SurfaceHudSolid,
                border = BorderStroke(1.dp, BorderWarmStrong),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    HudSquareIconButton(
                        icon = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "رجوع",
                        tint = PaperText,
                        containerColor = SurfaceElevated,
                        onClick = onBack,
                        modifier = Modifier.testTag("film_back_button"),
                    )

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "حرب غرفة النوم العملاقة",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = PaperText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "المرحلة ${frameState.act.index}: ${frameState.act.title}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(frameState.act.colorHex),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    HudSquareIconButton(
                        icon = Icons.Outlined.AccessibilityNew,
                        contentDescription = "الفصائل والهيكل العظمي",
                        tint = if (showFactionsPanel || rigOptions.showSkeletonOverlay) ObsidianNight else AccentPurple,
                        containerColor = if (showFactionsPanel || rigOptions.showSkeletonOverlay) AccentPurple else AccentPurpleBg,
                        borderColor = AccentPurple.copy(alpha = 0.65f),
                        onClick = { showFactionsPanel = !showFactionsPanel },
                        modifier = Modifier.testTag("film_factions_panel_button"),
                    )
                    HudSquareIconButton(
                        icon = Icons.Outlined.Description,
                        contentDescription = "تقرير التسليم واللقطات",
                        tint = CyanBright,
                        containerColor = CyanSurface,
                        borderColor = BorderCyan,
                        onClick = {
                            playing = false
                            showReportDialog = true
                        },
                        modifier = Modifier.testTag("film_report_button"),
                    )
                    HudSquareIconButton(
                        icon = Icons.Outlined.MovieCreation,
                        contentDescription = "تصدير MP4",
                        tint = AmberPrimary,
                        containerColor = AmberDim,
                        borderColor = AmberBorder,
                        onClick = {
                            playing = false
                            showExportDialog = true
                        },
                        modifier = Modifier.testTag("film_export_button"),
                    )
                }
            }

            // Floating Shot / Lens / Frame Telemetry Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = SurfaceHud,
                    border = BorderStroke(1.dp, BorderWarmStrong),
                ) {
                    Text(
                        text = "${frameState.camera.shot.title} · ${frameState.camera.shot.focalMm}mm",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = PaperText,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = ObsidianNight.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, AmberBorder),
                ) {
                    val mm = (currentFrame / 24) / 60
                    val ss = (currentFrame / 24) % 60
                    Text(
                        text = "${"%02d:%02d".format(mm, ss)} / 05:00 · F$currentFrame",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin, fontWeight = FontWeight.Bold),
                        color = AmberPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                if (freeOrbit) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = CyanSurface,
                        border = BorderStroke(1.dp, CyanBright),
                    ) {
                        Text(
                            text = "تحكم حر بالكاميرا",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = CyanBright,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        // 3. Bottom Stack: Optional Factions & Skeleton Drawer + 5-Act Director Transport Dock
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            if (showFactionsPanel) {
                FilmFactionsPanel(
                    soldiers = frameState.soldiers,
                    options = rigOptions,
                    onUpdateOptions = { rigOptions = it },
                    onFocusSoldier = { s ->
                        rigOptions = rigOptions.copy(selectedSoldierId = s.spec.id)
                        freeOrbit = true
                        orbitDist = 26f
                        orbitPitch = 18f
                        orbitYaw = (s.yawDeg + 28f) % 360f
                    },
                    onClearFocus = {
                        rigOptions = rigOptions.copy(selectedSoldierId = null, actionOverride = SoldierActionOverride.FILM)
                        freeOrbit = false
                        orbitDist = 165f
                    },
                    onClose = { showFactionsPanel = false },
                )
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = SurfaceHudSolid,
                border = BorderStroke(1.dp, BorderWarmStrong),
                shape = if (showFactionsPanel) RoundedCornerShape(0.dp) else RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // 5-Act Jump Pills
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilmAct.entries.forEach { act ->
                        val active = frameState.act == act
                        val col = Color(act.colorHex)
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) col.copy(alpha = 0.24f) else SurfaceElevated,
                            border = BorderStroke(1.dp, if (active) col else BorderWarm),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { currentFrame = act.startFrame },
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = "${act.index}. ${act.shortTitle}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (active) FontWeight.Bold else FontWeight.Medium),
                                    color = if (active) col else PaperSoft,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                // Segmented 5-Act Bar + Explosion Event Ticks behind Scrubber
                Box(modifier = Modifier.fillMaxWidth()) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .align(Alignment.Center)
                            .clip(RoundedCornerShape(999.dp)),
                    ) {
                        val segW = size.width / 5f
                        FilmAct.entries.forEachIndexed { idx, act ->
                            drawRect(
                                color = Color(act.colorHex).copy(alpha = 0.55f),
                                topLeft = Offset(idx * segW, 0f),
                                size = Size(segW - 2f, size.height),
                            )
                        }
                        controller.combatSystem.explosions.forEach { ex ->
                            val frac = (ex.timeSec / FilmSpecs.DURATION_SEC.toFloat()).coerceIn(0f, 1f)
                            drawCircle(
                                color = Color(0xFFFFD970),
                                radius = 4f,
                                center = Offset(frac * size.width, size.height / 2f),
                            )
                        }
                    }
                    Slider(
                        value = currentFrame.toFloat(),
                        onValueChange = { currentFrame = it.toInt().coerceIn(0, FilmSpecs.TOTAL_FRAMES - 1) },
                        valueRange = 0f..(FilmSpecs.TOTAL_FRAMES - 1).toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = AmberPrimary,
                            activeTrackColor = Color.Transparent,
                            inactiveTrackColor = Color.Transparent,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("film_timeline_slider"),
                    )
                }

                // Transport Controls Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        HudSquareIconButton(
                            icon = Icons.Outlined.SkipNext,
                            contentDescription = "إطار سابق",
                            onClick = {
                                playing = false
                                currentFrame = (currentFrame - 1).coerceAtLeast(0)
                            },
                        )
                        FilledIconButton(
                            onClick = { playing = !playing },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = AmberPrimary,
                                contentColor = AmberOnPrimary,
                            ),
                            modifier = Modifier.testTag("film_play_pause_button"),
                        ) {
                            Icon(
                                imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (playing) "إيقاف مؤقت" else "تشغيل",
                            )
                        }
                        HudSquareIconButton(
                            icon = Icons.Outlined.SkipPrevious,
                            contentDescription = "إطار تالٍ",
                            onClick = {
                                playing = false
                                currentFrame = (currentFrame + 1).coerceAtMost(FilmSpecs.TOTAL_FRAMES - 1)
                            },
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        HudSquareIconButton(
                            icon = if (freeOrbit) Icons.Outlined.Videocam else Icons.Outlined.OpenWith,
                            contentDescription = if (freeOrbit) "العودة للكاميرا السينمائية" else "تحكم حر بالكاميرا",
                            tint = if (freeOrbit) ObsidianNight else CyanBright,
                            containerColor = if (freeOrbit) CyanBright else CyanSurface,
                            borderColor = BorderCyan,
                            onClick = { freeOrbit = !freeOrbit },
                        )
                        HudSquareIconButton(
                            icon = if (muted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
                            contentDescription = if (muted) "تشغيل الصوت" else "كتم الصوت",
                            tint = if (muted) MistMuted else AccentEmerald,
                            containerColor = if (muted) SurfaceElevated else AccentEmeraldBg,
                            onClick = { muted = !muted },
                        )
                    }
                }
            }
        }
        }

        if (showExportDialog) {
            BedroomFilmExportDialog(
                exporter = exporter,
                onDismiss = { showExportDialog = false },
            )
        }

        if (showReportDialog) {
            BedroomFilmReportDialog(
                controller = controller,
                exporter = exporter,
                onJumpToFrame = { idx ->
                    freeOrbit = false
                    playing = false
                    currentFrame = idx.coerceIn(0, FilmSpecs.TOTAL_FRAMES - 1)
                },
                onDismiss = { showReportDialog = false },
            )
        }
    }
}
