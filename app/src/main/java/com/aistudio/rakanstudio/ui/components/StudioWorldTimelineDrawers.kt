package com.aistudio.rakanstudio.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aistudio.rakanstudio.ui.theme.*
import com.aistudio.rakanstudio.ui.viewmodel.StudioUiState
import com.aistudio.rakanstudio.ui.viewmodel.StudioViewModel
import com.aistudio.rakanstudio.ui.viewmodel.WorldSubTab

@Composable
fun WorldDrawerContent(
    viewModel: StudioViewModel,
    state: StudioUiState,
) {
    val bundle = viewModel.catalogRepo.bundle
    val activeShot = state.scenario.shots?.find { it.id == state.focusedShotId } ?: state.scenario.shots?.firstOrNull()
    val grade = activeShot?.colorGrading
    val post = activeShot?.postProcessing

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Horizontal sub-tabs (Screenshot 11: إضاءة amber, ألوان, مؤثرات, صوت 3D, الأرض)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val items = listOf(
                WorldSubTab.LIGHTING to Icons.Outlined.WbSunny,
                WorldSubTab.LOOK to Icons.Outlined.AutoAwesome,
                WorldSubTab.VFX to Icons.Outlined.LocalFireDepartment,
                WorldSubTab.AUDIO to Icons.Outlined.VolumeUp,
                WorldSubTab.TERRAIN to Icons.Outlined.Public,
            )
            items.forEach { (tab, icon) ->
                DrawerSubTabPill(
                    label = tab.label,
                    icon = icon,
                    selected = state.worldSubTab == tab,
                    onClick = { viewModel.setWorldSubTab(tab) },
                )
            }
        }

        when (state.worldSubTab) {
            WorldSubTab.LIGHTING -> {
                StageLightingPanel(viewModel = viewModel, state = state)

                HorizontalDivider(color = BorderWarm)

                Text("الوقت الجوي", style = MaterialTheme.typography.labelLarge, color = PaperSoft)
                val todOptions = listOf(
                    "dawn" to "فجر",
                    "day" to "ظهر",
                    "golden" to "ذهبي",
                    "sunset" to "شفق",
                    "night" to "ليل",
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    todOptions.forEach { (id, label) ->
                        val active = (state.scenario.timeOfDay ?: "day") == id
                        PillSelectButton(
                            label = label,
                            selected = active,
                            activeBg = AmberPrimary,
                            activeFg = AmberOnPrimary,
                            modifier = Modifier.weight(1f),
                            onClick = { viewModel.updateScenarioMeta { it.copy(timeOfDay = id) } },
                        )
                    }
                }

                Text("التضاريس والبيئة", style = MaterialTheme.typography.labelLarge, color = PaperSoft)
                val terrainOptions = listOf(
                    "city_block" to "مدينة 3D",
                    "theater_stage" to "مسرح 3D",
                    "desert_highway" to "صحراوي",
                    "airport_terminal" to "ساحلي",
                    "mountain_fort" to "جبلي ثلجي",
                    "aleppo_street" to "حضري",
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    terrainOptions.forEach { (envId, label) ->
                        val active = state.scenario.environment == envId
                        PillSelectButton(
                            label = label,
                            selected = active,
                            activeBg = CyanBright,
                            activeFg = ObsidianNight,
                            onClick = {
                                viewModel.updateScenarioMeta { it.copy(environment = envId) }
                                viewModel.showToast("تم تغيير البيئة: $label")
                            },
                        )
                    }
                }
            }

            WorldSubTab.LOOK -> {
                Text("معالجة الألوان (LUT)", style = MaterialTheme.typography.labelLarge, color = PaperSoft)
                val luts = listOf("none" to "طبيعي", "cinematic" to "سينمائي", "warm" to "دافئ", "cold" to "بارد", "night" to "ليلي", "high_contrast" to "تباين")
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    luts.forEach { (id, label) ->
                        PillSelectButton(
                            label = label,
                            selected = (grade?.lut ?: "none") == id,
                            activeBg = AmberPrimary,
                            activeFg = AmberOnPrimary,
                            onClick = {
                                viewModel.updateFocusedShot { sh ->
                                    sh.copy(colorGrading = sh.colorGrading.copy(lut = id))
                                }
                            },
                        )
                    }
                }
                LabeledAmberSlider(
                    label = "حرارة اللون",
                    valueText = "%.1f".format(grade?.temperature ?: 0f),
                    value = grade?.temperature ?: 0f,
                    valueRange = -1f..1f,
                    onValueChange = { v ->
                        viewModel.updateFocusedShot { sh -> sh.copy(colorGrading = sh.colorGrading.copy(temperature = v)) }
                    },
                )
                LabeledAmberSlider(
                    label = "قوة التعتيم الجانبي (Vignette)",
                    valueText = "${((post?.vignetteStrength ?: 0.24f) * 100).toInt()}%",
                    value = post?.vignetteStrength ?: 0.24f,
                    valueRange = 0f..0.8f,
                    onValueChange = { v ->
                        viewModel.updateFocusedShot { sh -> sh.copy(postProcessing = sh.postProcessing.copy(vignette = true, vignetteStrength = v)) }
                    },
                )
            }

            WorldSubTab.VFX -> {
                Text("الطقس والمؤثرات الجوية", style = MaterialTheme.typography.labelLarge, color = PaperSoft)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    bundle.weathers.forEach { (id, label) ->
                        PillSelectButton(
                            label = label,
                            selected = (state.scenario.weather ?: "clear") == id,
                            activeBg = CyanBright,
                            activeFg = ObsidianNight,
                            onClick = { viewModel.updateScenarioMeta { it.copy(weather = id) } },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillSelectButton(
                        label = if (state.showVfxOverlay) "المؤثرات: ظاهرة" else "المؤثرات: مخفية",
                        selected = state.showVfxOverlay,
                        activeBg = AccentPurple,
                        activeFg = PaperText,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.toggleVfxOverlay() },
                    )
                    PillSelectButton(
                        label = if (state.showFireOverlay) "الإطلاق: ظاهر" else "الإطلاق: مخفي",
                        selected = state.showFireOverlay,
                        activeBg = AccentCoral,
                        activeFg = PaperText,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.toggleFireOverlay() },
                    )
                }
            }

            WorldSubTab.AUDIO -> {
                val context = LocalContext.current
                val importedAudio by viewModel.importedAudio.collectAsStateWithLifecycle()
                val audioClips = state.scenario.audioClips.orEmpty()
                val audioPicker = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument(),
                ) { uri ->
                    if (uri != null) viewModel.importAndAddAudioClip(uri, context)
                }

                Text("المسار الصوتي المحيطي", style = MaterialTheme.typography.labelLarge, color = PaperSoft)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    bundle.musicTracks.values.forEach { tr ->
                        PillSelectButton(
                            label = tr.name,
                            selected = state.scenario.music.track == tr.id,
                            activeBg = AccentEmerald,
                            activeFg = ObsidianNight,
                            onClick = { viewModel.updateScenarioMeta { it.copy(music = it.music.copy(track = tr.id)) } },
                        )
                    }
                }
                LabeledAmberSlider(
                    label = "مستوى الموسيقى المحيطية",
                    valueText = "${(state.scenario.music.volume * 100).toInt()}%",
                    value = state.scenario.music.volume,
                    valueRange = 0f..1f,
                    onValueChange = { v -> viewModel.updateScenarioMeta { it.copy(music = it.music.copy(volume = v)) } },
                )

                HorizontalDivider(color = BorderWarm)

                Button(
                    onClick = { audioPicker.launch(arrayOf("audio/*")) },
                    colors = ButtonDefaults.buttonColors(containerColor = CyanBright, contentColor = ObsidianNight),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("world_import_audio_button"),
                ) {
                    Icon(Icons.Outlined.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("استيراد مؤثر صوتي من الجهاز (MP3 / WAV)", fontWeight = FontWeight.Bold)
                }

                if (importedAudio.isNotEmpty()) {
                    Text("مكتبة الصوتيات المستوردة (${importedAudio.size})", style = MaterialTheme.typography.labelLarge, color = MistMuted)
                    importedAudio.forEach { aud ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = SurfaceElevated,
                            border = BorderStroke(1.dp, BorderWarm),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                TintedIconSquare(Icons.Outlined.GraphicEq, AccentEmerald, AccentEmeraldBg, size = 36.dp, iconSize = 18.dp)
                                Column(Modifier.weight(1f)) {
                                    Text(aud.name, style = MaterialTheme.typography.labelMedium, color = PaperText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${"%.1f".format(aud.durationMs / 1000f)}s", style = MaterialTheme.typography.bodySmall.copy(fontFamily = OutfitLatin), color = MistMuted)
                                }
                                TextButton(onClick = { viewModel.addExistingAudioToTimeline(aud) }) {
                                    Text("+ للخط", color = AmberPrimary, fontWeight = FontWeight.Bold)
                                }
                                HudSquareIconButton(
                                    icon = Icons.Outlined.Delete,
                                    contentDescription = "حذف الصوت",
                                    tint = AccentCoral,
                                    onClick = { viewModel.deleteImportedAudio(aud) },
                                )
                            }
                        }
                    }
                }

                if (audioClips.isNotEmpty()) {
                    Text("مقاطع الصوت على الخط الزمني (${audioClips.size})", style = MaterialTheme.typography.labelLarge, color = PaperSoft)
                    audioClips.forEach { clip ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ObsidianNight,
                            border = BorderStroke(1.dp, BorderCyan),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(clip.name, style = MaterialTheme.typography.labelMedium, color = CyanBright, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${"%.1f".format(clip.t)}s", style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin), color = MistMuted)
                                    Spacer(Modifier.width(4.dp))
                                    HudSquareIconButton(
                                        icon = if (clip.muted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
                                        contentDescription = "كتم المقطع",
                                        tint = if (clip.muted) MistMuted else AccentEmerald,
                                        onClick = { viewModel.updateAudioClip(clip.id) { it.copy(muted = !it.muted) } },
                                    )
                                    HudSquareIconButton(
                                        icon = Icons.Outlined.Delete,
                                        contentDescription = "إزالة من الخط",
                                        tint = AccentCoral,
                                        onClick = { viewModel.deleteAudioClip(clip.id) },
                                    )
                                }
                                LabeledAmberSlider(
                                    label = "الصوت",
                                    valueText = "${(clip.volume * 100).toInt()}%",
                                    value = clip.volume,
                                    valueRange = 0f..1f,
                                    onValueChange = { v -> viewModel.updateAudioClip(clip.id) { it.copy(volume = v) } },
                                )
                            }
                        }
                    }
                }
            }

            WorldSubTab.TERRAIN -> {
                StudioSetBuilderSection(viewModel = viewModel, state = state)
            }
        }
    }
}

@Composable
fun TimelineDrawerContent(
    viewModel: StudioViewModel,
    state: StudioUiState,
) {
    val context = LocalContext.current
    val dur = state.scenario.duration.coerceAtLeast(1f)
    val shots = state.scenario.shots.orEmpty()
    val focusedShot = shots.find { it.id == state.focusedShotId } ?: shots.firstOrNull()
    val audioClips = state.scenario.audioClips.orEmpty()
    val motionEvents = state.scenario.events.filter { it.type in setOf("move", "vehicle_move", "action") }
    val fxEvents = state.scenario.events.filter { it.type in setOf("fire", "vfx", "music", "caption") }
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
        // Action Bar (Screenshot 12: قطع cyan, مفتاح amber, loop, digital timecode chip)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Outlined.Videocam, contentDescription = null, tint = CyanBright, modifier = Modifier.size(16.dp))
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
                    .clickable { viewModel.insertKeyframeAtPlayhead() }
                    .testTag("timeline_keyframe_button"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("◆ مفتاح", style = MaterialTheme.typography.labelLarge, color = AmberPrimary)
                }
            }

            HudSquareIconButton(
                icon = Icons.Outlined.Repeat,
                contentDescription = "تكرار",
                tint = if (state.loopEnabled) AmberPrimary else MistMuted,
                containerColor = if (state.loopEnabled) AmberDim else SurfaceElevated,
                borderColor = if (state.loopEnabled) AmberBorder else BorderWarm,
                onClick = { viewModel.toggleLoop() },
            )

            Spacer(Modifier.weight(1f))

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

        // Visual Multi-Track Lanes Box (Screenshot 12)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = ObsidianNight,
            border = BorderStroke(1.dp, BorderWarm),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Ruler
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf("0s", "${(dur * 0.25f).toInt()}s", "${(dur * 0.5f).toInt()}s", "${(dur * 0.75f).toInt()}s", "${dur.toInt()}s").forEach { tick ->
                        Text(tick, style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin), color = MistWarm)
                    }
                }

                // CAMERAS lane
                TrackLabelRow("مسار الكاميرات", "CAMERAS (${shots.size})", MistMuted)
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
                                .weight((shot.duration / dur).coerceAtLeast(0.15f))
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

                // MOTION lane
                TrackLabelRow("مسار الحركة", "MOTION (${motionEvents.size})", MistMuted)
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(SurfaceDark),
                ) {
                    val laneW = maxWidth
                    motionEvents.forEach { ev ->
                        val frac = (ev.t / dur).coerceIn(0f, 0.96f)
                        Box(
                            modifier = Modifier
                                .offset(x = laneW * frac)
                                .align(Alignment.CenterStart)
                                .size(14.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(AmberPrimary)
                                .clickable { viewModel.seek(ev.t) },
                        )
                    }
                }

                // EVENTS & VFX lane
                TrackLabelRow("مسار الأحداث المتزامنة", "EVENTS & VFX (${fxEvents.size})", MistMuted)
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(SurfaceDark),
                ) {
                    val laneW = maxWidth
                    fxEvents.forEach { ev ->
                        val frac = (ev.t / dur).coerceIn(0f, 0.96f)
                        val dotColor = if (ev.type == "vfx" || ev.type == "fire") AccentPurple else AccentEmerald
                        Box(
                            modifier = Modifier
                                .offset(x = laneW * frac)
                                .align(Alignment.CenterStart)
                                .size(12.dp)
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
                    Text("مسار الصوت المستورد (${audioClips.size})", style = MaterialTheme.typography.bodySmall, color = AccentEmerald)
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
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(SurfaceDark),
                ) {
                    val laneW = maxWidth
                    audioClips.forEach { clip ->
                        val startFrac = (clip.t / dur).coerceIn(0f, 0.95f)
                        val widthFrac = (clip.dur / dur).coerceIn(0.06f, 1f - startFrac)
                        Box(
                            modifier = Modifier
                                .offset(x = laneW * startFrac)
                                .width(laneW * widthFrac)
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
        }

        // Focused Shot Cinema Controls: Slow-Motion Curve, Camera Move, Lens FOV, Aspect Mask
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

                    // Slow-Motion Speed Buttons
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

                    // Speed Curve Selector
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

                    // 12 Cinematic 3D Camera Moves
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

                    // Lens Focal Length FOV
                    LabeledAmberSlider(
                        label = "عدسة الكاميرا (FOV)",
                        valueText = "${focusedShot.camera.focalLength.toInt()}mm",
                        value = focusedShot.camera.focalLength,
                        valueRange = 18f..95f,
                        onValueChange = { viewModel.updateShotFocalLength(it) },
                    )

                    // Framing Aspect Mask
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

        // Insert quick event row
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable { viewModel.insertKeyframeAtPlayhead() },
            shape = RoundedCornerShape(12.dp),
            color = SurfaceElevated,
            border = BorderStroke(1.dp, BorderWarmStrong),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, tint = AccentCoral, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "إدراج حدث متزامن عند المؤشر الحالي",
                    style = MaterialTheme.typography.labelLarge,
                    color = PaperText,
                )
            }
        }
    }
}

@Composable
internal fun DrawerSubTabPill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) AmberPrimary else SurfaceElevated,
        border = BorderStroke(1.dp, if (selected) AmberPrimary else BorderWarm),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) AmberOnPrimary else PaperSoft,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (selected) AmberOnPrimary else PaperText,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun PillSelectButton(
    label: String,
    selected: Boolean,
    activeBg: Color,
    activeFg: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) activeBg else SurfaceElevated,
        border = BorderStroke(1.dp, if (selected) activeBg else BorderWarm),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
                color = if (selected) activeFg else PaperSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun LabeledAmberSlider(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MistMuted)
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = OutfitLatin, fontWeight = FontWeight.Bold),
                color = AmberPrimary,
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = AmberPrimary,
                activeTrackColor = AmberPrimary,
                inactiveTrackColor = SurfaceElevated,
            ),
        )
    }
}

@Composable
private fun TrackLabelRow(arLabel: String, enTag: String, color: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(arLabel, style = MaterialTheme.typography.bodySmall, color = color)
        Text(enTag, style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin), color = color)
    }
}

fun formatStudioTimecode(seconds: Float): String {
    val s = seconds.coerceAtLeast(0f)
    val mins = (s / 60f).toInt()
    val secs = s.toInt() % 60
    val cs = ((s - s.toInt()) * 100f).toInt().coerceIn(0, 99)
    return "%02d:%02d:%02d".format(mins, secs, cs)
}
