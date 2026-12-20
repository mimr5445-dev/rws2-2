package com.aistudio.rakanstudio.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudio.rakanstudio.audio.ExternalAudioManager
import com.aistudio.rakanstudio.data.MotionCatalogRepository
import com.aistudio.rakanstudio.data.local.CustomLocationEntity
import com.aistudio.rakanstudio.data.local.ImportedAudioEntity
import com.aistudio.rakanstudio.data.local.LocalRepository
import com.aistudio.rakanstudio.data.local.MotionProjectEntity
import com.aistudio.rakanstudio.data.model.*
import com.aistudio.rakanstudio.engine.EvaluatedFrame
import com.aistudio.rakanstudio.engine.SceneEvaluator
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import kotlin.math.cos
import kotlin.math.sin

enum class TouchTool(val label: String) {
    ORBIT("تحديد"),
    MOVE("تحريك"),
    PLACE("توضع"),
    FIRE("مقياس"),
}

enum class StudioDrawerTab(val label: String) {
    NONE(""),
    SCENE("المشهد"),
    ASSETS("الأصول"),
    CHARACTERS("الشخصيات"),
    INSPECTOR("المفتش"),
    TIMELINE("الزمني"),
    WORLD("العالم"),
}

enum class WorldSubTab(val label: String) {
    LIGHTING("إضاءة"),
    LOOK("ألوان"),
    VFX("مؤثرات"),
    AUDIO("صوت 3D"),
    TERRAIN("الأرض"),
}

enum class InspectorSubTab(val label: String) {
    TRANSFORM("تحويل"),
    MOTION("حركة"),
    EMOTION("مشاعر"),
    MATERIAL("المظهر"),
    SCRIPT("سيناريو"),
}

data class StudioUiState(
    val studioId: String = "cinematic",
    val scenario: MotionScenario,
    val currentTime: Float = 0f,
    val playing: Boolean = false,
    val speedRate: Float = 1f,
    val loopEnabled: Boolean = true,
    val muted: Boolean = false,
    val showGrid: Boolean = true,
    val showVfxOverlay: Boolean = true,
    val showFireOverlay: Boolean = true,
    val showRigOverlay: Boolean = false,
    val groundSnap: Boolean = true,
    val touchTool: TouchTool = TouchTool.ORBIT,
    val selectedCastId: String? = null,
    val focusedShotId: String? = null,
    val activeDrawer: StudioDrawerTab = StudioDrawerTab.NONE,
    val drawerExpanded: Boolean = false,
    val worldSubTab: WorldSubTab = WorldSubTab.LIGHTING,
    val inspectorSubTab: InspectorSubTab = InspectorSubTab.TRANSFORM,
    val sunElevation: Float = 28f,
    val sunAzimuth: Float = 78f,
    val fps: Int = 60,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val currentProjectId: String? = null,
    val savedLabel: String = "مسودة",
    val scriptError: String = "",
    val toast: String = "",
    val panX: Float = 0f,
    val panY: Float = 0f,
    val zoom: Float = 1f,
    val orbitYaw: Float = 24f,
    val orbitPitch: Float = 20f,
    val orbitDist: Float = 16.5f,
    val selectedBlockId: String? = null,
)

class StudioViewModel(
    val studioId: String,
    val initialProjectId: String? = null,
    val initialPresetId: String? = null,
    val catalogRepo: MotionCatalogRepository,
    private val localRepo: LocalRepository,
) : ViewModel() {

    private val initialScenario = run {
        val chosen = initialPresetId?.let { pid ->
            catalogRepo.bundle.presets.find { it.id == pid }?.scenario
        } ?: catalogRepo.presetsFor(studioId).firstOrNull()?.scenario
            ?: catalogRepo.bundle.presets.first().scenario
        catalogRepo.normalizeToStudioProject(chosen)
    }

    private val history = ArrayDeque<MotionScenario>()
    private val redoStack = ArrayDeque<MotionScenario>()
    private var playJob: Job? = null

    private val _uiState = MutableStateFlow(
        StudioUiState(
            studioId = studioId,
            scenario = initialScenario,
            selectedCastId = initialScenario.cast.firstOrNull()?.id,
            focusedShotId = initialScenario.shots?.firstOrNull()?.id,
            currentProjectId = initialProjectId,
        ),
    )
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    private val setJson = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    val savedProjects: StateFlow<List<MotionProjectEntity>> = localRepo.projects.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val customLocations: StateFlow<List<CustomLocationEntity>> = localRepo.customLocations.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val importedAudio: StateFlow<List<ImportedAudioEntity>> = localRepo.importedAudio.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val evaluatedFrame: StateFlow<EvaluatedFrame> = _uiState
        .map { SceneEvaluator.evaluate(it.scenario, it.currentTime) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = SceneEvaluator.evaluate(initialScenario, 0f),
        )

    init {
        if (!initialProjectId.isNullOrBlank()) {
            viewModelScope.launch {
                val entity = localRepo.getProjectById(initialProjectId)
                if (entity != null) {
                    loadProject(entity, silent = true)
                }
            }
        }
    }

    private fun commit(next: MotionScenario) {
        val prev = _uiState.value.scenario
        history.addLast(prev)
        if (history.size > 40) history.removeFirst()
        redoStack.clear()
        val normalized = catalogRepo.normalizeToStudioProject(next)
        _uiState.update {
            it.copy(
                scenario = normalized,
                currentTime = it.currentTime.coerceIn(0f, normalized.duration),
                canUndo = history.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                savedLabel = "تغييرات غير محفوظة",
            )
        }
    }

    fun showToast(msg: String) {
        _uiState.update { it.copy(toast = msg) }
        viewModelScope.launch {
            delay(2500)
            _uiState.update { if (it.toast == msg) it.copy(toast = "") else it }
        }
    }

    fun undo() {
        val prev = history.removeLastOrNull() ?: return
        redoStack.addLast(_uiState.value.scenario)
        _uiState.update {
            it.copy(
                scenario = prev,
                canUndo = history.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
            )
        }
        showToast("تم التراجع")
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        history.addLast(_uiState.value.scenario)
        _uiState.update {
            it.copy(
                scenario = next,
                canUndo = history.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
            )
        }
        showToast("تمت الإعادة")
    }

    fun togglePlay() {
        if (_uiState.value.playing) pause() else play()
    }

    private fun play() {
        playJob?.cancel()
        if (_uiState.value.currentTime >= _uiState.value.scenario.duration - 0.05f) {
            _uiState.update { it.copy(currentTime = 0f) }
        }
        _uiState.update { it.copy(playing = true) }
        playJob = viewModelScope.launch {
            var lastTick = System.nanoTime()
            var frameCount = 0
            var fpsWindow = 0f
            while (true) {
                delay(16L)
                val now = System.nanoTime()
                val dt = ((now - lastTick) / 1_000_000_000f).coerceIn(0.001f, 0.1f)
                lastTick = now
                frameCount++
                fpsWindow += dt
                val updatedFps = if (fpsWindow >= 0.45f) {
                    val f = (frameCount / fpsWindow).toInt().coerceIn(24, 120)
                    frameCount = 0
                    fpsWindow = 0f
                    f
                } else null

                var stop = false
                val curEffectiveSpeed = evaluatedFrame.value.effectiveSpeed
                _uiState.update { st ->
                    val nextT = st.currentTime + dt * st.speedRate * curEffectiveSpeed
                    val fpsVal = updatedFps ?: st.fps
                    if (nextT >= st.scenario.duration) {
                        if (st.loopEnabled) st.copy(currentTime = 0f, fps = fpsVal)
                        else {
                            stop = true
                            st.copy(currentTime = st.scenario.duration, playing = false, fps = fpsVal)
                        }
                    } else {
                        st.copy(currentTime = nextT, fps = fpsVal)
                    }
                }
                if (stop) break
            }
        }
    }

    fun pause() {
        playJob?.cancel()
        playJob = null
        _uiState.update { it.copy(playing = false, fps = 60) }
    }

    fun seek(time: Float) {
        _uiState.update { it.copy(currentTime = time.coerceIn(0f, it.scenario.duration)) }
    }

    fun resetPlayback() {
        pause()
        _uiState.update { it.copy(currentTime = 0f) }
    }

    fun cycleSpeed() {
        val speeds = listOf(0.5f, 1f, 1.5f, 2f)
        val cur = _uiState.value.speedRate
        val next = speeds[(speeds.indexOf(cur) + 1) % speeds.size]
        _uiState.update { it.copy(speedRate = next) }
        showToast("سرعة التشغيل: ${next}x")
    }

    fun toggleMute() = _uiState.update { it.copy(muted = !it.muted) }
    fun toggleGrid() = _uiState.update { it.copy(showGrid = !it.showGrid) }
    fun toggleLoop() = _uiState.update { it.copy(loopEnabled = !it.loopEnabled) }
    fun toggleVfxOverlay() = _uiState.update { it.copy(showVfxOverlay = !it.showVfxOverlay) }
    fun toggleFireOverlay() = _uiState.update { it.copy(showFireOverlay = !it.showFireOverlay) }
    fun toggleRigOverlay() = _uiState.update {
        val next = !it.showRigOverlay
        it.copy(
            showRigOverlay = next,
            toast = if (next) "تم إظهار الهيكل العظمي التفاعلي 3D" else "تم إخفاء الهيكل العظمي",
        )
    }
    fun toggleGroundSnap() = _uiState.update {
        val next = !it.groundSnap
        if (next && it.selectedCastId != null) {
            val snapped = it.scenario.cast.map { c ->
                if (c.id == it.selectedCastId && c.kind != "vehicle") c.copy(y = 0f) else c
            }
            it.copy(groundSnap = next, scenario = it.scenario.copy(cast = snapped))
        } else {
            it.copy(groundSnap = next)
        }
    }

    fun setTool(tool: TouchTool) = _uiState.update { it.copy(touchTool = tool) }

    fun toggleDrawer(tab: StudioDrawerTab) {
        _uiState.update {
            val next = if (it.activeDrawer == tab) StudioDrawerTab.NONE else tab
            it.copy(activeDrawer = next, scriptError = "")
        }
    }

    fun closeDrawer() = _uiState.update { it.copy(activeDrawer = StudioDrawerTab.NONE, drawerExpanded = false) }
    fun toggleDrawerExpanded() = _uiState.update { it.copy(drawerExpanded = !it.drawerExpanded) }
    fun setWorldSubTab(tab: WorldSubTab) = _uiState.update { it.copy(worldSubTab = tab) }
    fun setInspectorSubTab(tab: InspectorSubTab) = _uiState.update { it.copy(inspectorSubTab = tab) }
    fun selectCast(id: String?) = _uiState.update { it.copy(selectedCastId = id) }

    fun focusCastMember(id: String) {
        val act = evaluatedFrame.value.actors[id]
        _uiState.update {
            it.copy(
                selectedCastId = id,
                panX = if (act != null) (-act.x * 16f).coerceIn(-300f, 300f) else 0f,
                panY = if (act != null) (-act.z * 8f).coerceIn(-180f, 180f) else 0f,
            )
        }
        val member = _uiState.value.scenario.cast.find { it.id == id }
        if (member != null) showToast("التركيز على ${catalogRepo.castName(member)}")
    }

    fun focusShot(id: String?) = _uiState.update { it.copy(focusedShotId = id) }

    fun openStageLighting() {
        _uiState.update {
            it.copy(
                activeDrawer = StudioDrawerTab.WORLD,
                worldSubTab = WorldSubTab.LIGHTING,
                drawerExpanded = true,
                scriptError = "",
            )
        }
    }

    fun currentStageRig(): StageLightingRig {
        val st = _uiState.value
        val shot = st.scenario.shots?.find { it.id == st.focusedShotId } ?: st.scenario.shots?.firstOrNull()
        return shot?.lighting?.stageRig ?: StageLightingRig(
            keyElevation = st.sunElevation,
            keyAzimuth = st.sunAzimuth,
        )
    }

    fun updateStageRig(transform: (StageLightingRig) -> StageLightingRig) {
        val st = _uiState.value
        val shots = st.scenario.shots.orEmpty()
        val targetId = st.focusedShotId ?: shots.firstOrNull()?.id
        val baseRig = currentStageRig()
        val nextRig = transform(baseRig).let { r ->
            r.copy(
                keyElevation = r.keyElevation.coerceIn(5f, 85f),
                keyAzimuth = ((r.keyAzimuth % 360f) + 360f) % 360f,
                keyIntensity = r.keyIntensity.coerceIn(0f, 2.5f),
                backElevation = r.backElevation.coerceIn(5f, 85f),
                backAzimuth = ((r.backAzimuth % 360f) + 360f) % 360f,
                backIntensity = r.backIntensity.coerceIn(0f, 2.5f),
                ambientIntensity = r.ambientIntensity.coerceIn(0.1f, 2.0f),
            )
        }

        val radEl = Math.toRadians(nextRig.keyElevation.toDouble())
        val radAz = Math.toRadians(nextRig.keyAzimuth.toDouble())
        val lx = (cos(radEl) * sin(radAz) * 14.0).toFloat()
        val ly = (sin(radEl) * 16.0).toFloat().coerceAtLeast(2f)
        val lz = (cos(radEl) * cos(radAz) * 14.0).toFloat()

        val updatedShots = shots.map { sh ->
            if (sh.id != targetId) sh
            else {
                val updatedLights = sh.lighting.lights.mapIndexed { idx, light ->
                    if (light.type == "directional" || idx == 1) {
                        light.copy(
                            enabled = nextRig.keyEnabled,
                            color = nextRig.keyColorHex,
                            intensity = nextRig.keyIntensity,
                            x = lx,
                            y = ly,
                            z = lz,
                        )
                    } else light
                }
                sh.copy(lighting = sh.lighting.copy(lights = updatedLights, stageRig = nextRig))
            }
        }
        _uiState.update {
            it.copy(
                sunElevation = nextRig.keyElevation,
                sunAzimuth = nextRig.keyAzimuth,
                scenario = it.scenario.copy(shots = updatedShots),
            )
        }
    }

    fun applyStageLightingPreset(preset: StageLightingPreset) {
        updateStageRig { preset.rig }
        showToast("طُبّقت إضاءة: ${preset.name}")
    }

    fun resetStageLighting() {
        updateStageRig { StageLightingRig() }
        showToast("تمت إعادة ضبط إضاءة المسرح")
    }

    fun updateSunAngles(elevation: Float? = null, azimuth: Float? = null) {
        updateStageRig { rig ->
            rig.copy(
                keyElevation = elevation ?: rig.keyElevation,
                keyAzimuth = azimuth ?: rig.keyAzimuth,
                presetId = null,
            )
        }
    }

    fun adjustOrbit(dYaw: Float, dPitch: Float, zoomFactor: Float = 1f) {
        _uiState.update { st ->
            st.copy(
                orbitYaw = (st.orbitYaw + dYaw) % 360f,
                orbitPitch = (st.orbitPitch + dPitch).coerceIn(6f, 74f),
                orbitDist = (st.orbitDist * zoomFactor).coerceIn(5.5f, 38f),
            )
        }
    }

    fun adjustCameraView(dx: Float, dy: Float, zoomFactor: Float = 1f) {
        _uiState.update { st ->
            st.copy(
                panX = (st.panX + dx).coerceIn(-400f, 400f),
                panY = (st.panY + dy).coerceIn(-250f, 250f),
                zoom = (st.zoom * zoomFactor).coerceIn(0.6f, 2.4f),
            )
        }
    }

    fun resetCameraView() {
        _uiState.update { it.copy(panX = 0f, panY = 0f, zoom = 1f, orbitYaw = 24f, orbitPitch = 20f, orbitDist = 16.5f) }
    }

    fun handleStageTap(worldX: Float, worldZ: Float) {
        val st = _uiState.value
        val clampedX = worldX.coerceIn(-14f, 14f)
        val clampedZ = worldZ.coerceIn(-14f, 14f)
        val actorId = st.selectedCastId ?: return
        val member = st.scenario.cast.find { it.id == actorId } ?: return
        if (member.locked == true) {
            showToast("العنصر مقفل")
            return
        }
        when (st.touchTool) {
            TouchTool.PLACE -> {
                val updated = st.scenario.cast.map {
                    if (it.id == actorId) it.copy(x = clampedX, z = clampedZ) else it
                }
                commit(st.scenario.copy(cast = updated))
                showToast("تم تغيير موضع ${catalogRepo.castName(member)}")
            }
            TouchTool.MOVE -> {
                val evType = if (member.kind == "vehicle") "vehicle_move" else "move"
                val newEv = MotionEvent(
                    id = "ev_${UUID.randomUUID().toString().take(8)}",
                    t = st.currentTime,
                    type = evType,
                    actor = actorId,
                    toX = clampedX,
                    toZ = clampedZ,
                    speed = if (evType == "move") "run" else null,
                    dur = 2.5f,
                )
                val updatedEvents = (st.scenario.events + newEv).sortedBy { it.t }
                val newDur = maxOf(st.scenario.duration, st.currentTime + 2.5f)
                commit(st.scenario.copy(events = updatedEvents, duration = newDur))
                showToast("أُضيفت حركة إلى (${"%.1f".format(clampedX)}, ${"%.1f".format(clampedZ)})")
            }
            TouchTool.FIRE -> {
                val weapon = catalogRepo.bundle.vehicles[member.asset]?.defaultWeapon ?: "rifle"
                val newEv = MotionEvent(
                    id = "ev_${UUID.randomUUID().toString().take(8)}",
                    t = st.currentTime,
                    type = "fire",
                    actor = actorId,
                    weapon = weapon,
                    targetX = clampedX,
                    targetZ = clampedZ,
                    dur = 1.2f,
                )
                commit(st.scenario.copy(events = (st.scenario.events + newEv).sortedBy { it.t }))
                showToast("أُضيف مؤثر إطلاق نحو الهدف")
            }
            TouchTool.ORBIT -> Unit
        }
    }

    fun loadPreset(preset: StudioPreset) {
        pause()
        val norm = catalogRepo.normalizeToStudioProject(preset.scenario)
        commit(norm)
        _uiState.update {
            it.copy(
                currentTime = 0f,
                selectedCastId = norm.cast.firstOrNull()?.id,
                focusedShotId = norm.shots?.firstOrNull()?.id,
                currentProjectId = null,
                activeDrawer = StudioDrawerTab.NONE,
            )
        }
        showToast("تم تحميل: ${preset.scenario.title}")
    }

    fun addCastFromCatalog(assetId: String) {
        val kind = catalogRepo.inferAssetKind(assetId) ?: return
        val st = _uiState.value
        val existingCount = st.scenario.cast.count { it.asset == assetId }
        val newId = "${assetId}_${existingCount + 1}"
        val label = when (kind) {
            "character" -> catalogRepo.bundle.characters[assetId]?.name
            "vehicle" -> catalogRepo.bundle.vehicles[assetId]?.name
            else -> catalogRepo.bundle.props[assetId]?.name
        }
        val offset = ((st.scenario.cast.size % 7) - 3) * 1.4f
        val flying = catalogRepo.bundle.vehicles[assetId]?.flying == true
        val member = CastMember(
            id = newId,
            asset = assetId,
            kind = kind,
            label = label,
            x = offset,
            y = if (flying) 4.5f else 0f,
            z = (st.scenario.cast.size % 3 - 1) * 1.6f,
        )
        commit(st.scenario.copy(cast = st.scenario.cast + member))
        _uiState.update { it.copy(selectedCastId = newId) }
        showToast("أُضيف: ${label ?: assetId}")
    }

    fun duplicateCastMember(id: String) {
        val st = _uiState.value
        val src = st.scenario.cast.find { it.id == id } ?: return
        val copyId = "${src.asset}_${UUID.randomUUID().toString().take(4)}"
        val copy = src.copy(
            id = copyId,
            label = "${catalogRepo.castName(src)} (نسخة)",
            x = (src.x + 1.5f).coerceIn(-14f, 14f),
            z = (src.z + 1.0f).coerceIn(-14f, 14f),
        )
        commit(st.scenario.copy(cast = st.scenario.cast + copy))
        _uiState.update { it.copy(selectedCastId = copyId) }
        showToast("تمت مضاعفة العنصر")
    }

    fun toggleCastVisibility(id: String) {
        updateCastMember(id) { it.copy(visible = !(it.visible ?: true)) }
    }

    fun updateCastMember(id: String, transform: (CastMember) -> CastMember) {
        val updated = _uiState.value.scenario.cast.map { if (it.id == id) transform(it) else it }
        commit(_uiState.value.scenario.copy(cast = updated))
    }

    fun openCharacterAppearance(castId: String? = null) {
        val st = _uiState.value
        val targetId = castId
            ?: st.selectedCastId
            ?: st.scenario.cast.firstOrNull { it.kind == "character" }?.id
            ?: st.scenario.cast.firstOrNull()?.id
        _uiState.update {
            it.copy(
                selectedCastId = targetId,
                activeDrawer = StudioDrawerTab.INSPECTOR,
                inspectorSubTab = InspectorSubTab.MATERIAL,
                drawerExpanded = true,
                scriptError = "",
            )
        }
    }

    fun focusCharacterCloseUp(castId: String) {
        val act = evaluatedFrame.value.actors[castId] ?: return
        _uiState.update {
            it.copy(
                selectedCastId = castId,
                orbitDist = 6.2f,
                orbitPitch = 14f,
                orbitYaw = (act.facing + 12f) % 360f,
                panX = (-act.x * 25f).coerceIn(-350f, 350f),
                panY = (-act.z * 25f).coerceIn(-350f, 350f),
            )
        }
        val member = _uiState.value.scenario.cast.find { it.id == castId }
        if (member != null) showToast("معاينة قريبة: ${catalogRepo.castName(member)}")
    }

    fun updateCastAppearance(id: String, transform: (CharacterAppearance) -> CharacterAppearance) {
        updateCastMember(id) { member ->
            val current = member.appearance ?: CharacterAppearance()
            member.copy(appearance = transform(current))
        }
    }

    fun applyOutfitPreset(id: String, preset: OutfitPreset) {
        updateCastMember(id) { member ->
            val current = member.appearance ?: CharacterAppearance()
            member.copy(
                material = preset.materialId,
                appearance = current.copy(
                    jacketColor = preset.jacketHex,
                    pantsColor = preset.pantsHex,
                    accentColor = preset.accentHex,
                    headgear = preset.headgear ?: current.headgear,
                    cloak = preset.cloak ?: current.cloak,
                    scarfTail = preset.scarfTail ?: current.scarfTail,
                    emissiveAccent = preset.emissiveAccent,
                    materialTintStrength = if (preset.materialId == "default") 0f else 0.25f,
                    outfitPreset = preset.id,
                ),
            )
        }
        showToast("طُبّق مظهر: ${preset.name}")
    }

    fun resetCastAppearance(id: String) {
        updateCastMember(id) { member ->
            member.copy(material = "default", appearance = null)
        }
        showToast("تمت استعادة المظهر الأصلي")
    }

    fun randomizeCastAppearance(id: String) {
        val member = _uiState.value.scenario.cast.find { it.id == id } ?: return
        if (member.kind == "character") {
            val headgear = AppearanceCatalog.headgearOptions.random().id
            updateCastMember(id) { m ->
                val cur = m.appearance ?: CharacterAppearance()
                m.copy(
                    appearance = cur.copy(
                        jacketColor = AppearanceCatalog.randomHexFrom(AppearanceCatalog.garmentSwatches),
                        pantsColor = AppearanceCatalog.randomHexFrom(AppearanceCatalog.garmentSwatches),
                        accentColor = AppearanceCatalog.randomHexFrom(AppearanceCatalog.accentSwatches),
                        headgear = headgear,
                        cloak = listOf(true, false).random(),
                        scarfTail = listOf(true, false).random(),
                        emissiveAccent = listOf(0.1f, 0.25f, 0.5f, 0.75f).random(),
                        outfitPreset = null,
                    ),
                )
            }
        } else if (member.kind == "vehicle") {
            updateCastAppearance(id) { cur ->
                cur.copy(vehicleColor = AppearanceCatalog.randomHexFrom(AppearanceCatalog.objectSwatches))
            }
        } else {
            updateCastAppearance(id) { cur ->
                cur.copy(propColor = AppearanceCatalog.randomHexFrom(AppearanceCatalog.objectSwatches))
            }
        }
        showToast("تم توليد مظهر جديد")
    }

    // --- Rakan Domino Motion Engine Actions ---

    fun openSmartMotion(castId: String? = null) {
        val st = _uiState.value
        val targetId = castId
            ?: st.selectedCastId
            ?: st.scenario.cast.firstOrNull { it.kind == "character" }?.id
            ?: st.scenario.cast.firstOrNull()?.id
        _uiState.update {
            it.copy(
                selectedCastId = targetId,
                activeDrawer = StudioDrawerTab.INSPECTOR,
                inspectorSubTab = InspectorSubTab.MOTION,
                drawerExpanded = true,
                scriptError = "",
            )
        }
    }

    fun updateSmartRig(id: String, transform: (SmartRigConfig) -> SmartRigConfig) {
        val st = _uiState.value
        val updated = st.scenario.cast.map { member ->
            if (member.id != id) member
            else {
                val cur = member.smartRig ?: SmartRigConfig()
                val next = transform(cur).let { cfg ->
                    cfg.copy(
                        motionEnergy = cfg.motionEnergy.coerceIn(0.2f, 1.8f),
                        animeSnap = cfg.animeSnap.coerceIn(0f, 1f),
                        waveDelay = cfg.waveDelay.coerceIn(0f, 0.35f),
                        locomotionWeight = cfg.locomotionWeight.coerceIn(0f, 1f),
                        actionWeight = cfg.actionWeight.coerceIn(0f, 1f),
                        emotionWeight = cfg.emotionWeight.coerceIn(0f, 1f),
                        secondaryPhysicsWeight = cfg.secondaryPhysicsWeight.coerceIn(0f, 1.5f),
                        faceWeight = cfg.faceWeight.coerceIn(0f, 1f),
                        lookAtIntensity = cfg.lookAtIntensity.coerceIn(0f, 1f),
                        clothStiffness = cfg.clothStiffness.coerceIn(0.15f, 1.0f),
                        clothDamping = cfg.clothDamping.coerceIn(0.08f, 0.92f),
                        windStrength = cfg.windStrength.coerceIn(0f, 1.5f),
                        clothResponsiveness = cfg.clothResponsiveness.coerceIn(0.25f, 2.0f),
                    )
                }
                member.copy(smartRig = next)
            }
        }
        _uiState.update { it.copy(scenario = it.scenario.copy(cast = updated)) }
    }

    fun applyClothPreset(id: String, preset: com.aistudio.rakanstudio.engine.ClothPhysicsPreset) {
        updateSmartRig(id) {
            it.copy(
                clothPreset = preset.id,
                clothStiffness = preset.stiffness,
                clothDamping = preset.damping,
                clothResponsiveness = preset.responsiveness,
                windStrength = preset.windStrength,
            )
        }
        showToast("فيزياء القماش: ${preset.label}")
    }

    fun triggerDominoCycle(
        id: String,
        cycleId: String,
        label: String,
        lookAtTarget: String? = null,
        addTimelineEvent: Boolean = true,
    ) {
        updateSmartRig(id) { it.copy(activeCycle = if (cycleId == "idle") null else cycleId) }
        if (addTimelineEvent && cycleId != "idle") {
            val st = _uiState.value
            val newEv = MotionEvent(
                id = "ev_${UUID.randomUUID().toString().take(8)}",
                t = st.currentTime,
                type = "action",
                actor = id,
                anim = cycleId,
                lookAt = lookAtTarget,
                dur = 2.6f,
            )
            val updatedEvents = (st.scenario.events + newEv).sortedBy { it.t }
            val newDur = maxOf(st.scenario.duration, st.currentTime + 2.6f)
            commit(st.scenario.copy(events = updatedEvents, duration = newDur))
        }
        showToast("موجة دومينو: $label")
    }

    fun applySmartRigToAll(srcId: String) {
        val st = _uiState.value
        val src = st.scenario.cast.find { it.id == srcId }?.smartRig ?: SmartRigConfig()
        val updated = st.scenario.cast.map { member ->
            if (member.kind == "character") member.copy(smartRig = src) else member
        }
        commit(st.scenario.copy(cast = updated))
        showToast("طُبّقت إعدادات المحرك الذكي على جميع الشخصيات")
    }

    fun resetSmartRig(id: String) {
        updateCastMember(id) { it.copy(smartRig = null, bones = null) }
        showToast("تمت إعادة ضبط المحرك الذكي للوضع الافتراضي")
    }

    fun removeCastMember(id: String) {
        val st = _uiState.value
        if (st.scenario.cast.size <= 1) {
            showToast("يجب بقاء عنصر واحد على الأقل")
            return
        }
        val updatedCast = st.scenario.cast.filterNot { it.id == id }
        val updatedEvents = st.scenario.events.filterNot { it.actor == id || it.target == id }
        commit(st.scenario.copy(cast = updatedCast, events = updatedEvents))
        _uiState.update { it.copy(selectedCastId = updatedCast.firstOrNull()?.id) }
        showToast("تم حذف العنصر")
    }

    fun addShotCut() {
        val st = _uiState.value
        val shots = st.scenario.shots.orEmpty()
        val nextIndex = shots.size
        val camModes = listOf("establishing", "close_up", "low_angle", "over_shoulder", "orbit_dramatic", "drone_top")
        val mode = camModes[nextIndex % camModes.size]
        val newShot = catalogRepo.createDefaultShot(
            index = nextIndex,
            start = st.currentTime,
            duration = 4f,
            camMode = mode,
            target = st.selectedCastId ?: st.scenario.cast.firstOrNull()?.id,
        )
        val updatedShots = (shots + newShot).sortedBy { it.start }
        val newDur = maxOf(st.scenario.duration, newShot.start + newShot.duration)
        commit(st.scenario.copy(shots = updatedShots, duration = newDur))
        _uiState.update { it.copy(focusedShotId = newShot.id) }
        showToast("أُضيفت كاميرا C${updatedShots.size}")
    }

    fun deleteShot(shotId: String) {
        val st = _uiState.value
        val shots = st.scenario.shots.orEmpty()
        if (shots.size <= 1) {
            showToast("يجب بقاء لقطة واحدة على الأقل")
            return
        }
        val updated = shots.filterNot { it.id == shotId }
        commit(st.scenario.copy(shots = updated))
        _uiState.update { it.copy(focusedShotId = updated.firstOrNull()?.id) }
        showToast("تم حذف اللقطة")
    }

    fun updateScenarioMeta(transform: (MotionScenario) -> MotionScenario) {
        commit(transform(_uiState.value.scenario))
    }

    fun updateWeatherSettings(transform: (WeatherPhysicsSettings) -> WeatherPhysicsSettings) {
        updateScenarioMeta { sc ->
            val current = sc.weatherSettings ?: WeatherPhysicsSettings()
            sc.copy(weatherSettings = transform(current))
        }
    }

    fun applyWeatherPreset(preset: com.aistudio.rakanstudio.engine.WeatherPresetSpec) {
        updateScenarioMeta { sc ->
            sc.copy(
                weather = preset.weatherId,
                weatherSettings = preset.settings,
            )
        }
        showToast("الطقس: ${preset.label}")
    }

    fun addEvent(ev: MotionEvent) {
        val st = _uiState.value
        val withId = ev.copy(id = ev.id ?: "ev_${UUID.randomUUID().toString().take(8)}")
        val newDur = maxOf(st.scenario.duration, withId.t + (withId.dur ?: 1.5f))
        commit(st.scenario.copy(events = (st.scenario.events + withId).sortedBy { it.t }, duration = newDur))
        showToast("أُضيف حدث جديد على الخط الزمني")
    }

    fun insertKeyframeAtPlayhead() {
        val st = _uiState.value
        val actorId = st.selectedCastId ?: st.scenario.cast.firstOrNull()?.id ?: return
        val act = evaluatedFrame.value.actors[actorId]
        val ev = MotionEvent(
            t = st.currentTime,
            type = "action",
            actor = actorId,
            anim = act?.anim?.takeIf { it != "idle" } ?: "salute",
            dur = 2f,
        )
        addEvent(ev)
    }

    fun deleteEvent(eventId: String?) {
        if (eventId == null) return
        val updated = _uiState.value.scenario.events.filterNot { it.id == eventId }
        commit(_uiState.value.scenario.copy(events = updated))
        showToast("تم حذف الحدث")
    }

    fun updateEvent(eventId: String, transform: (MotionEvent) -> MotionEvent) {
        val st = _uiState.value
        var maxEnd = st.scenario.duration
        val updated = st.scenario.events.map { ev ->
            if (ev.id == eventId) {
                val next = transform(ev).let { e ->
                    e.copy(
                        t = e.t.coerceAtLeast(0f),
                        dur = e.dur?.coerceIn(0.4f, 30f),
                        blendIn = e.blendIn?.coerceIn(0f, 1.5f),
                        blendOut = e.blendOut?.coerceIn(0f, 1.5f),
                        layerWeight = e.layerWeight?.coerceIn(0f, 1f),
                    )
                }
                maxEnd = maxOf(maxEnd, next.t + (next.dur ?: 1.5f))
                next
            } else ev
        }.sortedBy { it.t }
        commit(st.scenario.copy(events = updated, duration = maxEnd))
    }

    fun duplicateEvent(eventId: String) {
        val st = _uiState.value
        val src = st.scenario.events.find { it.id == eventId } ?: return
        val shift = maxOf(0.5f, (src.dur ?: 1.8f) * 0.65f)
        val copy = src.copy(
            id = "ev_${UUID.randomUUID().toString().take(8)}",
            t = src.t + shift,
            blendIn = src.blendIn ?: 0.45f,
            blendOut = src.blendOut ?: 0.35f,
        )
        val updated = (st.scenario.events + copy).sortedBy { it.t }
        val newDur = maxOf(st.scenario.duration, copy.t + (copy.dur ?: 1.8f))
        commit(st.scenario.copy(events = updated, duration = newDur))
        showToast("تمت مضاعفة الموجة مع تداخل للمزج")
    }

    fun addDominoEvent(
        actorId: String,
        animId: String,
        dur: Float = 2.6f,
        blendIn: Float = 0.35f,
        blendOut: Float = 0.30f,
        easing: String = "easeInOut",
    ): String {
        val st = _uiState.value
        val newId = "ev_${UUID.randomUUID().toString().take(8)}"
        val ev = MotionEvent(
            id = newId,
            t = st.currentTime,
            type = "action",
            actor = actorId,
            anim = animId,
            dur = dur.coerceIn(0.6f, 20f),
            blendIn = blendIn,
            blendOut = blendOut,
            layerWeight = 1f,
            easing = easing,
        )
        val newDur = maxOf(st.scenario.duration, ev.t + (ev.dur ?: 2.6f))
        commit(st.scenario.copy(events = (st.scenario.events + ev).sortedBy { it.t }, duration = newDur))
        showToast("أُضيفت موجة دومينو للخط الزمني")
        return newId
    }

    fun updateFocusedShot(transform: (ShotDefinition) -> ShotDefinition) {
        val st = _uiState.value
        val shots = st.scenario.shots.orEmpty()
        val targetId = st.focusedShotId ?: shots.firstOrNull()?.id ?: return
        val updated = shots.map { if (it.id == targetId) transform(it) else it }
        commit(st.scenario.copy(shots = updated))
    }

    fun applyCinemaLookPreset(preset: CinemaLookPreset) {
        updateFocusedShot { sh ->
            sh.copy(
                colorGrading = preset.grading,
                postProcessing = preset.post,
            )
        }
        showToast("طُبّق النمط السينمائي: ${preset.name}")
    }

    fun updatePostProcess(transform: (PostProcessSettings) -> PostProcessSettings) {
        updateFocusedShot { sh ->
            sh.copy(postProcessing = transform(sh.postProcessing))
        }
    }

    fun updateColorGrade(transform: (ColorGradeSettings) -> ColorGradeSettings) {
        updateFocusedShot { sh ->
            sh.copy(colorGrading = transform(sh.colorGrading))
        }
    }

    fun resetCinemaLook() {
        val natural = CinemaLookCatalog.presets.first()
        updateFocusedShot { sh ->
            sh.copy(
                colorGrading = natural.grading,
                postProcessing = natural.post,
            )
        }
        showToast("تمت إعادة ضبط الألوان والتأثيرات السينمائية")
    }

    fun applyLookToAllShots() {
        val st = _uiState.value
        val shots = st.scenario.shots.orEmpty()
        val src = shots.find { it.id == st.focusedShotId } ?: shots.firstOrNull() ?: return
        val updated = shots.map {
            it.copy(
                lighting = src.lighting,
                colorGrading = src.colorGrading,
                postProcessing = src.postProcessing,
            )
        }
        commit(st.scenario.copy(shots = updated))
        showToast("طُبّقت الإضاءة والألوان على كل اللقطات")
    }

    fun validateCurrentScenario() {
        val raw = catalogRepo.encodeScenario(_uiState.value.scenario)
        when (val res = catalogRepo.validateMotionScenario(raw)) {
            is ValidationResult.Valid -> showToast("السيناريو سليم · ${res.scenario.cast.size} عناصر / ${res.scenario.events.size} حدث")
            is ValidationResult.Invalid -> showToast("خطأ: ${res.error}")
        }
    }

    fun applyRawScript(rawJson: String): Boolean {
        return when (val res = catalogRepo.validateMotionScenario(rawJson)) {
            is ValidationResult.Valid -> {
                commit(res.scenario)
                _uiState.update {
                    it.copy(
                        currentTime = 0f,
                        selectedCastId = res.scenario.cast.firstOrNull()?.id,
                        focusedShotId = res.scenario.shots?.firstOrNull()?.id,
                        scriptError = "",
                    )
                }
                showToast("تم تطبيق السيناريو بنجاح")
                true
            }
            is ValidationResult.Invalid -> {
                _uiState.update { it.copy(scriptError = res.error) }
                false
            }
        }
    }

    fun saveToLocal() {
        val st = _uiState.value
        viewModelScope.launch {
            val encoded = catalogRepo.encodeScenario(st.scenario)
            val id = localRepo.saveProject(
                id = st.currentProjectId,
                title = st.scenario.title,
                environment = st.scenario.environment,
                studioId = st.studioId,
                scenarioJson = encoded,
            )
            _uiState.update { it.copy(currentProjectId = id, savedLabel = "محفوظ محليًا") }
            showToast("حُفظ المشروع محليًا")
        }
    }

    fun loadProject(project: MotionProjectEntity, silent: Boolean = false) {
        when (val res = catalogRepo.validateMotionScenario(project.scenarioJson)) {
            is ValidationResult.Valid -> {
                pause()
                commit(res.scenario)
                _uiState.update {
                    it.copy(
                        currentProjectId = project.id,
                        currentTime = 0f,
                        selectedCastId = res.scenario.cast.firstOrNull()?.id,
                        focusedShotId = res.scenario.shots?.firstOrNull()?.id,
                        savedLabel = "محفوظ محليًا",
                    )
                }
                if (!silent) showToast("فُتح: ${project.title}")
            }
            is ValidationResult.Invalid -> if (!silent) showToast("تعذّر قراءة المشروع: ${res.error}")
        }
    }

    fun deleteProject(id: String) {
        viewModelScope.launch {
            localRepo.deleteProject(id)
            if (_uiState.value.currentProjectId == id) {
                _uiState.update { it.copy(currentProjectId = null, savedLabel = "مسودة") }
            }
            showToast("تم حذف المشروع")
        }
    }

    // --- Per-shot Slow-Motion, Camera Move, Lens FOV & Aspect Mask ---

    fun updateShotSpeed(speed: Float, curve: String? = null) {
        updateFocusedShot { sh ->
            sh.copy(
                speed = speed.coerceIn(0.25f, 2.0f),
                speedCurve = curve ?: sh.speedCurve,
            )
        }
        val label = if (speed < 0.95f) "تصوير بطيء ${speed}x" else "سرعة اللقطة ${speed}x"
        showToast(label)
    }

    fun updateShotCameraMove(move: String) {
        updateFocusedShot { sh -> sh.copy(cameraMove = move) }
        showToast("تم تطبيق حركة الكاميرا")
    }

    fun updateShotFocalLength(mm: Float) {
        updateFocusedShot { sh -> sh.copy(camera = sh.camera.copy(focalLength = mm.coerceIn(18f, 95f))) }
    }

    fun updateShotAspectMask(mask: String) {
        updateFocusedShot { sh -> sh.copy(aspectMask = mask) }
    }

    // --- Custom 3D Set Builder CRUD + Room + JSON Import/Export ---

    fun selectBlock(id: String?) = _uiState.update { it.copy(selectedBlockId = id) }

    fun addCustomBlock(kind: String, label: String, colorHex: String, emissive: Boolean = false) {
        val st = _uiState.value
        val existing = st.scenario.customBlocks.orEmpty()
        val id = "blk_${UUID.randomUUID().toString().take(8)}"
        val offset = ((existing.size % 5) - 2) * 2.1f
        val row = (existing.size / 5) * 2.2f
        val blk = CustomSetBlock(
            id = id,
            kind = kind,
            label = "$label ${existing.count { it.kind == kind } + 1}",
            x = offset.coerceIn(-12f, 12f),
            y = 0f,
            z = (-3f + row).coerceIn(-12f, 12f),
            colorHex = colorHex,
            emissive = emissive,
        )
        commit(st.scenario.copy(customBlocks = existing + blk))
        _uiState.update { it.copy(selectedBlockId = id) }
        showToast("أُضيف: ${blk.label}")
    }

    fun duplicateCustomBlock(id: String) {
        val st = _uiState.value
        val existing = st.scenario.customBlocks.orEmpty()
        val src = existing.find { it.id == id } ?: return
        val copyId = "blk_${UUID.randomUUID().toString().take(8)}"
        val copy = src.copy(
            id = copyId,
            label = "${src.label} (نسخة)",
            x = (src.x + 1.8f).coerceIn(-14f, 14f),
        )
        commit(st.scenario.copy(customBlocks = existing + copy))
        _uiState.update { it.copy(selectedBlockId = copyId) }
        showToast("تمت مضاعفة المجسم")
    }

    fun updateCustomBlock(id: String, transform: (CustomSetBlock) -> CustomSetBlock) {
        val existing = _uiState.value.scenario.customBlocks.orEmpty()
        val updated = existing.map { if (it.id == id) transform(it) else it }
        commit(_uiState.value.scenario.copy(customBlocks = updated))
    }

    fun removeCustomBlock(id: String) {
        val existing = _uiState.value.scenario.customBlocks.orEmpty()
        val updated = existing.filterNot { it.id == id }
        commit(_uiState.value.scenario.copy(customBlocks = updated))
        _uiState.update { it.copy(selectedBlockId = updated.lastOrNull()?.id) }
        showToast("تم حذف المجسم")
    }

    fun clearCustomBlocks() {
        commit(_uiState.value.scenario.copy(customBlocks = emptyList()))
        _uiState.update { it.copy(selectedBlockId = null) }
        showToast("تم تفريغ مجسمات الموقع")
    }

    fun saveCustomLocation(name: String) {
        val st = _uiState.value
        val blocks = st.scenario.customBlocks.orEmpty()
        if (blocks.isEmpty()) {
            showToast("أضف مجسمًا واحدًا على الأقل قبل الحفظ")
            return
        }
        viewModelScope.launch {
            val encodedBlocks = setJson.encodeToString(blocks)
            val id = localRepo.saveCustomLocation(
                id = st.scenario.customLocationId,
                name = name,
                category = st.scenario.environment,
                skyHex = "#1D2A3F",
                groundHex = "#1E242E",
                blocksJson = encodedBlocks,
            )
            commit(st.scenario.copy(customLocationId = id))
            showToast("تم حفظ الموقع: $name")
        }
    }

    fun loadCustomLocation(entity: CustomLocationEntity) {
        val parsed = runCatching {
            setJson.decodeFromString<List<CustomSetBlock>>(entity.blocksJson)
        }.getOrElse { emptyList() }
        commit(
            _uiState.value.scenario.copy(
                customBlocks = parsed,
                customLocationId = entity.id,
                environment = if (entity.category.isNotBlank()) entity.category else _uiState.value.scenario.environment,
            ),
        )
        _uiState.update { it.copy(selectedBlockId = parsed.firstOrNull()?.id) }
        showToast("تم تطبيق الموقع: ${entity.name}")
    }

    fun deleteCustomLocation(id: String) {
        viewModelScope.launch {
            localRepo.deleteCustomLocation(id)
            showToast("تم حذف الموقع المحفوظ")
        }
    }

    fun exportCustomLocationJson(name: String): String {
        val st = _uiState.value
        val bundle = CustomLocationBundle(
            name = name.trim().ifBlank { "موقع مخصص" },
            category = st.scenario.environment,
            blocks = st.scenario.customBlocks.orEmpty(),
        )
        return setJson.encodeToString(bundle)
    }

    fun importCustomLocationJson(raw: String): Boolean {
        val bundle = runCatching { setJson.decodeFromString<CustomLocationBundle>(raw) }.getOrNull()
        if (bundle != null && bundle.format == "rakan.location") {
            commit(
                _uiState.value.scenario.copy(
                    customBlocks = bundle.blocks,
                    environment = bundle.category.takeIf { it in catalogRepo.bundle.environments.keys }
                        ?: _uiState.value.scenario.environment,
                ),
            )
            _uiState.update { it.copy(selectedBlockId = bundle.blocks.firstOrNull()?.id) }
            viewModelScope.launch {
                localRepo.saveCustomLocation(
                    id = null,
                    name = bundle.name,
                    category = bundle.category,
                    skyHex = bundle.skyHex,
                    groundHex = bundle.groundHex,
                    blocksJson = setJson.encodeToString(bundle.blocks),
                )
            }
            showToast("استُورد موقع: ${bundle.name} (${bundle.blocks.size} مجسم)")
            return true
        }
        // Fallback: if user picked a rakan.motion scenario JSON inside the Assets/Set picker
        return applyRawScript(raw)
    }

    // --- External Audio Import & Timeline Clips ---

    fun importAndAddAudioClip(uri: Uri, context: Context) {
        viewModelScope.launch {
            val res = ExternalAudioManager.importFromUri(context, uri)
            if (res == null) {
                showToast("تعذّر استيراد الملف الصوتي")
                return@launch
            }
            val saved = localRepo.saveImportedAudio(
                name = res.displayName,
                filePath = res.filePath,
                mimeType = res.mimeType,
                durationMs = res.durationMs,
            )
            addExistingAudioToTimeline(saved)
        }
    }

    fun addExistingAudioToTimeline(audio: ImportedAudioEntity) {
        val st = _uiState.value
        val durSec = (audio.durationMs / 1000f).coerceIn(0.5f, 120f)
        val clip = AudioClipSpec(
            id = "clip_${UUID.randomUUID().toString().take(8)}",
            name = audio.name,
            bus = "sfx",
            t = st.currentTime,
            dur = durSec,
            volume = 0.9f,
            filePath = audio.filePath,
        )
        val updatedClips = st.scenario.audioClips.orEmpty() + clip
        val newDur = maxOf(st.scenario.duration, clip.t + minOf(durSec, 30f))
        commit(st.scenario.copy(audioClips = updatedClips, duration = newDur))
        showToast("أُضيف الصوت: ${audio.name}")
    }

    fun updateAudioClip(id: String, transform: (AudioClipSpec) -> AudioClipSpec) {
        val updated = _uiState.value.scenario.audioClips.orEmpty().map {
            if (it.id == id) transform(it) else it
        }
        commit(_uiState.value.scenario.copy(audioClips = updated))
    }

    fun deleteAudioClip(id: String) {
        val updated = _uiState.value.scenario.audioClips.orEmpty().filterNot { it.id == id }
        commit(_uiState.value.scenario.copy(audioClips = updated))
        showToast("تم حذف مقطع الصوت من الخط الزمني")
    }

    fun deleteImportedAudio(entity: ImportedAudioEntity) {
        viewModelScope.launch {
            runCatching { File(entity.filePath).delete() }
            localRepo.deleteImportedAudio(entity.id)
            showToast("تم حذف الملف الصوتي")
        }
    }

    // --- Save & Restore Lighting + Character Appearance as Local JSON ---

    private val _lookSnapshots = MutableStateFlow<List<LocalLookSnapshot>>(emptyList())
    val lookSnapshots: StateFlow<List<LocalLookSnapshot>> = _lookSnapshots.asStateFlow()

    private fun lookPresetsDir(context: Context): File =
        File(context.filesDir, "look_presets").apply { mkdirs() }

    fun refreshLocalLookSnapshots(context: Context) {
        val dir = lookPresetsDir(context)
        val items = dir.listFiles { f -> f.isFile && f.extension.equals("json", ignoreCase = true) }
            .orEmpty()
            .sortedByDescending { it.lastModified() }
            .mapNotNull { file ->
                val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return@mapNotNull null
                val bundle = runCatching { setJson.decodeFromString<LookAndLightingBundle>(raw) }.getOrNull()
                    ?: return@mapNotNull null
                if (bundle.format != "rakan.lookpreset") return@mapNotNull null
                LocalLookSnapshot(
                    filePath = file.absolutePath,
                    fileName = file.name,
                    name = bundle.name,
                    savedAt = if (bundle.savedAt > 0L) bundle.savedAt else file.lastModified(),
                    actorCount = bundle.actors.size,
                    keyColorHex = bundle.stageRig?.keyColorHex ?: "#FFF0D6",
                    backColorHex = bundle.stageRig?.backColorHex ?: "#40D2F2",
                    hasLighting = bundle.stageRig != null,
                )
            }
        _lookSnapshots.value = items
    }

    fun buildLookAndLightingBundle(name: String): LookAndLightingBundle {
        val st = _uiState.value
        val rig = currentStageRig()
        val actors = st.scenario.cast.map { member ->
            SavedActorLook(
                castId = member.id,
                asset = member.asset,
                kind = member.kind,
                label = member.label,
                material = member.material,
                appearance = member.appearance,
                smartRig = member.smartRig,
            )
        }
        return LookAndLightingBundle(
            format = "rakan.lookpreset",
            version = 1,
            name = name.trim().ifBlank { "إعدادات المظهر والإضاءة" },
            savedAt = System.currentTimeMillis(),
            timeOfDay = st.scenario.timeOfDay,
            stageRig = rig,
            actors = actors,
        )
    }

    fun exportLookAndLightingJson(name: String): String =
        setJson.encodeToString(buildLookAndLightingBundle(name))

    fun saveLookSnapshotLocally(context: Context, name: String): File? {
        val cleanName = name.trim().ifBlank { "إعدادات المظهر والإضاءة" }
        val json = exportLookAndLightingJson(cleanName)
        val safeSlug = cleanName
            .replace(Regex("[^\\p{L}\\p{N}_-]+"), "_")
            .trim('_')
            .take(28)
            .ifBlank { "look_preset" }
        val file = File(lookPresetsDir(context), "${safeSlug}_${System.currentTimeMillis() % 100000}.json")
        return runCatching {
            file.writeText(json, Charsets.UTF_8)
            refreshLocalLookSnapshots(context)
            showToast("تم حفظ ملف JSON محليًا: $cleanName")
            file
        }.getOrElse {
            showToast("تعذّر حفظ ملف JSON محليًا")
            null
        }
    }

    fun writeLookPresetToUri(context: Context, uri: Uri, name: String): Boolean {
        val json = exportLookAndLightingJson(name)
        val ok = runCatching {
            context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(json) }
            true
        }.getOrDefault(false)
        if (ok) {
            saveLookSnapshotLocally(context, name)
        } else {
            showToast("تعذّر حفظ ملف JSON في الموقع المختار")
        }
        return ok
    }

    fun restoreLookSnapshotFile(filePath: String) {
        val file = File(filePath)
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
        if (raw == null) {
            showToast("الملف غير موجود أو تعذرت قراءته")
            return
        }
        importLookAndLightingJson(raw)
    }

    fun deleteLocalLookSnapshot(context: Context, filePath: String) {
        runCatching { File(filePath).delete() }
        refreshLocalLookSnapshots(context)
        showToast("تم حذف ملف الإعدادات")
    }

    fun importLookAndLightingJson(raw: String): Boolean {
        val bundle = runCatching { setJson.decodeFromString<LookAndLightingBundle>(raw) }.getOrNull()
        if (bundle == null || bundle.format != "rakan.lookpreset") {
            showToast("ملف JSON غير صالح لإعدادات الإضاءة والمظهر")
            return false
        }

        val st = _uiState.value
        val byCastId = bundle.actors.associateBy { it.castId }
        val byAssetKind = bundle.actors.associateBy { "${it.kind}:${it.asset}" }
        var matchedActors = 0

        val updatedCast = st.scenario.cast.map { member ->
            val saved = byCastId[member.id] ?: byAssetKind["${member.kind}:${member.asset}"]
            if (saved != null) {
                matchedActors++
                member.copy(
                    material = saved.material ?: member.material,
                    appearance = saved.appearance,
                    smartRig = saved.smartRig ?: member.smartRig,
                )
            } else {
                member
            }
        }

        var nextScenario = st.scenario.copy(
            cast = updatedCast,
            timeOfDay = bundle.timeOfDay ?: st.scenario.timeOfDay,
        )

        commit(nextScenario)
        val rig = bundle.stageRig
        if (rig != null) {
            updateStageRig { rig }
        }

        val lightNote = if (rig != null) " + الإضاءة" else ""
        showToast("تم الاسترجاع: ${bundle.name} ($matchedActors عناصر$lightNote)")
        return true
    }

    override fun onCleared() {
        super.onCleared()
        playJob?.cancel()
    }
}

data class LocalLookSnapshot(
    val filePath: String,
    val fileName: String,
    val name: String,
    val savedAt: Long,
    val actorCount: Int,
    val keyColorHex: String,
    val backColorHex: String,
    val hasLighting: Boolean,
)
