package com.aistudio.rakanstudio.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aistudio.rakanstudio.data.model.BonePoseOverride
import com.aistudio.rakanstudio.data.model.CastMember
import com.aistudio.rakanstudio.data.model.SmartRigConfig
import com.aistudio.rakanstudio.engine.ClothPresetCatalog
import com.aistudio.rakanstudio.engine.DominoCycleCatalog
import com.aistudio.rakanstudio.engine.DominoMotionEngine
import com.aistudio.rakanstudio.ui.theme.*
import com.aistudio.rakanstudio.ui.viewmodel.StudioUiState
import com.aistudio.rakanstudio.ui.viewmodel.StudioViewModel

@Composable
fun SmartMotionPanel(
    viewModel: StudioViewModel,
    state: StudioUiState,
    selected: CastMember,
) {
    val frame by viewModel.evaluatedFrame.collectAsStateWithLifecycle()

    if (selected.kind != "character") {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = SurfaceElevated,
            border = BorderStroke(1.dp, BorderWarm),
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TintedIconSquare(
                    icon = Icons.Outlined.DirectionsCar,
                    tint = CyanBright,
                    containerColor = CyanSurface,
                    size = 44.dp,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "محرك الدومينو مخصص للشخصيات",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = PaperText,
                    )
                    Text(
                        text = "اختر شخصية لتفعيل موجات الحركة المتسلسلة، فيزياء القماش، وملامح الوجه الحية.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MistMuted,
                    )
                }
            }
        }
        val firstChar = state.scenario.cast.firstOrNull { it.kind == "character" }
        if (firstChar != null) {
            Button(
                onClick = { viewModel.selectCast(firstChar.id) },
                colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = AmberOnPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("smart_motion_select_character_button"),
            ) {
                Icon(Icons.Outlined.PersonOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("تحديد ${viewModel.catalogRepo.castName(firstChar)}", fontWeight = FontWeight.Bold)
            }
        }
        return
    }

    val rig = selected.smartRig ?: SmartRigConfig()
    val actorEval = frame.actors[selected.id]
    val activeAnim = rig.activeCycle ?: actorEval?.anim ?: "idle"

    val livePose = remember(
        activeAnim,
        actorEval?.prevAnim,
        actorEval?.animBlend,
        actorEval?.emotion,
        frame.time,
        selected.id,
        actorEval?.moveSpeed,
        actorEval?.turnVelocity,
        actorEval?.lookAtDeltaYaw,
        rig,
        selected.bones,
    ) {
        DominoMotionEngine.evaluate(
            anim = actorEval?.anim ?: "idle",
            prevAnim = actorEval?.prevAnim,
            blendFactor = actorEval?.animBlend ?: 1f,
            emotion = actorEval?.emotion ?: selected.emotion ?: "neutral",
            time = frame.time,
            actorSeed = selected.id.hashCode() and 0x7FFF,
            moveSpeed = actorEval?.moveSpeed ?: 0f,
            turnVelocity = actorEval?.turnVelocity ?: 0f,
            lookAtDeltaYaw = actorEval?.lookAtDeltaYaw ?: 0f,
            rigCfg = rig,
            boneOverrideHeadYaw = selected.bones?.headYaw,
            boneOverrideHeadPitch = selected.bones?.headPitch,
            boneOverrideTorsoLean = selected.bones?.torsoLean,
            boneOverrideArmRaise = selected.bones?.armRaise,
        )
    }

    var selectedCat by remember { mutableStateOf("all") }
    var lookAtTarget by remember(selected.id) { mutableStateOf<String?>(null) }
    var proExpanded by remember { mutableStateOf(false) }
    var recordToTimeline by remember { mutableStateOf(true) }

    val characters = state.scenario.cast.filter { it.kind == "character" }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Cast Quick Switcher
        if (characters.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                characters.forEach { ch ->
                    PillSelectButton(
                        label = viewModel.catalogRepo.castName(ch),
                        selected = ch.id == selected.id,
                        activeBg = AmberPrimary,
                        activeFg = AmberOnPrimary,
                        onClick = { viewModel.selectCast(ch.id) },
                    )
                }
            }
        }

        // 2. Hero Live Domino Wave Cascade Visualizer
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = SurfaceElevated,
            border = BorderStroke(
                1.dp,
                if (state.showRigOverlay) BorderCyan else AmberBorder,
            ),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        TintedIconSquare(
                            icon = Icons.Outlined.Hub,
                            tint = CyanBright,
                            containerColor = CyanSurface,
                            size = 38.dp,
                            iconSize = 20.dp,
                        )
                        Column {
                            Text(
                                text = "محرك الدومينو الذكي",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = PaperText,
                                maxLines = 1,
                            )
                            val activeSpec = DominoCycleCatalog.programs.find { it.id == activeAnim }
                            Text(
                                text = activeSpec?.label ?: activeAnim,
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    // Toggle X-Ray 3D Skeleton Overlay
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (state.showRigOverlay) CyanBright else SurfaceDark,
                        border = BorderStroke(1.dp, if (state.showRigOverlay) CyanBright else BorderCyan),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { viewModel.toggleRigOverlay() }
                            .testTag("smart_motion_rig_overlay_toggle"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AccessibilityNew,
                                contentDescription = "عرض الهيكل العظمي",
                                tint = if (state.showRigOverlay) ObsidianNight else CyanBright,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = if (state.showRigOverlay) "الهيكل ظاهر" else "عرض الهيكل",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (state.showRigOverlay) ObsidianNight else CyanBright,
                            )
                        }
                    }
                }

                // Live 5-Layer Wave Bars
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    WaveTelemetryBar("الجذع", livePose.waveSpine, AmberPrimary, Modifier.weight(1f))
                    WaveTelemetryBar("الأذرع", livePose.waveArm, CyanBright, Modifier.weight(1f))
                    WaveTelemetryBar("الأرجل", livePose.waveLeg, AccentEmerald, Modifier.weight(1f))
                    WaveTelemetryBar("القماش", livePose.waveCloth, AccentPurple, Modifier.weight(1f))
                    WaveTelemetryBar("الوجه", livePose.waveFace, AccentCoral, Modifier.weight(1f))
                }

                // Quick Cloth Physics Preset Pills
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "القماش:",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = AccentPurple,
                    )
                    ClothPresetCatalog.presets.forEach { cp ->
                        val active = rig.clothPreset == cp.id
                        PillSelectButton(
                            label = cp.label,
                            selected = active,
                            activeBg = AccentPurple,
                            activeFg = PaperText,
                            onClick = { viewModel.applyClothPreset(selected.id, cp) },
                        )
                    }
                }
            }
        }

        // 3. Simple Mode Core Controls: Energy & Hybrid Anime Snap
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = SurfaceElevated,
            border = BorderStroke(1.dp, BorderWarm),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                RigLabeledSlider(
                    label = "طاقة الحركة",
                    valueText = "${"%.1f".format(rig.motionEnergy)}x",
                    value = rig.motionEnergy,
                    range = 0.2f..1.8f,
                    accent = AmberPrimary,
                    testTag = "smart_motion_energy_slider",
                    onChange = { v -> viewModel.updateSmartRig(selected.id) { it.copy(motionEnergy = v) } },
                )
                val snapLabel = when {
                    rig.animeSnap < 0.25f -> "واقعي ناعم"
                    rig.animeSnap < 0.7f -> "هجين متوازن"
                    else -> "أنمي حاد"
                }
                RigLabeledSlider(
                    label = "طابع الأنمي (${snapLabel})",
                    valueText = "${(rig.animeSnap * 100).toInt()}%",
                    value = rig.animeSnap,
                    range = 0f..1f,
                    accent = CyanBright,
                    testTag = "smart_motion_anime_snap_slider",
                    onChange = { v -> viewModel.updateSmartRig(selected.id) { it.copy(animeSnap = v) } },
                )
            }
        }

        // 4. Category Filter Pills & Record-to-Timeline Toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "موجات الدومينو الجاهزة",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = PaperText,
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (recordToTimeline) AmberDim else SurfaceDark,
                border = BorderStroke(1.dp, if (recordToTimeline) AmberBorder else BorderWarm),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable { recordToTimeline = !recordToTimeline },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = if (recordToTimeline) Icons.Outlined.FiberManualRecord else Icons.Outlined.Visibility,
                        contentDescription = null,
                        tint = if (recordToTimeline) AmberPrimary else MistMuted,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = if (recordToTimeline) "تسجيل بالزمني" else "معاينة فقط",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (recordToTimeline) AmberPrimary else MistMuted,
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val cats = listOf(
                "all" to "الكل",
                "move" to "تنقّل",
                "combat" to "قتال",
                "express" to "تعبير",
                "life" to "حياة",
            )
            cats.forEach { (id, label) ->
                PillSelectButton(
                    label = label,
                    selected = selectedCat == id,
                    activeBg = CyanBright,
                    activeFg = ObsidianNight,
                    onClick = { selectedCat = id },
                )
            }
        }

        // 5. One-Tap Domino Wave Programs Grid (2 columns)
        val visiblePrograms = remember(selectedCat) {
            if (selectedCat == "all") DominoCycleCatalog.programs
            else DominoCycleCatalog.programs.filter { it.category == selectedCat }
        }
        visiblePrograms.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pair.forEach { spec ->
                    val isActive = activeAnim == spec.id
                    val accent = when (spec.category) {
                        "move" -> CyanBright
                        "combat" -> AccentCoral
                        "express" -> AmberPrimary
                        else -> AccentEmerald
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 58.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                viewModel.triggerDominoCycle(
                                    id = selected.id,
                                    cycleId = spec.id,
                                    label = spec.label,
                                    lookAtTarget = lookAtTarget,
                                    addTimelineEvent = recordToTimeline,
                                )
                            }
                            .testTag("domino_cycle_${spec.id}"),
                        shape = RoundedCornerShape(12.dp),
                        color = if (isActive) accent.copy(alpha = 0.2f) else SurfaceElevated,
                        border = BorderStroke(1.dp, if (isActive) accent else BorderWarm),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (isActive) accent else MistMuted.copy(alpha = 0.5f)),
                                )
                                Text(
                                    text = spec.label,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = if (isActive) accent else PaperText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = spec.description,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = MistMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }

        // 6. Look-At Target Selector
        val others = state.scenario.cast.filter { it.id != selected.id }
        if (others.isNotEmpty()) {
            Text("اتجاه النظر والتركيز (Look-At)", style = MaterialTheme.typography.bodySmall, color = MistMuted)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PillSelectButton(
                    label = "تلقائي ذكي",
                    selected = lookAtTarget == null,
                    activeBg = CyanBright,
                    activeFg = ObsidianNight,
                    onClick = { lookAtTarget = null },
                )
                others.forEach { other ->
                    PillSelectButton(
                        label = viewModel.catalogRepo.castName(other),
                        selected = lookAtTarget == other.id,
                        activeBg = CyanBright,
                        activeFg = ObsidianNight,
                        onClick = { lookAtTarget = other.id },
                    )
                }
            }
        }

        // 7. Expandable Pro Layer Mixer Accordion
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable { proExpanded = !proExpanded }
                .testTag("smart_motion_pro_toggle"),
            shape = RoundedCornerShape(14.dp),
            color = if (proExpanded) AccentPurpleBg else SurfaceElevated,
            border = BorderStroke(1.dp, if (proExpanded) AccentPurple.copy(alpha = 0.65f) else BorderWarm),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = null,
                        tint = AccentPurple,
                        modifier = Modifier.size(18.dp),
                    )
                    Column {
                        Text(
                            text = "مزج الطبقات والموجات (الوضع المتقدم)",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = PaperText,
                        )
                        Text(
                            text = "تحكم دقيق بكل طبقة، تأخير الدومينو، الرمش، والمفاصل",
                            style = MaterialTheme.typography.labelSmall,
                            color = MistMuted,
                        )
                    }
                }
                Icon(
                    imageVector = if (proExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (proExpanded) "طي الوضع المتقدم" else "فتح الوضع المتقدم",
                    tint = AccentPurple,
                )
            }
        }

        AnimatedVisibility(
            visible = proExpanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = SurfaceElevated,
                border = BorderStroke(1.dp, AccentPurple.copy(alpha = 0.4f)),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "أوزان الطبقات الذكية",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = AccentPurple,
                    )

                    RigLabeledSlider(
                        label = "تأخير موجة الدومينو",
                        valueText = "${"%.2f".format(rig.waveDelay)}s",
                        value = rig.waveDelay,
                        range = 0f..0.35f,
                        accent = AccentPurple,
                        onChange = { v -> viewModel.updateSmartRig(selected.id) { it.copy(waveDelay = v) } },
                    )
                    RigLabeledSlider(
                        label = "طبقة التنقّل (الحوض والأرجل)",
                        valueText = "${(rig.locomotionWeight * 100).toInt()}%",
                        value = rig.locomotionWeight,
                        range = 0f..1f,
                        accent = AccentEmerald,
                        onChange = { v -> viewModel.updateSmartRig(selected.id) { it.copy(locomotionWeight = v) } },
                    )
                    RigLabeledSlider(
                        label = "طبقة الأفعال (الصدر والذراعان)",
                        valueText = "${(rig.actionWeight * 100).toInt()}%",
                        value = rig.actionWeight,
                        range = 0f..1f,
                        accent = CyanBright,
                        onChange = { v -> viewModel.updateSmartRig(selected.id) { it.copy(actionWeight = v) } },
                    )
                    RigLabeledSlider(
                        label = "طبقة المشاعر والتنفس",
                        valueText = "${(rig.emotionWeight * 100).toInt()}%",
                        value = rig.emotionWeight,
                        range = 0f..1f,
                        accent = AmberPrimary,
                        onChange = { v -> viewModel.updateSmartRig(selected.id) { it.copy(emotionWeight = v) } },
                    )
                    RigLabeledSlider(
                        label = "فيزياء القماش والشعر (قوة التأثير)",
                        valueText = "${(rig.secondaryPhysicsWeight * 100).toInt()}%",
                        value = rig.secondaryPhysicsWeight,
                        range = 0f..1.5f,
                        accent = AccentPurple,
                        onChange = { v -> viewModel.updateSmartRig(selected.id) { it.copy(secondaryPhysicsWeight = v) } },
                    )
                    RigLabeledSlider(
                        label = "استجابة الاندفاع والكبح",
                        valueText = "${"%.2f".format(rig.clothResponsiveness)}x",
                        value = rig.clothResponsiveness,
                        range = 0.25f..2.0f,
                        accent = AccentPurple,
                        testTag = "smart_motion_cloth_resp_slider",
                        onChange = { v -> viewModel.updateSmartRig(selected.id) { it.copy(clothResponsiveness = v, clothPreset = "custom") } },
                    )
                    RigLabeledSlider(
                        label = "صلابة القماش / الوزن",
                        valueText = "${(rig.clothStiffness * 100).toInt()}%",
                        value = rig.clothStiffness,
                        range = 0.15f..1.0f,
                        accent = CyanBright,
                        testTag = "smart_motion_cloth_stiff_slider",
                        onChange = { v -> viewModel.updateSmartRig(selected.id) { it.copy(clothStiffness = v, clothPreset = "custom") } },
                    )
                    RigLabeledSlider(
                        label = "تخميد الارتداد (مرن ↔ ثقيل)",
                        valueText = "${(rig.clothDamping * 100).toInt()}%",
                        value = rig.clothDamping,
                        range = 0.08f..0.92f,
                        accent = CyanBright,
                        testTag = "smart_motion_cloth_damp_slider",
                        onChange = { v -> viewModel.updateSmartRig(selected.id) { it.copy(clothDamping = v, clothPreset = "custom") } },
                    )
                    RigLabeledSlider(
                        label = "قوة الرياح المحيطة (تتفاعل مع الطقس)",
                        valueText = "${(rig.windStrength * 100).toInt()}%",
                        value = rig.windStrength,
                        range = 0f..1.5f,
                        accent = AccentEmerald,
                        testTag = "smart_motion_wind_slider",
                        onChange = { v -> viewModel.updateSmartRig(selected.id) { it.copy(windStrength = v, clothPreset = "custom") } },
                    )
                    RigLabeledSlider(
                        label = "طبقة تعابير الوجه",
                        valueText = "${(rig.faceWeight * 100).toInt()}%",
                        value = rig.faceWeight,
                        range = 0f..1f,
                        accent = AccentCoral,
                        onChange = { v -> viewModel.updateSmartRig(selected.id) { it.copy(faceWeight = v) } },
                    )

                    HorizontalDivider(color = BorderWarm)

                    // Living Face Switches
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("رمش تلقائي حيّ للعينين", style = MaterialTheme.typography.bodyMedium, color = PaperText)
                            Text("رمش مفرد ومزدوج بإيقاع طبيعي غير متكرر", style = MaterialTheme.typography.labelSmall, color = MistMuted)
                        }
                        Switch(
                            checked = rig.autoBlink,
                            onCheckedChange = { checked ->
                                viewModel.updateSmartRig(selected.id) { it.copy(autoBlink = checked) }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianNight,
                                checkedTrackColor = CyanBright,
                            ),
                        )
                    }

                    RigLabeledSlider(
                        label = "شدة تتبّع النظر (العين + الرقبة + الرأس)",
                        valueText = "${(rig.lookAtIntensity * 100).toInt()}%",
                        value = rig.lookAtIntensity,
                        range = 0f..1f,
                        accent = CyanBright,
                        onChange = { v -> viewModel.updateSmartRig(selected.id) { it.copy(lookAtIntensity = v) } },
                    )

                    HorizontalDivider(color = BorderWarm)

                    // Surface Grounding & Foot-Locking Anti-Penetration Controls
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("تثبيت القدمين ومنع اختراق الأسطح", style = MaterialTheme.typography.bodyMedium, color = PaperText)
                            Text("رفع تلقائي يمنع غوص القدمين بالأرض أو المنصات والدرج", style = MaterialTheme.typography.labelSmall, color = MistMuted)
                        }
                        Switch(
                            checked = rig.surfaceGrounding,
                            onCheckedChange = { checked ->
                                viewModel.updateSmartRig(selected.id) { it.copy(surfaceGrounding = checked) }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianNight,
                                checkedTrackColor = AccentEmerald,
                            ),
                            modifier = Modifier.testTag("smart_motion_grounding_switch"),
                        )
                    }
                    if (rig.surfaceGrounding) {
                        RigLabeledSlider(
                            label = "قوة التثبيت الأرضي للقدمين",
                            valueText = "${(rig.footLockStrength * 100).toInt()}%",
                            value = rig.footLockStrength,
                            range = 0f..1f,
                            accent = AccentEmerald,
                            testTag = "smart_motion_footlock_slider",
                            onChange = { v -> viewModel.updateSmartRig(selected.id) { it.copy(footLockStrength = v) } },
                        )
                    }

                    HorizontalDivider(color = BorderWarm)

                    Text(
                        text = "ضبط يدوي إضافي للمفاصل",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = PaperSoft,
                    )
                    val bones = selected.bones ?: BonePoseOverride()
                    RigLabeledSlider(
                        label = "التفاف الرأس (أفقي)",
                        valueText = "${(bones.headYaw ?: 0f).toInt()}°",
                        value = bones.headYaw ?: 0f,
                        range = -55f..55f,
                        accent = AmberPrimary,
                        onChange = { v ->
                            viewModel.updateCastMember(selected.id) {
                                it.copy(bones = (it.bones ?: BonePoseOverride()).copy(headYaw = v))
                            }
                        },
                    )
                    RigLabeledSlider(
                        label = "إمالة الرأس (رأسي)",
                        valueText = "${(bones.headPitch ?: 0f).toInt()}°",
                        value = bones.headPitch ?: 0f,
                        range = -35f..35f,
                        accent = AmberPrimary,
                        onChange = { v ->
                            viewModel.updateCastMember(selected.id) {
                                it.copy(bones = (it.bones ?: BonePoseOverride()).copy(headPitch = v))
                            }
                        },
                    )
                    RigLabeledSlider(
                        label = "ميلان الجذع",
                        valueText = "${(bones.torsoLean ?: 0f).toInt()}°",
                        value = bones.torsoLean ?: 0f,
                        range = -35f..45f,
                        accent = CyanBright,
                        onChange = { v ->
                            viewModel.updateCastMember(selected.id) {
                                it.copy(bones = (it.bones ?: BonePoseOverride()).copy(torsoLean = v))
                            }
                        },
                    )
                    RigLabeledSlider(
                        label = "رفع الذراع اليمنى",
                        valueText = "${(bones.armRaise ?: 0f).toInt()}°",
                        value = bones.armRaise ?: 0f,
                        range = -40f..140f,
                        accent = AccentEmerald,
                        onChange = { v ->
                            viewModel.updateCastMember(selected.id) {
                                it.copy(bones = (it.bones ?: BonePoseOverride()).copy(armRaise = v))
                            }
                        },
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { viewModel.applySmartRigToAll(selected.id) },
                            colors = ButtonDefaults.buttonColors(containerColor = CyanBright, contentColor = ObsidianNight),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("smart_motion_apply_all_button"),
                        ) {
                            Text("تطبيق على الكل", fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { viewModel.resetSmartRig(selected.id) },
                            border = BorderStroke(1.dp, BorderWarmStrong),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("smart_motion_reset_button"),
                        ) {
                            Text("إعادة ضبط", color = PaperSoft, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WaveTelemetryBar(
    label: String,
    level: Float,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val pct = level.coerceIn(0.08f, 1f)
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(ObsidianNight),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(pct)
                    .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(color, color.copy(alpha = 0.35f)),
                        ),
                    ),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = PaperSoft,
            maxLines = 1,
        )
    }
}

@Composable
private fun RigLabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    testTag: String? = null,
    onChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = PaperSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = OutfitLatin, fontWeight = FontWeight.Bold),
                color = accent,
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = SurfaceDark,
            ),
            modifier = if (testTag != null) Modifier.fillMaxWidth().testTag(testTag) else Modifier.fillMaxWidth(),
        )
    }
}
