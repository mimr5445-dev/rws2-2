package com.aistudio.rakanstudio.engine

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Smart Prefabs library pre-seeded with BOTH confirmed starter families:
 * 1) General World: Mini City District, Armored Vehicle, Soldiers Squad, Giant Articulated Hand
 * 2) THE LAST SOLDIER: Giant Bedroom Shell, Toy Storage Box, Red Soldier (10 cm), Injured Blue Soldier (10 cm)
 * Supports saving any entity subtree as a reusable JSON prefab, cloning with fresh UUIDs, and import/export.
 */
class SmartPrefabLibrary(private val context: Context) {

    private val storageDir = File(context.filesDir, "universal_engine").apply { mkdirs() }
    private val customPrefabsFile = File(storageDir, "custom_prefabs.json")

    val builtInPrefabs: List<SmartPrefab> by lazy { buildStarterPrefabs() }

    fun loadAllPrefabs(): List<SmartPrefab> = builtInPrefabs + loadCustomPrefabs()

    fun loadCustomPrefabs(): List<SmartPrefab> {
        if (!customPrefabsFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(customPrefabsFile.readText())
            (0 until arr.length()).mapNotNull { idx -> EngineJsonCodec.decodePrefab(arr.optJSONObject(idx)) }
        }.getOrDefault(emptyList())
    }

    fun saveCustomPrefab(prefab: SmartPrefab) {
        val current = loadCustomPrefabs().filterNot { it.id == prefab.id } + prefab.copy(isBuiltIn = false)
        writeCustomList(current)
    }

    fun deleteCustomPrefab(prefabId: String) {
        writeCustomList(loadCustomPrefabs().filterNot { it.id == prefabId })
    }

    private fun writeCustomList(list: List<SmartPrefab>) {
        val arr = JSONArray()
        for (p in list) arr.put(EngineJsonCodec.encodePrefab(p))
        runCatching { customPrefabsFile.writeText(arr.toString(2)) }
    }

    /** Instantiates a Smart Prefab subtree with fresh UUIDs anchored under [parentId] at [offset]. */
    fun instantiate(
        prefab: SmartPrefab,
        parentId: String? = null,
        offset: Vec3Data = Vec3Data(),
    ): List<EntityNode> {
        val idMap = HashMap<String, String>(prefab.rootNodes.size)
        for (n in prefab.rootNodes) idMap[n.id] = "ent_${UUID.randomUUID().toString().take(8)}"

        return prefab.rootNodes.map { src ->
            val newId = idMap[src.id]!!
            val isSubtreeRoot = src.parentId == null || src.parentId !in idMap
            val newParent = if (isSubtreeRoot) parentId else idMap[src.parentId]
            val pos = if (isSubtreeRoot) {
                Vec3Data(
                    src.transform.position.x + offset.x,
                    src.transform.position.y + offset.y,
                    src.transform.position.z + offset.z,
                )
            } else src.transform.position
            val autoCaps = CapabilityRegistry.inferCapabilities(src)
            src.copy(
                id = newId,
                parentId = newParent,
                transform = src.transform.copy(position = pos),
                capabilities = src.capabilities.ifEmpty { autoCaps },
                autoCapabilities = autoCaps,
            )
        }
    }

    /** Exports full library (built-in + custom) to portable JSON text. */
    fun exportLibraryJson(): String {
        val root = JSONObject()
        root.put("schema", "rakan.prefab.library")
        root.put("version", 1)
        val arr = JSONArray()
        loadAllPrefabs().forEach { arr.put(EngineJsonCodec.encodePrefab(it)) }
        root.put("prefabs", arr)
        return root.toString(2)
    }

    /** Imports a single prefab JSON or library JSON and persists it as custom. */
    fun importPrefabsFromJson(jsonText: String): Int {
        val obj = JSONObject(jsonText)
        var count = 0
        if (obj.has("prefabs")) {
            val arr = obj.getJSONArray("prefabs")
            for (i in 0 until arr.length()) {
                val p = EngineJsonCodec.decodePrefab(arr.optJSONObject(i)) ?: continue
                saveCustomPrefab(p.copy(id = "pf_${UUID.randomUUID().toString().take(8)}", isBuiltIn = false))
                count++
            }
        } else {
            val p = EngineJsonCodec.decodePrefab(obj)
            if (p != null) {
                saveCustomPrefab(p.copy(id = "pf_${UUID.randomUUID().toString().take(8)}", isBuiltIn = false))
                count++
            }
        }
        return count
    }

    private fun buildStarterPrefabs(): List<SmartPrefab> = listOf(
        // === FAMILY 1: GENERAL WORLD ===
        SmartPrefab(
            id = "pf_city_district",
            name = "حي مدينة مصغّرة",
            categoryAr = "عالم ومدن",
            descriptionAr = "مجموعة هرمية تضم برجاً ومبنيين وشارعاً وإنارة ليلية جاهزة للاستنساخ.",
            isBuiltIn = true,
            accentHex = 0xFF22D3EE,
            rootNodes = listOf(
                EntityNode(
                    id = "city_root", name = "حي المدينة",
                    tags = listOf("مدينة", "هرمي"),
                    render = RenderComponent(EntityArchetype.GROUP_EMPTY, sizeCm = Vec3Data(60f, 36f, 50f), baseColorRgb = 0x475569),
                    material = MaterialComponent(MaterialClass.CONCRETE_MATTE),
                ),
                EntityNode(
                    id = "bldg_main", name = "البرج المركزي", parentId = "city_root",
                    transform = TransformComponent(position = Vec3Data(-10f, 18f, -6f)),
                    render = RenderComponent(EntityArchetype.BUILDING_BLOCK, sizeCm = Vec3Data(18f, 36f, 18f), baseColorRgb = 0x3D4652, accentColorRgb = 0xF59E0B),
                    material = MaterialComponent(MaterialClass.CONCRETE_MATTE, 0.92f, 0.0f, 0.06f),
                    physics = PhysicsComponent(enabled = true, massKg = 24f, gravityEnabled = false, groundLock = true, boundsHalfCm = Vec3Data(9f, 18f, 9f)),
                ),
                EntityNode(
                    id = "bldg_east", name = "مبنى سكني شرقي", parentId = "city_root",
                    transform = TransformComponent(position = Vec3Data(14f, 11f, -4f)),
                    render = RenderComponent(EntityArchetype.BUILDING_BLOCK, sizeCm = Vec3Data(15f, 22f, 14f), baseColorRgb = 0x525866, accentColorRgb = 0xCBD5E1),
                    material = MaterialComponent(MaterialClass.CONCRETE_MATTE, 0.94f, 0.0f, 0.05f),
                    physics = PhysicsComponent(enabled = true, massKg = 14f, gravityEnabled = false, groundLock = true, boundsHalfCm = Vec3Data(7.5f, 11f, 7f)),
                ),
                EntityNode(
                    id = "street_lamp", name = "عمود إنارة", parentId = "city_root",
                    transform = TransformComponent(position = Vec3Data(4f, 8f, 12f)),
                    render = RenderComponent(EntityArchetype.PROP_PRIMITIVE, PrimitiveShape.CYLINDER, Vec3Data(1.6f, 16f, 1.6f), baseColorRgb = 0x22272F),
                    material = MaterialComponent(MaterialClass.METAL_BRUSHED, 0.35f, 0.85f, 0.52f),
                    light = LightComponent(enabled = true, colorRgb = 0xFFD98E, intensity = 0.75f, rangeCm = 55f),
                ),
            ),
        ),
        SmartPrefab(
            id = "pf_armored_vehicle",
            name = "مركبة مدرّعة",
            categoryAr = "مركبات وآليات",
            descriptionAr = "هيكل مركبة مع برج دوار وعجلات بقدرة القيادة والتفاعل الفيزيائي.",
            isBuiltIn = true,
            accentHex = 0xFFF59E0B,
            rootNodes = listOf(
                EntityNode(
                    id = "veh_root", name = "مركبة تكتيكية",
                    tags = listOf("مركبة", "قيادة"),
                    transform = TransformComponent(position = Vec3Data(0f, 3.6f, 0f)),
                    render = RenderComponent(EntityArchetype.VEHICLE_RIG, sizeCm = Vec3Data(14f, 7.2f, 22f), baseColorRgb = 0x4A5442, accentColorRgb = 0x282E26),
                    material = MaterialComponent(MaterialClass.METAL_BRUSHED, 0.52f, 0.55f, 0.32f),
                    physics = PhysicsComponent(enabled = true, massKg = 2.4f, gravityEnabled = true, groundLock = true, boundsHalfCm = Vec3Data(7f, 3.6f, 11f)),
                    rig = RigComponent(
                        hasSkeleton = true, boneCount = 5,
                        bones = listOf(
                            RigBoneData("chassis", -1, SemanticBoneRole.ROOT, 1f),
                            RigBoneData("wheel_fl", 0, SemanticBoneRole.WHEEL, 0.98f),
                            RigBoneData("wheel_fr", 0, SemanticBoneRole.WHEEL, 0.98f),
                            RigBoneData("wheel_bl", 0, SemanticBoneRole.WHEEL, 0.98f),
                            RigBoneData("wheel_br", 0, SemanticBoneRole.WHEEL, 0.98f),
                        ),
                        targetHeightCm = 7.2f,
                    ),
                    behavior = BehaviorComponent(mode = BehaviorMode.DRIVE),
                    capabilities = setOf(CapabilityType.DRIVE, CapabilityType.INTERACT),
                    autoCapabilities = setOf(CapabilityType.DRIVE, CapabilityType.INTERACT),
                ),
            ),
        ),
        SmartPrefab(
            id = "pf_soldiers_squad",
            name = "فصيل جنود (3 مقاتلين)",
            categoryAr = "شخصيات وتشكيلات",
            descriptionAr = "مجموعة هرمية تضم قائداً ورامياً ومسعفاً بهياكل عظمية كاملة ونوابض عباءة.",
            isBuiltIn = true,
            accentHex = 0xFFEF4444,
            rootNodes = listOf(
                EntityNode(
                    id = "sq_root", name = "فصيل القوة الحمراء",
                    tags = listOf("فصيل", "قتال"),
                    render = RenderComponent(EntityArchetype.GROUP_EMPTY, sizeCm = Vec3Data(24f, 10f, 14f), baseColorRgb = 0x7A2A2D),
                ),
                makeSoldierNode("sq_cap", "قائد الفصيل", "sq_root", Vec3Data(0f, 0f, 0f), 0x7A2A2D, 0xA83A3E, true, false, BehaviorMode.COMBAT),
                makeSoldierNode("sq_r1", "رامي جناح أيسر", "sq_root", Vec3Data(-8.5f, 0f, 4f), 0x6F2629, 0x3A2D28, false, false, BehaviorMode.WALK),
                makeSoldierNode("sq_m1", "مسعف الفصيل", "sq_root", Vec3Data(8.5f, 0f, 4f), 0x732B2E, 0xCBD5E1, false, false, BehaviorMode.IDLE),
            ),
        ),
        SmartPrefab(
            id = "pf_giant_hand",
            name = "يد بشرية عملاقة مفصلية",
            categoryAr = "شخصيات وأطراف",
            descriptionAr = "طرف مفصلي واقعي مع رسغ وإبهام وأربع أصابع بقدرة الإمساك والالتقاط.",
            isBuiltIn = true,
            accentHex = 0xFFA855F7,
            rootNodes = listOf(
                EntityNode(
                    id = "hand_root", name = "يد عملاقة مفصلية",
                    tags = listOf("يد", "التقاط"),
                    transform = TransformComponent(position = Vec3Data(0f, 14f, 0f)),
                    render = RenderComponent(EntityArchetype.GIANT_HAND_RIG, sizeCm = Vec3Data(13.5f, 10f, 18f), baseColorRgb = 0xD8AB8C, accentColorRgb = 0x3D4C5E),
                    material = MaterialComponent(MaterialClass.SKIN_WARM, 0.62f, 0.0f, 0.14f),
                    physics = PhysicsComponent(enabled = true, massKg = 0.8f, gravityEnabled = false, groundLock = false, boundsHalfCm = Vec3Data(7f, 5f, 9f)),
                    rig = RigComponent(
                        hasSkeleton = true, boneCount = 6,
                        bones = listOf(
                            RigBoneData("wrist", -1, SemanticBoneRole.ROOT, 1f),
                            RigBoneData("thumb", 0, SemanticBoneRole.FINGER_CHAIN, 0.96f),
                            RigBoneData("index", 0, SemanticBoneRole.FINGER_CHAIN, 0.96f),
                            RigBoneData("middle", 0, SemanticBoneRole.FINGER_CHAIN, 0.96f),
                            RigBoneData("ring", 0, SemanticBoneRole.FINGER_CHAIN, 0.95f),
                            RigBoneData("pinky", 0, SemanticBoneRole.FINGER_CHAIN, 0.94f),
                        ),
                        targetHeightCm = 14f,
                    ),
                    behavior = BehaviorComponent(mode = BehaviorMode.GRIP_HAND, filmBindingRole = "GIANT_HAND"),
                    capabilities = setOf(CapabilityType.GRIP_HAND, CapabilityType.INTERACT, CapabilityType.USE_TOOL),
                    autoCapabilities = setOf(CapabilityType.GRIP_HAND, CapabilityType.INTERACT, CapabilityType.USE_TOOL),
                ),
            ),
        ),

        // === FAMILY 2: THE LAST SOLDIER / BEDROOM ===
        SmartPrefab(
            id = "pf_bedroom_shell",
            name = "غرفة النوم العملاقة",
            categoryAr = "فيلم آخر جندي",
            descriptionAr = "بيئة الغرفة بمقياس السنتيمتر (400×500×280) مع سرير وسجادة ومكتب ونافذة.",
            isBuiltIn = true,
            accentHex = 0xFF64748B,
            rootNodes = listOf(
                EntityNode(
                    id = "room_root", name = "غرفة النوم العملاقة",
                    tags = listOf("بيئة", "آخر جندي"),
                    render = RenderComponent(EntityArchetype.ROOM_SHELL, sizeCm = Vec3Data(160f, 90f, 160f), baseColorRgb = 0x4E4741, accentColorRgb = 0x3F2E22),
                    material = MaterialComponent(MaterialClass.WOOD_NATURAL, 0.80f, 0.0f, 0.12f),
                ),
            ),
        ),
        SmartPrefab(
            id = "pf_toy_box",
            name = "صندوق ألعاب الطفل",
            categoryAr = "فيلم آخر جندي",
            descriptionAr = "صندوق خشبي مفتوح يضم مكعبات وألعاباً مصغّرة ومصة عرض دافئة.",
            isBuiltIn = true,
            accentHex = 0xFF10B981,
            rootNodes = listOf(
                EntityNode(
                    id = "toybox_root", name = "صندوق الألعاب",
                    tags = listOf("كشف", "آخر جندي"),
                    transform = TransformComponent(position = Vec3Data(22f, 0f, 14f)),
                    render = RenderComponent(EntityArchetype.TOY_BOX_ASSEMBLY, sizeCm = Vec3Data(38f, 14f, 30f), baseColorRgb = 0xC89F72, accentColorRgb = 0xD9534F),
                    material = MaterialComponent(MaterialClass.WOOD_NATURAL, 0.78f, 0.0f, 0.10f),
                    physics = PhysicsComponent(enabled = true, massKg = 4f, gravityEnabled = false, groundLock = true, boundsHalfCm = Vec3Data(19f, 7f, 15f)),
                ),
            ),
        ),
        SmartPrefab(
            id = "pf_hero_red_soldier",
            name = "الجندي الأحمر (10 سم)",
            categoryAr = "فيلم آخر جندي",
            descriptionAr = "البطل الأول بخامة قماش مطفأة وهيكل عظمي مفصلي كامل وقدرات قتال وتفاعل.",
            isBuiltIn = true,
            accentHex = 0xFFF43F5E,
            rootNodes = listOf(
                makeSoldierNode("hero_red_pf", "الجندي الأحمر", null, Vec3Data(-6f, 0f, 0f), 0x7A2A2D, 0xA83A3E, true, false, BehaviorMode.INTERACT, "RED_SOLDIER"),
            ),
        ),
        SmartPrefab(
            id = "pf_hero_blue_soldier",
            name = "الجندي الأزرق المصاب (10 سم)",
            categoryAr = "فيلم آخر جندي",
            descriptionAr = "البطل الثاني بخامة قماش زرقاء داكنة وتعبير إصابة غير دموي وقدرة تفاعل إنساني.",
            isBuiltIn = true,
            accentHex = 0xFF3B82F6,
            rootNodes = listOf(
                makeSoldierNode("hero_blue_pf", "الجندي الأزرق المصاب", null, Vec3Data(6f, 0f, 0f), 0x263E59, 0x4A7298, false, true, BehaviorMode.EXPRESS, "BLUE_SOLDIER"),
            ),
        ),
    )

    private fun makeSoldierNode(
        id: String, name: String, parentId: String?, pos: Vec3Data,
        uniformRgb: Int, accentRgb: Int, hasCloth: Boolean, injured: Boolean,
        mode: BehaviorMode, bindingRole: String? = null,
    ): EntityNode {
        val bones = mutableListOf(
            RigBoneData("hips", -1, SemanticBoneRole.HIPS, 1f),
            RigBoneData("spine", 0, SemanticBoneRole.SPINE, 1f),
            RigBoneData("head", 1, SemanticBoneRole.HEAD, 1f),
            RigBoneData("arm_l", 1, SemanticBoneRole.UPPER_ARM_L, 0.98f),
            RigBoneData("arm_r", 1, SemanticBoneRole.UPPER_ARM_R, 0.98f),
            RigBoneData("leg_l", 0, SemanticBoneRole.THIGH_L, 0.98f),
            RigBoneData("leg_r", 0, SemanticBoneRole.THIGH_R, 0.98f),
        )
        if (hasCloth) bones.add(RigBoneData("cloak_0", 1, SemanticBoneRole.CLOTH_CHAIN, 0.95f))
        val caps = mutableSetOf(
            CapabilityType.WALK, CapabilityType.RUN, CapabilityType.JUMP,
            CapabilityType.SPEAK, CapabilityType.USE_TOOL, CapabilityType.INTERACT,
            CapabilityType.COMBAT, CapabilityType.EXPRESS,
        )
        if (hasCloth) caps.add(CapabilityType.CLOTH_SIM)
        return EntityNode(
            id = id, name = name, parentId = parentId,
            tags = buildList {
                add("شخصية")
                add("10سم")
                if (injured) add("مصاب")
            },
            transform = TransformComponent(position = pos),
            render = RenderComponent(EntityArchetype.HUMANOID_RIG, sizeCm = Vec3Data(3.4f, 10f, 2.2f), baseColorRgb = uniformRgb, accentColorRgb = accentRgb),
            material = MaterialComponent(MaterialClass.FABRIC_MATTE, 0.90f, 0.02f, 0.07f),
            physics = PhysicsComponent(enabled = true, massKg = 0.08f, gravityEnabled = true, groundLock = true, boundsHalfCm = Vec3Data(1.8f, 5f, 1.4f)),
            rig = RigComponent(hasSkeleton = true, boneCount = bones.size, bones = bones, targetHeightCm = 10f),
            springChain = if (hasCloth) SpringChainComponent(enabled = true, chainName = "cloak_chain", segments = 4) else null,
            behavior = BehaviorComponent(mode = mode, filmBindingRole = bindingRole),
            capabilities = caps,
            autoCapabilities = caps,
        )
    }
}
