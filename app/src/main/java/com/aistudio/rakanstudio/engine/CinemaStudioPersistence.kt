package com.aistudio.rakanstudio.engine

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Persistent local JSON storage for the unified Rakan Studios Cinema Studio Deck (#70):
 * saves Motion DNA, IK targets, Dialogue lines, Multi-Camera settings, and Adaptive LOD preferences.
 */
data class CinemaStudioDocument(
    val motionDna: MotionDnaProfile = MotionDnaProfile(),
    val dialogueLines: List<DialogueLine> = emptyList(),
    val cameraConfig: CameraPresetConfig = CameraPresetConfig(),
    val lodSettings: LodSettings = LodSettings(),
    val lastIntentPrompt: String = "شخصية غاضبة تواجه أخرى",
)

class CinemaStudioPersistence(private val context: Context) {

    private val dir = File(context.filesDir, "universal_engine").apply { mkdirs() }
    private val stateFile = File(dir, "cinema_studio_state.json")

    fun loadOrSeed(entities: List<EntityNode>): CinemaStudioDocument {
        if (stateFile.exists()) {
            val loaded = runCatching { decode(JSONObject(stateFile.readText())) }.getOrNull()
            if (loaded != null) return loaded
        }
        val starter = DialogueAndLipSyncEngine.seedStarterDialogue(entities)
        val actors = entities.filter { it.render.archetype == EntityArchetype.HUMANOID_RIG }
        val doc = CinemaStudioDocument(
            motionDna = MotionDnaProfile(
                presetId = MotionDnaPresetId.DRAMATIC_STAND,
                ikEnabled = true,
                interactionType = if (actors.size >= 2) InteractionActionType.HANDSHAKE else InteractionActionType.NONE,
                ikTargetEntityId = actors.getOrNull(1)?.id,
            ),
            dialogueLines = starter,
            cameraConfig = CameraPresetConfig(shotType = CameraShotType.FREE_ORBIT, autoCoverageEnabled = true),
            lodSettings = LodSettings(),
        )
        save(doc)
        return doc
    }

    fun save(doc: CinemaStudioDocument) {
        runCatching { stateFile.writeText(encode(doc).toString(2)) }
    }

    fun exportJson(doc: CinemaStudioDocument): String = encode(doc).toString(2)

    fun exportExistingOrDefaultJson(): String =
        if (stateFile.exists()) runCatching { stateFile.readText() }.getOrDefault(encode(CinemaStudioDocument()).toString(2))
        else encode(CinemaStudioDocument()).toString(2)

    private fun encode(doc: CinemaStudioDocument): JSONObject = JSONObject().apply {
        put("schema", "rakan.cinema_studio")
        put("version", 1)
        put("lastIntentPrompt", doc.lastIntentPrompt)
        put("motionDna", JSONObject().apply {
            val m = doc.motionDna
            put("presetId", m.presetId.name)
            put("anticipation01", m.anticipation01)
            put("followThrough01", m.followThrough01)
            put("secondaryLag01", m.secondaryLag01)
            put("proceduralBalance01", m.proceduralBalance01)
            put("footGroundLock", m.footGroundLock)
            put("ikEnabled", m.ikEnabled)
            put("interactionType", m.interactionType.name)
            put("ikTargetEntityId", m.ikTargetEntityId ?: JSONObject.NULL)
            put("terrainSlopeDeg", m.terrainSlopeDeg)
        })
        put("dialogueLines", JSONArray().apply {
            doc.dialogueLines.forEach { l ->
                put(
                    JSONObject()
                        .put("id", l.id)
                        .put("speakerId", l.speakerId)
                        .put("listenerId", l.listenerId)
                        .put("text", l.text)
                        .put("tone", l.tone.name)
                        .put("startOffsetSec", l.startOffsetSec)
                        .put("durationSec", l.durationSec)
                        .put("interruptPrevious", l.interruptPrevious)
                        .put("interaction", l.interaction.name),
                )
            }
        })
        put("cameraConfig", JSONObject().apply {
            val c = doc.cameraConfig
            put("shotType", c.shotType.name)
            put("focalLengthMm", c.focalLengthMm)
            put("fovDeg", c.fovDeg)
            put("focusDistanceCm", c.focusDistanceCm)
            put("exposureGain", c.exposureGain)
            put("dofHint01", c.dofHint01)
            put("autoCoverageEnabled", c.autoCoverageEnabled)
        })
        put("lodSettings", JSONObject().apply {
            val l = doc.lodSettings
            put("enabled", l.enabled)
            put("lod0MaxDistCm", l.lod0MaxDistCm)
            put("lod1MaxDistCm", l.lod1MaxDistCm)
            put("cacheEnabled", l.cacheEnabled)
            put("cacheCapacity", l.cacheCapacity)
        })
    }

    private fun decode(j: JSONObject): CinemaStudioDocument {
        val mObj = j.optJSONObject("motionDna") ?: JSONObject()
        val preset = runCatching { MotionDnaPresetId.valueOf(mObj.optString("presetId")) }.getOrDefault(MotionDnaPresetId.DRAMATIC_STAND)
        val motionDna = MotionDnaProfile(
            presetId = preset,
            anticipation01 = mObj.optDouble("anticipation01", preset.anticipation01.toDouble()).toFloat(),
            followThrough01 = mObj.optDouble("followThrough01", preset.followThrough01.toDouble()).toFloat(),
            secondaryLag01 = mObj.optDouble("secondaryLag01", preset.secondaryLag01.toDouble()).toFloat(),
            proceduralBalance01 = mObj.optDouble("proceduralBalance01", preset.proceduralBalance01.toDouble()).toFloat(),
            footGroundLock = mObj.optBoolean("footGroundLock", preset.footGroundLock),
            ikEnabled = mObj.optBoolean("ikEnabled", true),
            interactionType = runCatching { InteractionActionType.valueOf(mObj.optString("interactionType")) }.getOrDefault(InteractionActionType.NONE),
            ikTargetEntityId = if (mObj.isNull("ikTargetEntityId")) null else mObj.optString("ikTargetEntityId").takeIf { it.isNotBlank() },
            terrainSlopeDeg = mObj.optDouble("terrainSlopeDeg", 0.0).toFloat(),
        )

        val dArr = j.optJSONArray("dialogueLines") ?: JSONArray()
        val lines = (0 until dArr.length()).mapNotNull { i ->
            val o = dArr.optJSONObject(i) ?: return@mapNotNull null
            DialogueLine(
                id = o.optString("id", "dl_${UUID.randomUUID().toString().take(6)}"),
                speakerId = o.optString("speakerId", ""),
                listenerId = o.optString("listenerId", ""),
                text = o.optString("text", ""),
                tone = runCatching { DeliveryTone.valueOf(o.optString("tone")) }.getOrDefault(DeliveryTone.RESOLUTE),
                startOffsetSec = o.optDouble("startOffsetSec", 0.0).toFloat(),
                durationSec = o.optDouble("durationSec", 3.0).toFloat(),
                interruptPrevious = o.optBoolean("interruptPrevious", false),
                interaction = runCatching { InteractionActionType.valueOf(o.optString("interaction")) }.getOrDefault(InteractionActionType.NONE),
            )
        }

        val cObj = j.optJSONObject("cameraConfig") ?: JSONObject()
        val camConfig = CameraPresetConfig(
            shotType = runCatching { CameraShotType.valueOf(cObj.optString("shotType")) }.getOrDefault(CameraShotType.FREE_ORBIT),
            focalLengthMm = cObj.optDouble("focalLengthMm", 35.0).toFloat(),
            fovDeg = cObj.optDouble("fovDeg", 44.0).toFloat(),
            focusDistanceCm = cObj.optDouble("focusDistanceCm", 35.0).toFloat(),
            exposureGain = cObj.optDouble("exposureGain", 1.0).toFloat(),
            dofHint01 = cObj.optDouble("dofHint01", 0.35).toFloat(),
            autoCoverageEnabled = cObj.optBoolean("autoCoverageEnabled", true),
        )

        val lObj = j.optJSONObject("lodSettings") ?: JSONObject()
        val lodSettings = LodSettings(
            enabled = lObj.optBoolean("enabled", true),
            lod0MaxDistCm = lObj.optDouble("lod0MaxDistCm", 38.0).toFloat(),
            lod1MaxDistCm = lObj.optDouble("lod1MaxDistCm", 86.0).toFloat(),
            cacheEnabled = lObj.optBoolean("cacheEnabled", true),
            cacheCapacity = lObj.optInt("cacheCapacity", 512),
        )

        return CinemaStudioDocument(
            motionDna = motionDna,
            dialogueLines = DialogueAndLipSyncEngine.packTimeline(lines),
            cameraConfig = camConfig,
            lodSettings = lodSettings,
            lastIntentPrompt = j.optString("lastIntentPrompt", "شخصية غاضبة تواجه أخرى"),
        )
    }
}
