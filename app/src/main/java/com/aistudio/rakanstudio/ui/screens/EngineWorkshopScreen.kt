package com.aistudio.rakanstudio.ui.screens

import android.opengl.GLSurfaceView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.aistudio.rakanstudio.engine.*
import com.aistudio.rakanstudio.ui.components.*
import com.aistudio.rakanstudio.ui.theme.*
import kotlinx.coroutines.launch
import java.util.UUID

private enum class WorkshopTab(val labelAr: String) {
    HIERARCHY("الشجرة"),
    INSPECTOR("المفتش"),
    CAPABILITIES("القدرات"),
    LAYERS("الطبقات"),
    MOTION("الحركة والربط"),
    EMOTIONS("المشاعر والنظرات"),
    RIGS("الهياكل"),
    PREFABS("القوالب"),
    IMPORTER("استيراد / ZIP"),
}

/**
 * Standalone Open Universal Engine Workshop:
 * 1. Universal Entity System (ECS)
 * 2. Capability Registry
 * 3. Hierarchical Scene Graph
 * 4. Smart Prefabs (World + THE LAST SOLDIER families)
 * 5. Open Asset Importer (GLB / GLTF / OBJ) + Full Three.js Production ZIP Export
 */
@Composable
fun EngineWorkshopScreen(
    onBack: () -> Unit,
    onOpenLastSoldier: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val prefabLib = remember { SmartPrefabLibrary(context.applicationContext) }
    val rigLib = remember { AdvancedRigPresets(context.applicationContext) }
    val graphMgr = remember { SceneGraphManager(context.applicationContext) }
    val studioStore = remember { CinemaStudioPersistence(context.applicationContext) }
    val importer = remember { OpenAssetImporter(context.applicationContext) }
    val zipExporter = remember { UniversalBundleExporter(context.applicationContext) }
    val renderer = remember { UniversalEngineRenderer() }

    var sceneDoc by remember { mutableStateOf(graphMgr.loadOrSeedScene(prefabLib)) }
    var studioDoc by remember { mutableStateOf(studioStore.loadOrSeed(sceneDoc.entities)) }
    var prefabs by remember { mutableStateOf(prefabLib.loadAllPrefabs()) }
    var rigPresets by remember { mutableStateOf(rigLib.loadAllPresets()) }
    var importedProfiles by remember { mutableStateOf(importer.loadSavedProfiles()) }
    var selectedId by remember { mutableStateOf(sceneDoc.entities.firstOrNull { it.render.archetype == EntityArchetype.HUMANOID_RIG }?.id ?: sceneDoc.entities.firstOrNull()?.id) }

    var activeTab by remember { mutableStateOf(WorkshopTab.HIERARCHY) }
    var showStudioDeck by remember { mutableStateOf(false) }
    var dialoguePlaying by remember { mutableStateOf(false) }
    var dialogueTimeSec by remember { mutableFloatStateOf(0f) }
    var showXray by remember { mutableStateOf(true) }
    var showBounds by remember { mutableStateOf(false) }
    var exportingZip by remember { mutableStateOf(false) }
    var lastExport by remember { mutableStateOf<ZipExportResult?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    var yaw by remember { mutableFloatStateOf(30f) }
    var pitch by remember { mutableFloatStateOf(26f) }
    var dist by remember { mutableFloatStateOf(78f) }

    val evaluated = remember(sceneDoc) { graphMgr.evaluateWorldNodes(sceneDoc) }
    val selectedNode = remember(sceneDoc, selectedId) { sceneDoc.entities.find { it.id == selectedId } }

    LaunchedEffect(dialoguePlaying) {
        if (!dialoguePlaying) return@LaunchedEffect
        while (true) {
            kotlinx.coroutines.delay(41L)
            dialogueTimeSec += 0.041f
        }
    }

    LaunchedEffect(evaluated, selectedId, showXray, showBounds, yaw, pitch, dist, studioDoc, dialoguePlaying, dialogueTimeSec) {
        renderer.evaluatedNodes = evaluated
        renderer.selectedEntityId = selectedId
        renderer.showXrayOverlay = showXray
        renderer.showBoundsOverlay = showBounds
        renderer.orbitYawDeg = yaw
        renderer.orbitPitchDeg = pitch
        renderer.orbitDistCm = dist
        renderer.motionDna = studioDoc.motionDna
        renderer.dialogueLines = studioDoc.dialogueLines
        renderer.dialoguePlaying = dialoguePlaying
        renderer.dialogueTimeSec = dialogueTimeSec
        renderer.cameraConfig = studioDoc.cameraConfig
        renderer.lodSettings = studioDoc.lodSettings
    }

    fun commitScene(next: OpenSceneDocument) {
        sceneDoc = next
        graphMgr.saveScene(next)
        renderer.poseCache.clear()
    }

    fun commitStudio(next: CinemaStudioDocument) {
        studioDoc = next
        studioStore.save(next)
        renderer.poseCache.clear()
    }

    fun updateEntity(updated: EntityNode) {
        commitScene(sceneDoc.copy(entities = sceneDoc.entities.map { if (it.id == updated.id) updated else it }))
    }

    // Zero-permission OpenDocument launcher for GLB / GLTF / OBJ
    val assetPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val profile = importer.importFromUri(uri)
                importedProfiles = importer.loadSavedProfiles()
                statusMessage = "تم تحليل ${profile.fileName}: ${profile.detectedArchetype.labelAr} (${profile.rig.boneCount} عظمة، ${profile.inferredCapabilities.size} قدرات)"
                activeTab = WorkshopTab.IMPORTER
            }.onFailure { err ->
                statusMessage = "تعذّر الاستيراد: ${err.message}"
            }
        }
    }

    // Zero-permission JSON scene/prefab importer
    val jsonPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("تعذّر قراءة ملف JSON")
                when {
                    text.contains("rakan.prefab") -> {
                        val n = prefabLib.importPrefabsFromJson(text)
                        prefabs = prefabLib.loadAllPrefabs()
                        statusMessage = "تم استيراد $n قالب ذكي بنجاح"
                    }
                    else -> {
                        val imported = graphMgr.importSceneJson(text) ?: error("تنسيق JSON غير معروف")
                        commitScene(imported)
                        selectedId = imported.entities.firstOrNull()?.id
                        statusMessage = "تم تحميل المشهد الهرمي: ${imported.name}"
                    }
                }
            }.onFailure { err -> statusMessage = "فشل استيراد JSON: ${err.message}" }
        }
    }

    fun runZipExport() {
        if (exportingZip) return
        exportingZip = true
        statusMessage = "جارٍ تجهيز مشروع Three.js والمخططات والصور داخل ZIP..."
        scope.launch {
            runCatching {
                val res = zipExporter.exportProductionBundle(
                    sceneJson = graphMgr.exportSceneJson(sceneDoc),
                    prefabsJson = prefabLib.exportLibraryJson(),
                    assetProfilesJson = importer.exportProfilesJson(),
                    rigPresetsJson = rigLib.exportAllPresetsJson(),
                    motionGraphJson = MotionGraphAndMatching.exportMotionGraphJson(),
                    cinemaStudioJson = studioStore.exportJson(studioDoc),
                )
                lastExport = res
                statusMessage = "تم حفظ الحزمة بنجاح (${res.entryCount} ملفاً) في التنزيلات"
            }.onFailure { err ->
                statusMessage = "تعذّر تصدير ZIP: ${err.message}"
            }
            exportingZip = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianNight)
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    yaw = (yaw - pan.x * 0.28f) % 360f
                    pitch = (pitch + pan.y * 0.20f).coerceIn(6f, 82f)
                    dist = (dist / zoom.coerceIn(0.6f, 1.8f)).coerceIn(22f, 220f)
                }
            },
    ) {
        AndroidView(
            factory = { ctx ->
                GLSurfaceView(ctx).apply {
                    setEGLContextClientVersion(2)
                    setEGLConfigChooser(8, 8, 8, 8, 16, 0)
                    setRenderer(renderer)
                    renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Top Floating Workstation HUD
        Surface(
            color = SurfaceHudSolid,
            border = BorderStroke(1.dp, BorderWarmStrong),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                HudSquareIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "العودة",
                    onClick = onBack,
                    modifier = Modifier.testTag("engine_back_button"),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ورشة المحرك المفتوح",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = PaperText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${sceneDoc.entities.size} كيان · ${prefabs.size} قالب · ${importedProfiles.size} أصل",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = IbmPlexArabic, letterSpacing = 0.sp),
                        color = CyanBright,
                        maxLines = 1,
                    )
                }
                HudSquareIconButton(
                    icon = Icons.Outlined.Hub,
                    contentDescription = "إظهار/إخفاء العظام والشجرة",
                    tint = if (showXray) CyanBright else PaperSoft,
                    containerColor = if (showXray) CyanSurface else SurfaceElevated,
                    borderColor = if (showXray) BorderCyan else BorderWarm,
                    onClick = { showXray = !showXray },
                    modifier = Modifier.testTag("engine_xray_toggle"),
                )
                HudSquareIconButton(
                    icon = Icons.Outlined.GridOn,
                    contentDescription = "صناديق التصادم الفيزيائي",
                    tint = if (showBounds) AccentEmerald else PaperSoft,
                    containerColor = if (showBounds) AccentEmeraldBg else SurfaceElevated,
                    borderColor = if (showBounds) AccentEmerald.copy(alpha = 0.5f) else BorderWarm,
                    onClick = { showBounds = !showBounds },
                    modifier = Modifier.testTag("engine_bounds_toggle"),
                )
                HudSquareIconButton(
                    icon = Icons.Outlined.Tune,
                    contentDescription = "لوحة تحكم الاستوديو السينمائي",
                    tint = if (showStudioDeck) PaperText else AccentPurple,
                    containerColor = if (showStudioDeck) AccentPurple else AccentPurpleBg,
                    borderColor = AccentPurple.copy(alpha = 0.7f),
                    onClick = { showStudioDeck = !showStudioDeck },
                    modifier = Modifier.testTag("engine_studio_deck_toggle"),
                )
                HudSquareIconButton(
                    icon = Icons.Filled.MovieFilter,
                    contentDescription = "فتح فيلم آخر جندي",
                    tint = AmberPrimary,
                    containerColor = AmberDim,
                    borderColor = AmberBorder,
                    onClick = onOpenLastSoldier,
                    modifier = Modifier.testTag("engine_open_film_button"),
                )
            }
        }

        // Unified Cinema Studio Control Deck (floating above bottom tabs when toggled on)
        androidx.compose.animation.AnimatedVisibility(
            visible = showStudioDeck,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 74.dp),
        ) {
            CinemaStudioDeck(
                studioDoc = studioDoc,
                sceneDoc = sceneDoc,
                evaluated = evaluated,
                renderer = renderer,
                dialoguePlaying = dialoguePlaying,
                dialogueTimeSec = dialogueTimeSec,
                onToggleDialoguePlay = { dialoguePlaying = !dialoguePlaying },
                onUpdateStudioDoc = ::commitStudio,
                onUpdateSceneDoc = ::commitScene,
                onCloseDeck = { showStudioDeck = false },
            )
        }

        // Bottom 5-Pillar Engine Dock
        Surface(
            color = SurfaceHudSolid,
            border = BorderStroke(1.dp, BorderWarmStrong),
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    WorkshopTab.entries.forEach { tab ->
                        val active = activeTab == tab
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) AmberPrimary else SurfaceElevated,
                            border = BorderStroke(1.dp, if (active) AmberPrimary else BorderWarm),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { activeTab = tab }
                                .testTag("engine_tab_${tab.name.lowercase()}"),
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                                Text(
                                    text = tab.labelAr,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (active) FontWeight.Bold else FontWeight.Medium),
                                    color = if (active) AmberOnPrimary else PaperSoft,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                when (activeTab) {
                    WorkshopTab.HIERARCHY -> SceneGraphTabPanel(
                        evaluated = evaluated,
                        selectedId = selectedId,
                        onSelect = { id ->
                            selectedId = id
                            evaluated.find { it.node.id == id }?.let { renderer.targetPos = Vec3Data(it.worldPos.x, it.worldPos.y + 4f, it.worldPos.z) }
                        },
                        onToggleVisible = { id ->
                            sceneDoc.entities.find { it.id == id }?.let { updateEntity(it.copy(render = it.render.copy(visible = !it.render.visible))) }
                        },
                        onDuplicate = { id -> commitScene(graphMgr.duplicateSubtree(sceneDoc, id)) },
                        onGroup = { id -> commitScene(graphMgr.createGroupAround(sceneDoc, id)) },
                        onDelete = { id ->
                            val next = graphMgr.deleteSubtree(sceneDoc, id)
                            commitScene(next)
                            if (selectedId == id) selectedId = next.entities.firstOrNull()?.id
                        },
                        onReparent = { entId, newParent ->
                            if (!graphMgr.wouldCreateCycle(sceneDoc, entId, newParent)) {
                                sceneDoc.entities.find { it.id == entId }?.let { updateEntity(it.copy(parentId = newParent)) }
                            } else {
                                statusMessage = "لا يمكن جعل العنصر ابناً لأحد أبنائه"
                            }
                        },
                    )
                    WorkshopTab.INSPECTOR -> EntityInspectorTabPanel(selectedNode, onUpdate = ::updateEntity)
                    WorkshopTab.CAPABILITIES -> CapabilitiesTabPanel(
                        node = selectedNode,
                        onToggleCapability = { cap ->
                            selectedNode?.let { n ->
                                val nextCaps = if (cap in n.capabilities) n.capabilities - cap else n.capabilities + cap
                                updateEntity(n.copy(capabilities = nextCaps))
                            }
                        },
                        onPreviewCapability = { cap ->
                            selectedNode?.let { n ->
                                val mode = CapabilityRegistry.ruleFor(cap).defaultBehavior
                                updateEntity(n.copy(behavior = n.behavior.copy(mode = mode)))
                            }
                        },
                    )
                    WorkshopTab.LAYERS -> AnimationLayersTabPanel(
                        node = selectedNode,
                        onUpdate = ::updateEntity,
                    )
                    WorkshopTab.MOTION -> MotionAndRetargetTabPanel(
                        node = selectedNode,
                        allEntities = sceneDoc.entities,
                        onUpdate = ::updateEntity,
                    )
                    WorkshopTab.EMOTIONS -> EmotionsAndGazeTabPanel(
                        node = selectedNode,
                        allEntities = sceneDoc.entities,
                        onUpdate = ::updateEntity,
                    )
                    WorkshopTab.RIGS -> RigPresetsTabPanel(
                        node = selectedNode,
                        presets = rigPresets,
                        rigLibrary = rigLib,
                        onApplyPreset = { preset ->
                            selectedNode?.let { n ->
                                updateEntity(rigLib.applyPresetToEntity(n, preset))
                                statusMessage = "تم تطبيق قالب ${preset.nameAr}"
                            }
                        },
                        onUpdateNode = ::updateEntity,
                        onSaveCustomPreset = { tpl ->
                            rigLib.saveCustomPreset(tpl)
                            rigPresets = rigLib.loadAllPresets()
                            statusMessage = "تم حفظ القالب العظمي «${tpl.nameAr}»"
                        },
                        onDeleteCustomPreset = { id ->
                            rigLib.deleteCustomPreset(id)
                            rigPresets = rigLib.loadAllPresets()
                        },
                    )
                    WorkshopTab.PREFABS -> SmartPrefabsTabPanel(
                        prefabs = prefabs,
                        canSaveSelected = selectedNode != null,
                        onInsertPrefab = { pf ->
                            val added = prefabLib.instantiate(pf, null, Vec3Data((sceneDoc.entities.size % 4) * 5f - 8f, 0f, 6f))
                            commitScene(sceneDoc.copy(entities = sceneDoc.entities + added))
                            selectedId = added.firstOrNull()?.id
                            statusMessage = "تم إدراج القالب: ${pf.name}"
                        },
                        onSaveSelectedAsPrefab = {
                            val root = selectedNode ?: return@SmartPrefabsTabPanel
                            val sub = graphMgr.collectSubtree(sceneDoc, root.id).mapIndexed { idx, n ->
                                if (idx == 0) n.copy(parentId = null) else n
                            }
                            val pf = SmartPrefab(
                                id = "pf_${UUID.randomUUID().toString().take(8)}",
                                name = "قالب ${root.name}",
                                categoryAr = "مخصّص",
                                descriptionAr = "محفوظ من الشجرة الهرمية (${sub.size} عنصر).",
                                isBuiltIn = false,
                                accentHex = 0xFFA855F7,
                                rootNodes = sub,
                            )
                            prefabLib.saveCustomPrefab(pf)
                            prefabs = prefabLib.loadAllPrefabs()
                            statusMessage = "تم حفظ «${pf.name}» في مكتبة القوالب الذكية"
                        },
                        onDeleteCustom = { id ->
                            prefabLib.deleteCustomPrefab(id)
                            prefabs = prefabLib.loadAllPrefabs()
                        },
                    )
                    WorkshopTab.IMPORTER -> ImporterAndZipTabPanel(
                        profiles = importedProfiles,
                        lastExport = lastExport,
                        exporting = exportingZip,
                        statusMessage = statusMessage,
                        onPickAssetFile = { assetPicker.launch(arrayOf("*/*")) },
                        onPickJsonImport = { jsonPicker.launch(arrayOf("application/json", "*/*")) },
                        onInsertAsset = { p ->
                            val node = importer.toEntityNode(p, null, Vec3Data(0f, 0f, 8f))
                            commitScene(sceneDoc.copy(entities = sceneDoc.entities + node))
                            selectedId = node.id
                            statusMessage = "تم إدراج الأصل «${node.name}» وتفعيل قدراته"
                        },
                        onExportZip = ::runZipExport,
                        onShareZip = { res -> zipExporter.shareZip(res) },
                    )
                }
            }
        }
    }
}
