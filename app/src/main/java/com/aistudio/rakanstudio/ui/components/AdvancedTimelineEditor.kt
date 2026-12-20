package com.aistudio.rakanstudio.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aistudio.rakanstudio.data.model.MotionEvent
import com.aistudio.rakanstudio.engine.DominoCycleCatalog
import com.aistudio.rakanstudio.engine.TransitionCurveCatalog
import com.aistudio.rakanstudio.ui.theme.*
import com.aistudio.rakanstudio.ui.viewmodel.StudioUiState
import com.aistudio.rakanstudio.ui.viewmodel.StudioViewModel

/**
 * Multi-track Timeline Editor featuring:
 *  - Zoomable scrollable tracks with interactive playhead scrubbing ruler
 *  - Full-width Domino Motion clip bars with visual cross-fade overlap blend zones
 *  - Inline Clip Blend & Easing Inspector with live Jetpack Compose Canvas curve previews
 *  - Full camera shot director controls (slow-mo, 12 moves, lens FOV, aspect mask) & audio track
 */
@Composable
fun AdvancedTimelineEditor(
    viewModel: StudioViewModel,
    state: StudioUiState,
) {
    val context = LocalContext.current
    val frame by viewModel.evaluatedFrame.collectAsStateWithLifecycle()
    val dur = state.scenario.duration.coerceAtLeast(1f)
    val shots = state.scenario.shots.orEmpty()
    val focusedShot = shots.find { it.id == state.focusedShotId } ?: shots.firstOrNull()
    val audioClips = state.scenario.audioClips.orEmpty()
    val motionEvents = state.scenario.events.filter { it.type in setOf("move", "vehicle_move", "action") }
    val fxEvents = state.scenario.events.filter { it.type in setOf("fire", "vfx", "music", "caption") }

    var selectedEventId by remember { mutableStateOf<String?>(null) }
    var zoomFactor by remember { mutableFloatStateOf(1.0f) }

    val selectedEvent = remember(selectedEventId, state.scenario.events) {
        selectedEventId?.let { id -> state.scenario.events.find { it.id == id } }
    }

    val activeClipIds = remember(frame.actors) {
        frame.actors.values.mapNotNull { it.activeClipId }.toSet()
    }

    // Compute overlapping intervals between Domino motion clips for visual blend-zone rendering
    val overlapZones = remember(motionEvents, dur) {
        val list = mutableListOf<Pair<Float, Float>>()
        for (i in 0 until motionEvents.size) {
            val a = motionEvents[i]
            val aEnd = a.t + (a.dur ?: 1.8f)
            for (j in i + 1 until motionEvents.size) {
                val b = motionEvents[j]
                if (b.t >= aEnd) break
                val sameActor = a.actor == null || b.actor == null || a.actor == b.actor
                if (sameActor) {
                    val bEnd = b.t + (b.dur ?: 1.8f)
                    val ovStart = maxOf(a.t, b.t)
                    val ovEnd = minOf(aEnd, bEnd)
                    if (ovEnd - ovStart > 0.05f) {
                        list += ovStart to ovEnd
                    }
                }
            }
        }
        list
    }

    val timelineAudioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importAndAddAudioClip(uri, context)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Action Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = CyanSurface,
                border = BorderStroke(1.dp, BorderCyan),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { viewModel.addShotCut() }
                    .testTag("timeline_cut_button"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Outlined.Videocam, contentDescription = "إضافة لقطة كاميرا", tint = CyanBright, modifier = Modifier.size(16.dp))
                    Text("قطع", style = MaterialTheme.typography.labelLarge, color = CyanBright)
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = AmberDim,
                border = BorderStroke(1.dp, AmberBorder),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        val actorId = state.selectedCastId
                            ?: state.scenario.cast.firstOrNull { it.kind == "character" }?.id
                            ?: state.scenario.cast.firstOrNull()?.id
                        if (actorId != null) {
                            val newId = viewModel.addDominoEvent(
                                actorId = actorId,
                                animId = frame.actors[actorId]?.anim?.takeIf { it != "idle" } ?: "salute",
                                dur = 2.6f,
                                blendIn = 0.4f,
                                blendOut = 0.35f,
                                easing = "easeInOut",
                            )
                            selectedEventId = newId
                        }
                    }
                    .testTag("timeline_add_domino_button"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("◆ موجة", style = MaterialTheme.typography.labelLarge, color = AmberPrimary)
                }
            }

            HudSquareIconButton(
                icon = Icons.Outlined.Repeat,
                contentDescription = "تكرار الخط الزمني",
                tint = if (state.loopEnabled) AmberPrimary else MistMuted,
                containerColor = if (state.loopEnabled) AmberDim else SurfaceElevated,
                borderColor = if (state.loopEnabled) AmberBorder else BorderWarm,
                onClick = { viewModel.toggleLoop() },
            )

            // Zoom Pill Cycle (1x -> 1.5x -> 2x)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = SurfaceElevated,
                border = BorderStroke(1.dp, BorderWarm),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        zoomFactor = when {
                            zoomFactor < 1.25f -> 1.5f
                            zoomFactor < 1.75f -> 2.2f
                            else -> 1.0f
                        }
                    }
                    .testTag("timeline_zoom_button"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Outlined.ZoomIn, contentDescription = "تكبير الخط الزمني", tint = PaperSoft, modifier = Modifier.size(16.dp))
                    Text(
                        text = "${"%.1f".format(zoomFactor)}x",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin, fontWeight = FontWeight.Bold),
                        color = PaperSoft,
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ObsidianNight,
                border = BorderStroke(1.dp, BorderWarm),
            ) {
                Text(
                    text = "${formatStudioTimecode(state.currentTime)} / ${formatStudioTimecode(dur)}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = OutfitLatin,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                    ),
                    color = AmberPrimary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
        }

        // 2. Interactive Multi-Track Lanes with Overlap Zones & Playhead Scrubber
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = ObsidianNight,
            border = BorderStroke(1.dp, BorderWarm),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val trackViewportW = (maxWidth - 24.dp).coerceAtLeast(240.dp)
                val trackContentW = trackViewportW * zoomFactor
                val scrollState = rememberScrollState()

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Overlap legend if any cross-fade exists
                    if (overlapZones.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(
                                        Brush.horizontalGradient(listOf(AccentPurple, AmberPrimary)),
                                    ),
                            )
                            Text(
                                text = "مناطق تداخل ومزج نشطة (${overlapZones.size}) — اضغط أي موجة لتعديل منحنى الانتقال",
                                style = MaterialTheme.typography.labelSmall,
                                color = AccentPurple,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(scrollState),
                    ) {
                        Box(modifier = Modifier.width(trackContentW)) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                // Interactive Scrubbing Ruler
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(30.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(SurfaceDark)
                                        .pointerInput(dur, trackContentW) {
                                            detectTapGestures { offset ->
                                                val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                                viewModel.seek(frac * dur)
                                            }
                                        }
                                        .pointerInput(dur, trackContentW) {
                                            detectHorizontalDragGestures { change, _ ->
                                                change.consume()
                                                val frac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                                viewModel.seek(frac * dur)
                                            }
                                        }
                                        .testTag("timeline_ruler_scrub"),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        val steps = if (zoomFactor > 1.7f) 6 else 4
                                        for (i in 0..steps) {
                                            val t = dur * i / steps
                                            Text(
                                                text = "${"%.0f".format(t)}s",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = OutfitLatin,
                                                    fontSize = 10.sp,
                                                ),
                                                color = MistWarm,
                                            )
                                        }
                                    }
                                }

                                // CAMERAS lane
                                TrackHeaderRow("مسار الكاميرات", "CAMERAS (${shots.size})", MistMuted)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(SurfaceDark),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    shots.forEachIndexed { idx, shot ->
                                        val active = state.focusedShotId == shot.id
                                        Box(
                                            modifier = Modifier
                                                .weight((shot.duration / dur).coerceAtLeast(0.12f))
                                                .fillMaxHeight()
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(if (active) CyanSurface else SurfaceElevated)
                                                .clickable {
                                                    viewModel.focusShot(shot.id)
                                                    viewModel.seek(shot.start)
                                                }
                                                .padding(horizontal = 6.dp),
                                            contentAlignment = Alignment.CenterStart,
                                        ) {
                                            Text(
                                                text = "C${idx + 1}: ${shot.title}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (active) CyanBright else PaperSoft,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }

                                // DOMINO MOTION Clip Track with Blend Overlap Zones
                                TrackHeaderRow("مسار موجات الدومينو", "DOMINO (${motionEvents.size})", AmberPrimary)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(54.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(SurfaceDark),
                                ) {
                                    // Background clip bars (staggered vertically slightly so overlapping clips stay legible)
                                    motionEvents.forEachIndexed { idx, ev ->
                                        val evDur = (ev.dur ?: 1.8f).coerceAtLeast(0.45f)
                                        val startFrac = (ev.t / dur).coerceIn(0f, 0.96f)
                                        val widthFrac = (evDur / dur).coerceIn(0.06f, 1f - startFrac)
                                        val isSelected = ev.id != null && ev.id == selectedEventId
                                        val isPlayingActive = ev.id != null && ev.id in activeClipIds
                                        val spec = DominoCycleCatalog.programs.find { it.id == ev.anim }
                                        val clipColor = when {
                                            ev.type == "move" || ev.type == "vehicle_move" -> CyanBright
                                            spec?.category == "combat" -> AccentCoral
                                            spec?.category == "express" -> AmberPrimary
                                            spec?.category == "move" -> CyanBright
                                            else -> AccentEmerald
                                        }
                                        val clipLabel = spec?.label ?: when (ev.type) {
                                            "move" -> "تحرك"
                                            "vehicle_move" -> "مركبة"
                                            else -> ev.anim ?: "موجة"
                                        }
                                        val topPad = if (idx % 2 == 0) 3.dp else 24.dp
                                        val blendInFrac = ((ev.blendIn ?: 0.25f) / evDur).coerceIn(0f, 0.45f)
                                        val blendOutFrac = ((ev.blendOut ?: 0.25f) / evDur).coerceIn(0f, 0.45f)

                                        Box(
                                            modifier = Modifier
                                                .offset(x = trackContentW * startFrac, y = topPad)
                                                .width(trackContentW * widthFrac)
                                                .height(26.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(
                                                    Brush.horizontalGradient(
                                                        colors = listOf(
                                                            clipColor.copy(alpha = if (blendInFrac > 0.05f) 0.22f else 0.72f),
                                                            clipColor.copy(alpha = if (isSelected || isPlayingActive) 0.90f else 0.62f),
                                                            clipColor.copy(alpha = if (blendOutFrac > 0.05f) 0.22f else 0.72f),
                                                        ),
                                                    ),
                                                )
                                                .border(
                                                    width = if (isSelected) 2.dp else if (isPlayingActive) 1.5.dp else 1.dp,
                                                    color = when {
                                                        isSelected -> PaperText
                                                        isPlayingActive -> AmberPrimary
                                                        else -> clipColor.copy(alpha = 0.85f)
                                                    },
                                                    shape = RoundedCornerShape(6.dp),
                                                )
                                                .clickable {
                                                    selectedEventId = if (isSelected) null else ev.id
                                                    viewModel.seek(ev.t)
                                                }
                                                .padding(horizontal = 5.dp)
                                                .testTag("timeline_clip_${idx}"),
                                            contentAlignment = Alignment.CenterStart,
                                        ) {
                                            Text(
                                                text = clipLabel,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                ),
                                                color = ObsidianNight,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }

                                    // Visual Cross-Fade Overlap Wedges
                                    overlapZones.forEach { (ovStart, ovEnd) ->
                                        val sFrac = (ovStart / dur).coerceIn(0f, 0.98f)
                                        val wFrac = ((ovEnd - ovStart) / dur).coerceIn(0.015f, 1f - sFrac)
                                        Box(
                                            modifier = Modifier
                                                .offset(x = trackContentW * sFrac)
                                                .width(trackContentW * wFrac)
                                                .fillMaxHeight()
                                                .background(
                                                    Brush.horizontalGradient(
                                                        listOf(
                                                            AccentPurple.copy(alpha = 0.30f),
                                                            AmberPrimary.copy(alpha = 0.38f),
                                                            AccentPurple.copy(alpha = 0.30f),
                                                        ),
                                                    ),
                                                )
                                                .border(1.dp, AccentPurple.copy(alpha = 0.7f)),
                                        )
                                    }
                                }

                                // EVENTS & VFX lane
                                TrackHeaderRow("مسار الأحداث المتزامنة", "EVENTS & VFX (${fxEvents.size})", MistMuted)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(26.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(SurfaceDark),
                                ) {
                                    fxEvents.forEach { ev ->
                                        val frac = (ev.t / dur).coerceIn(0f, 0.96f)
                                        val dotColor = if (ev.type == "vfx" || ev.type == "fire") AccentPurple else AccentEmerald
                                        Box(
                                            modifier = Modifier
                                                .offset(x = trackContentW * frac)
                                                .align(Alignment.CenterStart)
                                                .size(14.dp)
                                                .clip(CircleShape)
                                                .background(dotColor)
                                                .clickable { viewModel.seek(ev.t) },
                                        )
                                    }
                                }

                                // AUDIO lane
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("مسار الصوت (${audioClips.size})", style = MaterialTheme.typography.bodySmall, color = AccentEmerald)
                                    Text(
                                        text = "+ استيراد صوت",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = CyanBright,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { timelineAudioPicker.launch(arrayOf("audio/*")) }
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(SurfaceDark),
                                ) {
                                    audioClips.forEach { clip ->
                                        val startFrac = (clip.t / dur).coerceIn(0f, 0.95f)
                                        val widthFrac = (clip.dur / dur).coerceIn(0.06f, 1f - startFrac)
                                        Box(
                                            modifier = Modifier
                                                .offset(x = trackContentW * startFrac)
                                                .width(trackContentW * widthFrac)
                                                .fillMaxHeight()
                                                .padding(vertical = 3.dp)
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(if (clip.muted) MistWarm.copy(alpha = 0.35f) else AccentEmerald.copy(alpha = 0.45f))
                                                .clickable { viewModel.seek(clip.t) }
                                                .padding(horizontal = 5.dp),
                                            contentAlignment = Alignment.CenterStart,
                                        ) {
                                            Text(
                                                text = clip.name,
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                                color = PaperText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }

                            // Live Playhead Vertical Line across all tracks
                            val playFrac = (state.currentTime / dur).coerceIn(0f, 1f)
                            Box(
                                modifier = Modifier
                                    .offset(x = trackContentW * playFrac)
                                    .width(2.dp)
                                    .matchParentSize()
                                    .background(AmberPrimary.copy(alpha = 0.92f)),
                            )
                        }
                    }
                }
            }
        }

        // 3. Inline Clip Blend & Easing Curve Inspector (shown when a motion clip is selected)
        AnimatedVisibility(
            visible = selectedEvent != null,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            selectedEvent?.let { ev ->
                ClipBlendInspectorCard(
                    event = ev,
                    duration = dur,
                    viewModel = viewModel,
                    onClose = { selectedEventId = null },
                )
            }
        }

        // 4. Focused Shot Cinema Controls: Slow-Motion Curve, Camera Move, Lens FOV, Aspect Mask
        if (focusedShot != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = SurfaceElevated,
                border = BorderStroke(1.dp, BorderWarmStrong),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "إخراج اللقطة: ${focusedShot.title}",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = AmberPrimary,
                    )

                    Text("التصوير البطيء والسرعة (Slow-Motion)", style = MaterialTheme.typography.bodySmall, color = MistMuted)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(0.25f to "0.25x", 0.5f to "0.5x", 0.75f to "0.75x", 1f to "1x", 1.5f to "1.5x", 2f to "2x").forEach { (spd, lbl) ->
                            val selected = kotlin.math.abs(focusedShot.speed - spd) < 0.05f
                            PillSelectButton(
                                label = lbl,
                                selected = selected,
                                activeBg = if (spd < 0.95f) CyanBright else AmberPrimary,
                                activeFg = ObsidianNight,
                                onClick = { viewModel.updateShotSpeed(spd) },
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("constant" to "ثابت", "slow_in" to "دخول بطيء", "dip_mid" to "ذروة بطيئة").forEach { (cId, cLabel) ->
                            PillSelectButton(
                                label = cLabel,
                                selected = focusedShot.speedCurve == cId,
                                activeBg = AccentPurple,
                                activeFg = PaperText,
                                modifier = Modifier.weight(1f),
                                onClick = { viewModel.updateShotSpeed(focusedShot.speed, cId) },
                            )
                        }
                    }

                    Text("حركة الكاميرا السينمائية 3D", style = MaterialTheme.typography.bodySmall, color = MistMuted)
                    val moves = listOf(
                        "static" to "ثابت",
                        "dolly_in" to "دولي للداخل",
                        "dolly_out" to "دولي للخارج",
                        "orbit_360" to "مدار 360°",
                        "crane_rise" to "كرين علوي",
                        "low_angle" to "زاوية منخفضة",
                        "over_shoulder" to "فوق الكتف",
                        "tracking" to "تتبع",
                        "handheld" to "يدوي حي",
                        "whip_pan" to "بان سريع",
                        "dutch_tilt" to "إمالة درامية",
                        "drone_top" to "درون علوي",
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        moves.forEach { (mId, mLabel) ->
                            PillSelectButton(
                                label = mLabel,
                                selected = focusedShot.cameraMove == mId,
                                activeBg = CyanBright,
                                activeFg = ObsidianNight,
                                onClick = { viewModel.updateShotCameraMove(mId) },
                            )
                        }
                    }

                    LabeledAmberSlider(
                        label = "عدسة الكاميرا (FOV)",
                        valueText = "${focusedShot.camera.focalLength.toInt()}mm",
                        value = focusedShot.camera.focalLength,
                        valueRange = 18f..95f,
                        onValueChange = { viewModel.updateShotFocalLength(it) },
                    )

                    Text("إطار السينما", style = MaterialTheme.typography.bodySmall, color = MistMuted)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("none" to "كامل", "cinema_239" to "2.39:1", "wide_169" to "16:9", "vertical_916" to "9:16").forEach { (maskId, maskLbl) ->
                            PillSelectButton(
                                label = maskLbl,
                                selected = focusedShot.aspectMask == maskId,
                                activeBg = AmberPrimary,
                                activeFg = AmberOnPrimary,
                                modifier = Modifier.weight(1f),
                                onClick = { viewModel.updateShotAspectMask(maskId) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClipBlendInspectorCard(
    event: MotionEvent,
    duration: Float,
    viewModel: StudioViewModel,
    onClose: () -> Unit,
) {
    val evId = event.id ?: return
    val currentDur = (event.dur ?: 1.8f).coerceIn(0.4f, 15f)
    val blendIn = (event.blendIn ?: 0.30f).coerceIn(0f, 1.5f)
    val blendOut = (event.blendOut ?: 0.25f).coerceIn(0f, 1.5f)
    val weight = (event.layerWeight ?: 1.0f).coerceIn(0f, 1f)
    val easing = event.easing ?: "easeInOut"

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("timeline_clip_inspector"),
        shape = RoundedCornerShape(14.dp),
        color = AccentPurpleBg,
        border = BorderStroke(1.dp, AccentPurple.copy(alpha = 0.7f)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "محرر المزج والمنحنيات",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = PaperText,
                    )
                    Text(
                        text = "تحكم بالمدة، مناطق التداخل، ومنحنى الانتقال للموجة المحددة",
                        style = MaterialTheme.typography.labelSmall,
                        color = MistMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                HudSquareIconButton(
                    icon = Icons.Outlined.Close,
                    contentDescription = "إغلاق محرر الموجة",
                    tint = PaperSoft,
                    onClick = onClose,
                )
            }

            // Quick switch Domino animation wave if event is an action clip
            if (event.type == "action") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DominoCycleCatalog.programs.take(12).forEach { prog ->
                        PillSelectButton(
                            label = prog.label,
                            selected = event.anim == prog.id,
                            activeBg = AmberPrimary,
                            activeFg = AmberOnPrimary,
                            onClick = { viewModel.updateEvent(evId) { it.copy(anim = prog.id) } },
                        )
                    }
                }
            }

            // Timing & Blend sliders
            LabeledAmberSlider(
                label = "وقت البدء (Start)",
                valueText = "${"%.2f".format(event.t)}s",
                value = event.t,
                valueRange = 0f..maxOf(duration, 4f),
                onValueChange = { v -> viewModel.updateEvent(evId) { it.copy(t = v) } },
            )
            LabeledAmberSlider(
                label = "المدة (Duration)",
                valueText = "${"%.2f".format(currentDur)}s",
                value = currentDur,
                valueRange = 0.4f..12f,
                onValueChange = { v -> viewModel.updateEvent(evId) { it.copy(dur = v) } },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    LabeledAmberSlider(
                        label = "دخول متدرج",
                        valueText = "${"%.2f".format(blendIn)}s",
                        value = blendIn,
                        valueRange = 0f..1.5f,
                        onValueChange = { v -> viewModel.updateEvent(evId) { it.copy(blendIn = v) } },
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    LabeledAmberSlider(
                        label = "خروج متدرج",
                        valueText = "${"%.2f".format(blendOut)}s",
                        value = blendOut,
                        valueRange = 0f..1.5f,
                        onValueChange = { v -> viewModel.updateEvent(evId) { it.copy(blendOut = v) } },
                    )
                }
            }
            LabeledAmberSlider(
                label = "وزن الطبقة (Layer Blend Weight)",
                valueText = "${(weight * 100).toInt()}%",
                value = weight,
                valueRange = 0f..1f,
                onValueChange = { v -> viewModel.updateEvent(evId) { it.copy(layerWeight = v) } },
            )

            // Transition Curve Presets with live Canvas preview graphs
            Text(
                text = "منحنى الانتقال (Transition Curve)",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = CyanBright,
            )
            TransitionCurveCatalog.curves.chunked(3).forEach { rowCurves ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    rowCurves.forEach { curve ->
                        val active = easing == curve.id
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 64.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    viewModel.updateEvent(evId) { it.copy(easing = curve.id) }
                                }
                                .testTag("timeline_curve_${curve.id}"),
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) CyanSurface else ObsidianNight,
                            border = BorderStroke(1.dp, if (active) CyanBright else BorderWarm),
                        ) {
                            Column(
                                modifier = Modifier.padding(6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                CurveMiniGraph(
                                    easingId = curve.id,
                                    color = if (active) CyanBright else MistMuted,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(28.dp),
                                )
                                Text(
                                    text = curve.label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 10.sp,
                                    ),
                                    color = if (active) CyanBright else PaperSoft,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            // Duplicate with overlap & Delete actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { viewModel.duplicateEvent(evId) },
                    colors = ButtonDefaults.buttonColors(containerColor = CyanBright, contentColor = ObsidianNight),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("timeline_clip_duplicate_button"),
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("مضاعفة بتداخل", fontWeight = FontWeight.Bold, maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        viewModel.deleteEvent(evId)
                        onClose()
                    },
                    border = BorderStroke(1.dp, AccentCoral.copy(alpha = 0.65f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("timeline_clip_delete_button"),
                ) {
                    Icon(Icons.Outlined.Delete, contentDescription = "حذف الموجة", tint = AccentCoral, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("حذف", color = AccentCoral, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun CurveMiniGraph(
    easingId: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val pad = 4f
        val plotW = w - pad * 2f
        val plotH = h - pad * 2f

        // Subtle baseline & midline
        drawLine(
            color = Color.White.copy(alpha = 0.12f),
            start = Offset(pad, h - pad),
            end = Offset(w - pad, h - pad),
            strokeWidth = 1f,
        )
        val path = Path()
        val steps = 20
        for (i in 0..steps) {
            val u = i / steps.toFloat()
            val v = TransitionCurveCatalog.evaluate(u, easingId).coerceIn(0f, 1.12f)
            val x = pad + u * plotW
            val y = (h - pad) - (v / 1.12f) * plotH
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 3f, cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun TrackHeaderRow(arLabel: String, enTag: String, color: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(arLabel, style = MaterialTheme.typography.bodySmall, color = color)
        Text(enTag, style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin, fontSize = 10.sp), color = color)
    }
}
