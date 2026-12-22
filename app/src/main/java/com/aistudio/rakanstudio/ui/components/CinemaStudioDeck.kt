package com.aistudio.rakanstudio.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistudio.rakanstudio.engine.*
import com.aistudio.rakanstudio.ui.theme.*
import java.util.Locale
import java.util.UUID

enum class StudioDeckMode(val labelAr: String) {
    MOTION_DNA("Motion DNA وIK"),
    DIALOGUE("الحوار والتمثيل"),
    DIRECTOR("الكاميرات والمخرج"),
    PERFORMANCE("الأداء والفحص"),
}

/**
 * Unified Cinema Studio Control Deck layered over the Open Universal Engine Workshop.
 * Houses 4 cohesive live control modes plus a top telemetry strip (Camera · FPS · Cache · LOD).
 */
@Composable
fun CinemaStudioDeck(
    studioDoc: CinemaStudioDocument,
    sceneDoc: OpenSceneDocument,
    evaluated: List<EvaluatedWorldNode>,
    renderer: UniversalEngineRenderer,
    dialoguePlaying: Boolean,
    dialogueTimeSec: Float,
    onToggleDialoguePlay: () -> Unit,
    onUpdateStudioDoc: (CinemaStudioDocument) -> Unit,
    onUpdateSceneDoc: (OpenSceneDocument) -> Unit,
    onCloseDeck: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var mode by remember { mutableStateOf(StudioDeckMode.MOTION_DNA) }
    var fpsSnap by remember { mutableIntStateOf(renderer.measuredFps) }
    var evalMsSnap by remember { mutableFloatStateOf(renderer.lastFrameEvalMs) }
    var lodSnap by remember { mutableStateOf(renderer.lastLodStats) }
    var camLabelSnap by remember { mutableStateOf(renderer.activeCameraShotLabel) }
    var visemeSnap by remember { mutableStateOf(renderer.activeVisemeLabel) }

    LaunchedEffect(Unit) {
        while (true) {
            fpsSnap = renderer.measuredFps
            evalMsSnap = renderer.lastFrameEvalMs
            lodSnap = renderer.lastLodStats
            camLabelSnap = renderer.activeCameraShotLabel
            visemeSnap = renderer.activeVisemeLabel
            kotlinx.coroutines.delay(350L)
        }
    }

    val actors = remember(sceneDoc.entities) {
        sceneDoc.entities.filter { it.render.archetype == EntityArchetype.HUMANOID_RIG }
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = SurfaceHudSolid,
        border = BorderStroke(1.2.dp, AccentPurple.copy(alpha = 0.65f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Unified Header + Live Telemetry Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "لوحة تحكم الاستوديو السينمائي",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = PaperText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "$camLabelSnap · ${fpsSnap} FPS · كاش ${renderer.poseCache.hitRatePct()}% · L0:${lodSnap.lod0Count} L1:${lodSnap.lod1Count} L2:${lodSnap.lod2Count}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = IbmPlexArabic, letterSpacing = 0.sp),
                        color = CyanBright,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                HudSquareIconButton(
                    icon = Icons.Outlined.Close,
                    contentDescription = "إخفاء لوحة الاستوديو",
                    onClick = onCloseDeck,
                    modifier = Modifier.testTag("cinema_deck_close_btn"),
                )
            }

            // 4-Mode Selector Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StudioDeckMode.entries.forEach { m ->
                    val active = mode == m
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) AccentPurple else SurfaceElevated,
                        border = BorderStroke(1.dp, if (active) AccentPurple else BorderWarm),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { mode = m }
                            .testTag("studio_deck_mode_${m.name.lowercase()}"),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(
                                text = m.labelAr,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (active) FontWeight.Bold else FontWeight.Medium),
                                color = if (active) PaperText else PaperSoft,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Active Mode Body
            when (mode) {
                StudioDeckMode.MOTION_DNA -> MotionDnaDeckBody(
                    studioDoc = studioDoc,
                    entities = sceneDoc.entities,
                    onUpdate = onUpdateStudioDoc,
                )
                StudioDeckMode.DIALOGUE -> DialogueDeckBody(
                    studioDoc = studioDoc,
                    actors = actors,
                    dialoguePlaying = dialoguePlaying,
                    dialogueTimeSec = dialogueTimeSec,
                    activeVisemeLabel = visemeSnap,
                    onTogglePlay = onToggleDialoguePlay,
                    onUpdate = onUpdateStudioDoc,
                )
                StudioDeckMode.DIRECTOR -> DirectorAndCameraDeckBody(
                    studioDoc = studioDoc,
                    sceneDoc = sceneDoc,
                    evaluated = evaluated,
                    onUpdateStudioDoc = onUpdateStudioDoc,
                    onUpdateSceneDoc = onUpdateSceneDoc,
                )
                StudioDeckMode.PERFORMANCE -> PerformanceAndValidationDeckBody(
                    studioDoc = studioDoc,
                    sceneDoc = sceneDoc,
                    renderer = renderer,
                    evalMsSnap = evalMsSnap,
                    lodSnap = lodSnap,
                    onUpdate = onUpdateStudioDoc,
                )
            }
        }
    }
}

@Composable
private fun MotionDnaDeckBody(
    studioDoc: CinemaStudioDocument,
    entities: List<EntityNode>,
    onUpdate: (CinemaStudioDocument) -> Unit,
) {
    val dna = studioDoc.motionDna
    LazyColumn(
        modifier = Modifier.height(210.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MotionDnaPresetId.entries.forEach { preset ->
                    val selected = dna.presetId == preset
                    FilterChip(
                        selected = selected,
                        onClick = {
                            onUpdate(
                                studioDoc.copy(
                                    motionDna = dna.copy(
                                        presetId = preset,
                                        anticipation01 = preset.anticipation01,
                                        followThrough01 = preset.followThrough01,
                                        secondaryLag01 = preset.secondaryLag01,
                                        proceduralBalance01 = preset.proceduralBalance01,
                                        footGroundLock = preset.footGroundLock,
                                    ),
                                ),
                            )
                        },
                        label = { Text(preset.labelAr, maxLines = 1) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("dna_preset_${preset.name.lowercase()}"),
                    )
                }
            }
        }
        item {
            Surface(shape = RoundedCornerShape(12.dp), color = SurfaceElevated, border = BorderStroke(1.dp, BorderWarm)) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    DeckSlider("الاستباق", dna.anticipation01, 0f..1f, "${(dna.anticipation01 * 100).toInt()}%", AmberPrimary) {
                        onUpdate(studioDoc.copy(motionDna = dna.copy(anticipation01 = it)))
                    }
                    DeckSlider("التتابع", dna.followThrough01, 0f..1f, "${(dna.followThrough01 * 100).toInt()}%", CyanBright) {
                        onUpdate(studioDoc.copy(motionDna = dna.copy(followThrough01 = it)))
                    }
                    DeckSlider("التأخر الثانوي", dna.secondaryLag01, 0f..1f, "${(dna.secondaryLag01 * 100).toInt()}%", AccentPurple) {
                        onUpdate(studioDoc.copy(motionDna = dna.copy(secondaryLag01 = it)))
                    }
                    DeckSlider("ميل السطح", dna.terrainSlopeDeg, -20f..20f, "${dna.terrainSlopeDeg.toInt()}°", AccentEmerald) {
                        onUpdate(studioDoc.copy(motionDna = dna.copy(terrainSlopeDeg = it)))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("تثبيت القدم بالأرض", style = MaterialTheme.typography.bodySmall, color = PaperSoft)
                        Switch(checked = dna.footGroundLock, onCheckedChange = { onUpdate(studioDoc.copy(motionDna = dna.copy(footGroundLock = it))) })
                    }
                }
            }
        }
        item {
            Surface(shape = RoundedCornerShape(12.dp), color = SurfaceElevated, border = BorderStroke(1.dp, BorderCyan)) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("الحركيات العكسية والتفاعل (2-Bone IK)", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = CyanBright)
                        Switch(checked = dna.ikEnabled, onCheckedChange = { onUpdate(studioDoc.copy(motionDna = dna.copy(ikEnabled = it))) })
                    }
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        InteractionActionType.entries.forEach { act ->
                            FilterChip(
                                selected = dna.interactionType == act,
                                onClick = { onUpdate(studioDoc.copy(motionDna = dna.copy(interactionType = act))) },
                                label = { Text(act.labelAr, maxLines = 1) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        entities.take(8).forEach { ent ->
                            FilterChip(
                                selected = dna.ikTargetEntityId == ent.id,
                                onClick = { onUpdate(studioDoc.copy(motionDna = dna.copy(ikTargetEntityId = ent.id))) },
                                label = { Text("هدف: ${ent.name}", maxLines = 1) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DialogueDeckBody(
    studioDoc: CinemaStudioDocument,
    actors: List<EntityNode>,
    dialoguePlaying: Boolean,
    dialogueTimeSec: Float,
    activeVisemeLabel: String,
    onTogglePlay: () -> Unit,
    onUpdate: (CinemaStudioDocument) -> Unit,
) {
    var draftText by remember { mutableStateOf("نحن أقوى عندما نتعاون!") }
    var draftTone by remember { mutableStateOf(DeliveryTone.RESOLUTE) }
    val evalState = remember(studioDoc.dialogueLines, dialogueTimeSec, dialoguePlaying) {
        DialogueAndLipSyncEngine.evaluate(studioDoc.dialogueLines, dialogueTimeSec, dialoguePlaying)
    }

    LazyColumn(
        modifier = Modifier.height(210.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onTogglePlay,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (dialoguePlaying) AccentCoral else AmberPrimary,
                        contentColor = if (dialoguePlaying) PaperText else AmberOnPrimary,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("dialogue_play_toggle_btn"),
                ) {
                    Icon(if (dialoguePlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (dialoguePlaying) "إيقاف" else "تشغيل الحوار")
                }
                StatusPillBadge(
                    text = "شفاه: $activeVisemeLabel",
                    tint = AccentEmerald,
                    containerColor = AccentEmeraldBg,
                )
            }
        }
        evalState.activeLine?.let { line ->
            item {
                Surface(shape = RoundedCornerShape(10.dp), color = ObsidianNight, border = BorderStroke(1.dp, AmberBorder)) {
                    Column(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                        Text(line.text, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold), color = PaperText)
                        Text("النبرة: ${line.tone.labelAr} · تفاعل: ${line.interaction.labelAr}", style = MaterialTheme.typography.labelSmall, color = AmberPrimary)
                    }
                }
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    singleLine = true,
                    label = { Text("سطر حوار جديد") },
                    modifier = Modifier.weight(1f).testTag("dialogue_text_input"),
                )
                Button(
                    onClick = {
                        if (actors.isEmpty() || draftText.isBlank()) return@Button
                        val spk = actors[studioDoc.dialogueLines.size % actors.size].id
                        val lst = actors[(studioDoc.dialogueLines.size + 1) % actors.size].id
                        val added = DialogueLine(
                            id = "dl_${UUID.randomUUID().toString().take(6)}",
                            speakerId = spk,
                            listenerId = lst,
                            text = draftText.trim(),
                            tone = draftTone,
                            durationSec = (draftText.length / 8f).coerceIn(2.2f, 6.0f),
                        )
                        onUpdate(studioDoc.copy(dialogueLines = DialogueAndLipSyncEngine.packTimeline(studioDoc.dialogueLines + added)))
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("dialogue_add_line_btn"),
                ) {
                    Text("إضافة")
                }
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DeliveryTone.entries.forEach { t ->
                    FilterChip(
                        selected = draftTone == t,
                        onClick = { draftTone = t },
                        label = { Text(t.labelAr, maxLines = 1) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }
        items(studioDoc.dialogueLines, key = { it.id }) { line ->
            val spkName = actors.find { it.id == line.speakerId }?.name ?: "متحدث"
            Surface(shape = RoundedCornerShape(10.dp), color = SurfaceElevated, border = BorderStroke(1.dp, BorderWarm)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("$spkName (${line.tone.labelAr})", style = MaterialTheme.typography.labelSmall, color = CyanBright)
                        Text(line.text, style = MaterialTheme.typography.bodySmall, color = PaperText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = {
                        val rem = studioDoc.dialogueLines.filterNot { it.id == line.id }
                        onUpdate(studioDoc.copy(dialogueLines = DialogueAndLipSyncEngine.packTimeline(rem)))
                    }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "حذف السطر", tint = AccentCoral, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DirectorAndCameraDeckBody(
    studioDoc: CinemaStudioDocument,
    sceneDoc: OpenSceneDocument,
    evaluated: List<EvaluatedWorldNode>,
    onUpdateStudioDoc: (CinemaStudioDocument) -> Unit,
    onUpdateSceneDoc: (OpenSceneDocument) -> Unit,
) {
    var intentText by remember { mutableStateOf(studioDoc.lastIntentPrompt) }
    var lastPlan by remember { mutableStateOf<IntentPlanResult?>(null) }
    val cam = studioDoc.cameraConfig
    val audit = remember(evaluated, studioDoc.dialogueLines, studioDoc.motionDna, cam) {
        CinemaDirectorAndCameraEngine.auditScene(evaluated, studioDoc.dialogueLines, studioDoc.motionDna, cam)
    }

    LazyColumn(
        modifier = Modifier.height(210.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Multi-Camera Switcher
        item {
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CameraShotType.entries.forEach { shot ->
                    FilterChip(
                        selected = cam.shotType == shot,
                        onClick = {
                            onUpdateStudioDoc(
                                studioDoc.copy(
                                    cameraConfig = cam.copy(shotType = shot, focalLengthMm = shot.defaultFocalMm, fovDeg = shot.defaultFovDeg),
                                ),
                            )
                        },
                        label = { Text(shot.labelAr, maxLines = 1) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("cam_shot_${shot.name.lowercase()}"),
                    )
                }
            }
        }
        item {
            Surface(shape = RoundedCornerShape(12.dp), color = SurfaceElevated, border = BorderStroke(1.dp, BorderWarm)) {
                Column(modifier = Modifier.padding(8.dp)) {
                    DeckSlider("العدسة FOV", cam.fovDeg, 22f..68f, "${cam.fovDeg.toInt()}°", CyanBright) {
                        onUpdateStudioDoc(studioDoc.copy(cameraConfig = cam.copy(fovDeg = it)))
                    }
                    DeckSlider("التعريض", cam.exposureGain, 0.6f..1.4f, String.format(Locale.US, "%.2f", cam.exposureGain), AmberPrimary) {
                        onUpdateStudioDoc(studioDoc.copy(cameraConfig = cam.copy(exposureGain = it)))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("تغطية الحوار التلقائية (180°)", style = MaterialTheme.typography.bodySmall, color = PaperSoft)
                        Switch(checked = cam.autoCoverageEnabled, onCheckedChange = { onUpdateStudioDoc(studioDoc.copy(cameraConfig = cam.copy(autoCoverageEnabled = it))) })
                    }
                }
            }
        }
        // Offline Local Intent Director
        item {
            Surface(shape = RoundedCornerShape(12.dp), color = SurfaceElevated, border = BorderStroke(1.dp, AccentPurple.copy(alpha = 0.5f))) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("المخرج المحلي الذكي (دون إنترنت)", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = AccentPurple)
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CinemaDirectorAndCameraEngine.quickIntentsAr.forEach { q ->
                            ActionMiniChip(q, Icons.Outlined.AutoFixHigh, AccentPurple, "intent_chip") {
                                intentText = q
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = intentText,
                            onValueChange = { intentText = it },
                            singleLine = true,
                            label = { Text("اكتب النية الإخراجية") },
                            modifier = Modifier.weight(1f).testTag("director_intent_input"),
                        )
                        Button(
                            onClick = {
                                val plan = CinemaDirectorAndCameraEngine.planFromIntent(intentText)
                                lastPlan = plan
                                val actors = sceneDoc.entities.filter { it.render.archetype == EntityArchetype.HUMANOID_RIG }
                                val targetId = actors.getOrNull(1)?.id
                                val newLine = if (actors.size >= 2) {
                                    DialogueLine(
                                        id = "dl_intent_${System.currentTimeMillis() % 10000}",
                                        speakerId = actors[0].id,
                                        listenerId = actors[1].id,
                                        text = plan.suggestedLineAr,
                                        tone = plan.suggestedTone,
                                        durationSec = 3.2f,
                                        interaction = plan.interaction,
                                    )
                                } else null
                                onUpdateStudioDoc(
                                    studioDoc.copy(
                                        lastIntentPrompt = intentText,
                                        motionDna = studioDoc.motionDna.copy(
                                            presetId = plan.motionDnaPreset,
                                            anticipation01 = plan.motionDnaPreset.anticipation01,
                                            followThrough01 = plan.motionDnaPreset.followThrough01,
                                            secondaryLag01 = plan.motionDnaPreset.secondaryLag01,
                                            interactionType = plan.interaction,
                                            ikTargetEntityId = targetId,
                                        ),
                                        cameraConfig = cam.copy(shotType = plan.suggestedCamera),
                                        dialogueLines = if (newLine != null) DialogueAndLipSyncEngine.packTimeline(listOf(newLine) + studioDoc.dialogueLines.take(5)) else studioDoc.dialogueLines,
                                    ),
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentPurple, contentColor = PaperText),
                            modifier = Modifier.heightIn(min = 48.dp).testTag("director_apply_intent_btn"),
                        ) {
                            Text("تنفيذ")
                        }
                    }
                    lastPlan?.let { p ->
                        Text(p.summaryAr, style = MaterialTheme.typography.bodySmall, color = AccentEmerald)
                        p.stagesAr.forEach { st ->
                            Text(st, style = MaterialTheme.typography.labelSmall, color = PaperSoft)
                        }
                    }
                }
            }
        }
        // Smart Cinema Review Audit (#35, #62, #64) with One-Tap Auto-Fix
        items(audit, key = { it.id }) { issue ->
            val col = when (issue.severity) {
                IssueSeverity.PASS -> AccentEmerald
                IssueSeverity.WARNING -> AmberPrimary
                IssueSeverity.ERROR -> AccentCoral
            }
            Surface(shape = RoundedCornerShape(10.dp), color = ObsidianNight, border = BorderStroke(1.dp, col.copy(alpha = 0.5f))) {
                Row(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(issue.titleAr, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = col)
                        Text(issue.detailAr, style = MaterialTheme.typography.bodySmall, color = MistMuted)
                    }
                    issue.autoFixLabelAr?.let { label ->
                        TextButton(
                            onClick = {
                                when {
                                    issue.id.startsWith("spatial_") -> {
                                        val actors = sceneDoc.entities.filter { it.render.archetype == EntityArchetype.HUMANOID_RIG }
                                        if (actors.size >= 2) {
                                            val moveId = actors[1].id
                                            val nextEnts = sceneDoc.entities.map {
                                                if (it.id == moveId) it.copy(transform = it.transform.copy(position = it.transform.position.copy(x = it.transform.position.x + 6f)))
                                                else it
                                            }
                                            onUpdateSceneDoc(sceneDoc.copy(entities = nextEnts))
                                        }
                                    }
                                    issue.id == "listener_frozen" -> {
                                        val nextEnts = sceneDoc.entities.map {
                                            it.copy(
                                                eyeTracking = it.eyeTracking.copy(enabled = true),
                                                animationLayers = it.animationLayers.withUpdated(AnimationLayerType.HEAD) { l -> l.copy(enabled = true) },
                                            )
                                        }
                                        onUpdateSceneDoc(sceneDoc.copy(entities = nextEnts))
                                    }
                                    issue.id == "coverage_static" -> onUpdateStudioDoc(studioDoc.copy(cameraConfig = cam.copy(autoCoverageEnabled = true)))
                                    issue.id == "ik_ground_off" -> onUpdateStudioDoc(studioDoc.copy(motionDna = studioDoc.motionDna.copy(footGroundLock = true)))
                                }
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(label, color = CyanBright)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PerformanceAndValidationDeckBody(
    studioDoc: CinemaStudioDocument,
    sceneDoc: OpenSceneDocument,
    renderer: UniversalEngineRenderer,
    evalMsSnap: Float,
    lodSnap: LodStats,
    onUpdate: (CinemaStudioDocument) -> Unit,
) {
    val lod = studioDoc.lodSettings
    var validationResults by remember { mutableStateOf<List<ValidationCheckResult>>(emptyList()) }

    LazyColumn(
        modifier = Modifier.height(210.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            Surface(shape = RoundedCornerShape(12.dp), color = SurfaceElevated, border = BorderStroke(1.dp, BorderWarm)) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("مستويات التفاصيل التكيفية (Adaptive LOD)", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = CyanBright)
                        Switch(checked = lod.enabled, onCheckedChange = { onUpdate(studioDoc.copy(lodSettings = lod.copy(enabled = it))) })
                    }
                    Text(
                        text = "زمن الإطار: ${String.format(Locale.US, "%.2f", evalMsSnap)} ms · LOD0:${lodSnap.lod0Count} · LOD1:${lodSnap.lod1Count} · LOD2:${lodSnap.lod2Count}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MistMuted,
                    )
                    DeckSlider("مدى LOD0", lod.lod0MaxDistCm, 18f..80f, "${lod.lod0MaxDistCm.toInt()} سم", AccentEmerald) {
                        onUpdate(studioDoc.copy(lodSettings = lod.copy(lod0MaxDistCm = it)))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("الذاكرة المؤقتة (${renderer.poseCache.size()} وضعية · إصابة ${renderer.poseCache.hitRatePct()}%)", style = MaterialTheme.typography.bodySmall, color = PaperSoft)
                        TextButton(onClick = { renderer.poseCache.clear() }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("مسح", color = AccentCoral)
                        }
                    }
                }
            }
        }
        item {
            Button(
                onClick = {
                    validationResults = EngineValidationSuite.runAll(
                        entities = sceneDoc.entities,
                        dialogueLines = studioDoc.dialogueLines,
                        motionDna = studioDoc.motionDna,
                        camConfig = studioDoc.cameraConfig,
                        lodSettings = lod,
                        cache = renderer.poseCache,
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = AccentEmerald, contentColor = ObsidianNight),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("engine_run_validation_btn"),
            ) {
                Icon(Icons.Outlined.Verified, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("تشغيل اختبار التحقق الذاتي للأنظمة", fontWeight = FontWeight.Bold)
            }
        }
        items(validationResults, key = { it.systemLabelAr }) { res ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ObsidianNight,
                border = BorderStroke(1.dp, if (res.passed) AccentEmerald.copy(alpha = 0.5f) else AccentCoral),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = if (res.passed) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                        contentDescription = null,
                        tint = if (res.passed) AccentEmerald else AccentCoral,
                        modifier = Modifier.size(18.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(res.systemLabelAr, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = PaperText)
                        Text(res.detailAr, style = MaterialTheme.typography.bodySmall, color = MistMuted)
                    }
                    Text(res.metricAr, style = MaterialTheme.typography.labelSmall, color = CyanBright)
                }
            }
        }
    }
}

@Composable
private fun DeckSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    display: String,
    accent: Color,
    onChange: (Float) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = PaperSoft, modifier = Modifier.width(68.dp), maxLines = 1)
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent, inactiveTrackColor = BorderWarm),
            modifier = Modifier.weight(1f),
        )
        Text(display, style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin), color = accent, modifier = Modifier.width(46.dp))
    }
}
