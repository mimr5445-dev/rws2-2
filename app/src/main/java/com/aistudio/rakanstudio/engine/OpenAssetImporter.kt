package com.aistudio.rakanstudio.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.max

/**
 * Open Asset Importer for GLB (binary glTF 2.0), GLTF (JSON), and OBJ files.
 * Zero broad storage permissions: reads straight from Android SAF OpenDocument Uri.
 * Performs:
 *  - Binary chunk & JSON parsing (nodes, skins, joints, meshes, materials, accessors, animations)
 *  - Bilingual EN/AR semantic bone auto-mapping + topological hierarchy fallback
 *  - Unit/scale & axis convention normalization (meters <-> centimeters, Y-up / Z-up)
 *  - Automatic PBR material calibration (removes fake shiny plastic sheen on fabrics!)
 *  - Automatic cloth/hair spring chain & Capability Registry inference
 */
class OpenAssetImporter(private val context: Context) {

    private val assetsDir = File(context.filesDir, "universal_engine/imported_assets").apply { mkdirs() }
    private val profilesFile = File(context.filesDir, "universal_engine/asset_profiles.json")

    fun loadSavedProfiles(): List<ImportedAssetProfile> {
        if (!profilesFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(profilesFile.readText())
            (0 until arr.length()).mapNotNull { decodeProfile(arr.optJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    fun exportProfilesJson(): String {
        val arr = JSONArray()
        loadSavedProfiles().forEach { arr.put(encodeProfile(it)) }
        return JSONObject().put("schema", "rakan.asset_profiles").put("version", 1).put("assets", arr).toString(2)
    }

    /** Copies & analyzes any selected GLB, GLTF, or OBJ file into a complete ImportedAssetProfile. */
    fun importFromUri(uri: Uri): ImportedAssetProfile {
        val displayName = resolveFileName(uri)
        val ext = displayName.substringAfterLast('.', "").lowercase()
        val id = "ast_${UUID.randomUUID().toString().take(8)}"
        val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val dest = File(assetsDir, "${id}_$safeName")

        context.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { out -> input.copyTo(out) }
        } ?: throw IllegalStateException("تعذّر قراءة الملف المحدد")

        val profile = when (ext) {
            "glb" -> analyzeGlbOrGltf(id, displayName, dest, isBinaryGlb = true)
            "gltf" -> analyzeGlbOrGltf(id, displayName, dest, isBinaryGlb = false)
            "obj" -> analyzeObj(id, displayName, dest)
            else -> throw IllegalArgumentException("صيغة غير مدعومة ($ext). الصيغ المدعومة: GLB, GLTF, OBJ")
        }

        val updated = listOf(profile) + loadSavedProfiles()
        saveProfiles(updated)
        return profile
    }

    /** Converts an analyzed ImportedAssetProfile into a live Open Engine EntityNode ready for Scene Graph insertion. */
    fun toEntityNode(profile: ImportedAssetProfile, parentId: String? = null, pos: Vec3Data = Vec3Data()): EntityNode {
        val matClass = profile.detectedMaterialClasses.firstOrNull() ?: MaterialClass.FABRIC_MATTE
        val scale = profile.autoScaleToTarget
        val sx = (profile.rawBoundsCm.x * scale).coerceIn(2f, 200f)
        val sy = (profile.rawBoundsCm.y * scale).coerceIn(2f, 200f)
        val sz = (profile.rawBoundsCm.z * scale).coerceIn(2f, 200f)
        return EntityNode(
            id = "ent_${UUID.randomUUID().toString().take(8)}",
            name = profile.fileName.substringBeforeLast('.'),
            parentId = parentId,
            tags = listOf("مستورد", profile.format, profile.detectedArchetype.labelAr),
            transform = TransformComponent(position = pos),
            render = RenderComponent(
                archetype = profile.detectedArchetype,
                sizeCm = Vec3Data(sx, sy, sz),
                baseColorRgb = profile.primaryColorRgb,
                assetId = profile.id,
            ),
            material = MaterialComponent(
                materialClass = matClass,
                roughness = matClass.defaultRoughness,
                metallic = matClass.defaultMetallic,
                specStrength = matClass.defaultSpec,
                autoCalibrated = true,
            ),
            physics = PhysicsComponent(
                enabled = profile.detectedArchetype != EntityArchetype.BUILDING_BLOCK,
                massKg = if (profile.detectedArchetype == EntityArchetype.VEHICLE_RIG) 2.5f else 0.15f,
                gravityEnabled = profile.detectedArchetype != EntityArchetype.GIANT_HAND_RIG,
                groundLock = profile.detectedArchetype != EntityArchetype.GIANT_HAND_RIG,
                boundsHalfCm = Vec3Data(sx * 0.5f, sy * 0.5f, sz * 0.5f),
            ),
            rig = profile.rig,
            springChain = if (profile.hasClothChain) SpringChainComponent(enabled = true, chainName = "auto_cloth") else null,
            behavior = BehaviorComponent(
                mode = when (profile.detectedArchetype) {
                    EntityArchetype.GIANT_HAND_RIG -> BehaviorMode.GRIP_HAND
                    EntityArchetype.VEHICLE_RIG -> BehaviorMode.DRIVE
                    else -> BehaviorMode.IDLE
                },
            ),
            capabilities = profile.inferredCapabilities,
            autoCapabilities = profile.inferredCapabilities,
        )
    }

    private fun analyzeGlbOrGltf(id: String, name: String, file: File, isBinaryGlb: Boolean): ImportedAssetProfile {
        val warnings = mutableListOf<String>()
        val jsonText = if (isBinaryGlb) {
            val bytes = file.readBytes()
            if (bytes.size < 20) throw IllegalStateException("ملف GLB غير مكتمل أو تالف")
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val magic = buf.int
            val version = buf.int
            buf.int // total length
            if (magic != 0x46546C67) throw IllegalStateException("ترويسة GLB غير صالحة (ليس ملف glTF ثنائي)")
            if (version != 2) warnings.add("إصدار glTF=$version؛ تم التحليل بتوافق الإصدار 2.")
            val chunkLen = buf.int
            val chunkType = buf.int
            if (chunkType != 0x4E4F534A || chunkLen <= 0 || 20 + chunkLen > bytes.size) {
                throw IllegalStateException("تعذّر العثور على مقطع JSON داخل ملف GLB")
            }
            String(bytes, 20, chunkLen, Charsets.UTF_8)
        } else {
            file.readText(Charsets.UTF_8)
        }

        val root = JSONObject(jsonText)
        val nodesArr = root.optJSONArray("nodes") ?: JSONArray()
        val meshesArr = root.optJSONArray("meshes") ?: JSONArray()
        val skinsArr = root.optJSONArray("skins") ?: JSONArray()
        val matsArr = root.optJSONArray("materials") ?: JSONArray()
        val animsArr = root.optJSONArray("animations") ?: JSONArray()
        val accessorsArr = root.optJSONArray("accessors") ?: JSONArray()

        // Build parent lookup from nodes[].children[]
        val parentOf = IntArray(nodesArr.length()) { -1 }
        for (i in 0 until nodesArr.length()) {
            val kids = nodesArr.optJSONObject(i)?.optJSONArray("children") ?: continue
            for (k in 0 until kids.length()) {
                val cIdx = kids.optInt(k, -1)
                if (cIdx in parentOf.indices) parentOf[cIdx] = i
            }
        }

        // Extract joints from first skin (or fallback to all named nodes)
        val jointIndices = LinkedHashSet<Int>()
        for (s in 0 until skinsArr.length()) {
            val ja = skinsArr.optJSONObject(s)?.optJSONArray("joints") ?: continue
            for (j in 0 until ja.length()) jointIndices.add(ja.optInt(j))
        }
        val bones = jointIndices.mapIndexed { localIdx, nodeIdx ->
            val bName = nodesArr.optJSONObject(nodeIdx)?.optString("name")?.ifBlank { "bone_$nodeIdx" } ?: "bone_$nodeIdx"
            val pNode = parentOf.getOrElse(nodeIdx) { -1 }
            val (role, conf) = classifyBoneName(bName, localIdx, jointIndices.size)
            RigBoneData(name = bName, parentIndex = if (pNode in jointIndices) jointIndices.indexOf(pNode) else -1, role = role, confidence = conf)
        }

        // Approximate bounding box from POSITION accessors
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
        var vertCount = 0
        for (m in 0 until meshesArr.length()) {
            val prims = meshesArr.optJSONObject(m)?.optJSONArray("primitives") ?: continue
            for (p in 0 until prims.length()) {
                val posIdx = prims.optJSONObject(p)?.optJSONObject("attributes")?.optInt("POSITION", -1) ?: -1
                if (posIdx in 0 until accessorsArr.length()) {
                    val acc = accessorsArr.optJSONObject(posIdx) ?: continue
                    vertCount += acc.optInt("count", 0)
                    val mn = acc.optJSONArray("min")
                    val mx = acc.optJSONArray("max")
                    if (mn != null && mx != null && mn.length() >= 3 && mx.length() >= 3) {
                        minX = minOf(minX, mn.optDouble(0).toFloat())
                        minY = minOf(minY, mn.optDouble(1).toFloat())
                        minZ = minOf(minZ, mn.optDouble(2).toFloat())
                        maxX = maxOf(maxX, mx.optDouble(0).toFloat())
                        maxY = maxOf(maxY, mx.optDouble(1).toFloat())
                        maxZ = maxOf(maxZ, mx.optDouble(2).toFloat())
                    }
                }
            }
        }
        val rawW = if (maxX > minX) (maxX - minX) else 1f
        val rawH = if (maxY > minY) (maxY - minY) else 1.8f
        val rawD = if (maxZ > minZ) (maxZ - minZ) else 1f
        val upAxis = if (rawD > rawH * 1.9f && rawH < 0.6f) "Z-UP" else "Y-UP"
        val unitHint = if (rawH <= 6f) "متر (m)" else "سنتيمتر (cm)"
        val rawBoundsCm = if (rawH <= 6f) Vec3Data(rawW * 100f, rawH * 100f, rawD * 100f) else Vec3Data(rawW, rawH, rawD)

        // Material classification & PBR calibration
        val matClasses = mutableListOf<MaterialClass>()
        var primaryColor = 0x7A2A2D
        for (i in 0 until matsArr.length()) {
            val mat = matsArr.optJSONObject(i) ?: continue
            val mName = mat.optString("name", "").lowercase()
            val pbr = mat.optJSONObject("pbrMetallicRoughness")
            val rough = pbr?.optDouble("roughnessFactor", 0.75)?.toFloat() ?: 0.75f
            val metal = pbr?.optDouble("metallicFactor", 0.05)?.toFloat() ?: 0.05f
            if (i == 0) {
                val baseFactor = pbr?.optJSONArray("baseColorFactor")
                if (baseFactor != null && baseFactor.length() >= 3) {
                    val r = (baseFactor.optDouble(0, 0.5) * 255).toInt().coerceIn(0, 255)
                    val g = (baseFactor.optDouble(1, 0.5) * 255).toInt().coerceIn(0, 255)
                    val b = (baseFactor.optDouble(2, 0.5) * 255).toInt().coerceIn(0, 255)
                    primaryColor = (r shl 16) or (g shl 8) or b
                }
            }
            matClasses.add(classifyMaterial(mName, rough, metal))
        }
        if (matClasses.isEmpty()) matClasses.add(MaterialClass.FABRIC_MATTE)

        // Archetype inference from bone roles + filename hints
        val roles = bones.map { it.role }.toSet()
        val lowerName = name.lowercase()
        val archetype = when {
            roles.count { it == SemanticBoneRole.FINGER_CHAIN } >= 2 || "hand" in lowerName || "يد" in lowerName -> EntityArchetype.GIANT_HAND_RIG
            SemanticBoneRole.WHEEL in roles || "car" in lowerName || "tank" in lowerName || "مركبة" in lowerName -> EntityArchetype.VEHICLE_RIG
            SemanticBoneRole.HIPS in roles || SemanticBoneRole.SPINE in roles || "soldier" in lowerName || "char" in lowerName || "جندي" in lowerName -> EntityArchetype.HUMANOID_RIG
            "building" in lowerName || "tower" in lowerName || "house" in lowerName || "مبنى" in lowerName -> EntityArchetype.BUILDING_BLOCK
            else -> EntityArchetype.CUSTOM_IMPORTED
        }

        val targetH = when (archetype) {
            EntityArchetype.HUMANOID_RIG -> 10f
            EntityArchetype.GIANT_HAND_RIG -> 14f
            EntityArchetype.VEHICLE_RIG -> 9f
            EntityArchetype.BUILDING_BLOCK -> 28f
            else -> 12f
        }
        val autoScale = (targetH / max(rawBoundsCm.y, 0.01f)).coerceIn(0.01f, 50f)
        val hasCloth = roles.any { it == SemanticBoneRole.CLOTH_CHAIN || it == SemanticBoneRole.HAIR_CHAIN }
        val rigComp = RigComponent(
            hasSkeleton = bones.isNotEmpty(),
            boneCount = bones.size,
            bones = bones,
            detectedScaleFactor = autoScale,
            upAxisSource = upAxis,
            targetHeightCm = targetH,
        )
        val caps = CapabilityRegistry.inferForAsset(archetype, rigComp, hasCloth)
        val conf = if (bones.isNotEmpty()) {
            (bones.count { it.role != SemanticBoneRole.UNKNOWN }.toFloat() / bones.size.coerceAtLeast(1)).coerceIn(0.45f, 0.99f)
        } else 0.70f

        if (bones.isEmpty() && archetype == EntityArchetype.HUMANOID_RIG) {
            warnings.add("لم يُعثر على هيكل Skin؛ سيتم تحريك الأصل بالحركة الإجرائية.")
        }
        if (upAxis == "Z-UP") {
            warnings.add("تم رصد محور Z-UP؛ يُنصح بالتدوير تلقائياً إلى Y-UP.")
        }

        return ImportedAssetProfile(
            id = id, fileName = name, format = if (isBinaryGlb) "GLB" else "GLTF",
            fileSizeBytes = file.length(), detectedArchetype = archetype, confidence01 = conf,
            meshCount = meshesArr.length(), nodeCount = nodesArr.length(),
            vertexCountApprox = vertCount, animationClipCount = animsArr.length(),
            materialCount = matsArr.length(), detectedMaterialClasses = matClasses.distinct(),
            rig = rigComp, rawBoundsCm = rawBoundsCm, sourceUnitHint = unitHint,
            autoScaleToTarget = autoScale, targetHeightCm = targetH,
            inferredCapabilities = caps, hasClothChain = hasCloth, primaryColorRgb = primaryColor,
            warnings = warnings, storedFilePath = file.absolutePath,
        )
    }

    private fun analyzeObj(id: String, name: String, file: File): ImportedAssetProfile {
        var verts = 0; var groups = 0
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
        file.forEachLine { line ->
            val t = line.trim()
            if (t.startsWith("v ")) {
                val p = t.split(Regex("\\s+"))
                if (p.size >= 4) {
                    val x = p[1].toFloatOrNull() ?: return@forEachLine
                    val y = p[2].toFloatOrNull() ?: return@forEachLine
                    val z = p[3].toFloatOrNull() ?: return@forEachLine
                    verts++
                    minX = minOf(minX, x); minY = minOf(minY, y); minZ = minOf(minZ, z)
                    maxX = maxOf(maxX, x); maxY = maxOf(maxY, y); maxZ = maxOf(maxZ, z)
                }
            } else if (t.startsWith("g ") || t.startsWith("o ")) {
                groups++
            }
        }
        val rawW = if (maxX > minX) maxX - minX else 1f
        val rawH = if (maxY > minY) maxY - minY else 1f
        val rawD = if (maxZ > minZ) maxZ - minZ else 1f
        val unitHint = if (rawH <= 6f) "متر (m)" else "سنتيمتر (cm)"
        val rawCm = if (rawH <= 6f) Vec3Data(rawW * 100f, rawH * 100f, rawD * 100f) else Vec3Data(rawW, rawH, rawD)
        val arch = when {
            "car" in name.lowercase() || "tank" in name.lowercase() -> EntityArchetype.VEHICLE_RIG
            "house" in name.lowercase() || "building" in name.lowercase() -> EntityArchetype.BUILDING_BLOCK
            else -> EntityArchetype.CUSTOM_IMPORTED
        }
        val targetH = if (arch == EntityArchetype.BUILDING_BLOCK) 24f else 10f
        val autoScale = (targetH / max(rawCm.y, 0.01f)).coerceIn(0.01f, 50f)
        val rig = RigComponent(hasSkeleton = false, boneCount = 0, detectedScaleFactor = autoScale, targetHeightCm = targetH)
        return ImportedAssetProfile(
            id = id, fileName = name, format = "OBJ", fileSizeBytes = file.length(),
            detectedArchetype = arch, confidence01 = 0.72f, meshCount = groups.coerceAtLeast(1),
            nodeCount = groups.coerceAtLeast(1), vertexCountApprox = verts, animationClipCount = 0,
            materialCount = 1, detectedMaterialClasses = listOf(MaterialClass.PLASTIC_DAMPENED),
            rig = rig, rawBoundsCm = rawCm, sourceUnitHint = unitHint, autoScaleToTarget = autoScale,
            targetHeightCm = targetH, inferredCapabilities = setOf(CapabilityType.INTERACT),
            hasClothChain = false, primaryColorRgb = 0x64748B,
            warnings = listOf("ملف OBJ لا يضم هيكلاً عظمياً؛ تمت معايرة الحجم والخامات تلقائياً."),
            storedFilePath = file.absolutePath,
        )
    }

    private fun classifyBoneName(raw: String, idx: Int, total: Int): Pair<SemanticBoneRole, Float> {
        val n = raw.lowercase()
        val isLeft = n.contains("left") || n.contains("_l") || n.endsWith(".l") || n.contains("أيسر") || n.contains("يسرى")
        val isRight = n.contains("right") || n.contains("_r") || n.endsWith(".r") || n.contains("أيمن") || n.contains("يمنى")
        return when {
            "finger" in n || "thumb" in n || "index" in n || "middle" in n || "ring" in n || "pinky" in n || "إصبع" in n -> SemanticBoneRole.FINGER_CHAIN to 0.94f
            "cloak" in n || "cape" in n || "cloth" in n || "skirt" in n || "scarf" in n || "عباءة" in n -> SemanticBoneRole.CLOTH_CHAIN to 0.95f
            "hair" in n || "ponytail" in n || "شعر" in n -> SemanticBoneRole.HAIR_CHAIN to 0.92f
            "wheel" in n || "tire" in n || "عجلة" in n -> SemanticBoneRole.WHEEL to 0.96f
            "weapon" in n || "prop" in n || "socket" in n -> SemanticBoneRole.PROP_SOCKET to 0.90f
            "hip" in n || "pelvis" in n || "حوض" in n -> SemanticBoneRole.HIPS to 0.97f
            "root" in n || "armature" in n || "جذر" in n -> SemanticBoneRole.ROOT to 0.96f
            "chest" in n || "upperchest" in n || "صدر" in n -> SemanticBoneRole.CHEST to 0.94f
            "spine" in n || "torso" in n || "فقري" in n -> SemanticBoneRole.SPINE to 0.95f
            "neck" in n || "عنق" in n -> SemanticBoneRole.NECK to 0.95f
            "head" in n || "رأس" in n -> SemanticBoneRole.HEAD to 0.97f
            "shoulder" in n || "clavicle" in n || "كتف" in n -> (if (isRight) SemanticBoneRole.SHOULDER_R else SemanticBoneRole.SHOULDER_L) to 0.90f
            "forearm" in n || "lowerarm" in n || "elbow" in n -> (if (isRight) SemanticBoneRole.FOREARM_R else SemanticBoneRole.FOREARM_L) to 0.92f
            "hand" in n || "wrist" in n || "يد" in n -> (if (isRight) SemanticBoneRole.HAND_R else SemanticBoneRole.HAND_L) to 0.92f
            "arm" in n || "upperarm" in n -> (if (isRight) SemanticBoneRole.UPPER_ARM_R else SemanticBoneRole.UPPER_ARM_L) to 0.90f
            "thigh" in n || "upleg" in n || "فخذ" in n -> (if (isRight) SemanticBoneRole.THIGH_R else SemanticBoneRole.THIGH_L) to 0.93f
            "shin" in n || "calf" in n || "knee" in n || "leg" in n -> (if (isRight) SemanticBoneRole.SHIN_R else SemanticBoneRole.SHIN_L) to 0.90f
            "foot" in n || "ankle" in n || "toe" in n || "قدم" in n -> (if (isRight) SemanticBoneRole.FOOT_R else SemanticBoneRole.FOOT_L) to 0.92f
            idx == 0 && total > 3 -> SemanticBoneRole.ROOT to 0.55f // topological fallback
            else -> SemanticBoneRole.UNKNOWN to 0.35f
        }
    }

    private fun classifyMaterial(name: String, roughness: Float, metallic: Float): MaterialClass = when {
        "skin" in name || "face" in name || "hand" in name || "بشرة" in name -> MaterialClass.SKIN_WARM
        "glass" in name || "window" in name || "زجاج" in name -> MaterialClass.GLASS_TINT
        "wood" in name || "plank" in name || "خشب" in name -> MaterialClass.WOOD_NATURAL
        "rubber" in name || "tire" in name || "مطاط" in name -> MaterialClass.RUBBER_DARK
        metallic >= 0.55f || "metal" in name || "steel" in name || "iron" in name || "معدن" in name -> MaterialClass.METAL_BRUSHED
        "cloth" in name || "fabric" in name || "uniform" in name || "cape" in name || "قماش" in name -> MaterialClass.FABRIC_MATTE
        "concrete" in name || "wall" in name || "brick" in name || "stone" in name -> MaterialClass.CONCRETE_MATTE
        roughness >= 0.72f -> MaterialClass.FABRIC_MATTE
        else -> MaterialClass.PLASTIC_DAMPENED
    }

    private fun resolveFileName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0) ?: "imported_asset.glb"
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "imported_asset.glb"
    }

    private fun saveProfiles(list: List<ImportedAssetProfile>) {
        val arr = JSONArray()
        list.forEach { arr.put(encodeProfile(it)) }
        runCatching { profilesFile.writeText(arr.toString(2)) }
    }

    private fun encodeProfile(p: ImportedAssetProfile): JSONObject = JSONObject().apply {
        put("id", p.id); put("fileName", p.fileName); put("format", p.format)
        put("fileSizeBytes", p.fileSizeBytes); put("detectedArchetype", p.detectedArchetype.name)
        put("confidence01", p.confidence01); put("meshCount", p.meshCount)
        put("nodeCount", p.nodeCount); put("vertexCountApprox", p.vertexCountApprox)
        put("animationClipCount", p.animationClipCount); put("materialCount", p.materialCount)
        put("detectedMaterialClasses", JSONArray(p.detectedMaterialClasses.map { it.name }))
        put("rawBoundsCm", JSONObject().put("x", p.rawBoundsCm.x).put("y", p.rawBoundsCm.y).put("z", p.rawBoundsCm.z))
        put("sourceUnitHint", p.sourceUnitHint); put("autoScaleToTarget", p.autoScaleToTarget)
        put("targetHeightCm", p.targetHeightCm)
        put("inferredCapabilities", JSONArray(p.inferredCapabilities.map { it.name }))
        put("hasClothChain", p.hasClothChain); put("primaryColorRgb", p.primaryColorRgb)
        put("warnings", JSONArray(p.warnings)); put("storedFilePath", p.storedFilePath)
        put("boneCount", p.rig.boneCount)
        put("bones", JSONArray().apply {
            p.rig.bones.forEach { b ->
                put(JSONObject().put("name", b.name).put("parent", b.parentIndex).put("role", b.role.name).put("conf", b.confidence))
            }
        })
    }

    private fun decodeProfile(j: JSONObject?): ImportedAssetProfile? {
        if (j == null) return null
        val mc = j.optJSONArray("detectedMaterialClasses") ?: JSONArray()
        val ic = j.optJSONArray("inferredCapabilities") ?: JSONArray()
        val wa = j.optJSONArray("warnings") ?: JSONArray()
        val ba = j.optJSONArray("bones") ?: JSONArray()
        val rb = j.optJSONObject("rawBoundsCm") ?: JSONObject()
        val bones = (0 until ba.length()).mapNotNull { i ->
            val bj = ba.optJSONObject(i) ?: return@mapNotNull null
            RigBoneData(
                bj.optString("name", "bone_$i"), bj.optInt("parent", -1),
                runCatching { SemanticBoneRole.valueOf(bj.optString("role")) }.getOrDefault(SemanticBoneRole.UNKNOWN),
                bj.optDouble("conf", 0.5).toFloat(),
            )
        }
        return ImportedAssetProfile(
            id = j.optString("id"), fileName = j.optString("fileName"), format = j.optString("format", "GLB"),
            fileSizeBytes = j.optLong("fileSizeBytes"),
            detectedArchetype = runCatching { EntityArchetype.valueOf(j.optString("detectedArchetype")) }.getOrDefault(EntityArchetype.CUSTOM_IMPORTED),
            confidence01 = j.optDouble("confidence01", 0.7).toFloat(),
            meshCount = j.optInt("meshCount"), nodeCount = j.optInt("nodeCount"),
            vertexCountApprox = j.optInt("vertexCountApprox"), animationClipCount = j.optInt("animationClipCount"),
            materialCount = j.optInt("materialCount"),
            detectedMaterialClasses = (0 until mc.length()).mapNotNull { runCatching { MaterialClass.valueOf(mc.optString(it)) }.getOrNull() },
            rig = RigComponent(bones.isNotEmpty(), j.optInt("boneCount", bones.size), bones, j.optDouble("autoScaleToTarget", 1.0).toFloat(), "Y-UP", j.optDouble("targetHeightCm", 10.0).toFloat()),
            rawBoundsCm = Vec3Data(rb.optDouble("x", 10.0).toFloat(), rb.optDouble("y", 10.0).toFloat(), rb.optDouble("z", 10.0).toFloat()),
            sourceUnitHint = j.optString("sourceUnitHint", "cm"),
            autoScaleToTarget = j.optDouble("autoScaleToTarget", 1.0).toFloat(),
            targetHeightCm = j.optDouble("targetHeightCm", 10.0).toFloat(),
            inferredCapabilities = (0 until ic.length()).mapNotNull { runCatching { CapabilityType.valueOf(ic.optString(it)) }.getOrNull() }.toSet(),
            hasClothChain = j.optBoolean("hasClothChain", false),
            primaryColorRgb = j.optInt("primaryColorRgb", 0x7A2A2D),
            warnings = (0 until wa.length()).map { wa.optString(it) },
            storedFilePath = j.optString("storedFilePath"),
        )
    }
}
