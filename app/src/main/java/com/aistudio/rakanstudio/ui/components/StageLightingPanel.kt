package com.aistudio.rakanstudio.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistudio.rakanstudio.data.model.StageLightingCatalog
import com.aistudio.rakanstudio.data.model.StageLightingRig
import com.aistudio.rakanstudio.ui.theme.*
import com.aistudio.rakanstudio.ui.viewmodel.StudioUiState
import com.aistudio.rakanstudio.ui.viewmodel.StudioViewModel
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private enum class StageLightTarget { KEY, BACK }

@Composable
fun StageLightingPanel(
    viewModel: StudioViewModel,
    state: StudioUiState,
) {
    val activeShot = state.scenario.shots?.find { it.id == state.focusedShotId }
        ?: state.scenario.shots?.firstOrNull()
    val rig = activeShot?.lighting?.stageRig ?: StageLightingRig(
        keyElevation = state.sunElevation,
        keyAzimuth = state.sunAzimuth,
    )

    var target by remember { mutableStateOf(StageLightTarget.KEY) }
    var showRgb by remember { mutableStateOf(false) }

    val keyColor = parseHexColor(rig.keyColorHex)
    val backColor = parseHexColor(rig.backColorHex)

    val isKey = target == StageLightTarget.KEY
    val activeColorHex = if (isKey) rig.keyColorHex else rig.backColorHex
    val activeColor = if (isKey) keyColor else backColor
    val activeEnabled = if (isKey) rig.keyEnabled else rig.backEnabled
    val activeIntensity = if (isKey) rig.keyIntensity else rig.backIntensity
    val activeElevation = if (isKey) rig.keyElevation else rig.backElevation
    val activeAzimuth = if (isKey) rig.keyAzimuth else rig.backAzimuth
    val activeAccent = if (isKey) AmberPrimary else CyanBright

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stage_lighting_panel"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Header with Quick Presets Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.Flare, contentDescription = null, tint = AmberPrimary, modifier = Modifier.size(16.dp))
                Text(
                    text = "إعدادات إضاءة المسرح الجاهزة",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = PaperSoft,
                )
            }
            HudSquareIconButton(
                icon = Icons.Outlined.RestartAlt,
                contentDescription = "إعادة ضبط الإضاءة",
                tint = AccentCoral,
                containerColor = AccentCoralBg,
                borderColor = AccentCoral.copy(alpha = 0.45f),
                onClick = { viewModel.resetStageLighting() },
                modifier = Modifier.testTag("lighting_reset_button"),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StageLightingCatalog.presets.forEach { preset ->
                val selected = rig.presetId == preset.id
                Surface(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { viewModel.applyStageLightingPreset(preset) }
                        .testTag("lighting_preset_${preset.id}"),
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) AmberDim.copy(alpha = 0.72f) else SurfaceElevated,
                    border = BorderStroke(1.dp, if (selected) AmberPrimary else BorderWarm),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(modifier = Modifier.size(width = 26.dp, height = 18.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(15.dp)
                                    .align(Alignment.CenterStart)
                                    .clip(CircleShape)
                                    .background(parseHexColor(preset.rig.keyColorHex))
                                    .border(1.dp, ObsidianNight, CircleShape),
                            )
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .align(Alignment.CenterEnd)
                                    .clip(CircleShape)
                                    .background(parseHexColor(preset.rig.backColorHex))
                                    .border(1.dp, ObsidianNight, CircleShape),
                            )
                        }
                        Text(
                            text = preset.name,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            ),
                            color = if (selected) AmberPrimary else PaperText,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // 2. Interactive Top-Down Lighting Direction Radar + Active Light Selector
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LightingDirectionRadar(
                rig = rig,
                selectedTarget = target,
                keyColor = keyColor,
                backColor = backColor,
                onUpdateAzimuth = { deg ->
                    viewModel.updateStageRig { r ->
                        if (target == StageLightTarget.KEY) {
                            r.copy(keyAzimuth = deg, presetId = null)
                        } else {
                            r.copy(backAzimuth = deg, presetId = null)
                        }
                    }
                },
                modifier = Modifier
                    .size(124.dp)
                    .testTag("lighting_direction_radar"),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LightChannelCard(
                    title = "الرئيسية (Key)",
                    subtitle = "${(rig.keyIntensity * 100).toInt()}% · ${rig.keyAzimuth.toInt()}°",
                    color = keyColor,
                    enabled = rig.keyEnabled,
                    selected = target == StageLightTarget.KEY,
                    accent = AmberPrimary,
                    onSelect = { target = StageLightTarget.KEY },
                    onToggleEnabled = {
                        viewModel.updateStageRig { it.copy(keyEnabled = !it.keyEnabled, presetId = null) }
                    },
                    modifier = Modifier.testTag("lighting_select_key"),
                )
                LightChannelCard(
                    title = "الخلفية (Back)",
                    subtitle = "${(rig.backIntensity * 100).toInt()}% · ${rig.backAzimuth.toInt()}°",
                    color = backColor,
                    enabled = rig.backEnabled,
                    selected = target == StageLightTarget.BACK,
                    accent = CyanBright,
                    onSelect = { target = StageLightTarget.BACK },
                    onToggleEnabled = {
                        viewModel.updateStageRig { it.copy(backEnabled = !it.backEnabled, presetId = null) }
                    },
                    modifier = Modifier.testTag("lighting_select_back"),
                )
            }
        }

        // 3. Detailed Controls for the Selected Light (Key or Back)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = SurfaceElevated,
            border = BorderStroke(1.dp, activeAccent.copy(alpha = 0.4f)),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(activeColor)
                                .border(1.5.dp, PaperText, CircleShape),
                        )
                        Text(
                            text = if (isKey) "ضبط الإضاءة الرئيسية (Key)" else "ضبط الإضاءة الخلفية (Back / Rim)",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = PaperText,
                        )
                    }
                    Text(
                        text = if (activeEnabled) activeColorHex.uppercase() else "مطفأة",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = OutfitLatin,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = if (activeEnabled) activeAccent else MistMuted,
                    )
                }

                StageSliderRow(
                    label = "شدة الإضاءة",
                    valueText = "${(activeIntensity * 100).toInt()}%",
                    value = activeIntensity,
                    range = 0f..2.5f,
                    accent = activeAccent,
                    onValueChange = { v ->
                        viewModel.updateStageRig { r ->
                            if (isKey) r.copy(keyIntensity = v, keyEnabled = v > 0.01f, presetId = null)
                            else r.copy(backIntensity = v, backEnabled = v > 0.01f, presetId = null)
                        }
                    },
                )

                StageSliderRow(
                    label = "الارتفاع العمودي",
                    valueText = "${activeElevation.toInt()}°",
                    value = activeElevation,
                    range = 5f..85f,
                    accent = activeAccent,
                    onValueChange = { v ->
                        viewModel.updateStageRig { r ->
                            if (isKey) r.copy(keyElevation = v, presetId = null)
                            else r.copy(backElevation = v, presetId = null)
                        }
                    },
                )

                StageSliderRow(
                    label = "زاوية الاتجاه (أفقي)",
                    valueText = "${activeAzimuth.toInt()}°",
                    value = activeAzimuth,
                    range = 0f..360f,
                    accent = activeAccent,
                    onValueChange = { v ->
                        viewModel.updateStageRig { r ->
                            if (isKey) r.copy(keyAzimuth = v, presetId = null)
                            else r.copy(backAzimuth = v, presetId = null)
                        }
                    },
                )

                // Color Gel Swatches + RGB Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (isKey) "لون الإضاءة الرئيسية" else "لون الإضاءة الخلفية",
                        style = MaterialTheme.typography.labelMedium,
                        color = PaperSoft,
                    )
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { showRgb = !showRgb }
                            .testTag("lighting_rgb_toggle"),
                        shape = RoundedCornerShape(999.dp),
                        color = if (showRgb) CyanSurface else ObsidianNight,
                        border = BorderStroke(1.dp, if (showRgb) CyanBright else BorderWarm),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                            Text(
                                text = if (showRgb) "إخفاء RGB" else "مزج RGB",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (showRgb) CyanBright else PaperSoft,
                            )
                        }
                    }
                }

                val swatches = if (isKey) StageLightingCatalog.keyColorSwatches else StageLightingCatalog.backColorSwatches
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    swatches.forEach { hex ->
                        val chosen = hex.equals(activeColorHex, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(38.dp)
                                .clip(CircleShape)
                                .clickable {
                                    viewModel.updateStageRig { r ->
                                        if (isKey) r.copy(keyColorHex = hex, keyEnabled = true, presetId = null)
                                        else r.copy(backColorHex = hex, backEnabled = true, presetId = null)
                                    }
                                }
                                .padding(3.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(parseHexColor(hex))
                                    .border(
                                        width = if (chosen) 2.5.dp else 1.dp,
                                        color = if (chosen) PaperText else BorderWarmStrong,
                                        shape = CircleShape,
                                    ),
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = showRgb) {
                    LightRgbSliders(
                        color = activeColor,
                        onColorHex = { hex ->
                            viewModel.updateStageRig { r ->
                                if (isKey) r.copy(keyColorHex = hex, keyEnabled = true, presetId = null)
                                else r.copy(backColorHex = hex, backEnabled = true, presetId = null)
                            }
                        },
                    )
                }
            }
        }

        // 4. Ambient Fill Slider + Apply to All Shots
        StageSliderRow(
            label = "إضاءة التعبئة المحيطية (Ambient)",
            valueText = "${(rig.ambientIntensity * 100).toInt()}%",
            value = rig.ambientIntensity,
            range = 0.1f..2.0f,
            accent = AccentPurple,
            onValueChange = { v ->
                viewModel.updateStageRig { it.copy(ambientIntensity = v, presetId = null) }
            },
        )

        OutlinedButton(
            onClick = { viewModel.applyLookToAllShots() },
            border = BorderStroke(1.dp, BorderCyan),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = CyanBright),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("lighting_apply_all_button"),
        ) {
            Icon(Icons.Outlined.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("تطبيق إضاءة المسرح على كل اللقطات", fontWeight = FontWeight.Bold)
        }

        HorizontalDivider(color = BorderWarm)
        LookAndLightingJsonCard(viewModel = viewModel, state = state)
    }
}

@Composable
private fun LightingDirectionRadar(
    rig: StageLightingRig,
    selectedTarget: StageLightTarget,
    keyColor: Color,
    backColor: Color,
    onUpdateAzimuth: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    fun computeAzimuth(pos: Offset, w: Float, h: Float): Float {
        val cx = w / 2f
        val cy = h / 2f
        val dx = pos.x - cx
        val dy = pos.y - cy
        var deg = Math.toDegrees(atan2(dx.toDouble(), dy.toDouble())).toFloat()
        if (deg < 0f) deg += 360f
        return deg
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = ObsidianNight,
        border = BorderStroke(1.dp, BorderWarmStrong),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(selectedTarget) {
                        detectTapGestures { offset ->
                            onUpdateAzimuth(computeAzimuth(offset, size.width.toFloat(), size.height.toFloat()))
                        }
                    }
                    .pointerInput(selectedTarget) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            onUpdateAzimuth(computeAzimuth(change.position, size.width.toFloat(), size.height.toFloat()))
                        }
                    },
            ) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = size.minDimension * 0.38f

                // Radar rings & crosshair
                drawCircle(color = BorderWarm, radius = radius, center = center, style = Stroke(width = 1.5f))
                drawCircle(color = BorderWarm.copy(alpha = 0.5f), radius = radius * 0.55f, center = center, style = Stroke(width = 1f))
                drawLine(BorderWarm, Offset(center.x - radius, center.y), Offset(center.x + radius, center.y), strokeWidth = 1f)
                drawLine(BorderWarm, Offset(center.x, center.y - radius), Offset(center.x, center.y + radius), strokeWidth = 1f)

                // Center stage subject dot
                drawCircle(color = PaperSoft, radius = 6.dp.toPx(), center = center)

                // Helper to plot light marker matching RakanGlRenderer azimuth (0° = front +Z = bottom)
                fun drawLightNode(azDeg: Float, col: Color, enabled: Boolean, intensity: Float, active: Boolean) {
                    val rad = azDeg * PI.toFloat() / 180f
                    val node = Offset(center.x + sin(rad) * radius, center.y + cos(rad) * radius)
                    val alpha = if (enabled) (0.35f + intensity * 0.35f).coerceIn(0.3f, 1f) else 0.18f

                    drawLine(
                        brush = Brush.linearGradient(listOf(col.copy(alpha = alpha), Color.Transparent), start = node, end = center),
                        start = node,
                        end = center,
                        strokeWidth = if (active) 5f else 3f,
                    )
                    if (enabled && active) {
                        drawCircle(color = col.copy(alpha = 0.25f), radius = 13.dp.toPx(), center = node)
                    }
                    drawCircle(color = col.copy(alpha = if (enabled) 1f else 0.3f), radius = if (active) 8.dp.toPx() else 6.dp.toPx(), center = node)
                    if (active) {
                        drawCircle(color = PaperText, radius = 8.dp.toPx(), center = node, style = Stroke(width = 2f))
                    }
                }

                // Draw inactive first, then active on top
                if (selectedTarget == StageLightTarget.KEY) {
                    drawLightNode(rig.backAzimuth, backColor, rig.backEnabled, rig.backIntensity, false)
                    drawLightNode(rig.keyAzimuth, keyColor, rig.keyEnabled, rig.keyIntensity, true)
                } else {
                    drawLightNode(rig.keyAzimuth, keyColor, rig.keyEnabled, rig.keyIntensity, false)
                    drawLightNode(rig.backAzimuth, backColor, rig.backEnabled, rig.backIntensity, true)
                }
            }
            Text(
                text = "اسحب للاتجاه",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = MistWarm,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp),
            )
        }
    }
}

@Composable
private fun LightChannelCard(
    title: String,
    subtitle: String,
    color: Color,
    enabled: Boolean,
    selected: Boolean,
    accent: Color,
    onSelect: () -> Unit,
    onToggleEnabled: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onSelect),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) accent.copy(alpha = 0.14f) else SurfaceElevated,
        border = BorderStroke(1.dp, if (selected) accent else BorderWarm),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = if (enabled) 1f else 0.25f))
                    .border(1.5.dp, if (selected) accent else BorderWarmStrong, CircleShape),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = if (selected) PaperText else PaperSoft,
                    maxLines = 1,
                )
                Text(
                    text = if (enabled) subtitle else "مطفأة",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin, fontSize = 11.sp),
                    color = if (enabled) accent else MistWarm,
                    maxLines = 1,
                )
            }
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (enabled) accent.copy(alpha = 0.2f) else ObsidianNight)
                    .clickable(onClick = onToggleEnabled),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (enabled) Icons.Outlined.Lightbulb else Icons.Outlined.LightbulbCircle,
                    contentDescription = "تشغيل أو إطفاء $title",
                    tint = if (enabled) accent else MistWarm,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun StageSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    onValueChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = PaperSoft)
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = OutfitLatin, fontWeight = FontWeight.Bold),
                color = accent,
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = ObsidianNight,
            ),
        )
    }
}

@Composable
private fun LightRgbSliders(
    color: Color,
    onColorHex: (String) -> Unit,
) {
    val r = (color.red * 255f).toInt().coerceIn(0, 255)
    val g = (color.green * 255f).toInt().coerceIn(0, 255)
    val b = (color.blue * 255f).toInt().coerceIn(0, 255)
    fun emit(nr: Int, ng: Int, nb: Int) {
        onColorHex("#%02X%02X%02X".format(nr.coerceIn(0, 255), ng.coerceIn(0, 255), nb.coerceIn(0, 255)))
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ObsidianNight,
        border = BorderStroke(1.dp, BorderWarm),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            LightRgbRow("R", r, AxisX) { emit(it, g, b) }
            LightRgbRow("G", g, AxisY) { emit(r, it, b) }
            LightRgbRow("B", b, AxisZ) { emit(r, g, it) }
        }
    }
}

@Composable
private fun LightRgbRow(channel: String, value: Int, color: Color, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = channel,
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = OutfitLatin, fontWeight = FontWeight.Bold),
            color = color,
            modifier = Modifier.width(14.dp),
        )
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.toInt()) },
            valueRange = 0f..255f,
            colors = SliderDefaults.colors(
                thumbColor = color,
                activeTrackColor = color,
                inactiveTrackColor = SurfaceElevated,
            ),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin),
            color = PaperSoft,
            modifier = Modifier.width(28.dp),
        )
    }
}
