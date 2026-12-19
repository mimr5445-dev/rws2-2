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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistudio.rakanstudio.data.model.MotionEvent
import com.aistudio.rakanstudio.ui.theme.*
import com.aistudio.rakanstudio.ui.viewmodel.InspectorSubTab
import com.aistudio.rakanstudio.ui.viewmodel.StudioDrawerTab
import com.aistudio.rakanstudio.ui.viewmodel.StudioUiState
import com.aistudio.rakanstudio.ui.viewmodel.StudioViewModel

@Composable
fun SceneDrawerContent(
    viewModel: StudioViewModel,
    state: StudioUiState,
) {
    val shots = state.scenario.shots.orEmpty()
    val bundle = viewModel.catalogRepo.bundle

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "عناصر العالم (${state.scenario.cast.size})",
                style = MaterialTheme.typography.labelLarge,
                color = MistMuted,
            )
            TextButton(onClick = { viewModel.toggleDrawer(StudioDrawerTab.ASSETS) }) {
                Icon(Icons.Outlined.Add, contentDescription = null, tint = AmberPrimary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("إضافة أصل", color = AmberPrimary, fontWeight = FontWeight.Bold)
            }
        }

        state.scenario.cast.forEach { member ->
            val selected = member.id == state.selectedCastId
            val isVisible = member.visible != false
            val icon = when (member.kind) {
                "vehicle" -> if (bundle.vehicles[member.asset]?.flying == true) Icons.Outlined.Flight else Icons.Outlined.DirectionsCar
                "prop" -> Icons.Outlined.Inventory2
                else -> Icons.Outlined.PersonOutline
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { viewModel.selectCast(member.id) },
                shape = RoundedCornerShape(14.dp),
                color = if (selected) AmberDim.copy(alpha = 0.45f) else SurfaceElevated,
                border = BorderStroke(1.dp, if (selected) AmberBorder else BorderWarm),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TintedIconSquare(
                        icon = icon,
                        tint = if (selected) AmberOnPrimary else PaperSoft,
                        containerColor = if (selected) AmberPrimary else SurfaceDark,
                        size = 42.dp,
                        iconSize = 20.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = viewModel.catalogRepo.castName(member),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (isVisible) PaperText else MistWarm,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${member.kind} · ${member.emotion ?: "neutral"}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin),
                            color = MistMuted,
                            maxLines = 1,
                        )
                    }
                    HudSquareIconButton(
                        icon = Icons.Outlined.Palette,
                        contentDescription = "ألوان ومظهر الشخصية",
                        tint = AmberPrimary,
                        containerColor = AmberDim.copy(alpha = 0.55f),
                        borderColor = AmberBorder,
                        onClick = { viewModel.openCharacterAppearance(member.id) },
                    )
                    HudSquareIconButton(
                        icon = Icons.Outlined.MyLocation,
                        contentDescription = "تركيز",
                        tint = CyanBright,
                        containerColor = CyanSurface,
                        borderColor = BorderCyan,
                        onClick = { viewModel.focusCastMember(member.id) },
                    )
                    HudSquareIconButton(
                        icon = if (isVisible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                        contentDescription = "إظهار أو إخفاء",
                        tint = if (isVisible) PaperSoft else MistWarm,
                        onClick = { viewModel.toggleCastVisibility(member.id) },
                    )
                    HudSquareIconButton(
                        icon = Icons.Outlined.ContentCopy,
                        contentDescription = "مضاعفة",
                        onClick = { viewModel.duplicateCastMember(member.id) },
                    )
                    HudSquareIconButton(
                        icon = Icons.Outlined.Delete,
                        contentDescription = "حذف",
                        tint = AccentCoral,
                        onClick = { viewModel.removeCastMember(member.id) },
                    )
                }
            }
        }

        HorizontalDivider(color = BorderWarm, modifier = Modifier.padding(vertical = 4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("الكاميرات السينمائية (${shots.size})", style = MaterialTheme.typography.labelLarge, color = MistMuted)
            TextButton(onClick = { viewModel.addShotCut() }) {
                Icon(Icons.Outlined.Add, contentDescription = null, tint = CyanBright, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("حفظ زاوية", color = CyanBright, fontWeight = FontWeight.Bold)
            }
        }

        shots.forEachIndexed { idx, shot ->
            val active = shot.id == state.focusedShotId
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable {
                        viewModel.focusShot(shot.id)
                        viewModel.seek(shot.start)
                    },
                shape = RoundedCornerShape(14.dp),
                color = if (active) CyanSurface else SurfaceElevated,
                border = BorderStroke(1.dp, if (active) BorderCyan else BorderWarm),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) CyanBright else SurfaceDark,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "C${idx + 1}",
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = OutfitLatin, fontWeight = FontWeight.Bold),
                                color = if (active) ObsidianNight else CyanBright,
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(shot.title, style = MaterialTheme.typography.titleSmall, color = PaperText, maxLines = 1)
                        val speedTag = if (kotlin.math.abs(shot.speed - 1f) > 0.05f) " · ${shot.speed}x" else ""
                        Text(
                            text = "${shot.camera.focalLength.toInt()}mm · ${shot.cameraMove}$speedTag",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin),
                            color = if (shot.speed < 0.95f) CyanBright else MistMuted,
                        )
                    }
                    HudSquareIconButton(
                        icon = Icons.Outlined.Delete,
                        contentDescription = "حذف الكاميرا",
                        tint = MistMuted,
                        onClick = { viewModel.deleteShot(shot.id) },
                    )
                }
            }
        }
    }
}

@Composable
fun AssetsDrawerContent(
    viewModel: StudioViewModel,
    state: StudioUiState,
) {
    val bundle = viewModel.catalogRepo.bundle
    val context = LocalContext.current
    var category by remember { mutableIntStateOf(0) }
    val categories = listOf(
        "الكل (${bundle.counts.characters + bundle.counts.vehicles + bundle.counts.props})",
        "شخصيات",
        "مركبات",
        "طيران",
        "مجسمات",
    )

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.getOrNull()?.let { raw ->
                viewModel.importCustomLocationJson(raw)
            } ?: viewModel.showToast("تعذّر قراءة الملف المحدد")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Cyan Import Card (Screenshot 14)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = CyanSurface.copy(alpha = 0.6f),
            border = BorderStroke(1.dp, BorderCyan),
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = CyanBright, modifier = Modifier.size(16.dp))
                        Text("استيراد سيناريو (JSON)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = PaperText)
                    }
                    Text(
                        text = "يدعم ملفات rakan.motion المحلية مع فحص فوري للأصول والمشاهد.",
                        style = MaterialTheme.typography.bodySmall,
                        color = PaperSoft,
                    )
                }
                Button(
                    onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    colors = ButtonDefaults.buttonColors(containerColor = CyanBright, contentColor = ObsidianNight),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("رفع ملف", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Category Filter Pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            categories.forEachIndexed { idx, label ->
                PillSelectButton(
                    label = label,
                    selected = category == idx,
                    activeBg = AmberPrimary,
                    activeFg = AmberOnPrimary,
                    onClick = { category = idx },
                )
            }
        }

        // Asset Cards (Screenshots 14 & 16)
        val entries = remember(category, bundle) {
            buildList {
                if (category == 0 || category == 1) {
                    bundle.characters.values.forEach { ch ->
                        add(VaultCardData(ch.id, ch.name, "شخصيات", listOf(ch.role, ch.prop), Icons.Outlined.PersonOutline, AmberPrimary, AmberDim))
                    }
                }
                if (category == 0 || category == 2) {
                    bundle.vehicles.values.filter { !it.flying }.forEach { v ->
                        add(VaultCardData(v.id, v.name, "مركبات", listOf(if (v.armed) "مُسلّح" else "دعم", "${v.speed}x"), Icons.Outlined.DirectionsCar, CyanBright, CyanSurface))
                    }
                }
                if (category == 0 || category == 3) {
                    bundle.vehicles.values.filter { it.flying }.forEach { v ->
                        add(VaultCardData(v.id, v.name, "طيران", listOf("جوي", v.defaultWeapon), Icons.Outlined.Flight, AccentPurple, AccentPurpleBg))
                    }
                }
                if (category == 0 || category == 4) {
                    bundle.props.values.forEach { p ->
                        add(VaultCardData(p.id, p.name, "مجسمات", listOf(if (p.destructible) "قابل للتحطم" else "ديكور"), Icons.Outlined.Inventory2, AccentEmerald, AccentEmeraldBg))
                    }
                }
            }
        }

        entries.take(24).forEach { asset ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = SurfaceElevated,
                border = BorderStroke(1.dp, BorderWarm),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TintedIconSquare(
                            icon = asset.icon,
                            tint = asset.tint,
                            containerColor = asset.tintBg,
                            size = 44.dp,
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(asset.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = PaperText, maxLines = 1)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusPillBadge(text = asset.kind, tint = asset.tint, containerColor = asset.tintBg)
                                asset.tags.forEach { tag ->
                                    StatusPillBadge(text = tag, tint = PaperSoft, containerColor = SurfaceDark, borderColor = BorderWarm)
                                }
                            }
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { viewModel.addCastFromCatalog(asset.id) },
                        shape = RoundedCornerShape(12.dp),
                        color = AmberDim.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, AmberBorder),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, tint = AmberPrimary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("إضافة للمشهد", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = AmberPrimary)
                        }
                    }
                }
            }
        }
    }
}

private data class VaultCardData(
    val id: String,
    val name: String,
    val kind: String,
    val tags: List<String>,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val tint: Color,
    val tintBg: Color,
)

@Composable
fun CharactersDrawerContent(
    viewModel: StudioViewModel,
    state: StudioUiState,
) {
    val bundle = viewModel.catalogRepo.bundle
    var showPresets by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillSelectButton(
                label = "الشخصيات (${bundle.counts.characters})",
                selected = !showPresets,
                activeBg = AmberPrimary,
                activeFg = AmberOnPrimary,
                modifier = Modifier.weight(1f),
                onClick = { showPresets = false },
            )
            PillSelectButton(
                label = "سيناريوهات جاهزة (${bundle.presets.size})",
                selected = showPresets,
                activeBg = CyanBright,
                activeFg = ObsidianNight,
                modifier = Modifier.weight(1f),
                onClick = { showPresets = true },
            )
        }

        if (!showPresets) {
            bundle.characters.values.forEach { ch ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { viewModel.addCastFromCatalog(ch.id) },
                    shape = RoundedCornerShape(14.dp),
                    color = SurfaceElevated,
                    border = BorderStroke(1.dp, BorderWarm),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(intColorToCompose(ch.jacket)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(intColorToCompose(ch.accent)),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${ch.name} — ${ch.role}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = PaperText)
                            Text(ch.sidecar, style = MaterialTheme.typography.bodySmall, color = MistMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(Icons.Outlined.AddCircleOutline, contentDescription = "إضافة", tint = AmberPrimary)
                    }
                }
            }
        } else {
            viewModel.catalogRepo.presetsFor(state.studioId).forEach { preset ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { viewModel.loadPreset(preset) },
                    shape = RoundedCornerShape(14.dp),
                    color = SurfaceElevated,
                    border = BorderStroke(1.dp, BorderWarm),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(preset.scenario.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = PaperText)
                        Text(preset.blurb, style = MaterialTheme.typography.bodySmall, color = MistMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${preset.scenario.cast.size} عناصر · ${preset.scenario.duration.toInt()}s", style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin), color = CyanBright)
                    }
                }
            }
        }
    }
}

@Composable
fun InspectorDrawerContent(
    viewModel: StudioViewModel,
    state: StudioUiState,
) {
    val bundle = viewModel.catalogRepo.bundle
    val selected = state.scenario.cast.find { it.id == state.selectedCastId }
    val clipboard = LocalClipboardManager.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Sub-tabs (Screenshot 15: تحويل amber, حركة, مشاعر, خامة, سيناريو)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val items = listOf(
                InspectorSubTab.TRANSFORM to Icons.Outlined.OpenWith,
                InspectorSubTab.MOTION to Icons.Outlined.Timeline,
                InspectorSubTab.EMOTION to Icons.Outlined.SentimentSatisfied,
                InspectorSubTab.MATERIAL to Icons.Outlined.Palette,
                InspectorSubTab.SCRIPT to Icons.Outlined.Code,
            )
            items.forEach { (tab, icon) ->
                DrawerSubTabPill(
                    label = tab.label,
                    icon = icon,
                    selected = state.inspectorSubTab == tab,
                    onClick = { viewModel.setInspectorSubTab(tab) },
                )
            }
        }

        if (selected == null && state.inspectorSubTab != InspectorSubTab.SCRIPT) {
            Text("اختر عنصرًا من المشهد للتعديل.", color = MistMuted, style = MaterialTheme.typography.bodyMedium)
            return@Column
        }

        when (state.inspectorSubTab) {
            InspectorSubTab.TRANSFORM -> if (selected != null) {
                Text("الموقع (متر)", style = MaterialTheme.typography.labelLarge, color = PaperSoft)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AxisNumberBox("X", selected.x, AxisX, Modifier.weight(1f)) { nx ->
                        viewModel.updateCastMember(selected.id) { it.copy(x = nx.coerceIn(-14f, 14f)) }
                    }
                    AxisNumberBox("Y", selected.y ?: 0f, AxisY, Modifier.weight(1f)) { ny ->
                        viewModel.updateCastMember(selected.id) { it.copy(y = ny.coerceIn(0f, 12f)) }
                    }
                    AxisNumberBox("Z", selected.z, AxisZ, Modifier.weight(1f)) { nz ->
                        viewModel.updateCastMember(selected.id) { it.copy(z = nz.coerceIn(-14f, 14f)) }
                    }
                }

                Text("الدوران (درجة) والمقياس", style = MaterialTheme.typography.labelLarge, color = PaperSoft)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AxisNumberBox("Y°", selected.facing, AxisY, Modifier.weight(1f)) { nf ->
                        viewModel.updateCastMember(selected.id) { it.copy(facing = nf) }
                    }
                    AxisNumberBox("S", selected.scale ?: 1f, AmberPrimary, Modifier.weight(1f)) { ns ->
                        viewModel.updateCastMember(selected.id) { it.copy(scale = ns.coerceIn(0.4f, 2.5f)) }
                    }
                }

                // Ground Snap Toggle (Screenshot 15)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { viewModel.toggleGroundSnap() },
                    shape = RoundedCornerShape(12.dp),
                    color = SurfaceElevated,
                    border = BorderStroke(1.dp, BorderWarm),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("تثبيت تلقائي على سطح التضاريس", style = MaterialTheme.typography.bodyMedium, color = PaperText)
                        Checkbox(
                            checked = state.groundSnap,
                            onCheckedChange = { viewModel.toggleGroundSnap() },
                            colors = CheckboxDefaults.colors(
                                checkedColor = AmberPrimary,
                                checkmarkColor = AmberOnPrimary,
                            ),
                        )
                    }
                }
            }

            InspectorSubTab.MOTION -> if (selected != null) {
                var lookAtTarget by remember(selected.id) { mutableStateOf<String?>(null) }
                Text("أفعال سريعة للشخصية عند ${formatStudioTimecode(state.currentTime)}", style = MaterialTheme.typography.labelLarge, color = PaperSoft)

                val quickActions = listOf(
                    "salute" to "تحية",
                    "wave" to "تلويح",
                    "point" to "إشارة",
                    "aim" to "تصويب",
                    "fire" to "إطلاق",
                    "fight" to "قتال",
                    "punch" to "لكمة",
                    "jump" to "قفز",
                    "crouch" to "انحناء",
                    "sit" to "جلوس",
                    "fall" to "سقوط",
                    "celebrate" to "احتفال",
                )
                quickActions.chunked(4).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        row.forEach { (animId, animLabel) ->
                            PillSelectButton(
                                label = animLabel,
                                selected = false,
                                activeBg = AmberPrimary,
                                activeFg = AmberOnPrimary,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    viewModel.addEvent(
                                        MotionEvent(
                                            t = state.currentTime,
                                            type = "action",
                                            actor = selected.id,
                                            anim = animId,
                                            lookAt = lookAtTarget,
                                            dur = 2.0f,
                                        ),
                                    )
                                },
                            )
                        }
                    }
                }

                // Look-At Target Selector
                val others = state.scenario.cast.filter { it.id != selected.id }
                if (others.isNotEmpty()) {
                    Text("النظر نحو (Look-At)", style = MaterialTheme.typography.bodySmall, color = MistMuted)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        PillSelectButton(
                            label = "بلا هدف",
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

                HorizontalDivider(color = BorderWarm)
                Text("حركات الكتالوج الإضافية", style = MaterialTheme.typography.bodySmall, color = MistMuted)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    bundle.animations.values.take(24).forEach { anim ->
                        PillSelectButton(
                            label = anim.name,
                            selected = false,
                            activeBg = AmberPrimary,
                            activeFg = AmberOnPrimary,
                            onClick = {
                                viewModel.addEvent(
                                    MotionEvent(
                                        t = state.currentTime,
                                        type = "action",
                                        actor = selected.id,
                                        anim = anim.id,
                                        lookAt = lookAtTarget,
                                        dur = 2.0f,
                                    ),
                                )
                            },
                        )
                    }
                }
            }

            InspectorSubTab.EMOTION -> if (selected != null) {
                Text("الشعور الافتراضي", style = MaterialTheme.typography.labelLarge, color = PaperSoft)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    bundle.emotions.values.forEach { emo ->
                        PillSelectButton(
                            label = emo.name,
                            selected = selected.emotion == emo.id,
                            activeBg = AmberPrimary,
                            activeFg = AmberOnPrimary,
                            onClick = { viewModel.updateCastMember(selected.id) { it.copy(emotion = emo.id) } },
                        )
                    }
                }
            }

            InspectorSubTab.MATERIAL -> if (selected != null) {
                CharacterAppearancePanel(
                    viewModel = viewModel,
                    state = state,
                    selected = selected,
                )
            }

            InspectorSubTab.SCRIPT -> {
                var rawJson by remember(state.scenario) { mutableStateOf(viewModel.catalogRepo.encodeScenario(state.scenario)) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.applyRawScript(rawJson) },
                        colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = AmberOnPrimary),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) { Text("تطبيق السيناريو") }
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(viewModel.catalogRepo.buildMotionDirectorGuide(rawJson)))
                            viewModel.showToast("نُسخ دليل المخرج")
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text("نسخ الدليل", color = CyanBright) }
                }
                if (state.scriptError.isNotEmpty()) {
                    Text(state.scriptError, color = AccentCoral, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(
                    value = rawJson,
                    onValueChange = { rawJson = it },
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                    modifier = Modifier.fillMaxWidth().height(170.dp),
                )
            }
        }
    }
}

@Composable
private fun AxisNumberBox(
    axisLabel: String,
    value: Float,
    axisColor: Color,
    modifier: Modifier = Modifier,
    onValueChange: (Float) -> Unit,
) {
    var draft by remember(value) { mutableStateOf("%.1f".format(value)) }
    Surface(
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(10.dp),
        color = ObsidianNight,
        border = BorderStroke(1.dp, BorderWarm),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = axisLabel,
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = OutfitLatin, fontWeight = FontWeight.Bold),
                color = axisColor,
            )
            androidx.compose.foundation.text.BasicTextField(
                value = draft,
                onValueChange = { text ->
                    draft = text
                    text.toFloatOrNull()?.let(onValueChange)
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                textStyle = LocalTextStyle.current.copy(
                    color = PaperText,
                    fontFamily = OutfitLatin,
                    fontSize = 13.sp,
                ),
                modifier = Modifier.weight(1f),
            )
        }
    }
}
