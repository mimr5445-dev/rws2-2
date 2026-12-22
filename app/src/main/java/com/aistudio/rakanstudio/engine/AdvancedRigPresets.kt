package com.aistudio.rakanstudio.engine

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Systems 11 & 22: Advanced Skeletal Rigging & Rig Presets Library.
 * Ships 4 complete multi-bone rig families (Humanoid 34 bones, Quadruped/Animal 30 bones,
 * Robot/Mech 32 bones, Multi-Limb Creature 38 bones) with FK/IK solver metadata, joint limits,
 * custom bone/limb appending, and persistent local JSON storage.
 */
class AdvancedRigPresets(private val context: Context) {

    private val storageDir = File(context.filesDir, "universal_engine").apply { mkdirs() }
    private val customFile = File(storageDir, "custom_rig_presets.json")

    val builtInPresets: List<RigPresetTemplate> = listOf(
        buildHumanoidPreset(),
        buildQuadrupedPreset(),
        buildRobotPreset(),
        buildCreaturePreset(),
    )

    fun loadAllPresets(): List<RigPresetTemplate> = builtInPresets + loadCustomPresets()

    fun loadCustomPresets(): List<RigPresetTemplate> {
        if (!customFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(customFile.readText())
            (0 until arr.length()).mapNotNull { decodePreset(arr.optJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    fun saveCustomPreset(preset: RigPresetTemplate) {
        val current = loadCustomPresets().filterNot { it.id == preset.id } + preset.copy(isBuiltIn = false)
        val arr = JSONArray()
        current.forEach { arr.put(encodePreset(it)) }
        runCatching { customFile.writeText(arr.toString(2)) }
    }

    fun deleteCustomPreset(presetId: String) {
        val current = loadCustomPresets().filterNot { it.id == presetId }
        val arr = JSONArray()
        current.forEach { arr.put(encodePreset(it)) }
        runCatching { customFile.writeText(arr.toString(2)) }
    }

    fun exportAllPresetsJson(): String {
        val arr = JSONArray()
        loadAllPresets().forEach { arr.put(encodePreset(it)) }
        return JSONObject()
            .put("schema", "rakan.rig_presets")
            .put("version", 1)
            .put("presets", arr)
            .toString(2)
    }

    /** Applies a RigPresetTemplate onto an EntityNode and auto-updates inferred capabilities. */
    fun applyPresetToEntity(entity: EntityNode, preset: RigPresetTemplate): EntityNode {
        val rig = RigComponent(
            hasSkeleton = true,
            boneCount = preset.bones.size,
            bones = preset.bones,
            detectedScaleFactor = entity.rig?.detectedScaleFactor ?: 1f,
            upAxisSource = entity.rig?.upAxisSource ?: "Y-UP",
            targetHeightCm = preset.targetHeightCm,
            rigCategory = preset.category,
            presetId = preset.id,
            limbRatioScale = preset.limbRatioScale,
            retargetSourceId = entity.rig?.retargetSourceId,
        )
        val nextArchetype = when {
            entity.render.archetype == EntityArchetype.GIANT_HAND_RIG -> EntityArchetype.GIANT_HAND_RIG
            entity.render.archetype == EntityArchetype.VEHICLE_RIG && preset.category == RigCategory.CUSTOM -> EntityArchetype.VEHICLE_RIG
            else -> EntityArchetype.HUMANOID_RIG
        }
        val nextRender = entity.render.copy(
            archetype = nextArchetype,
            sizeCm = Vec3Data(entity.render.sizeCm.x, preset.targetHeightCm, entity.render.sizeCm.z),
        )
        val updated = entity.copy(rig = rig, render = nextRender)
        val inferred = CapabilityRegistry.inferCapabilities(updated)
        return updated.copy(
            capabilities = updated.capabilities + inferred,
            autoCapabilities = inferred,
        )
    }

    /** Appends a single custom bone beneath [parentIndex]. */
    fun addBoneToRig(
        rig: RigComponent,
        name: String,
        parentIndex: Int,
        role: SemanticBoneRole,
        lengthCm: Float = 1.8f,
        solver: ChainSolverType = ChainSolverType.FK,
    ): RigComponent {
        val safeParent = parentIndex.coerceIn(-1, (rig.bones.size - 1).coerceAtLeast(-1))
        val newBone = RigBoneData(
            name = name.ifBlank { "custom_bone_${rig.bones.size}" },
            parentIndex = safeParent,
            role = role,
            confidence = 1f,
            lengthCm = lengthCm.coerceIn(0.4f, 18f),
            minAngleDeg = -75f,
            maxAngleDeg = 75f,
            solverType = solver,
            isCustomAdded = true,
        )
        val nextBones = rig.bones + newBone
        return rig.copy(hasSkeleton = true, boneCount = nextBones.size, bones = nextBones)
    }

    /** Appends a ready articulated limb chain (tail, wing, mechanical arm, antenna). */
    fun addLimbChain(rig: RigComponent, kind: LimbChainKind, parentIndex: Int = 1): RigComponent {
        val safeParent = parentIndex.coerceIn(0, (rig.bones.size - 1).coerceAtLeast(0))
        val nextBones = rig.bones.toMutableList()
        var prev = safeParent
        val suffix = UUID.randomUUID().toString().take(3)
        for (i in 1..kind.segments) {
            val b = RigBoneData(
                name = "${kind.prefix}_${suffix}_$i",
                parentIndex = prev,
                role = kind.role,
                confidence = 1f,
                lengthCm = kind.segLengthCm,
                minAngleDeg = -kind.maxAngleDeg,
                maxAngleDeg = kind.maxAngleDeg,
                solverType = kind.solver,
                isCustomAdded = true,
            )
            prev = nextBones.size
            nextBones.add(b)
        }
        return rig.copy(
            hasSkeleton = true,
            boneCount = nextBones.size,
            bones = nextBones,
        )
    }

    fun removeCustomBones(rig: RigComponent): RigComponent {
        val kept = rig.bones.filterNot { it.isCustomAdded }
        return rig.copy(boneCount = kept.size, bones = kept)
    }

    private fun bone(
        name: String,
        parent: Int,
        role: SemanticBoneRole,
        len: Float = 1.4f,
        solver: ChainSolverType = ChainSolverType.FK,
        minDeg: Float = -55f,
        maxDeg: Float = 55f,
    ) = RigBoneData(
        name = name,
        parentIndex = parent,
        role = role,
        confidence = 1f,
        lengthCm = len,
        minAngleDeg = minDeg,
        maxAngleDeg = maxDeg,
        solverType = solver,
    )

    private fun buildHumanoidPreset(): RigPresetTemplate {
        val bones = listOf(
            bone("root", -1, SemanticBoneRole.ROOT, 0.5f),                        // 0
            bone("hips", 0, SemanticBoneRole.HIPS, 1.2f),                         // 1
            bone("spine_01", 1, SemanticBoneRole.SPINE, 1.2f),                    // 2
            bone("spine_02", 2, SemanticBoneRole.SPINE, 1.2f),                    // 3
            bone("chest", 3, SemanticBoneRole.CHEST, 1.4f),                       // 4
            bone("neck", 4, SemanticBoneRole.NECK, 0.7f),                         // 5
            bone("head", 5, SemanticBoneRole.HEAD, 1.5f),                         // 6
            bone("eye_L", 6, SemanticBoneRole.UNKNOWN, 0.25f, minDeg = -32f, maxDeg = 32f), // 7
            bone("eye_R", 6, SemanticBoneRole.UNKNOWN, 0.25f, minDeg = -32f, maxDeg = 32f), // 8
            bone("jaw", 6, SemanticBoneRole.UNKNOWN, 0.45f, minDeg = 0f, maxDeg = 35f),     // 9
            bone("clavicle_L", 4, SemanticBoneRole.SHOULDER_L, 0.9f),             // 10
            bone("upper_arm_L", 10, SemanticBoneRole.UPPER_ARM_L, 1.6f, ChainSolverType.IK_TWO_BONE), // 11
            bone("forearm_L", 11, SemanticBoneRole.FOREARM_L, 1.5f, ChainSolverType.IK_TWO_BONE),     // 12
            bone("hand_L", 12, SemanticBoneRole.HAND_L, 0.6f),                    // 13
            bone("thumb_L", 13, SemanticBoneRole.FINGER_CHAIN, 0.35f),            // 14
            bone("index_L", 13, SemanticBoneRole.FINGER_CHAIN, 0.40f),            // 15
            bone("clavicle_R", 4, SemanticBoneRole.SHOULDER_R, 0.9f),             // 16
            bone("upper_arm_R", 16, SemanticBoneRole.UPPER_ARM_R, 1.6f, ChainSolverType.IK_TWO_BONE), // 17
            bone("forearm_R", 17, SemanticBoneRole.FOREARM_R, 1.5f, ChainSolverType.IK_TWO_BONE),     // 18
            bone("hand_R", 18, SemanticBoneRole.HAND_R, 0.6f),                    // 19
            bone("thumb_R", 19, SemanticBoneRole.FINGER_CHAIN, 0.35f),            // 20
            bone("index_R", 19, SemanticBoneRole.FINGER_CHAIN, 0.40f),            // 21
            bone("weapon_socket_R", 19, SemanticBoneRole.PROP_SOCKET, 0.3f),      // 22
            bone("thigh_L", 1, SemanticBoneRole.THIGH_L, 2.2f, ChainSolverType.IK_TWO_BONE), // 23
            bone("shin_L", 23, SemanticBoneRole.SHIN_L, 2.1f, ChainSolverType.IK_TWO_BONE),  // 24
            bone("foot_L", 24, SemanticBoneRole.FOOT_L, 0.9f),                    // 25
            bone("toe_L", 25, SemanticBoneRole.FOOT_L, 0.45f),                    // 26
            bone("thigh_R", 1, SemanticBoneRole.THIGH_R, 2.2f, ChainSolverType.IK_TWO_BONE), // 27
            bone("shin_R", 27, SemanticBoneRole.SHIN_R, 2.1f, ChainSolverType.IK_TWO_BONE),  // 28
            bone("foot_R", 28, SemanticBoneRole.FOOT_R, 0.9f),                    // 29
            bone("toe_R", 29, SemanticBoneRole.FOOT_R, 0.45f),                    // 30
            bone("cape_01", 4, SemanticBoneRole.CLOTH_CHAIN, 1.4f, ChainSolverType.SPRING),  // 31
            bone("cape_02", 31, SemanticBoneRole.CLOTH_CHAIN, 1.4f, ChainSolverType.SPRING), // 32
            bone("cape_03", 32, SemanticBoneRole.CLOTH_CHAIN, 1.3f, ChainSolverType.SPRING), // 33
        )
        return RigPresetTemplate(
            id = "rig_humanoid_34",
            nameAr = "هيكل بشري كامل (34 عظمة)",
            category = RigCategory.HUMANOID,
            descriptionAr = "عمود فقري متدرج، عينان وفك، أطراف IK، أصابع، وسلسلة عباءة زنبركية.",
            targetHeightCm = 10f,
            limbRatioScale = 1.0f,
            bones = bones,
            accentHex = 0xFFFFB000,
        )
    }

    private fun buildQuadrupedPreset(): RigPresetTemplate {
        val bones = listOf(
            bone("root", -1, SemanticBoneRole.ROOT, 0.5f),
            bone("pelvis", 0, SemanticBoneRole.HIPS, 1.5f),
            bone("spine_01", 1, SemanticBoneRole.SPINE, 1.8f),
            bone("spine_02", 2, SemanticBoneRole.SPINE, 1.8f),
            bone("ribcage", 3, SemanticBoneRole.CHEST, 1.6f),
            bone("neck_01", 4, SemanticBoneRole.NECK, 1.2f),
            bone("neck_02", 5, SemanticBoneRole.NECK, 1.0f),
            bone("head", 6, SemanticBoneRole.HEAD, 1.5f),
            bone("jaw", 7, SemanticBoneRole.UNKNOWN, 0.7f, minDeg = 0f, maxDeg = 40f),
            bone("eye_L", 7, SemanticBoneRole.UNKNOWN, 0.2f),
            bone("eye_R", 7, SemanticBoneRole.UNKNOWN, 0.2f),
            bone("ear_L", 7, SemanticBoneRole.HAIR_CHAIN, 0.6f, ChainSolverType.SPRING),
            bone("ear_R", 7, SemanticBoneRole.HAIR_CHAIN, 0.6f, ChainSolverType.SPRING),
            bone("front_shoulder_L", 4, SemanticBoneRole.SHOULDER_L, 0.8f),
            bone("front_leg_L", 13, SemanticBoneRole.UPPER_ARM_L, 1.8f, ChainSolverType.IK_TWO_BONE),
            bone("front_lower_L", 14, SemanticBoneRole.FOREARM_L, 1.6f, ChainSolverType.IK_TWO_BONE),
            bone("front_paw_L", 15, SemanticBoneRole.FOOT_L, 0.6f),
            bone("front_shoulder_R", 4, SemanticBoneRole.SHOULDER_R, 0.8f),
            bone("front_leg_R", 17, SemanticBoneRole.UPPER_ARM_R, 1.8f, ChainSolverType.IK_TWO_BONE),
            bone("front_lower_R", 18, SemanticBoneRole.FOREARM_R, 1.6f, ChainSolverType.IK_TWO_BONE),
            bone("front_paw_R", 19, SemanticBoneRole.FOOT_R, 0.6f),
            bone("back_thigh_L", 1, SemanticBoneRole.THIGH_L, 1.8f, ChainSolverType.IK_TWO_BONE),
            bone("back_shin_L", 21, SemanticBoneRole.SHIN_L, 1.7f, ChainSolverType.IK_TWO_BONE),
            bone("back_paw_L", 22, SemanticBoneRole.FOOT_L, 0.6f),
            bone("back_thigh_R", 1, SemanticBoneRole.THIGH_R, 1.8f, ChainSolverType.IK_TWO_BONE),
            bone("back_shin_R", 24, SemanticBoneRole.SHIN_R, 1.7f, ChainSolverType.IK_TWO_BONE),
            bone("back_paw_R", 25, SemanticBoneRole.FOOT_R, 0.6f),
            bone("tail_01", 1, SemanticBoneRole.CLOTH_CHAIN, 1.2f, ChainSolverType.SPRING),
            bone("tail_02", 27, SemanticBoneRole.CLOTH_CHAIN, 1.1f, ChainSolverType.SPRING),
            bone("tail_03", 28, SemanticBoneRole.CLOTH_CHAIN, 1.0f, ChainSolverType.SPRING),
        )
        return RigPresetTemplate(
            id = "rig_quadruped_30",
            nameAr = "حيوان رباعي القوائم (30 عظمة)",
            category = RigCategory.QUADRUPED,
            descriptionAr = "4 قوائم IK، أذنان وفك وعينان، وسلسلة ذيل مرنة بالحركة الثانوية.",
            targetHeightCm = 8.5f,
            limbRatioScale = 0.85f,
            bones = bones,
            accentHex = 0xFF10B981,
        )
    }

    private fun buildRobotPreset(): RigPresetTemplate {
        val bones = listOf(
            bone("root", -1, SemanticBoneRole.ROOT, 0.5f),
            bone("chassis_base", 0, SemanticBoneRole.HIPS, 1.8f),
            bone("core_pivot", 1, SemanticBoneRole.SPINE, 1.6f),
            bone("torso_armor", 2, SemanticBoneRole.CHEST, 2.2f),
            bone("turret_neck", 3, SemanticBoneRole.NECK, 0.8f),
            bone("sensor_head", 4, SemanticBoneRole.HEAD, 1.4f),
            bone("optic_eye_L", 5, SemanticBoneRole.UNKNOWN, 0.3f),
            bone("optic_eye_R", 5, SemanticBoneRole.UNKNOWN, 0.3f),
            bone("antenna_01", 5, SemanticBoneRole.HAIR_CHAIN, 1.1f, ChainSolverType.SPRING),
            bone("shoulder_servo_L", 3, SemanticBoneRole.SHOULDER_L, 1.0f),
            bone("piston_arm_L", 9, SemanticBoneRole.UPPER_ARM_L, 2.0f, ChainSolverType.IK_TWO_BONE),
            bone("claw_elbow_L", 10, SemanticBoneRole.FOREARM_L, 1.9f, ChainSolverType.IK_TWO_BONE),
            bone("manipulator_L", 11, SemanticBoneRole.HAND_L, 0.9f),
            bone("shoulder_servo_R", 3, SemanticBoneRole.SHOULDER_R, 1.0f),
            bone("piston_arm_R", 13, SemanticBoneRole.UPPER_ARM_R, 2.0f, ChainSolverType.IK_TWO_BONE),
            bone("claw_elbow_R", 14, SemanticBoneRole.FOREARM_R, 1.9f, ChainSolverType.IK_TWO_BONE),
            bone("manipulator_R", 15, SemanticBoneRole.HAND_R, 0.9f),
            bone("tool_mount_R", 16, SemanticBoneRole.PROP_SOCKET, 0.6f),
            bone("hip_actuator_L", 1, SemanticBoneRole.THIGH_L, 2.4f, ChainSolverType.IK_TWO_BONE),
            bone("knee_servo_L", 18, SemanticBoneRole.SHIN_L, 2.3f, ChainSolverType.IK_TWO_BONE),
            bone("stabilizer_L", 19, SemanticBoneRole.FOOT_L, 1.2f),
            bone("hip_actuator_R", 1, SemanticBoneRole.THIGH_R, 2.4f, ChainSolverType.IK_TWO_BONE),
            bone("knee_servo_R", 21, SemanticBoneRole.SHIN_R, 2.3f, ChainSolverType.IK_TWO_BONE),
            bone("stabilizer_R", 22, SemanticBoneRole.FOOT_R, 1.2f),
            bone("wheel_assist_FL", 1, SemanticBoneRole.WHEEL, 0.7f),
            bone("wheel_assist_FR", 1, SemanticBoneRole.WHEEL, 0.7f),
            bone("cable_L1", 3, SemanticBoneRole.CLOTH_CHAIN, 1.1f, ChainSolverType.SPRING),
            bone("cable_L2", 26, SemanticBoneRole.CLOTH_CHAIN, 1.0f, ChainSolverType.SPRING),
            bone("cable_R1", 3, SemanticBoneRole.CLOTH_CHAIN, 1.1f, ChainSolverType.SPRING),
            bone("cable_R2", 28, SemanticBoneRole.CLOTH_CHAIN, 1.0f, ChainSolverType.SPRING),
            bone("pack_thruster_L", 3, SemanticBoneRole.PROP_SOCKET, 0.8f),
            bone("pack_thruster_R", 3, SemanticBoneRole.PROP_SOCKET, 0.8f),
        )
        return RigPresetTemplate(
            id = "rig_robot_32",
            nameAr = "روبوت ميكانيكي (32 عظمة)",
            category = RigCategory.ROBOT,
            descriptionAr = "مفاصل سيرفو وأذرع IK ومستشعرات بصرية وكابلات زنبركية ومقابس أدوات.",
            targetHeightCm = 13.5f,
            limbRatioScale = 1.35f,
            bones = bones,
            accentHex = 0xFF22D3EE,
        )
    }

    private fun buildCreaturePreset(): RigPresetTemplate {
        val bones = listOf(
            bone("root", -1, SemanticBoneRole.ROOT, 0.5f),
            bone("hips", 0, SemanticBoneRole.HIPS, 1.5f),
            bone("spine_01", 1, SemanticBoneRole.SPINE, 1.6f),
            bone("spine_02", 2, SemanticBoneRole.SPINE, 1.5f),
            bone("chest", 3, SemanticBoneRole.CHEST, 1.8f),
            bone("neck_01", 4, SemanticBoneRole.NECK, 1.1f),
            bone("head", 5, SemanticBoneRole.HEAD, 1.7f),
            bone("eye_L", 6, SemanticBoneRole.UNKNOWN, 0.35f),
            bone("eye_R", 6, SemanticBoneRole.UNKNOWN, 0.35f),
            bone("eye_center", 6, SemanticBoneRole.UNKNOWN, 0.25f),
            bone("jaw", 6, SemanticBoneRole.UNKNOWN, 0.6f, minDeg = 0f, maxDeg = 48f),
            bone("upper_arm_L", 4, SemanticBoneRole.UPPER_ARM_L, 2.2f, ChainSolverType.IK_TWO_BONE),
            bone("forearm_L", 11, SemanticBoneRole.FOREARM_L, 2.0f, ChainSolverType.IK_TWO_BONE),
            bone("claw_L", 12, SemanticBoneRole.HAND_L, 0.9f),
            bone("upper_arm_R", 4, SemanticBoneRole.UPPER_ARM_R, 2.2f, ChainSolverType.IK_TWO_BONE),
            bone("forearm_R", 14, SemanticBoneRole.FOREARM_R, 2.0f, ChainSolverType.IK_TWO_BONE),
            bone("claw_R", 15, SemanticBoneRole.HAND_R, 0.9f),
            bone("mid_arm_L", 3, SemanticBoneRole.UPPER_ARM_L, 1.7f, ChainSolverType.IK_TWO_BONE),
            bone("mid_claw_L", 17, SemanticBoneRole.HAND_L, 0.8f),
            bone("mid_arm_R", 3, SemanticBoneRole.UPPER_ARM_R, 1.7f, ChainSolverType.IK_TWO_BONE),
            bone("mid_claw_R", 19, SemanticBoneRole.HAND_R, 0.8f),
            bone("thigh_L", 1, SemanticBoneRole.THIGH_L, 2.1f, ChainSolverType.IK_TWO_BONE),
            bone("shin_L", 21, SemanticBoneRole.SHIN_L, 2.0f, ChainSolverType.IK_TWO_BONE),
            bone("foot_L", 22, SemanticBoneRole.FOOT_L, 1.0f),
            bone("thigh_R", 1, SemanticBoneRole.THIGH_R, 2.1f, ChainSolverType.IK_TWO_BONE),
            bone("shin_R", 24, SemanticBoneRole.SHIN_R, 2.0f, ChainSolverType.IK_TWO_BONE),
            bone("foot_R", 25, SemanticBoneRole.FOOT_R, 1.0f),
            bone("wing_L1", 4, SemanticBoneRole.CLOTH_CHAIN, 2.6f, ChainSolverType.SPRING),
            bone("wing_L2", 27, SemanticBoneRole.CLOTH_CHAIN, 2.4f, ChainSolverType.SPRING),
            bone("wing_L3", 28, SemanticBoneRole.CLOTH_CHAIN, 1.8f, ChainSolverType.SPRING),
            bone("wing_R1", 4, SemanticBoneRole.CLOTH_CHAIN, 2.6f, ChainSolverType.SPRING),
            bone("wing_R2", 30, SemanticBoneRole.CLOTH_CHAIN, 2.4f, ChainSolverType.SPRING),
            bone("wing_R3", 31, SemanticBoneRole.CLOTH_CHAIN, 1.8f, ChainSolverType.SPRING),
            bone("tail_01", 1, SemanticBoneRole.CLOTH_CHAIN, 1.6f, ChainSolverType.SPRING),
            bone("tail_02", 33, SemanticBoneRole.CLOTH_CHAIN, 1.5f, ChainSolverType.SPRING),
            bone("tail_03", 34, SemanticBoneRole.CLOTH_CHAIN, 1.4f, ChainSolverType.SPRING),
            bone("tail_04", 35, SemanticBoneRole.CLOTH_CHAIN, 1.2f, ChainSolverType.SPRING),
            bone("tail_tip", 36, SemanticBoneRole.CLOTH_CHAIN, 0.9f, ChainSolverType.SPRING),
        )
        return RigPresetTemplate(
            id = "rig_creature_38",
            nameAr = "مخلوق متعدد الأطراف (38 عظمة)",
            category = RigCategory.CREATURE,
            descriptionAr = "4 أذرع، ثلاث عيون، جناحان زنبركيان، وذيل مفصلي طويل للحركة المركّبة.",
            targetHeightCm = 14.5f,
            limbRatioScale = 1.45f,
            bones = bones,
            accentHex = 0xFFA855F7,
        )
    }

    private fun encodePreset(p: RigPresetTemplate): JSONObject = JSONObject().apply {
        put("id", p.id)
        put("nameAr", p.nameAr)
        put("category", p.category.name)
        put("descriptionAr", p.descriptionAr)
        put("targetHeightCm", p.targetHeightCm)
        put("limbRatioScale", p.limbRatioScale)
        put("isBuiltIn", p.isBuiltIn)
        put("accentHex", p.accentHex)
        put("bones", JSONArray().apply {
            p.bones.forEach { b ->
                put(
                    JSONObject()
                        .put("name", b.name)
                        .put("parent", b.parentIndex)
                        .put("role", b.role.name)
                        .put("conf", b.confidence)
                        .put("len", b.lengthCm)
                        .put("minDeg", b.minAngleDeg)
                        .put("maxDeg", b.maxAngleDeg)
                        .put("solver", b.solverType.name)
                        .put("custom", b.isCustomAdded),
                )
            }
        })
    }

    private fun decodePreset(j: JSONObject?): RigPresetTemplate? {
        if (j == null) return null
        val ba = j.optJSONArray("bones") ?: return null
        val bones = (0 until ba.length()).mapNotNull { i ->
            val bj = ba.optJSONObject(i) ?: return@mapNotNull null
            RigBoneData(
                name = bj.optString("name", "bone_$i"),
                parentIndex = bj.optInt("parent", -1),
                role = runCatching { SemanticBoneRole.valueOf(bj.optString("role")) }.getOrDefault(SemanticBoneRole.UNKNOWN),
                confidence = bj.optDouble("conf", 1.0).toFloat(),
                lengthCm = bj.optDouble("len", 1.4).toFloat(),
                minAngleDeg = bj.optDouble("minDeg", -55.0).toFloat(),
                maxAngleDeg = bj.optDouble("maxDeg", 55.0).toFloat(),
                solverType = runCatching { ChainSolverType.valueOf(bj.optString("solver")) }.getOrDefault(ChainSolverType.FK),
                isCustomAdded = bj.optBoolean("custom", false),
            )
        }
        return RigPresetTemplate(
            id = j.optString("id", "rig_custom_${UUID.randomUUID().toString().take(6)}"),
            nameAr = j.optString("nameAr", "هيكل مخصّص"),
            category = runCatching { RigCategory.valueOf(j.optString("category")) }.getOrDefault(RigCategory.CUSTOM),
            descriptionAr = j.optString("descriptionAr", ""),
            targetHeightCm = j.optDouble("targetHeightCm", 10.0).toFloat(),
            limbRatioScale = j.optDouble("limbRatioScale", 1.0).toFloat(),
            bones = bones,
            isBuiltIn = j.optBoolean("isBuiltIn", false),
            accentHex = j.optLong("accentHex", 0xFF22D3EE),
        )
    }
}

enum class LimbChainKind(
    val labelAr: String,
    val prefix: String,
    val role: SemanticBoneRole,
    val segments: Int,
    val segLengthCm: Float,
    val maxAngleDeg: Float,
    val solver: ChainSolverType,
) {
    TAIL("ذيل مفصلي", "tail", SemanticBoneRole.CLOTH_CHAIN, 4, 1.3f, 38f, ChainSolverType.SPRING),
    WING("جناح مرن", "wing", SemanticBoneRole.CLOTH_CHAIN, 3, 2.2f, 50f, ChainSolverType.SPRING),
    MECH_ARM("ذراع إضافية", "extra_arm", SemanticBoneRole.UPPER_ARM_R, 3, 1.5f, 70f, ChainSolverType.IK_TWO_BONE),
    ANTENNA("هوائي / استشعار", "antenna", SemanticBoneRole.HAIR_CHAIN, 2, 1.1f, 32f, ChainSolverType.SPRING),
}
