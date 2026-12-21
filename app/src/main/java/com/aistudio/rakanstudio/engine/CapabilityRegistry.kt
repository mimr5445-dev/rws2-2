package com.aistudio.rakanstudio.engine

/**
 * Capability Registry: enables the engine to understand WHAT any entity can do
 * instead of relying on hardcoded character/vehicle names.
 */
object CapabilityRegistry {

    data class CapabilityRule(
        val type: CapabilityType,
        val requirementAr: String,
        val defaultBehavior: BehaviorMode,
        val supportsPhysicsBounce: Boolean,
    )

    val allRules: List<CapabilityRule> = listOf(
        CapabilityRule(CapabilityType.WALK, "شخصية عظمية أو أرجل/حوض", BehaviorMode.WALK, true),
        CapabilityRule(CapabilityType.RUN, "شخصية عظمية + فيزياء توازن", BehaviorMode.RUN, true),
        CapabilityRule(CapabilityType.JUMP, "جسم فيزيائي بجاذبية وتثبيت أرضي", BehaviorMode.JUMP, true),
        CapabilityRule(CapabilityType.SPEAK, "رأس/عنق أو مكون تعبير", BehaviorMode.SPEAK, false),
        CapabilityRule(CapabilityType.USE_TOOL, "يد أو مقبس أداة", BehaviorMode.USE_TOOL, false),
        CapabilityRule(CapabilityType.INTERACT, "يدان أو هيكل تفاعلي", BehaviorMode.INTERACT, false),
        CapabilityRule(CapabilityType.COMBAT, "شخصية قادرة على الحركة واستخدام الأداة", BehaviorMode.COMBAT, true),
        CapabilityRule(CapabilityType.EXPRESS, "رأس أو جذع حي", BehaviorMode.EXPRESS, false),
        CapabilityRule(CapabilityType.GRIP_HAND, "عظام أصابع أو كيان يد مفصلية", BehaviorMode.GRIP_HAND, true),
        CapabilityRule(CapabilityType.CLOTH_SIM, "سلسلة نوابض أو عظام قماش/شعر", BehaviorMode.IDLE, true),
        CapabilityRule(CapabilityType.DRIVE, "مركبة أو عجلات دوارة", BehaviorMode.DRIVE, true),
        CapabilityRule(CapabilityType.FLY, "فيزياء بدون تثبيت أرضي إجباري أو نمط طيران", BehaviorMode.FLY, false),
    )

    fun ruleFor(type: CapabilityType): CapabilityRule =
        allRules.first { it.type == type }

    /** Automatically infers all valid capabilities from an entity's components & skeleton roles. */
    fun inferCapabilities(node: EntityNode): Set<CapabilityType> {
        val out = linkedSetOf<CapabilityType>()
        val arch = node.render.archetype
        val roles = node.rig?.bones?.map { it.role }?.toSet().orEmpty()
        val hasRig = node.rig?.hasSkeleton == true

        val isHumanoid = arch == EntityArchetype.HUMANOID_RIG ||
            (SemanticBoneRole.HIPS in roles && (SemanticBoneRole.THIGH_L in roles || SemanticBoneRole.THIGH_R in roles))
        val isHand = arch == EntityArchetype.GIANT_HAND_RIG ||
            roles.count { it == SemanticBoneRole.FINGER_CHAIN } >= 2
        val isVehicle = arch == EntityArchetype.VEHICLE_RIG ||
            SemanticBoneRole.WHEEL in roles

        if (isHumanoid) {
            out.add(CapabilityType.WALK)
            out.add(CapabilityType.RUN)
            out.add(CapabilityType.JUMP)
            out.add(CapabilityType.SPEAK)
            out.add(CapabilityType.USE_TOOL)
            out.add(CapabilityType.INTERACT)
            out.add(CapabilityType.COMBAT)
            out.add(CapabilityType.EXPRESS)
        }
        if (isHand) {
            out.add(CapabilityType.GRIP_HAND)
            out.add(CapabilityType.INTERACT)
            out.add(CapabilityType.USE_TOOL)
        }
        if (isVehicle) {
            out.add(CapabilityType.DRIVE)
            out.add(CapabilityType.INTERACT)
        }
        if (node.springChain?.enabled == true ||
            SemanticBoneRole.CLOTH_CHAIN in roles ||
            SemanticBoneRole.HAIR_CHAIN in roles
        ) {
            out.add(CapabilityType.CLOTH_SIM)
        }
        if (node.physics?.enabled == true && !isVehicle && arch != EntityArchetype.BUILDING_BLOCK && arch != EntityArchetype.ROOM_SHELL) {
            out.add(CapabilityType.INTERACT)
            if (node.physics.gravityEnabled) out.add(CapabilityType.JUMP)
        }
        if (hasRig && SemanticBoneRole.HEAD in roles) {
            out.add(CapabilityType.EXPRESS)
            out.add(CapabilityType.SPEAK)
        }
        if (arch == EntityArchetype.CUSTOM_IMPORTED && out.isEmpty() && node.physics?.enabled == true) {
            out.add(CapabilityType.INTERACT)
            out.add(CapabilityType.EXPRESS)
        }
        return out
    }

    /** Infers capabilities straight from an imported asset's skeleton and bounds. */
    fun inferForAsset(
        archetype: EntityArchetype,
        rig: RigComponent,
        hasClothChain: Boolean,
    ): Set<CapabilityType> {
        val dummy = EntityNode(
            id = "probe",
            name = "probe",
            render = RenderComponent(archetype = archetype),
            rig = rig,
            physics = PhysicsComponent(enabled = archetype != EntityArchetype.BUILDING_BLOCK && archetype != EntityArchetype.ROOM_SHELL),
            springChain = if (hasClothChain) SpringChainComponent(enabled = true) else null,
        )
        return inferCapabilities(dummy)
    }

    /** Arabic explanation of why a capability is active on a given entity. */
    fun explainCapability(type: CapabilityType, node: EntityNode): String {
        val auto = inferCapabilities(node)
        return if (type in auto) "مكتشفة تلقائياً — ${ruleFor(type).requirementAr}"
        else "مفعّلة يدوياً — ${ruleFor(type).requirementAr}"
    }
}
