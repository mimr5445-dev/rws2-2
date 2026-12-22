package com.aistudio.rakanstudio.ui.components

import androidx.compose.foundation.BorderStroke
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

@Composable
fun SceneGraphTabPanel(
    evaluated: List<EvaluatedWorldNode>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    onToggleVisible: (String) -> Unit,
    onDuplicate: (String) -> Unit,
    onGroup: (String) -> Unit,
    onDelete: (String) -> Unit,
    onReparent: (entityId: String, newParentId: String?) -> Unit,
) {
    var showReparentPicker by remember { mutableStateOf(false) }
    val selected = evaluated.find { it.node.id == selectedId }?.node

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (selected != null) {
                ActionMiniChip("نسخ فرع", Icons.Outlined.ContentCopy, CyanBright, "engine_dup_btn") { onDuplicate(selected.id) }
                ActionMiniChip("تجميع", Icons.Outlined.AccountTree, AccentPurple, "engine_group_btn") { onGroup(selected.id) }
                ActionMiniChip("نقل أب", Icons.Outlined.DriveFileMove, AmberPrimary, "engine_reparent_btn") { showReparentPicker = !showReparentPicker }
                ActionMiniChip("حذف", Icons.Outlined.DeleteOutline, AccentCoral, "engine_delete_btn") { onDelete(selected.id) }
            } else {
                Text("اختر كياناً من الشجرة لإدارته هرمياً", style = MaterialTheme.typography.bodySmall, color = MistMuted)
            }
        }

        if (showReparentPicker && selected != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(
                    selected = selected.parentId == null,
                    onClick = { onReparent(selected.id, null); showReparentPicker = false },
                    label = { Text("الجذر الرئيسي") },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                evaluated.filter { it.node.id != selected.id }.forEach { candidate ->
                    FilterChip(
                        selected = selected.parentId == candidate.node.id,
                        onClick = { onReparent(selected.id, candidate.node.id); showReparentPicker = false },
                        label = { Text(candidate.node.name, maxLines = 1) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.height(175.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            items(evaluated, key = { it.node.id }) { en ->
                val active = en.node.id == selectedId
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (active) AmberDim else SurfaceElevated,
                    border = BorderStroke(1.dp, if (active) AmberBorder else BorderWarm),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = (en.depth * 14).dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelect(en.node.id) }
                        .testTag("engine_tree_item_${en.node.id}"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = when (en.node.render.archetype) {
                                EntityArchetype.HUMANOID_RIG -> Icons.Outlined.AccessibilityNew
                                EntityArchetype.GIANT_HAND_RIG -> Icons.Outlined.PanTool
                                EntityArchetype.VEHICLE_RIG -> Icons.Outlined.DirectionsCar
                                EntityArchetype.BUILDING_BLOCK -> Icons.Outlined.Apartment
                                EntityArchetype.GROUP_EMPTY -> Icons.Outlined.FolderOpen
                                else -> Icons.Outlined.ViewInAr
                            },
                            contentDescription = null,
                            tint = if (active) AmberPrimary else CyanBright,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(en.node.name, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = PaperText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${en.node.render.archetype.labelAr} · ${en.node.capabilities.size} قدرات", style = MaterialTheme.typography.bodySmall, color = MistMuted, maxLines = 1)
                        }
                        IconButton(onClick = { onToggleVisible(en.node.id) }) {
                            Icon(
                                imageVector = if (en.node.render.visible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                                contentDescription = if (en.node.render.visible) "إخفاء" else "إظهار",
                                tint = if (en.node.render.visible) PaperSoft else MistWarm,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EntityInspectorTabPanel(
    node: EntityNode?,
    onUpdate: (EntityNode) -> Unit,
) {
    if (node == null) {
        Box(modifier = Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
            Text("اختر كياناً من الشجرة لتعديل مكوناته", color = MistMuted, style = MaterialTheme.typography.bodySmall)
        }
        return
    }

    LazyColumn(
        modifier = Modifier.height(195.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${node.name} (${node.render.archetype.labelAr})", style = MaterialTheme.typography.labelLarge, color = PaperText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                StatusPillBadge("PBR معاير", AccentEmerald, AccentEmeraldBg)
            }
        }
        // Transform X / Y / Z / Yaw
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("الموضع المحلي (سم): X=${node.transform.position.x.toInt()} · Y=${node.transform.position.y.toInt()} · Z=${node.transform.position.z.toInt()}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = IbmPlexArabic, letterSpacing = 0.sp), color = MistMuted)
                Slider(
                    value = node.transform.position.x,
                    onValueChange = { onUpdate(node.copy(transform = node.transform.copy(position = node.transform.position.copy(x = it)))) },
                    valueRange = -60f..60f,
                    modifier = Modifier.height(24.dp),
                )
                Slider(
                    value = node.transform.position.z,
                    onValueChange = { onUpdate(node.copy(transform = node.transform.copy(position = node.transform.position.copy(z = it)))) },
                    valueRange = -60f..60f,
                    modifier = Modifier.height(24.dp),
                )
                Text("الدوران (Yaw): ${node.transform.rotationDeg.y.toInt()}°", style = MaterialTheme.typography.labelSmall.copy(fontFamily = IbmPlexArabic, letterSpacing = 0.sp), color = MistMuted)
                Slider(
                    value = node.transform.rotationDeg.y,
                    onValueChange = { onUpdate(node.copy(transform = node.transform.copy(rotationDeg = node.transform.rotationDeg.copy(y = it)))) },
                    valueRange = -180f..180f,
                    modifier = Modifier.height(24.dp),
                )
            }
        }
        // Live behavior mode chips
        item {
            Text("اختبار الحركة السلوكية", style = MaterialTheme.typography.labelMedium, color = AmberPrimary)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BehaviorMode.entries.forEach { m ->
                    val sel = node.behavior.mode == m
                    FilterChip(
                        selected = sel,
                        onClick = { onUpdate(node.copy(behavior = node.behavior.copy(mode = m))) },
                        label = { Text(m.labelAr, maxLines = 1) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }
        // Material PBR class selector
        item {
            Text("معايرة خامة PBR", style = MaterialTheme.typography.labelMedium, color = CyanBright)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MaterialClass.entries.forEach { mc ->
                    val sel = node.material.materialClass == mc
                    FilterChip(
                        selected = sel,
                        onClick = {
                            onUpdate(
                                node.copy(
                                    material = MaterialComponent(mc, mc.defaultRoughness, mc.defaultMetallic, mc.defaultSpec, node.material.emissive, true),
                                ),
                            )
                        },
                        label = { Text(mc.labelAr, maxLines = 1) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }
        // Dynamic Component Toggles (Physics & Spring Chain)
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val physOn = node.physics?.enabled == true
                FilterChip(
                    selected = physOn,
                    onClick = {
                        val next = (node.physics ?: PhysicsComponent()).copy(enabled = !physOn)
                        onUpdate(node.copy(physics = next))
                    },
                    label = { Text(if (physOn) "فيزياء مفعّلة" else "تفعيل الفيزياء") },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                val springOn = node.springChain?.enabled == true
                FilterChip(
                    selected = springOn,
                    onClick = {
                        val next = (node.springChain ?: SpringChainComponent()).copy(enabled = !springOn)
                        val caps = if (!springOn) node.capabilities + CapabilityType.CLOTH_SIM else node.capabilities - CapabilityType.CLOTH_SIM
                        onUpdate(node.copy(springChain = next, capabilities = caps))
                    },
                    label = { Text(if (springOn) "نوابض قماش" else "إضافة نوابض") },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
    }
}

@Composable
fun CapabilitiesTabPanel(
    node: EntityNode?,
    onToggleCapability: (CapabilityType) -> Unit,
    onPreviewCapability: (CapabilityType) -> Unit,
) {
    if (node == null) {
        Box(modifier = Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
            Text("اختر كياناً لاستعراض وتعديل قدراته", color = MistMuted, style = MaterialTheme.typography.bodySmall)
        }
        return
    }
    LazyColumn(
        modifier = Modifier.height(195.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(CapabilityRegistry.allRules, key = { it.type.name }) { rule ->
            val enabled = rule.type in node.capabilities
            val isAuto = rule.type in node.autoCapabilities
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (enabled) SurfaceElevated else ObsidianNight,
                border = BorderStroke(1.dp, if (enabled) AccentEmerald.copy(alpha = 0.55f) else BorderWarm),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Checkbox(
                        checked = enabled,
                        onCheckedChange = { onToggleCapability(rule.type) },
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(rule.type.labelAr, style = MaterialTheme.typography.labelLarge, color = PaperText, maxLines = 1)
                            if (isAuto) StatusPillBadge("تلقائي", AccentEmerald, AccentEmeraldBg)
                        }
                        Text(rule.type.descriptionAr, style = MaterialTheme.typography.bodySmall, color = MistMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (enabled) {
                        TextButton(
                            onClick = { onPreviewCapability(rule.type) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("جرّب", color = AmberPrimary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SmartPrefabsTabPanel(
    prefabs: List<SmartPrefab>,
    canSaveSelected: Boolean,
    onInsertPrefab: (SmartPrefab) -> Unit,
    onSaveSelectedAsPrefab: () -> Unit,
    onDeleteCustom: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("القوالب الجاهزة والمخصّصة (${prefabs.size})", style = MaterialTheme.typography.labelLarge, color = PaperText)
            Button(
                onClick = onSaveSelectedAsPrefab,
                enabled = canSaveSelected,
                colors = ButtonDefaults.buttonColors(containerColor = AccentPurple, contentColor = PaperText),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("engine_save_prefab_button"),
            ) {
                Icon(Icons.Outlined.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("حفظ المحدد كقالب", maxLines = 1)
            }
        }

        LazyColumn(
            modifier = Modifier.height(155.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(prefabs, key = { it.id }) { pf ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SurfaceElevated,
                    border = BorderStroke(1.dp, Color(pf.accentHex).copy(alpha = 0.45f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(pf.name, style = MaterialTheme.typography.labelLarge, color = PaperText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                StatusPillBadge(pf.categoryAr, Color(pf.accentHex), Color(pf.accentHex).copy(alpha = 0.16f))
                            }
                            Text(pf.descriptionAr, style = MaterialTheme.typography.bodySmall, color = MistMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (!pf.isBuiltIn) {
                            IconButton(onClick = { onDeleteCustom(pf.id) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "حذف القالب", tint = AccentCoral, modifier = Modifier.size(18.dp))
                            }
                        }
                        Button(
                            onClick = { onInsertPrefab(pf) },
                            colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = AmberOnPrimary),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("engine_insert_${pf.id}"),
                        ) {
                            Text("إدراج", maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ImporterAndZipTabPanel(
    profiles: List<ImportedAssetProfile>,
    lastExport: ZipExportResult?,
    exporting: Boolean,
    statusMessage: String?,
    onPickAssetFile: () -> Unit,
    onPickJsonImport: () -> Unit,
    onInsertAsset: (ImportedAssetProfile) -> Unit,
    onExportZip: () -> Unit,
    onShareZip: (ZipExportResult) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onPickAssetFile,
                colors = ButtonDefaults.buttonColors(containerColor = CyanBright, contentColor = ObsidianNight),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("engine_import_asset_button"),
            ) {
                Icon(Icons.Outlined.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("استيراد GLB / GLTF / OBJ", maxLines = 1)
            }
            OutlinedButton(
                onClick = onPickJsonImport,
                border = BorderStroke(1.dp, BorderWarmStrong),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("engine_import_json_button"),
            ) {
                Text("استيراد JSON", color = PaperText, maxLines = 1)
            }
            Button(
                onClick = onExportZip,
                enabled = !exporting,
                colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = AmberOnPrimary),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("engine_export_zip_button"),
            ) {
                Icon(Icons.Filled.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (exporting) "جارٍ التصدير..." else "تصدير حزمة ZIP", maxLines = 1)
            }
        }

        statusMessage?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = AccentEmerald, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }

        lastExport?.let { res ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = AccentEmeraldBg,
                border = BorderStroke(1.dp, AccentEmerald.copy(alpha = 0.5f)),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("تم تجهيز الحزمة (${res.entryCount} ملفاً)", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = AccentEmerald)
                        Text(res.fileName, style = MaterialTheme.typography.bodySmall, color = PaperSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(onClick = { onShareZip(res) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("مشاركة", color = AmberPrimary)
                    }
                }
            }
        }

        if (profiles.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().height(92.dp), contentAlignment = Alignment.Center) {
                Text("استورد أي ملف GLB أو GLTF أو OBJ لتحليل العظام والخامات والقدرات تلقائياً.", style = MaterialTheme.typography.bodySmall, color = MistMuted)
            }
        } else {
            LazyColumn(
                modifier = Modifier.height(110.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(profiles, key = { it.id }) { p ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SurfaceElevated,
                        border = BorderStroke(1.dp, BorderCyan),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${p.fileName} (${p.format})", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = PaperText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${p.detectedArchetype.labelAr} · ${p.rig.boneCount} عظمة · ${p.inferredCapabilities.size} قدرات · ثقة ${(p.confidence01 * 100).toInt()}%",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CyanBright,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Button(
                                onClick = { onInsertAsset(p) },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = CyanBright, contentColor = ObsidianNight),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("إدراج", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ActionMiniChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    tag: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, tint.copy(alpha = 0.45f)),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = PaperText, maxLines = 1)
        }
    }
}
