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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistudio.rakanstudio.data.model.CinemaLookCatalog
import com.aistudio.rakanstudio.data.model.ColorGradeSettings
import com.aistudio.rakanstudio.data.model.PostProcessSettings
import com.aistudio.rakanstudio.ui.theme.*
import com.aistudio.rakanstudio.ui.viewmodel.StudioUiState
import com.aistudio.rakanstudio.ui.viewmodel.StudioViewModel

/**
 * Mobile-first Cinema Post-Processing & Color Grading panel:
 *  - 6 one-tap cinematic presets
 *  - Fine sliders for Bloom, Depth of Field (with actor auto-focus), ACES Tone Mapping,
 *    Color Grading (LUT, exposure, contrast, saturation, temperature, tint), Vignette, and Film Grain.
 */
@Composable
fun CinemaPostProcessPanel(
    viewModel: StudioViewModel,
    state: StudioUiState,
) {
    val activeShot = state.scenario.shots?.find { it.id == state.focusedShotId }
        ?: state.scenario.shots?.firstOrNull()
    val post = activeShot?.postProcessing ?: PostProcessSettings()
    val grade = activeShot?.colorGrading ?: ColorGradeSettings()

    val activePresetId = remember(post, grade) {
        CinemaLookCatalog.presets.firstOrNull { p ->
            p.grading.lut == grade.lut &&
                kotlin.math.abs(p.grading.temperature - grade.temperature) < 0.03f &&
                kotlin.math.abs(p.post.bloomStrength - post.bloomStrength) < 0.04f &&
                p.post.dof == post.dof
        }?.id
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header + Apply All / Reset quick actions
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
                    icon = Icons.Outlined.AutoAwesome,
                    tint = AmberPrimary,
                    containerColor = AmberDim,
                    size = 38.dp,
                    iconSize = 20.dp,
                )
                Column {
                    Text(
                        text = "المعالجة السينمائية والألوان",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = PaperText,
                        maxLines = 1,
                    )
                    Text(
                        text = "توهج، عمق حقل، وتدرج لوني خفيف وسريع للجوال",
                        style = MaterialTheme.typography.labelSmall,
                        color = MistMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            HudSquareIconButton(
                icon = Icons.Outlined.RestartAlt,
                contentDescription = "إعادة ضبط الألوان والتأثيرات",
                tint = PaperSoft,
                containerColor = SurfaceElevated,
                borderColor = BorderWarm,
                onClick = { viewModel.resetCinemaLook() },
                modifier = Modifier.testTag("cinema_look_reset_button"),
            )
        }

        // 1. One-Tap Cinema Look Presets (2-column grid of 6)
        Text(
            text = "أنماط سينمائية جاهزة بضغطة واحدة",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = PaperSoft,
        )
        CinemaLookCatalog.presets.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pair.forEach { preset ->
                    val isSelected = activePresetId == preset.id
                    val accent = parseCinemaHex(preset.accentHex)
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 58.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { viewModel.applyCinemaLookPreset(preset) }
                            .testTag("cinema_preset_${preset.id}"),
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) accent.copy(alpha = 0.2f) else SurfaceElevated,
                        border = BorderStroke(1.dp, if (isSelected) accent else BorderWarm),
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
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(accent),
                                )
                                Text(
                                    text = preset.name,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = if (isSelected) accent else PaperText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = preset.subtitle,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = MistMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // 2. Bloom Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = SurfaceElevated,
            border = BorderStroke(1.dp, if (post.bloom) AmberBorder else BorderWarm),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                EffectSwitchRow(
                    icon = Icons.Outlined.Flare,
                    title = "التوهج اللوني (Bloom)",
                    subtitle = "هالة ضوئية ناعمة حول الإضاءات والعناصر المضيئة",
                    accent = AmberPrimary,
                    checked = post.bloom,
                    testTag = "cinema_bloom_switch",
                    onCheckedChange = { enabled ->
                        viewModel.updatePostProcess { it.copy(bloom = enabled) }
                    },
                )
                AnimatedVisibility(
                    visible = post.bloom,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        CinemaSlider(
                            label = "شدة التوهج",
                            valueText = "${(post.bloomStrength * 100).toInt()}%",
                            value = post.bloomStrength,
                            range = 0f..1.2f,
                            accent = AmberPrimary,
                            testTag = "cinema_bloom_strength_slider",
                            onChange = { v -> viewModel.updatePostProcess { it.copy(bloomStrength = v) } },
                        )
                        CinemaSlider(
                            label = "عتبة الإضاءة",
                            valueText = "%.2f".format(post.bloomThreshold),
                            value = post.bloomThreshold,
                            range = 0.25f..1.0f,
                            accent = AmberPrimary,
                            testTag = "cinema_bloom_threshold_slider",
                            onChange = { v -> viewModel.updatePostProcess { it.copy(bloomThreshold = v) } },
                        )
                    }
                }
            }
        }

        // 2b. Volumetric Lighting, Interactive Sun Glare & Floating Dust Motes Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = SurfaceElevated,
            border = BorderStroke(
                1.dp,
                if (post.volumetricLighting || post.sunGlareEnabled) AmberPrimary.copy(alpha = 0.72f) else BorderWarm,
            ),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EffectSwitchRow(
                    icon = Icons.Outlined.WbSunny,
                    title = "الإضاءة الحجمية (Volumetric)",
                    subtitle = "أشعة ضوئية مخترقة للضباب تتفاعل مع زاوية الإضاءة",
                    accent = AmberPrimary,
                    checked = post.volumetricLighting,
                    testTag = "cinema_volumetric_switch",
                    onCheckedChange = { enabled ->
                        viewModel.updatePostProcess { it.copy(volumetricLighting = enabled) }
                    },
                )
                AnimatedVisibility(
                    visible = post.volumetricLighting,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    CinemaSlider(
                        label = "كثافة أشعة الضوء الحجمية",
                        valueText = "${(post.volumetricIntensity * 100).toInt()}%",
                        value = post.volumetricIntensity,
                        range = 0f..1.5f,
                        accent = AmberPrimary,
                        testTag = "cinema_volumetric_intensity_slider",
                        onChange = { v -> viewModel.updatePostProcess { it.copy(volumetricIntensity = v) } },
                    )
                }

                HorizontalDivider(color = BorderWarm)

                EffectSwitchRow(
                    icon = Icons.Outlined.LightMode,
                    title = "توهج الشمس وعدسة الكاميرا",
                    subtitle = "هالة شمسية وخطوط ضوء تفاعلية مع دوران الكاميرا",
                    accent = CyanBright,
                    checked = post.sunGlareEnabled,
                    testTag = "cinema_sun_glare_switch",
                    onCheckedChange = { enabled ->
                        viewModel.updatePostProcess { it.copy(sunGlareEnabled = enabled) }
                    },
                )
                AnimatedVisibility(
                    visible = post.sunGlareEnabled,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    CinemaSlider(
                        label = "شدة توهج الشمس التفاعلي",
                        valueText = "${(post.sunGlareIntensity * 100).toInt()}%",
                        value = post.sunGlareIntensity,
                        range = 0f..1.5f,
                        accent = CyanBright,
                        testTag = "cinema_sun_glare_intensity_slider",
                        onChange = { v -> viewModel.updatePostProcess { it.copy(sunGlareIntensity = v) } },
                    )
                }

                HorizontalDivider(color = BorderWarm)

                EffectSwitchRow(
                    icon = Icons.Outlined.Grain,
                    title = "الغبار المتطاير في الضوء",
                    subtitle = "ذرات مضيئة تسبح داخل حزم الضوء وتتفاعل مع الرياح",
                    accent = AccentEmerald,
                    checked = post.dustMotesEnabled,
                    testTag = "cinema_dust_motes_switch",
                    onCheckedChange = { enabled ->
                        viewModel.updatePostProcess { it.copy(dustMotesEnabled = enabled) }
                    },
                )
                AnimatedVisibility(
                    visible = post.dustMotesEnabled,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    CinemaSlider(
                        label = "كثافة الغبار المتطاير",
                        valueText = "${(post.dustMotesDensity * 100).toInt()}%",
                        value = post.dustMotesDensity,
                        range = 0f..1.4f,
                        accent = AccentEmerald,
                        testTag = "cinema_dust_motes_density_slider",
                        onChange = { v -> viewModel.updatePostProcess { it.copy(dustMotesDensity = v) } },
                    )
                }
            }
        }

        // 3. Depth of Field (DoF) Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = SurfaceElevated,
            border = BorderStroke(1.dp, if (post.dof) AccentPurple.copy(alpha = 0.65f) else BorderWarm),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                EffectSwitchRow(
                    icon = Icons.Outlined.CenterFocusStrong,
                    title = "عمق الحقل (Depth of Field)",
                    subtitle = "عزل سينمائي ناعم للخلفية حول الشخصية",
                    accent = AccentPurple,
                    checked = post.dof,
                    testTag = "cinema_dof_switch",
                    onCheckedChange = { enabled ->
                        viewModel.updatePostProcess { it.copy(dof = enabled) }
                    },
                )
                AnimatedVisibility(
                    visible = post.dof,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("التركيز التلقائي على الشخصية", style = MaterialTheme.typography.bodyMedium, color = PaperText)
                                Text("تتبّع موضع الشخصية المحددة داخل الكادر", style = MaterialTheme.typography.labelSmall, color = MistMuted)
                            }
                            Switch(
                                checked = post.dofAutoFocus,
                                onCheckedChange = { auto ->
                                    viewModel.updatePostProcess { it.copy(dofAutoFocus = auto) }
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianNight,
                                    checkedTrackColor = AccentPurple,
                                ),
                                modifier = Modifier.testTag("cinema_dof_autofocus_switch"),
                            )
                        }
                        CinemaSlider(
                            label = "قوة العزل (Aperture)",
                            valueText = "%.1f".format((post.dofAperture * 1000f).coerceIn(0f, 10f)),
                            value = post.dofAperture.coerceIn(0.0005f, 0.0075f),
                            range = 0.0005f..0.0075f,
                            accent = AccentPurple,
                            testTag = "cinema_dof_aperture_slider",
                            onChange = { v -> viewModel.updatePostProcess { it.copy(dofAperture = v) } },
                        )
                    }
                }
            }
        }

        // 4. Color Grading, LUTs & Film Tone Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = SurfaceElevated,
            border = BorderStroke(1.dp, BorderCyan),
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
                    Text(
                        text = "تدرج الألوان السينمائي (LUT)",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = CyanBright,
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (post.toneMapping != "none") CyanSurface else SurfaceDark,
                        border = BorderStroke(1.dp, if (post.toneMapping != "none") CyanBright else BorderWarm),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                val nextTone = if (post.toneMapping == "none") "aces" else "none"
                                viewModel.updatePostProcess { it.copy(toneMapping = nextTone) }
                            }
                            .testTag("cinema_aces_toggle"),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = if (post.toneMapping != "none") "ACES مفعّل" else "ACES معطّل",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (post.toneMapping != "none") CyanBright else MistMuted,
                            )
                        }
                    }
                }

                val luts = listOf(
                    "none" to "طبيعي",
                    "cinematic" to "سينمائي",
                    "warm" to "دافئ",
                    "cold" to "بارد",
                    "night" to "ليلي",
                    "high_contrast" to "تباين",
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    luts.forEach { (id, label) ->
                        PillSelectButton(
                            label = label,
                            selected = grade.lut == id,
                            activeBg = CyanBright,
                            activeFg = ObsidianNight,
                            onClick = { viewModel.updateColorGrade { it.copy(lut = id) } },
                        )
                    }
                }

                CinemaSlider(
                    label = "التعريض (Exposure)",
                    valueText = "%+.2f EV".format(grade.exposure),
                    value = grade.exposure,
                    range = -1.2f..1.2f,
                    accent = CyanBright,
                    testTag = "cinema_exposure_slider",
                    onChange = { v -> viewModel.updateColorGrade { it.copy(exposure = v) } },
                )
                CinemaSlider(
                    label = "التباين (Contrast)",
                    valueText = "%+.0f%%".format(grade.contrast * 100f),
                    value = grade.contrast,
                    range = -0.35f..0.55f,
                    accent = CyanBright,
                    onChange = { v -> viewModel.updateColorGrade { it.copy(contrast = v) } },
                )
                CinemaSlider(
                    label = "التشبع (Saturation)",
                    valueText = "${(grade.saturation * 100f).toInt()}%",
                    value = grade.saturation,
                    range = 0f..1.8f,
                    accent = AmberPrimary,
                    onChange = { v -> viewModel.updateColorGrade { it.copy(saturation = v) } },
                )
                CinemaSlider(
                    label = "حرارة اللون (Temperature)",
                    valueText = "%+.2f".format(grade.temperature),
                    value = grade.temperature,
                    range = -1f..1f,
                    accent = AmberPrimary,
                    onChange = { v -> viewModel.updateColorGrade { it.copy(temperature = v) } },
                )
                CinemaSlider(
                    label = "الصبغة (Tint)",
                    valueText = "%+.2f".format(grade.tint),
                    value = grade.tint,
                    range = -1f..1f,
                    accent = AccentPurple,
                    onChange = { v -> viewModel.updateColorGrade { it.copy(tint = v) } },
                )

                HorizontalDivider(color = BorderWarm)

                CinemaSlider(
                    label = "التعتيم الجانبي (Vignette)",
                    valueText = "${(post.vignetteStrength * 100).toInt()}%",
                    value = if (post.vignette) post.vignetteStrength else 0f,
                    range = 0f..0.85f,
                    accent = PaperSoft,
                    testTag = "cinema_vignette_slider",
                    onChange = { v ->
                        viewModel.updatePostProcess { it.copy(vignette = v > 0.01f, vignetteStrength = v) }
                    },
                )
                CinemaSlider(
                    label = "تحبيب الفيلم (Film Grain)",
                    valueText = "${(post.grainAmount * 1000).toInt()}",
                    value = if (post.grain) post.grainAmount else 0f,
                    range = 0f..0.14f,
                    accent = PaperSoft,
                    testTag = "cinema_grain_slider",
                    onChange = { v ->
                        viewModel.updatePostProcess { it.copy(grain = v > 0.002f, grainAmount = v) }
                    },
                )
            }
        }

        // Apply current cinema look across all shots
        Button(
            onClick = { viewModel.applyLookToAllShots() },
            colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = AmberOnPrimary),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("cinema_apply_all_shots_button"),
        ) {
            Icon(Icons.Outlined.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("تطبيق الألوان والإضاءة على كل اللقطات", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun EffectSwitchRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
        ) {
            Icon(icon, contentDescription = null, tint = if (checked) accent else MistMuted, modifier = Modifier.size(20.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = PaperText, maxLines = 1)
                Text(subtitle, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = MistMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ObsidianNight,
                checkedTrackColor = accent,
            ),
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
private fun CinemaSlider(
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

private fun parseCinemaHex(hex: String): Color {
    return try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (_: Exception) {
        AmberPrimary
    }
}
