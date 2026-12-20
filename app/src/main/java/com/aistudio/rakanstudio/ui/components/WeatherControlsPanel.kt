package com.aistudio.rakanstudio.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aistudio.rakanstudio.data.model.WeatherPhysicsSettings
import com.aistudio.rakanstudio.engine.WeatherPresetCatalog
import com.aistudio.rakanstudio.ui.theme.*
import com.aistudio.rakanstudio.ui.viewmodel.StudioUiState
import com.aistudio.rakanstudio.ui.viewmodel.StudioViewModel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun WeatherControlsPanel(
    viewModel: StudioViewModel,
    state: StudioUiState,
) {
    val activeWeather = state.scenario.weather ?: "clear"
    val cfg = state.scenario.weatherSettings ?: WeatherPhysicsSettings(
        intensity = if (activeWeather == "clear") 0f else 0.78f,
    )
    val isClear = activeWeather == "clear"

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Header + live status badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Thunderstorm,
                    contentDescription = "الطقس الديناميكي",
                    tint = CyanBright,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "الطقس الديناميكي والفيزياء الجوية",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = PaperText,
                )
            }
            val weatherLabel = viewModel.catalogRepo.bundle.weathers[activeWeather] ?: activeWeather
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isClear) SurfaceElevated else CyanSurface,
                border = BorderStroke(1.dp, if (isClear) BorderWarm else BorderCyan),
            ) {
                Text(
                    text = weatherLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (isClear) MistMuted else CyanBright,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }

        // One-tap weather preset strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            WeatherPresetCatalog.presets.forEach { preset ->
                val isSelected = activeWeather == preset.weatherId &&
                    kotlin.math.abs(cfg.intensity - preset.settings.intensity) < 0.14f &&
                    kotlin.math.abs(cfg.windSpeed - preset.settings.windSpeed) < 0.18f
                val activeColor = when (preset.weatherId) {
                    "rain" -> CyanBright
                    "snow" -> PaperText
                    "fog" -> AccentPurple
                    "dust" -> AmberPrimary
                    else -> AccentEmerald
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) activeColor else SurfaceElevated,
                    border = BorderStroke(1.dp, if (isSelected) activeColor else BorderWarm),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { viewModel.applyWeatherPreset(preset) }
                        .testTag("weather_preset_${preset.id}"),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = preset.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (isSelected) ObsidianNight else PaperSoft,
                        )
                    }
                }
            }
        }

        // Physical interaction & stage visibility toggles
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (cfg.physicalInteraction) CyanSurface else SurfaceElevated,
                border = BorderStroke(1.dp, if (cfg.physicalInteraction) CyanBright else BorderWarm),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        viewModel.updateWeatherSettings { it.copy(physicalInteraction = !it.physicalInteraction) }
                    }
                    .testTag("weather_physical_interaction_toggle"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = if (cfg.physicalInteraction) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                        contentDescription = "تفعيل التفاعل الفيزيائي مع الشخصيات والملابس",
                        tint = if (cfg.physicalInteraction) CyanBright else MistMuted,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "تفاعل الملابس والتصادم",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (cfg.physicalInteraction) CyanBright else PaperSoft,
                        maxLines = 1,
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (cfg.allowOnStage) AmberDim else SurfaceElevated,
                border = BorderStroke(1.dp, if (cfg.allowOnStage) AmberPrimary else BorderWarm),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        viewModel.updateWeatherSettings { it.copy(allowOnStage = !it.allowOnStage) }
                    }
                    .testTag("weather_allow_on_stage_toggle"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.TheaterComedy,
                        contentDescription = "إظهار الطقس داخل مسرح التصوير",
                        tint = if (cfg.allowOnStage) AmberPrimary else MistMuted,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = if (cfg.allowOnStage) "داخل المسرح: ظاهر" else "خارجي فقط",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (cfg.allowOnStage) AmberPrimary else PaperSoft,
                        maxLines = 1,
                    )
                }
            }
        }

        // Main Weather Physics Sliders Card
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ObsidianNight,
            border = BorderStroke(1.dp, BorderWarm),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Live Wind Direction Compass + Direction Slider
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    WindCompassDial(
                        directionDeg = cfg.windDirectionDeg,
                        strength = cfg.windSpeed,
                        activeColor = when (activeWeather) {
                            "rain" -> CyanBright
                            "snow" -> PaperText
                            "dust" -> AmberPrimary
                            "fog" -> AccentPurple
                            else -> AccentEmerald
                        },
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        LabeledAmberSlider(
                            label = "اتجاه الرياح والهبات",
                            valueText = "${cfg.windDirectionDeg.toInt()}°",
                            value = cfg.windDirectionDeg,
                            valueRange = 0f..360f,
                            onValueChange = { deg ->
                                viewModel.updateWeatherSettings { it.copy(windDirectionDeg = deg) }
                            },
                        )
                    }
                }

                LabeledAmberSlider(
                    label = "قوة الرياح والاندفاع",
                    valueText = "${(cfg.windSpeed * 100).toInt()}%",
                    value = cfg.windSpeed,
                    valueRange = 0f..1.8f,
                    onValueChange = { v ->
                        viewModel.updateWeatherSettings { it.copy(windSpeed = v) }
                    },
                )

                LabeledAmberSlider(
                    label = "كثافة الطقس والتساقط",
                    valueText = "${(cfg.intensity * 100).toInt()}%",
                    value = cfg.intensity,
                    valueRange = 0f..1.5f,
                    onValueChange = { v ->
                        viewModel.updateWeatherSettings { it.copy(intensity = v) }
                    },
                )

                LabeledAmberSlider(
                    label = "كثافة الضباب والعمق الجوي",
                    valueText = "${(cfg.fogDensity * 100).toInt()}%",
                    value = cfg.fogDensity,
                    valueRange = 0f..1f,
                    onValueChange = { v ->
                        viewModel.updateWeatherSettings { it.copy(fogDensity = v) }
                    },
                )

                if (activeWeather == "rain" || activeWeather == "fog") {
                    LabeledAmberSlider(
                        label = "تبلّل ولمعان الملابس والشعر",
                        valueText = "${(cfg.wetnessAmount * 100).toInt()}%",
                        value = cfg.wetnessAmount,
                        valueRange = 0f..1f,
                        onValueChange = { v ->
                            viewModel.updateWeatherSettings { it.copy(wetnessAmount = v) }
                        },
                    )
                }

                if (activeWeather == "snow") {
                    LabeledAmberSlider(
                        label = "تراكم الثلج على الأكتاف والعباءة",
                        valueText = "${(cfg.snowAccumulation * 100).toInt()}%",
                        value = cfg.snowAccumulation,
                        valueRange = 0f..1f,
                        onValueChange = { v ->
                            viewModel.updateWeatherSettings { it.copy(snowAccumulation = v) }
                        },
                    )
                }
            }
        }

        // Brief physical coupling summary badge
        Text(
            text = "توجيه الرياح موحّد: يدفع المطر والثلج والضباب والعباءة والوشاح والشعر بنفس الاتجاه الفيزيائي مع ارتداد القطرات وانزياح الضباب حول الشخصيات.",
            style = MaterialTheme.typography.bodySmall,
            color = MistMuted,
        )

        HorizontalDivider(color = BorderWarm)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillSelectButton(
                label = if (state.showVfxOverlay) "المؤثرات: ظاهرة" else "المؤثرات: مخفية",
                selected = state.showVfxOverlay,
                activeBg = AccentPurple,
                activeFg = PaperText,
                modifier = Modifier.weight(1f).testTag("toggle_vfx_overlay_button"),
                onClick = { viewModel.toggleVfxOverlay() },
            )
            PillSelectButton(
                label = if (state.showFireOverlay) "الإطلاق: ظاهر" else "الإطلاق: مخفي",
                selected = state.showFireOverlay,
                activeBg = AccentCoral,
                activeFg = PaperText,
                modifier = Modifier.weight(1f).testTag("toggle_fire_overlay_button"),
                onClick = { viewModel.toggleFireOverlay() },
            )
        }
    }
}

@Composable
private fun WindCompassDial(
    directionDeg: Float,
    strength: Float,
    activeColor: Color,
) {
    val normStr = (strength / 1.8f).coerceIn(0.15f, 1f)
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(SurfaceElevated),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = size.minDimension / 2f
            drawCircle(
                color = activeColor.copy(alpha = 0.22f),
                radius = r,
                style = Stroke(width = 2.dp.toPx()),
            )
            drawCircle(
                color = activeColor.copy(alpha = 0.35f),
                radius = r * normStr,
                style = Stroke(width = 1.5.dp.toPx()),
            )
            val rad = Math.toRadians(directionDeg.toDouble())
            val ex = c.x + (sin(rad) * r * (0.45f + normStr * 0.45f)).toFloat()
            val ey = c.y - (cos(rad) * r * (0.45f + normStr * 0.45f)).toFloat()
            drawLine(
                color = activeColor,
                start = c,
                end = Offset(ex, ey),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round,
            )
            // Small arrowhead wings
            val backLeftRad = rad + PI * 0.80
            val backRightRad = rad - PI * 0.80
            val wingLen = r * 0.32f
            drawLine(
                color = activeColor,
                start = Offset(ex, ey),
                end = Offset(ex + (sin(backLeftRad) * wingLen).toFloat(), ey - (cos(backLeftRad) * wingLen).toFloat()),
                strokeWidth = 2.4.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawLine(
                color = activeColor,
                start = Offset(ex, ey),
                end = Offset(ex + (sin(backRightRad) * wingLen).toFloat(), ey - (cos(backRightRad) * wingLen).toFloat()),
                strokeWidth = 2.4.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawCircle(color = activeColor, radius = 3.dp.toPx(), center = c)
        }
    }
}
