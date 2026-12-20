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
                CinemaPostProcessPanel(viewModel = viewModel, state = state)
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
    AdvancedTimelineEditor(viewModel = viewModel, state = state)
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



fun formatStudioTimecode(seconds: Float): String {
    val s = seconds.coerceAtLeast(0f)
    val mins = (s / 60f).toInt()
    val secs = s.toInt() % 60
    val cs = ((s - s.toInt()) * 100f).toInt().coerceIn(0, 99)
    return "%02d:%02d:%02d".format(mins, secs, cs)
}
