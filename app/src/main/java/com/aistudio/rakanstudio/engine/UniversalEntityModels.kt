package com.aistudio.rakanstudio.engine

/**
 * Core data models for Rakan Studio's Open Universal Engine (ECS):
 * - Open Entities (no hardcoded fixed character/vehicle lists)
 * - Composable Components (Transform, RenderMesh, Rig, Physics, MaterialPBR, SpringChain, Behavior, Light)
 * - Capability Registry entries (auto-inferred & editable)
 * - Smart Prefabs (nested reusable subtrees)
 * - Open Asset Import diagnostics (GLB / GLTF / OBJ)
 */

enum class EntityArchetype(val labelAr: String) {
    GROUP_EMPTY("مجموعة / حاوية"),
    HUMANOID_RIG("شخصية عظمية"),
    GIANT_HAND_RIG("يد بشرية مفصلية"),
    VEHICLE_RIG("مركبة / آلية"),
    BUILDING_BLOCK("مبنى / هيكل معماري"),
    ROOM_SHELL("بيئة غرفة نوم"),
    TOY_BOX_ASSEMBLY("صندوق ألعاب"),
    PROP_PRIMITIVE("عنصر / غرض"),
    CUSTOM_IMPORTED("أصل ثلاثي مستورد"),
}

enum class PrimitiveShape(val labelAr: String) {
    CUBE("مكعب"),
    SPHERE("كرة"),
    CYLINDER("أسطوانة"),
}

enum class MaterialClass(
    val labelAr: String,
    val defaultRoughness: Float,
    val defaultMetallic: Float,
    val defaultSpec: Float,
) {
    FABRIC_MATTE("قماش مطفأ", 0.90f, 0.02f, 0.07f),
    SKIN_WARM("بشرة دافئة", 0.62f, 0.0f, 0.14f),
    WOOD_NATURAL("خشب طبيعي", 0.78f, 0.0f, 0.12f),
    METAL_BRUSHED("معدن مصقول", 0.34f, 0.85f, 0.55f),
    PLASTIC_DAMPENED("بلاستيك مطفأ سينمائي", 0.72f, 0.04f, 0.16f),
    CONCRETE_MATTE("خرسانة / جدران", 0.94f, 0.0f, 0.04f),
    GLASS_TINT("زجاج", 0.10f, 0.05f, 0.78f),
    RUBBER_DARK("مطاط", 0.86f, 0.0f, 0.10f),
}

enum class SemanticBoneRole(val labelAr: String) {
    ROOT("الجذر"),
    HIPS("الحوض"),
    SPINE("العمود الفقري"),
    CHEST("الصدر"),
    NECK("العنق"),
    HEAD("الرأس"),
    SHOULDER_L("كتف أيسر"),
    UPPER_ARM_L("عضد أيسر"),
    FOREARM_L("ساعد أيسر"),
    HAND_L("يد يسرى"),
    SHOULDER_R("كتف أيمن"),
    UPPER_ARM_R("عضد أيمن"),
    FOREARM_R("ساعد أيمن"),
    HAND_R("يد يمنى"),
    THIGH_L("فخذ أيسر"),
    SHIN_L("ساق يسرى"),
    FOOT_L("قدم يسرى"),
    THIGH_R("فخذ أيمن"),
    SHIN_R("ساق يمنى"),
    FOOT_R("قدم يمنى"),
    FINGER_CHAIN("مفصل إصبع"),
    CLOTH_CHAIN("سلسلة قماش/عباءة"),
    HAIR_CHAIN("سلسلة شعر"),
    WHEEL("عجلة/محور دوران"),
    PROP_SOCKET("نقطة تثبيت أداة"),
    UNKNOWN("مفصل عام"),
}

enum class CapabilityType(
    val labelAr: String,
    val descriptionAr: String,
    val previewActionLabelAr: String,
) {
    WALK("المشي", "تحريك الأرجل والجذع بالتوازن فوق الأسطح.", "مشي"),
    RUN("الركض", "إيقاع سريع مع ميلان الجذع وارتداد ثانوي.", "ركض"),
    JUMP("القفز", "انطلاق وهبوط مع امتصاص صدمة وارتداد.", "قفز"),
    SPEAK("الكلام", "إيماءات رأس وتنفس وحركة يدين مصاحبة للحديث.", "كلام"),
    USE_TOOL("استخدام الأدوات", "ربط وحمل أداة أو سلاح في مقبس اليد.", "أداة"),
    INTERACT("التفاعل", "الانحناء أو الالتقاط أو مساعدة كيان آخر.", "تفاعل"),
    COMBAT("القتال", "وضع تصويب وتغطية ومناورة سريعة.", "قتال"),
    EXPRESS("التعبير والحركة", "تنفس حي وتردد ونظر لأعلى وتعبيرات جسدية.", "تعبير"),
    GRIP_HAND("الإمساك بالأصابع", "تحريك الإبهام والأصابع الأربعة للالتقاط والرفع.", "إمساك"),
    CLOTH_SIM("فيزياء القماش والارتداد", "محاكاة نوابض وخمود للعباءة والشعر والأجزاء المتدلية.", "قماش"),
    DRIVE("القيادة والحركة الأرضية", "تدوير العجلات وتوجيه الهيكل مع اهتزاز التعليق.", "قيادة"),
    FLY("التحليق", "حركة حرة ثلاثية الأبعاد مع توازن هوائي.", "تحليق"),
}

enum class BehaviorMode(val labelAr: String) {
    IDLE("سكون حي"),
    WALK("مشي"),
    RUN("ركض"),
    JUMP("قفز"),
    SPEAK("كلام"),
    USE_TOOL("استخدام أداة"),
    INTERACT("تفاعل / مدّ يد"),
    COMBAT("قتال / تصويب"),
    EXPRESS("تعبير / نظر لأعلى"),
    GRIP_HAND("إمساك أصابع"),
    DRIVE("قيادة"),
    FLY("تحليق"),
}

data class Vec3Data(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f)

data class TransformComponent(
    val position: Vec3Data = Vec3Data(),
    val rotationDeg: Vec3Data = Vec3Data(),
    val scale: Vec3Data = Vec3Data(1f, 1f, 1f),
)

data class RenderComponent(
    val archetype: EntityArchetype = EntityArchetype.PROP_PRIMITIVE,
    val primitive: PrimitiveShape = PrimitiveShape.CUBE,
    val sizeCm: Vec3Data = Vec3Data(10f, 10f, 10f),
    val baseColorRgb: Int = 0x7A2A2D,
    val accentColorRgb: Int = 0x3A2D28,
    val visible: Boolean = true,
    val assetId: String? = null,
)

data class MaterialComponent(
    val materialClass: MaterialClass = MaterialClass.FABRIC_MATTE,
    val roughness: Float = 0.9f,
    val metallic: Float = 0.02f,
    val specStrength: Float = 0.08f,
    val emissive: Float = 0f,
    val autoCalibrated: Boolean = true,
)

data class PhysicsComponent(
    val enabled: Boolean = true,
    val massKg: Float = 0.15f,
    val gravityEnabled: Boolean = true,
    val groundLock: Boolean = true,
    val collideEnabled: Boolean = true,
    val boundsHalfCm: Vec3Data = Vec3Data(3f, 5f, 3f),
    val damping: Float = 0.86f,
)

data class RigBoneData(
    val name: String,
    val parentIndex: Int,
    val role: SemanticBoneRole,
    val confidence: Float,
)

data class RigComponent(
    val hasSkeleton: Boolean = false,
    val boneCount: Int = 0,
    val bones: List<RigBoneData> = emptyList(),
    val detectedScaleFactor: Float = 1f,
    val upAxisSource: String = "Y-UP",
    val targetHeightCm: Float = 10f,
)

data class SpringChainComponent(
    val enabled: Boolean = false,
    val chainName: String = "cloth_primary",
    val segments: Int = 4,
    val stiffness: Float = 0.42f,
    val damping: Float = 0.82f,
    val gravityWeight: Float = 0.55f,
    val windWeight: Float = 0.25f,
)

data class BehaviorComponent(
    val mode: BehaviorMode = BehaviorMode.IDLE,
    val speed: Float = 1f,
    val intensity: Float = 1f,
    val phaseOffset: Float = 0f,
    val filmBindingRole: String? = null, // optional link to "RED_SOLDIER", "BLUE_SOLDIER", "GIANT_HAND", etc.
)

data class LightComponent(
    val enabled: Boolean = false,
    val colorRgb: Int = 0xFFE6BD,
    val intensity: Float = 0.8f,
    val rangeCm: Float = 120f,
)

/** Open, extensible Entity node living inside the Hierarchical Scene Graph. */
data class EntityNode(
    val id: String,
    val name: String,
    val parentId: String? = null,
    val tags: List<String> = emptyList(),
    val transform: TransformComponent = TransformComponent(),
    val render: RenderComponent = RenderComponent(),
    val material: MaterialComponent = MaterialComponent(),
    val physics: PhysicsComponent? = null,
    val rig: RigComponent? = null,
    val springChain: SpringChainComponent? = null,
    val behavior: BehaviorComponent = BehaviorComponent(),
    val light: LightComponent? = null,
    val capabilities: Set<CapabilityType> = emptySet(),
    val autoCapabilities: Set<CapabilityType> = emptySet(),
)

/** Reusable hierarchical unit (single entity or full nested city/squad/room subtree). */
data class SmartPrefab(
    val id: String,
    val name: String,
    val categoryAr: String,
    val descriptionAr: String,
    val isBuiltIn: Boolean,
    val accentHex: Long,
    val rootNodes: List<EntityNode>, // flat list with relative parentIds (root has parentId == null)
    val version: Int = 1,
)

/** Full persistent hierarchical scene document saved to JSON / exported in ZIP. */
data class OpenSceneDocument(
    val id: String,
    val name: String,
    val unit: String = "cm",
    val version: Int = 1,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val entities: List<EntityNode> = emptyList(),
)

/** Diagnostic profile generated by the Open Asset Importer for GLB / GLTF / OBJ files. */
data class ImportedAssetProfile(
    val id: String,
    val fileName: String,
    val format: String, // GLB, GLTF, OBJ
    val fileSizeBytes: Long,
    val detectedArchetype: EntityArchetype,
    val confidence01: Float,
    val meshCount: Int,
    val nodeCount: Int,
    val vertexCountApprox: Int,
    val animationClipCount: Int,
    val materialCount: Int,
    val detectedMaterialClasses: List<MaterialClass>,
    val rig: RigComponent,
    val rawBoundsCm: Vec3Data,
    val sourceUnitHint: String,
    val autoScaleToTarget: Float,
    val targetHeightCm: Float,
    val inferredCapabilities: Set<CapabilityType>,
    val hasClothChain: Boolean,
    val primaryColorRgb: Int,
    val warnings: List<String>,
    val storedFilePath: String,
    val importedAtMs: Long = System.currentTimeMillis(),
)

/** Computed world transform matrix + position for any EntityNode inside SceneGraphManager. */
data class EvaluatedWorldNode(
    val node: EntityNode,
    val worldMatrix: FloatArray,
    val worldPos: Vec3Data,
    val effectiveVisible: Boolean,
    val depth: Int,
)
