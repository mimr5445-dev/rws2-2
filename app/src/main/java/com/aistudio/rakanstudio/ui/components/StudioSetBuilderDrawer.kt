package com.aistudio.rakanstudio.ui.components

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aistudio.rakanstudio.data.model.CustomSetBlock
import com.aistudio.rakanstudio.ui.theme.*
import com.aistudio.rakanstudio.ui.viewmodel.StudioUiState
import com.aistudio.rakanstudio.ui.viewmodel.StudioViewModel

private data class SetBlockTemplate(
    val kind: String,
    val label: String,
    val colorHex: String,
    val emissive: Boolean = false,
)

private val SET_BLOCK_TEMPLATES = listOf(
    SetBlockTemplate("building", "مبنى", "#334155"),
    SetBlockTemplate("tower", "برج", "#1E293B"),
    SetBlockTemplate("wall", "جدار", "#475569"),
    SetBlockTemplate("arch", "قوس", "#64748B"),
    SetBlockTemplate("pillar", "عمود", "#94A3B8"),
    SetBlockTemplate("stage_platform", "منصة مسرح", "#4A2C2A"),
    SetBlockTemplate("curtain", "ستارة", "#7F1D1D"),
    SetBlockTemplate("truss_light", "إضاءة مسرح", "#FFB000", emissive = true),
    SetBlockTemplate("street_lamp", "عمود إنارة", "#22D3EE", emissive = true),
    SetBlockTemplate("tree", "شجرة", "#1E5631"),
    SetBlockTemplate("fountain", "نافورة", "#0EA5E9"),
    SetBlockTemplate("barrier", "حاجز", "#78350F"),
    SetBlockTemplate("screen", "شاشة عرض", "#22D3EE", emissive = true),
    SetBlockTemplate("bench", "مقعد", "#5C4033"),
)

private val SET_SWATCH_COLORS = listOf(
    "#334155", "#1E293B", "#64748B", "#7F1D1D",
    "#1E5631", "#0EA5E9", "#FFB000", "#22D3EE",
    "#8B5CF6", "#D97706", "#B45309", "#F5F0E6",
)

@Composable
fun StudioSetBuilderSection(
    viewModel: StudioViewModel,
    state: StudioUiState,
) {
    val context = LocalContext.current
    val bundle = viewModel.catalogRepo.bundle
    val customLocations by viewModel.customLocations.collectAsStateWithLifecycle()
    val blocks = state.scenario.customBlocks.orEmpty()
    val selectedBlock = blocks.find { it.id == state.selectedBlockId }
    var locationName by remember { mutableStateOf("موقعي السينمائي") }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.getOrNull()?.let { raw ->
                viewModel.importCustomLocationJson(raw)
            } ?: viewModel.showToast("تعذّر قراءة ملف الموقع")
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Flagship 3D environments quick switch
        Text("مواقع التصوير الجاهزة (${bundle.counts.environments})", style = MaterialTheme.typography.labelLarge, color = PaperSoft)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val priorityIds = listOf("city_block", "theater_stage")
            val ordered = priorityIds.mapNotNull { bundle.environments[it] } +
                bundle.environments.values.filterNot { it.id in priorityIds }
            ordered.forEach { env ->
                val active = state.scenario.environment == env.id
                PillSelectButton(
                    label = env.name,
                    selected = active,
                    activeBg = if (env.id == "city_block" || env.id == "theater_stage") AmberPrimary else CyanBright,
                    activeFg = ObsidianNight,
                    onClick = {
                        viewModel.updateScenarioMeta { it.copy(environment = env.id) }
                        viewModel.showToast("تم التبديل إلى: ${env.name}")
                    },
                )
            }
        }

        HorizontalDivider(color = BorderWarm)

        // 2. Modular Custom 3D Set Builder palette
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("منشئ المواقع 3D (${blocks.size} مجسم)", style = MaterialTheme.typography.labelLarge, color = PaperText)
            if (blocks.isNotEmpty()) {
                TextButton(onClick = { viewModel.clearCustomBlocks() }) {
                    Text("تفريغ الكل", color = AccentCoral, style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SET_BLOCK_TEMPLATES.forEach { tpl ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SurfaceElevated,
                    border = BorderStroke(1.dp, BorderWarmStrong),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            viewModel.addCustomBlock(tpl.kind, tpl.label, tpl.colorHex, tpl.emissive)
                        }
                        .testTag("set_add_${tpl.kind}"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(parseComposeHex(tpl.colorHex)),
                        )
                        Text(tpl.label, style = MaterialTheme.typography.labelMedium, color = PaperText)
                        Icon(Icons.Outlined.Add, contentDescription = null, tint = AmberPrimary, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }

        // 3. Active blocks list
        if (blocks.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                blocks.forEach { blk ->
                    val sel = blk.id == state.selectedBlockId
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (sel) CyanSurface else ObsidianNight,
                        border = BorderStroke(1.dp, if (sel) CyanBright else BorderWarm),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { viewModel.selectBlock(blk.id) },
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = blk.label,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium),
                                color = if (sel) CyanBright else PaperSoft,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        // 4. Selected block transform & material inspector
        if (selectedBlock != null) {
            SelectedBlockEditor(
                block = selectedBlock,
                onChange = { transform -> viewModel.updateCustomBlock(selectedBlock.id, transform) },
                onDuplicate = { viewModel.duplicateCustomBlock(selectedBlock.id) },
                onDelete = { viewModel.removeCustomBlock(selectedBlock.id) },
            )
        }

        HorizontalDivider(color = BorderWarm)

        // 5. Save to Room + Import/Export JSON
        OutlinedTextField(
            value = locationName,
            onValueChange = { locationName = it },
            singleLine = true,
            label = { Text("اسم الموقع للحفظ") },
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = ObsidianNight,
                unfocusedContainerColor = ObsidianNight,
                focusedBorderColor = AmberPrimary,
                unfocusedBorderColor = BorderWarm,
                focusedTextColor = PaperText,
                unfocusedTextColor = PaperText,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = { viewModel.saveCustomLocation(locationName) },
                colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = AmberOnPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("set_save_location_button"),
            ) {
                Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("حفظ الموقع", fontWeight = FontWeight.Bold, maxLines = 1)
            }
            OutlinedButton(
                onClick = { importJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                border = BorderStroke(1.dp, BorderCyan),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("set_import_json_button"),
            ) {
                Icon(Icons.Outlined.UploadFile, contentDescription = null, tint = CyanBright, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("استيراد JSON", color = CyanBright, maxLines = 1)
            }
            HudSquareIconButton(
                icon = Icons.Outlined.Share,
                contentDescription = "تصدير ملف الموقع JSON",
                tint = AccentEmerald,
                containerColor = AccentEmeraldBg,
                borderColor = AccentEmerald.copy(alpha = 0.4f),
                onClick = {
                    val json = viewModel.exportCustomLocationJson(locationName)
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/json"
                        putExtra(Intent.EXTRA_SUBJECT, "$locationName.rakan.location.json")
                        putExtra(Intent.EXTRA_TEXT, json)
                    }
                    runCatching {
                        context.startActivity(Intent.createChooser(sendIntent, "تصدير موقع التصوير"))
                    }
                },
            )
        }

        // 6. Saved Custom Locations List
        if (customLocations.isNotEmpty()) {
            Text("المواقع المحفوظة محليًا (${customLocations.size})", style = MaterialTheme.typography.labelLarge, color = MistMuted)
            customLocations.forEach { loc ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SurfaceElevated,
                    border = BorderStroke(1.dp, BorderWarm),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TintedIconSquare(
                            icon = Icons.Outlined.Apartment,
                            tint = CyanBright,
                            containerColor = CyanSurface,
                            size = 38.dp,
                            iconSize = 18.dp,
                        )
                        Column(Modifier.weight(1f)) {
                            Text(loc.name, style = MaterialTheme.typography.titleSmall, color = PaperText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("موقع محفوظ · ${loc.category}", style = MaterialTheme.typography.bodySmall, color = MistMuted, maxLines = 1)
                        }
                        TextButton(onClick = { viewModel.loadCustomLocation(loc) }) {
                            Text("تطبيق", color = AmberPrimary, fontWeight = FontWeight.Bold)
                        }
                        HudSquareIconButton(
                            icon = Icons.Outlined.Delete,
                            contentDescription = "حذف الموقع",
                            tint = AccentCoral,
                            onClick = { viewModel.deleteCustomLocation(loc.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectedBlockEditor(
    block: CustomSetBlock,
    onChange: ((CustomSetBlock) -> CustomSetBlock) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = ObsidianNight,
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
                Text("تعديل: ${block.label}", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = CyanBright)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HudSquareIconButton(
                        icon = Icons.Outlined.ContentCopy,
                        contentDescription = "مضاعفة المجسم",
                        onClick = onDuplicate,
                    )
                    HudSquareIconButton(
                        icon = Icons.Outlined.Delete,
                        contentDescription = "حذف المجسم",
                        tint = AccentCoral,
                        onClick = onDelete,
                    )
                }
            }

            LabeledAmberSlider("الموضع X", "%.1f".format(block.x), block.x, -14f..14f) { v -> onChange { it.copy(x = v) } }
            LabeledAmberSlider("الارتفاع Y", "%.1f".format(block.y), block.y, 0f..8f) { v -> onChange { it.copy(y = v) } }
            LabeledAmberSlider("العمق Z", "%.1f".format(block.z), block.z, -14f..14f) { v -> onChange { it.copy(z = v) } }
            LabeledAmberSlider("الدوران Y°", "${block.rotY.toInt()}°", block.rotY, 0f..360f) { v -> onChange { it.copy(rotY = v) } }
            LabeledAmberSlider("الحجم", "%.1fx".format(block.scaleX), block.scaleX, 0.4f..3.0f) { v ->
                onChange { it.copy(scaleX = v, scaleY = v, scaleZ = v) }
            }

            // Color swatches + Emissive glow toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SET_SWATCH_COLORS.forEach { hex ->
                    val selected = block.colorHex.equals(hex, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(parseComposeHex(hex))
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) AmberPrimary else BorderWarm,
                                shape = CircleShape,
                            )
                            .clickable { onChange { it.copy(colorHex = hex) } },
                    )
                }
            }

            PillSelectButton(
                label = if (block.emissive) "إضاءة ذاتية (مضيء): مفعّل" else "إضاءة ذاتية (مضيء): مطفأ",
                selected = block.emissive,
                activeBg = AmberPrimary,
                activeFg = AmberOnPrimary,
                modifier = Modifier.fillMaxWidth(),
                onClick = { onChange { it.copy(emissive = !it.emissive) } },
            )
        }
    }
}

private fun parseComposeHex(hex: String): Color = try {
    val clean = hex.trim().removePrefix("#")
    Color(("FF$clean").toLong(16))
} catch (_: Exception) {
    SurfaceElevated
}
