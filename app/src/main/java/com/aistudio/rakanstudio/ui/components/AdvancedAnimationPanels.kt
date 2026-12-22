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

/**
 * System 7: Layered Animation Architecture panel (7 non-destructive layers with
 * independent enable toggle, Override/Additive blend mode, and weight slider).
 */
@Composable
fun AnimationLayersTabPanel(
    node: EntityNode?,
    onUpdate: (EntityNode) -> Unit,
) {
    if (node == null) {
        EmptySelectionNotice("اختر شخصية أو كياناً عظمياً لضبط طبقات الحركة السبع.")
        return
    }
    LazyColumn(
        modifier = Modifier.height(215.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "طبقات الحركة المترابطة (7 طبقات)",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = AmberPrimary,
                )
                Text(
                    text = "تعمل معاً دون إلغاء",
                    style = MaterialTheme.typography.labelSmall,
                    color = MistMuted,
                )
            }
        }
        items(AnimationLayerType.entries, key = { it.name }) { type ->
            val layer = node.animationLayers.layerFor(type)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (layer.enabled) SurfaceElevated else ObsidianNight,
                border = BorderStroke(1.dp, if (layer.enabled) BorderWarmStrong else BorderWarm),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = type.labelAr,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (layer.enabled) PaperText else MistMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = type.descriptionAr,
                                style = MaterialTheme.typography.bodySmall,
                                color = MistMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (layer.blendMode == LayerBlendMode.ADDITIVE) AccentPurpleBg else CyanSurface,
                            border = BorderStroke(1.dp, if (layer.blendMode == LayerBlendMode.ADDITIVE) AccentPurple.copy(alpha = 0.5f) else BorderCyan),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    val nextMode = if (layer.blendMode == LayerBlendMode.ADDITIVE) LayerBlendMode.OVERRIDE else LayerBlendMode.ADDITIVE
                                    onUpdate(
                                        node.copy(
                                            animationLayers = node.animationLayers.withUpdated(type) { it.copy(blendMode = nextMode) },
                                        ),
                                    )
                                }
                                .testTag("layer_mode_${type.name.lowercase()}"),
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                Text(
                                    text = layer.blendMode.labelAr,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (layer.blendMode == LayerBlendMode.ADDITIVE) AccentPurple else CyanBright,
                                    maxLines = 1,
                                )
                            }
                        }
                        Switch(
                            checked = layer.enabled,
                            onCheckedChange = { checked ->
                                onUpdate(
                                    node.copy(
                                        animationLayers = node.animationLayers.withUpdated(type) { it.copy(enabled = checked) },
                                    ),
                                )
                            },
                            modifier = Modifier.testTag("layer_toggle_${type.name.lowercase()}"),
                        )
                    }
                    if (layer.enabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "الوزن ${(layer.weight * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin),
                                color = AmberPrimary,
                                modifier = Modifier.width(68.dp),
                            )
                            Slider(
                                value = layer.weight,
                                onValueChange = { w ->
                                    onUpdate(
                                        node.copy(
                                            animationLayers = node.animationLayers.withUpdated(type) { it.copy(weight = w) },
                                        ),
                                    )
                                },
                                valueRange = 0f..1f,
                                colors = SliderDefaults.colors(
                                    thumbColor = AmberPrimary,
                                    activeTrackColor = AmberPrimary,
                                    inactiveTrackColor = BorderWarm,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("layer_weight_${type.name.lowercase()}"),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Systems 8, 9 & 10: Precompiled Motion Graph, Motion Matching & Motion Retargeting panel.
 */
@Composable
fun MotionAndRetargetTabPanel(
    node: EntityNode?,
    allEntities: List<EntityNode>,
    onUpdate: (EntityNode) -> Unit,
) {
    if (node == null) {
        EmptySelectionNotice("اختر كياناً لتشغيل رسم الحركة المسبق والمطابقة وإعادة الاستهداف.")
        return
    }
    val mg = node.motionGraph
    val match = remember(mg) { MotionGraphAndMatching.matchBestMotion(mg) }
    val retargetCandidates = remember(allEntities, node.id) {
        allEntities.filter { it.id != node.id && (it.rig?.hasSkeleton == true || it.render.archetype == EntityArchetype.HUMANOID_RIG) }
    }
    val retargetSource = retargetCandidates.find { it.id == node.rig?.retargetSourceId }
    val retargetReport = remember(retargetSource, node) {
        retargetSource?.let { MotionRetargeter.buildReport(it, node) }
    }

    LazyColumn(
        modifier = Modifier.height(215.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Motion Matching Live Diagnostics Card
        item {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ObsidianNight,
                border = BorderStroke(1.dp, AccentEmerald.copy(alpha = 0.5f)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPillBadge(
                            text = "مطابقة: ${match.matchedClip.labelAr}",
                            tint = AccentEmerald,
                            containerColor = AccentEmeraldBg,
                        )
                        Text(
                            text = "تكلفة ${String.format(Locale.US, "%.2f", match.matchCost)} · دمج ${String.format(Locale.US, "%.2f", match.transitionBlendSec)}ث",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = IbmPlexArabic, letterSpacing = 0.sp),
                            color = CyanBright,
                        )
                    }
                    Text(
                        text = "المسار المسبق: ${match.recommendedPath.joinToString(" ← ") { it.labelAr }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = PaperSoft,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Motion Graph state chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MotionGraphStateId.entries.forEach { stateId ->
                    val active = mg.activeState == stateId
                    FilterChip(
                        selected = active,
                        onClick = {
                            val suggestedSpeed = when (stateId) {
                                MotionGraphStateId.IDLE, MotionGraphStateId.RECOVER -> 0f
                                MotionGraphStateId.OBSERVE, MotionGraphStateId.INTERACT -> 0.08f
                                MotionGraphStateId.SNEAK -> 0.25f
                                MotionGraphStateId.WALK -> 0.45f
                                MotionGraphStateId.COMBAT_AIM -> 0.14f
                                MotionGraphStateId.RUN -> 0.88f
                                MotionGraphStateId.JUMP -> 0.92f
                            }
                            onUpdate(node.copy(motionGraph = mg.copy(activeState = stateId, targetSpeed01 = suggestedSpeed)))
                        },
                        label = { Text(stateId.labelAr, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AmberDim,
                            selectedLabelColor = AmberPrimary,
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("mg_state_${stateId.name.lowercase()}"),
                    )
                }
            }
        }

        // Speed / Heading / Intensity + Motion Matching Toggle
        item {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SurfaceElevated,
                border = BorderStroke(1.dp, BorderWarm),
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("المطابقة التفاعلية (Motion Matching)", style = MaterialTheme.typography.labelMedium, color = PaperText)
                        Switch(
                            checked = mg.motionMatchingEnabled,
                            onCheckedChange = { onUpdate(node.copy(motionGraph = mg.copy(motionMatchingEnabled = it))) },
                            modifier = Modifier.testTag("motion_matching_toggle"),
                        )
                    }
                    LabeledEngineSlider("السرعة", mg.targetSpeed01, 0f..1f, "${(mg.targetSpeed01 * 100).toInt()}%", AmberPrimary) {
                        onUpdate(node.copy(motionGraph = mg.copy(targetSpeed01 = it)))
                    }
                    LabeledEngineSlider("الاتجاه", mg.desiredHeadingDeg, -90f..90f, "${mg.desiredHeadingDeg.toInt()}°", CyanBright) {
                        onUpdate(node.copy(motionGraph = mg.copy(desiredHeadingDeg = it)))
                    }
                    LabeledEngineSlider("الشدة", mg.intensity01, 0.1f..1f, "${(mg.intensity01 * 100).toInt()}%", AccentPurple) {
                        onUpdate(node.copy(motionGraph = mg.copy(intensity01 = it)))
                    }
                }
            }
        }

        // Motion Retargeting Section
        item {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SurfaceElevated,
                border = BorderStroke(1.dp, AccentPurple.copy(alpha = 0.45f)),
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "إعادة استهداف الحركة (Retargeting)",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = AccentPurple,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = node.rig?.retargetSourceId == null,
                            onClick = {
                                val r = node.rig ?: RigComponent(hasSkeleton = true, boneCount = 18)
                                onUpdate(node.copy(rig = r.copy(retargetSourceId = null)))
                            },
                            label = { Text("حركة ذاتية") },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                        retargetCandidates.forEach { src ->
                            FilterChip(
                                selected = node.rig?.retargetSourceId == src.id,
                                onClick = {
                                    val r = node.rig ?: RigComponent(hasSkeleton = true, boneCount = 18)
                                    onUpdate(node.copy(rig = r.copy(retargetSourceId = src.id)))
                                },
                                label = { Text("من: ${src.name}", maxLines = 1) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                    retargetReport?.let { rep ->
                        Text(
                            text = "نسبة الطول ${String.format(Locale.US, "%.2f", rep.heightRatio)}× · فرق العظام ${rep.boneCountDelta} · مفاصل متوافقة ${rep.matchedSemanticRoles}/${rep.totalTargetRoles}",
                            style = MaterialTheme.typography.bodySmall,
                            color = AccentEmerald,
                        )
                    } ?: Text(
                        text = "اربط هذا الكيان بشخصية مصدر لنقل حركتها ومشاعرها مع مواءمة الطول تلقائياً.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MistMuted,
                    )
                }
            }
        }
    }
}

/**
 * Systems 20 & 21: Multi-Emotion Blending & Eye Tracking control panel.
 */
@Composable
fun EmotionsAndGazeTabPanel(
    node: EntityNode?,
    allEntities: List<EntityNode>,
    onUpdate: (EntityNode) -> Unit,
) {
    if (node == null) {
        EmptySelectionNotice("اختر شخصية لضبط خلط المشاعر وتتبع العينين والرمش.")
        return
    }
    val emo = node.emotions
    val gaze = node.eyeTracking
    val otherEntities = remember(allEntities, node.id) { allEntities.filter { it.id != node.id } }

    LazyColumn(
        modifier = Modifier.height(215.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Quick Dramatic Emotion Combo Presets
        item {
            Text(
                text = "خلطات المشاعر المركّبة (تنعكس على الوجه والجسم)",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = AmberPrimary,
            )
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                EmotionAndEyeSolver.comboPresets.forEach { preset ->
                    val selected = emo.activeComboLabel == preset.labelAr
                    FilterChip(
                        selected = selected,
                        onClick = {
                            onUpdate(
                                node.copy(
                                    emotions = emo.copy(
                                        weights = preset.weights,
                                        activeComboLabel = preset.labelAr,
                                    ),
                                ),
                            )
                        },
                        label = { Text(preset.labelAr, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentPurpleBg,
                            selectedLabelColor = AccentPurple,
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("emotion_combo_${preset.id}"),
                    )
                }
            }
        }

        // 6 Emotion weight sliders
        item {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SurfaceElevated,
                border = BorderStroke(1.dp, BorderWarm),
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    EmotionType.entries.forEach { type ->
                        val w = emo.weightOf(type)
                        LabeledEngineSlider(
                            label = type.labelAr,
                            value = w,
                            range = 0f..1f,
                            display = "${(w * 100).toInt()}%",
                            accent = Color(type.accentRgb or 0xFF000000.toInt()),
                        ) { next ->
                            val updated = emo.weights.toMutableMap().apply { put(type, next) }
                            onUpdate(node.copy(emotions = emo.copy(weights = updated, activeComboLabel = null)))
                        }
                    }
                }
            }
        }

        // Eye Tracking controls
        item {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SurfaceElevated,
                border = BorderStroke(1.dp, BorderCyan),
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("تتبع العينين والنظرات (Eye Tracking)", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = CyanBright)
                        Switch(
                            checked = gaze.enabled,
                            onCheckedChange = { onUpdate(node.copy(eyeTracking = gaze.copy(enabled = it))) },
                            modifier = Modifier.testTag("eye_tracking_toggle"),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = gaze.targetEntityId == null && gaze.trackCamera,
                            onClick = { onUpdate(node.copy(eyeTracking = gaze.copy(targetEntityId = null, trackCamera = true))) },
                            label = { Text("الكاميرا") },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                        FilterChip(
                            selected = gaze.targetEntityId == null && !gaze.trackCamera,
                            onClick = { onUpdate(node.copy(eyeTracking = gaze.copy(targetEntityId = null, trackCamera = false))) },
                            label = { Text("أمامي ثابت") },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                        otherEntities.take(8).forEach { target ->
                            FilterChip(
                                selected = gaze.targetEntityId == target.id,
                                onClick = { onUpdate(node.copy(eyeTracking = gaze.copy(targetEntityId = target.id, trackCamera = false))) },
                                label = { Text(target.name, maxLines = 1) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = gaze.autoBlink,
                                onCheckedChange = { onUpdate(node.copy(eyeTracking = gaze.copy(autoBlink = it))) },
                            )
                            Text("رمش تلقائي", style = MaterialTheme.typography.bodySmall, color = PaperSoft)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = gaze.microSaccades,
                                onCheckedChange = { onUpdate(node.copy(eyeTracking = gaze.copy(microSaccades = it))) },
                            )
                            Text("حركات دقيقة", style = MaterialTheme.typography.bodySmall, color = PaperSoft)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Systems 11 & 22: Advanced Skeletal Rigging & Rig Presets panel
 * (Humanoid, Quadruped, Robot, Creature + interactive custom bone/limb chain builder).
 */
@Composable
fun RigPresetsTabPanel(
    node: EntityNode?,
    presets: List<RigPresetTemplate>,
    rigLibrary: AdvancedRigPresets,
    onApplyPreset: (RigPresetTemplate) -> Unit,
    onUpdateNode: (EntityNode) -> Unit,
    onSaveCustomPreset: (RigPresetTemplate) -> Unit,
    onDeleteCustomPreset: (String) -> Unit,
) {
    if (node == null) {
        EmptySelectionNotice("اختر كياناً لتطبيق قالب هيكل عظمي أو إضافة عظام وأطراف جديدة.")
        return
    }
    var customBoneName by remember { mutableStateOf("طرف_إضافي") }
    val rig = node.rig
    val customCount = rig?.bones?.count { it.isCustomAdded } ?: 0
    val ikCount = rig?.bones?.count { it.solverType == ChainSolverType.IK_TWO_BONE } ?: 0

    LazyColumn(
        modifier = Modifier.height(215.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Active rig summary + Save Custom button
        item {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ObsidianNight,
                border = BorderStroke(1.dp, BorderWarmStrong),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "الهيكل النشط: ${rig?.rigCategory?.labelAr ?: "بدون هيكل"}",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = CyanBright,
                        )
                        Text(
                            text = "${rig?.boneCount ?: 0} عظمة · $ikCount مفاصل IK · $customCount مضافة",
                            style = MaterialTheme.typography.bodySmall,
                            color = MistMuted,
                        )
                    }
                    if (rig != null && rig.bones.isNotEmpty()) {
                        ActionMiniChip("حفظ كقالب", Icons.Outlined.BookmarkAdd, AmberPrimary, "rig_save_custom_btn") {
                            val tpl = RigPresetTemplate(
                                id = "rig_custom_${System.currentTimeMillis() % 100000}",
                                nameAr = "هيكل ${node.name} (${rig.boneCount})",
                                category = RigCategory.CUSTOM,
                                descriptionAr = "هيكل مخصّص يحتوي على $customCount عظمة مضافة.",
                                targetHeightCm = rig.targetHeightCm,
                                limbRatioScale = rig.limbRatioScale,
                                bones = rig.bones,
                                isBuiltIn = false,
                                accentHex = 0xFFA855F7,
                            )
                            onSaveCustomPreset(tpl)
                        }
                    }
                }
            }
        }

        // 4 Built-in + Custom Rig Preset Cards
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                presets.forEach { preset ->
                    val active = rig?.presetId == preset.id
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (active) AmberDim else SurfaceElevated,
                        border = BorderStroke(1.dp, if (active) AmberBorder else Color(preset.accentHex).copy(alpha = 0.5f)),
                        modifier = Modifier
                            .width(196.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onApplyPreset(preset) }
                            .testTag("rig_preset_${preset.id}"),
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                StatusPillBadge(
                                    text = preset.category.labelAr,
                                    tint = Color(preset.accentHex),
                                    containerColor = Color(preset.accentHex).copy(alpha = 0.16f),
                                )
                                if (!preset.isBuiltIn) {
                                    IconButton(onClick = { onDeleteCustomPreset(preset.id) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "حذف القالب", tint = AccentCoral, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            Text(preset.nameAr, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = PaperText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(preset.descriptionAr, style = MaterialTheme.typography.bodySmall, color = MistMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // Interactive Add Limb Chain & Custom Bone Builder
        item {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SurfaceElevated,
                border = BorderStroke(1.dp, AccentPurple.copy(alpha = 0.45f)),
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "إضافة أطراف وعظام جديدة للهيكل",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = AccentPurple,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        LimbChainKind.entries.forEach { kind ->
                            ActionMiniChip("+ ${kind.labelAr}", Icons.Outlined.AddLink, CyanBright, "rig_add_${kind.name.lowercase()}") {
                                val baseRig = rig ?: rigLibrary.builtInPresets.first().let {
                                    RigComponent(hasSkeleton = true, boneCount = it.bones.size, bones = it.bones, presetId = it.id)
                                }
                                val nextRig = rigLibrary.addLimbChain(baseRig, kind, parentIndex = 1)
                                onUpdateNode(node.copy(rig = nextRig))
                            }
                        }
                        if (customCount > 0 && rig != null) {
                            ActionMiniChip("إزالة المضافة", Icons.Outlined.Undo, AccentCoral, "rig_clear_custom_bones") {
                                onUpdateNode(node.copy(rig = rigLibrary.removeCustomBones(rig)))
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = customBoneName,
                            onValueChange = { customBoneName = it },
                            singleLine = true,
                            label = { Text("اسم العظمة الجديدة") },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("rig_custom_bone_input"),
                        )
                        Button(
                            onClick = {
                                val baseRig = rig ?: rigLibrary.builtInPresets.first().let {
                                    RigComponent(hasSkeleton = true, boneCount = it.bones.size, bones = it.bones, presetId = it.id)
                                }
                                val nextRig = rigLibrary.addBoneToRig(
                                    rig = baseRig,
                                    name = customBoneName.trim(),
                                    parentIndex = (baseRig.bones.size - 1).coerceAtLeast(0),
                                    role = SemanticBoneRole.UNKNOWN,
                                    lengthCm = 1.6f,
                                    solver = ChainSolverType.SPRING,
                                )
                                onUpdateNode(node.copy(rig = nextRig))
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentPurple, contentColor = PaperText),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("rig_add_single_bone_btn"),
                        ) {
                            Text("إضافة")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LabeledEngineSlider(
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
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = IbmPlexArabic, letterSpacing = 0.sp),
            color = PaperSoft,
            modifier = Modifier.width(56.dp),
            maxLines = 1,
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = BorderWarm,
            ),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = display,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin),
            color = accent,
            modifier = Modifier.width(42.dp),
        )
    }
}

@Composable
private fun EmptySelectionNotice(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(140.dp)
            .background(ObsidianNight, RoundedCornerShape(12.dp))
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MistMuted,
        )
    }
}
