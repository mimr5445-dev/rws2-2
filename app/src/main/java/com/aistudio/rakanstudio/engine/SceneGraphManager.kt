package com.aistudio.rakanstudio.engine

import android.content.Context
import android.opengl.Matrix
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Hierarchical Scene Graph manager & JSON codec for the Open Universal Engine.
 * Handles:
 *  - Parent-child local->world 4x4 matrix propagation
 *  - Cycle-safe reparenting, grouping, subtree cloning, cascading visibility
 *  - Persistent local JSON storage + portable JSON import/export
 */
class SceneGraphManager(private val context: Context) {

    private val storageDir = File(context.filesDir, "universal_engine").apply { mkdirs() }
    private val sceneFile = File(storageDir, "active_scene.json")

    fun loadOrSeedScene(prefabLibrary: SmartPrefabLibrary): OpenSceneDocument {
        if (sceneFile.exists()) {
            val loaded = runCatching { EngineJsonCodec.decodeScene(JSONObject(sceneFile.readText())) }.getOrNull()
            if (loaded != null && loaded.entities.isNotEmpty()) return loaded
        }
        // Rich starter scene combining BOTH confirmed prefab families!
        val nodes = ArrayList<EntityNode>()
        prefabLibrary.builtInPrefabs.find { it.id == "pf_bedroom_shell" }?.let {
            nodes.addAll(prefabLibrary.instantiate(it, null, Vec3Data(0f, 0f, 0f)))
        }
        prefabLibrary.builtInPrefabs.find { it.id == "pf_hero_red_soldier" }?.let {
            nodes.addAll(prefabLibrary.instantiate(it, null, Vec3Data(-4f, 0f, 4f)))
        }
        prefabLibrary.builtInPrefabs.find { it.id == "pf_hero_blue_soldier" }?.let {
            nodes.addAll(prefabLibrary.instantiate(it, null, Vec3Data(4f, 0f, 4f)))
        }
        prefabLibrary.builtInPrefabs.find { it.id == "pf_toy_box" }?.let {
            nodes.addAll(prefabLibrary.instantiate(it, null, Vec3Data(16f, 0f, 6f)))
        }
        prefabLibrary.builtInPrefabs.find { it.id == "pf_giant_hand" }?.let {
            nodes.addAll(prefabLibrary.instantiate(it, null, Vec3Data(0f, 18f, -12f)))
        }
        prefabLibrary.builtInPrefabs.find { it.id == "pf_armored_vehicle" }?.let {
            nodes.addAll(prefabLibrary.instantiate(it, null, Vec3Data(-28f, 0f, 12f)))
        }
        val doc = OpenSceneDocument(
            id = "scene_master_01",
            name = "المشهد المفتوح الرئيسي",
            entities = nodes,
        )
        saveScene(doc)
        return doc
    }

    fun saveScene(doc: OpenSceneDocument) {
        runCatching { sceneFile.writeText(EngineJsonCodec.encodeScene(doc).toString(2)) }
    }

    fun exportSceneJson(doc: OpenSceneDocument): String = EngineJsonCodec.encodeScene(doc).toString(2)

    fun importSceneJson(jsonText: String): OpenSceneDocument? =
        runCatching { EngineJsonCodec.decodeScene(JSONObject(jsonText)) }.getOrNull()

    /** Computes ordered hierarchical world transforms with cycle protection. */
    fun evaluateWorldNodes(doc: OpenSceneDocument): List<EvaluatedWorldNode> {
        val byId = doc.entities.associateBy { it.id }
        val childrenMap = doc.entities.groupBy { it.parentId }
        val out = ArrayList<EvaluatedWorldNode>(doc.entities.size)
        val visited = HashSet<String>()

        fun visit(node: EntityNode, parentMat: FloatArray?, parentVis: Boolean, depth: Int) {
            if (!visited.add(node.id)) return
            val local = FloatArray(16)
            Matrix.setIdentityM(local, 0)
            val t = node.transform
            Matrix.translateM(local, 0, t.position.x, t.position.y, t.position.z)
            Matrix.rotateM(local, 0, t.rotationDeg.y, 0f, 1f, 0f)
            Matrix.rotateM(local, 0, t.rotationDeg.x, 1f, 0f, 0f)
            Matrix.rotateM(local, 0, t.rotationDeg.z, 0f, 0f, 1f)
            Matrix.scaleM(local, 0, t.scale.x, t.scale.y, t.scale.z)

            val world = FloatArray(16)
            if (parentMat != null) Matrix.multiplyMM(world, 0, parentMat, 0, local, 0)
            else System.arraycopy(local, 0, world, 0, 16)

            val effVis = parentVis && node.render.visible
            out.add(
                EvaluatedWorldNode(
                    node = node,
                    worldMatrix = world,
                    worldPos = Vec3Data(world[12], world[13], world[14]),
                    effectiveVisible = effVis,
                    depth = depth,
                ),
            )
            val kids = childrenMap[node.id].orEmpty()
            for (k in kids) visit(k, world, effVis, depth + 1)
        }

        val roots = doc.entities.filter { it.parentId == null || it.parentId !in byId }
        for (r in roots) visit(r, null, true, 0)
        return out
    }

    /** Returns true if [candidateParentId] is a descendant of [entityId] (prevents circular parenting). */
    fun wouldCreateCycle(doc: OpenSceneDocument, entityId: String, candidateParentId: String?): Boolean {
        if (candidateParentId == null) return false
        if (candidateParentId == entityId) return true
        val byId = doc.entities.associateBy { it.id }
        var cur: String? = candidateParentId
        var guard = 0
        while (cur != null && guard++ < 128) {
            if (cur == entityId) return true
            cur = byId[cur]?.parentId
        }
        return false
    }

    /** Collects an entity plus all its recursive descendants (for subtree clone/delete/prefab save). */
    fun collectSubtree(doc: OpenSceneDocument, rootId: String): List<EntityNode> {
        val children = doc.entities.groupBy { it.parentId }
        val result = ArrayList<EntityNode>()
        val root = doc.entities.find { it.id == rootId } ?: return emptyList()
        fun walk(n: EntityNode) {
            result.add(n)
            children[n.id].orEmpty().forEach { walk(it) }
        }
        walk(root)
        return result
    }

    fun duplicateSubtree(doc: OpenSceneDocument, rootId: String): OpenSceneDocument {
        val sub = collectSubtree(doc, rootId)
        if (sub.isEmpty()) return doc
        val idMap = sub.associate { it.id to "ent_${UUID.randomUUID().toString().take(8)}" }
        val clones = sub.mapIndexed { idx, src ->
            val newParent = if (idx == 0) src.parentId else idMap[src.parentId]
            val newPos = if (idx == 0) Vec3Data(src.transform.position.x + 6f, src.transform.position.y, src.transform.position.z + 4f) else src.transform.position
            src.copy(
                id = idMap[src.id]!!,
                name = if (idx == 0) "${src.name} (نسخة)" else src.name,
                parentId = newParent,
                transform = src.transform.copy(position = newPos),
            )
        }
        return doc.copy(entities = doc.entities + clones, updatedAtMs = System.currentTimeMillis())
    }

    fun deleteSubtree(doc: OpenSceneDocument, rootId: String): OpenSceneDocument {
        val removeIds = collectSubtree(doc, rootId).map { it.id }.toSet()
        return doc.copy(
            entities = doc.entities.filterNot { it.id in removeIds },
            updatedAtMs = System.currentTimeMillis(),
        )
    }

    fun createGroupAround(doc: OpenSceneDocument, targetId: String): OpenSceneDocument {
        val target = doc.entities.find { it.id == targetId } ?: return doc
        val groupId = "grp_${UUID.randomUUID().toString().take(6)}"
        val group = EntityNode(
            id = groupId,
            name = "مجموعة ${target.name}",
            parentId = target.parentId,
            render = RenderComponent(EntityArchetype.GROUP_EMPTY, sizeCm = Vec3Data(10f, 10f, 10f)),
        )
        val updated = doc.entities.map { if (it.id == targetId) it.copy(parentId = groupId) else it }
        return doc.copy(entities = listOf(group) + updated, updatedAtMs = System.currentTimeMillis())
    }
}

/** Zero-dependency org.json serializer/deserializer for Scenes, Entities & Smart Prefabs. */
object EngineJsonCodec {

    fun encodeScene(doc: OpenSceneDocument): JSONObject = JSONObject().apply {
        put("schema", "rakan.scene")
        put("id", doc.id)
        put("name", doc.name)
        put("unit", doc.unit)
        put("version", doc.version)
        put("updatedAtMs", doc.updatedAtMs)
        put("entities", JSONArray().apply { doc.entities.forEach { put(encodeEntity(it)) } })
    }

    fun decodeScene(j: JSONObject): OpenSceneDocument {
        val arr = j.optJSONArray("entities") ?: JSONArray()
        val entities = (0 until arr.length()).mapNotNull { decodeEntity(arr.optJSONObject(it)) }
        return OpenSceneDocument(
            id = j.optString("id", "scene_imported"),
            name = j.optString("name", "مشهد مستورد"),
            unit = j.optString("unit", "cm"),
            version = j.optInt("version", 1),
            updatedAtMs = j.optLong("updatedAtMs", System.currentTimeMillis()),
            entities = entities,
        )
    }

    fun encodePrefab(p: SmartPrefab): JSONObject = JSONObject().apply {
        put("schema", "rakan.prefab")
        put("id", p.id)
        put("name", p.name)
        put("categoryAr", p.categoryAr)
        put("descriptionAr", p.descriptionAr)
        put("isBuiltIn", p.isBuiltIn)
        put("accentHex", p.accentHex)
        put("version", p.version)
        put("rootNodes", JSONArray().apply { p.rootNodes.forEach { put(encodeEntity(it)) } })
    }

    fun decodePrefab(j: JSONObject?): SmartPrefab? {
        if (j == null) return null
        val arr = j.optJSONArray("rootNodes") ?: return null
        val nodes = (0 until arr.length()).mapNotNull { decodeEntity(arr.optJSONObject(it)) }
        if (nodes.isEmpty()) return null
        return SmartPrefab(
            id = j.optString("id", "pf_${UUID.randomUUID().toString().take(8)}"),
            name = j.optString("name", "قالب ذكي"),
            categoryAr = j.optString("categoryAr", "مخصص"),
            descriptionAr = j.optString("descriptionAr", ""),
            isBuiltIn = j.optBoolean("isBuiltIn", false),
            accentHex = j.optLong("accentHex", 0xFF22D3EE),
            rootNodes = nodes,
            version = j.optInt("version", 1),
        )
    }

    fun encodeEntity(e: EntityNode): JSONObject = JSONObject().apply {
        put("id", e.id)
        put("name", e.name)
        put("parentId", e.parentId ?: JSONObject.NULL)
        put("tags", JSONArray(e.tags))
        put("position", encodeVec3(e.transform.position))
        put("rotationDeg", encodeVec3(e.transform.rotationDeg))
        put("scale", encodeVec3(e.transform.scale))
        put("render", JSONObject().apply {
            put("archetype", e.render.archetype.name)
            put("primitive", e.render.primitive.name)
            put("sizeCm", encodeVec3(e.render.sizeCm))
            put("baseColorRgb", e.render.baseColorRgb)
            put("accentColorRgb", e.render.accentColorRgb)
            put("visible", e.render.visible)
            put("assetId", e.render.assetId ?: JSONObject.NULL)
        })
        put("material", JSONObject().apply {
            put("materialClass", e.material.materialClass.name)
            put("roughness", e.material.roughness)
            put("metallic", e.material.metallic)
            put("specStrength", e.material.specStrength)
            put("emissive", e.material.emissive)
            put("autoCalibrated", e.material.autoCalibrated)
        })
        e.physics?.let { p ->
            put("physics", JSONObject().apply {
                put("enabled", p.enabled); put("massKg", p.massKg)
                put("gravityEnabled", p.gravityEnabled); put("groundLock", p.groundLock)
                put("collideEnabled", p.collideEnabled); put("boundsHalfCm", encodeVec3(p.boundsHalfCm))
                put("damping", p.damping)
            })
        }
        e.rig?.let { r ->
            put("rig", JSONObject().apply {
                put("hasSkeleton", r.hasSkeleton); put("boneCount", r.boneCount)
                put("detectedScaleFactor", r.detectedScaleFactor)
                put("upAxisSource", r.upAxisSource); put("targetHeightCm", r.targetHeightCm)
                put("bones", JSONArray().apply {
                    r.bones.forEach { b ->
                        put(JSONObject().put("name", b.name).put("parent", b.parentIndex).put("role", b.role.name).put("conf", b.confidence))
                    }
                })
            })
        }
        e.springChain?.let { s ->
            put("springChain", JSONObject().apply {
                put("enabled", s.enabled); put("chainName", s.chainName)
                put("segments", s.segments); put("stiffness", s.stiffness)
                put("damping", s.damping); put("gravityWeight", s.gravityWeight); put("windWeight", s.windWeight)
            })
        }
        put("behavior", JSONObject().apply {
            put("mode", e.behavior.mode.name); put("speed", e.behavior.speed)
            put("intensity", e.behavior.intensity); put("phaseOffset", e.behavior.phaseOffset)
            put("filmBindingRole", e.behavior.filmBindingRole ?: JSONObject.NULL)
        })
        e.light?.let { l ->
            put("light", JSONObject().apply {
                put("enabled", l.enabled); put("colorRgb", l.colorRgb)
                put("intensity", l.intensity); put("rangeCm", l.rangeCm)
            })
        }
        put("capabilities", JSONArray(e.capabilities.map { it.name }))
        put("autoCapabilities", JSONArray(e.autoCapabilities.map { it.name }))
    }

    fun decodeEntity(j: JSONObject?): EntityNode? {
        if (j == null) return null
        val rObj = j.optJSONObject("render") ?: JSONObject()
        val mObj = j.optJSONObject("material") ?: JSONObject()
        val bObj = j.optJSONObject("behavior") ?: JSONObject()
        val pObj = j.optJSONObject("physics")
        val rigObj = j.optJSONObject("rig")
        val sObj = j.optJSONObject("springChain")
        val lObj = j.optJSONObject("light")

        val tagsArr = j.optJSONArray("tags") ?: JSONArray()
        val capsArr = j.optJSONArray("capabilities") ?: JSONArray()
        val autoArr = j.optJSONArray("autoCapabilities") ?: JSONArray()

        return EntityNode(
            id = j.optString("id", "ent_${UUID.randomUUID().toString().take(8)}"),
            name = j.optString("name", "كيان"),
            parentId = if (j.isNull("parentId")) null else j.optString("parentId").takeIf { it.isNotBlank() },
            tags = (0 until tagsArr.length()).map { tagsArr.optString(it) },
            transform = TransformComponent(
                position = decodeVec3(j.optJSONObject("position"), Vec3Data()),
                rotationDeg = decodeVec3(j.optJSONObject("rotationDeg"), Vec3Data()),
                scale = decodeVec3(j.optJSONObject("scale"), Vec3Data(1f, 1f, 1f)),
            ),
            render = RenderComponent(
                archetype = runCatching { EntityArchetype.valueOf(rObj.optString("archetype")) }.getOrDefault(EntityArchetype.PROP_PRIMITIVE),
                primitive = runCatching { PrimitiveShape.valueOf(rObj.optString("primitive")) }.getOrDefault(PrimitiveShape.CUBE),
                sizeCm = decodeVec3(rObj.optJSONObject("sizeCm"), Vec3Data(10f, 10f, 10f)),
                baseColorRgb = rObj.optInt("baseColorRgb", 0x7A2A2D),
                accentColorRgb = rObj.optInt("accentColorRgb", 0x3A2D28),
                visible = rObj.optBoolean("visible", true),
                assetId = if (rObj.isNull("assetId")) null else rObj.optString("assetId").takeIf { it.isNotBlank() },
            ),
            material = MaterialComponent(
                materialClass = runCatching { MaterialClass.valueOf(mObj.optString("materialClass")) }.getOrDefault(MaterialClass.FABRIC_MATTE),
                roughness = mObj.optDouble("roughness", 0.9).toFloat(),
                metallic = mObj.optDouble("metallic", 0.02).toFloat(),
                specStrength = mObj.optDouble("specStrength", 0.08).toFloat(),
                emissive = mObj.optDouble("emissive", 0.0).toFloat(),
                autoCalibrated = mObj.optBoolean("autoCalibrated", true),
            ),
            physics = pObj?.let {
                PhysicsComponent(
                    enabled = it.optBoolean("enabled", true),
                    massKg = it.optDouble("massKg", 0.15).toFloat(),
                    gravityEnabled = it.optBoolean("gravityEnabled", true),
                    groundLock = it.optBoolean("groundLock", true),
                    collideEnabled = it.optBoolean("collideEnabled", true),
                    boundsHalfCm = decodeVec3(it.optJSONObject("boundsHalfCm"), Vec3Data(3f, 5f, 3f)),
                    damping = it.optDouble("damping", 0.86).toFloat(),
                )
            },
            rig = rigObj?.let { ro ->
                val ba = ro.optJSONArray("bones") ?: JSONArray()
                val bones = (0 until ba.length()).mapNotNull { i ->
                    val bj = ba.optJSONObject(i) ?: return@mapNotNull null
                    RigBoneData(
                        name = bj.optString("name", "bone_$i"),
                        parentIndex = bj.optInt("parent", -1),
                        role = runCatching { SemanticBoneRole.valueOf(bj.optString("role")) }.getOrDefault(SemanticBoneRole.UNKNOWN),
                        confidence = bj.optDouble("conf", 0.5).toFloat(),
                    )
                }
                RigComponent(
                    hasSkeleton = ro.optBoolean("hasSkeleton", false),
                    boneCount = ro.optInt("boneCount", bones.size),
                    bones = bones,
                    detectedScaleFactor = ro.optDouble("detectedScaleFactor", 1.0).toFloat(),
                    upAxisSource = ro.optString("upAxisSource", "Y-UP"),
                    targetHeightCm = ro.optDouble("targetHeightCm", 10.0).toFloat(),
                )
            },
            springChain = sObj?.let {
                SpringChainComponent(
                    enabled = it.optBoolean("enabled", false),
                    chainName = it.optString("chainName", "cloth_primary"),
                    segments = it.optInt("segments", 4),
                    stiffness = it.optDouble("stiffness", 0.42).toFloat(),
                    damping = it.optDouble("damping", 0.82).toFloat(),
                    gravityWeight = it.optDouble("gravityWeight", 0.55).toFloat(),
                    windWeight = it.optDouble("windWeight", 0.25).toFloat(),
                )
            },
            behavior = BehaviorComponent(
                mode = runCatching { BehaviorMode.valueOf(bObj.optString("mode")) }.getOrDefault(BehaviorMode.IDLE),
                speed = bObj.optDouble("speed", 1.0).toFloat(),
                intensity = bObj.optDouble("intensity", 1.0).toFloat(),
                phaseOffset = bObj.optDouble("phaseOffset", 0.0).toFloat(),
                filmBindingRole = if (bObj.isNull("filmBindingRole")) null else bObj.optString("filmBindingRole").takeIf { it.isNotBlank() },
            ),
            light = lObj?.let {
                LightComponent(
                    enabled = it.optBoolean("enabled", false),
                    colorRgb = it.optInt("colorRgb", 0xFFE6BD),
                    intensity = it.optDouble("intensity", 0.8).toFloat(),
                    rangeCm = it.optDouble("rangeCm", 120.0).toFloat(),
                )
            },
            capabilities = (0 until capsArr.length()).mapNotNull { runCatching { CapabilityType.valueOf(capsArr.optString(it)) }.getOrNull() }.toSet(),
            autoCapabilities = (0 until autoArr.length()).mapNotNull { runCatching { CapabilityType.valueOf(autoArr.optString(it)) }.getOrNull() }.toSet(),
        )
    }

    private fun encodeVec3(v: Vec3Data): JSONObject = JSONObject().put("x", v.x).put("y", v.y).put("z", v.z)
    private fun decodeVec3(j: JSONObject?, fb: Vec3Data): Vec3Data =
        if (j == null) fb else Vec3Data(j.optDouble("x", fb.x.toDouble()).toFloat(), j.optDouble("y", fb.y.toDouble()).toFloat(), j.optDouble("z", fb.z.toDouble()).toFloat())
}
