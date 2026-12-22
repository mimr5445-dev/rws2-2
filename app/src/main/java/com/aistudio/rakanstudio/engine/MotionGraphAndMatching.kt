package com.aistudio.rakanstudio.engine

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * Systems 8 & 9: Precompiled Motion Graphs & Motion Matching Engine.
 *  - MotionGraph precompiles reusable state nodes and directed transition edges with blend times.
 *  - MotionMatching scores candidate clip feature vectors against current speed, heading,
 *    intensity, and previous state to pick smooth, natural transitions without robotic popping.
 */

data class MotionGraphNode(
    val id: MotionGraphStateId,
    val labelAr: String,
    val speedMin: Float,
    val speedMax: Float,
    val cycleHz: Float,
    val strideDeg: Float,
    val bodyLeanDeg: Float,
    val crouchCm: Float,
)

data class MotionGraphEdge(
    val from: MotionGraphStateId,
    val to: MotionGraphStateId,
    val blendSec: Float,
    val costPenalty: Float = 0f,
)

data class MotionClipFeature(
    val clipId: String,
    val stateId: MotionGraphStateId,
    val labelAr: String,
    val idealSpeed01: Float,
    val idealHeadingDeg: Float,
    val energy01: Float,
    val armSwingScale: Float,
    val legSwingScale: Float,
    val bounceCm: Float,
)

data class MotionMatchResult(
    val selectedState: MotionGraphStateId,
    val matchedClip: MotionClipFeature,
    val runnerUpClip: MotionClipFeature?,
    val matchCost: Float,
    val transitionBlendSec: Float,
    val recommendedPath: List<MotionGraphStateId>,
    val effectiveSpeedScale: Float,
)

object MotionGraphAndMatching {

    val nodes: List<MotionGraphNode> = listOf(
        MotionGraphNode(MotionGraphStateId.IDLE, "سكون حي", 0f, 0.08f, 0.55f, 0f, 0f, 0f),
        MotionGraphNode(MotionGraphStateId.OBSERVE, "استطلاع وحذر", 0f, 0.16f, 0.8f, 5f, 4f, 0.25f),
        MotionGraphNode(MotionGraphStateId.SNEAK, "تسلل منخفض", 0.1f, 0.38f, 1.35f, 16f, 14f, 1.1f),
        MotionGraphNode(MotionGraphStateId.WALK, "مشي متزن", 0.22f, 0.62f, 1.85f, 26f, 5f, 0f),
        MotionGraphNode(MotionGraphStateId.RUN, "ركض سريع", 0.60f, 1.0f, 3.20f, 44f, 17f, 0.15f),
        MotionGraphNode(MotionGraphStateId.JUMP, "قفز وارتداد", 0.45f, 1.0f, 1.65f, 30f, 10f, 0f),
        MotionGraphNode(MotionGraphStateId.COMBAT_AIM, "تصويب وقتال", 0f, 0.45f, 1.25f, 12f, 11f, 0.45f),
        MotionGraphNode(MotionGraphStateId.INTERACT, "تفاعل ومدّ يد", 0f, 0.25f, 1.0f, 8f, 12f, 0.35f),
        MotionGraphNode(MotionGraphStateId.RECOVER, "تعافٍ وتوازن", 0f, 0.20f, 0.7f, 6f, -4f, 0.55f),
    )

    private val nodesById = nodes.associateBy { it.id }

    val edges: List<MotionGraphEdge> = listOf(
        MotionGraphEdge(MotionGraphStateId.IDLE, MotionGraphStateId.OBSERVE, 0.25f),
        MotionGraphEdge(MotionGraphStateId.IDLE, MotionGraphStateId.SNEAK, 0.28f),
        MotionGraphEdge(MotionGraphStateId.IDLE, MotionGraphStateId.WALK, 0.22f),
        MotionGraphEdge(MotionGraphStateId.IDLE, MotionGraphStateId.COMBAT_AIM, 0.18f),
        MotionGraphEdge(MotionGraphStateId.IDLE, MotionGraphStateId.INTERACT, 0.20f),
        MotionGraphEdge(MotionGraphStateId.OBSERVE, MotionGraphStateId.IDLE, 0.24f),
        MotionGraphEdge(MotionGraphStateId.OBSERVE, MotionGraphStateId.WALK, 0.20f),
        MotionGraphEdge(MotionGraphStateId.OBSERVE, MotionGraphStateId.COMBAT_AIM, 0.16f),
        MotionGraphEdge(MotionGraphStateId.SNEAK, MotionGraphStateId.WALK, 0.24f),
        MotionGraphEdge(MotionGraphStateId.SNEAK, MotionGraphStateId.COMBAT_AIM, 0.20f),
        MotionGraphEdge(MotionGraphStateId.WALK, MotionGraphStateId.IDLE, 0.24f),
        MotionGraphEdge(MotionGraphStateId.WALK, MotionGraphStateId.RUN, 0.18f),
        MotionGraphEdge(MotionGraphStateId.WALK, MotionGraphStateId.SNEAK, 0.25f),
        MotionGraphEdge(MotionGraphStateId.WALK, MotionGraphStateId.JUMP, 0.14f),
        MotionGraphEdge(MotionGraphStateId.WALK, MotionGraphStateId.COMBAT_AIM, 0.22f),
        MotionGraphEdge(MotionGraphStateId.RUN, MotionGraphStateId.WALK, 0.26f),
        MotionGraphEdge(MotionGraphStateId.RUN, MotionGraphStateId.JUMP, 0.12f),
        MotionGraphEdge(MotionGraphStateId.RUN, MotionGraphStateId.RECOVER, 0.30f),
        MotionGraphEdge(MotionGraphStateId.JUMP, MotionGraphStateId.RECOVER, 0.18f),
        MotionGraphEdge(MotionGraphStateId.JUMP, MotionGraphStateId.RUN, 0.18f),
        MotionGraphEdge(MotionGraphStateId.JUMP, MotionGraphStateId.WALK, 0.22f),
        MotionGraphEdge(MotionGraphStateId.COMBAT_AIM, MotionGraphStateId.IDLE, 0.25f),
        MotionGraphEdge(MotionGraphStateId.COMBAT_AIM, MotionGraphStateId.WALK, 0.22f),
        MotionGraphEdge(MotionGraphStateId.COMBAT_AIM, MotionGraphStateId.INTERACT, 0.26f),
        MotionGraphEdge(MotionGraphStateId.INTERACT, MotionGraphStateId.IDLE, 0.24f),
        MotionGraphEdge(MotionGraphStateId.INTERACT, MotionGraphStateId.RECOVER, 0.20f),
        MotionGraphEdge(MotionGraphStateId.RECOVER, MotionGraphStateId.IDLE, 0.28f),
        MotionGraphEdge(MotionGraphStateId.RECOVER, MotionGraphStateId.OBSERVE, 0.24f),
    )

    val clipLibrary: List<MotionClipFeature> = listOf(
        MotionClipFeature("clip_idle_breathe", MotionGraphStateId.IDLE, "تنفس متزن", 0.0f, 0f, 0.08f, 0.2f, 0.0f, 0.08f),
        MotionClipFeature("clip_observe_scan", MotionGraphStateId.OBSERVE, "مسح أفقي حذر", 0.05f, 22f, 0.22f, 0.35f, 0.1f, 0.1f),
        MotionClipFeature("clip_sneak_low", MotionGraphStateId.SNEAK, "تسلل صامت", 0.25f, 0f, 0.30f, 0.45f, 0.65f, 0.12f),
        MotionClipFeature("clip_walk_forward", MotionGraphStateId.WALK, "مشي أمامي", 0.45f, 0f, 0.45f, 0.85f, 1.0f, 0.22f),
        MotionClipFeature("clip_walk_turn_l", MotionGraphStateId.WALK, "مشي والتفاف يسار", 0.42f, -38f, 0.48f, 0.80f, 0.95f, 0.22f),
        MotionClipFeature("clip_walk_turn_r", MotionGraphStateId.WALK, "مشي والتفاف يمين", 0.42f, 38f, 0.48f, 0.80f, 0.95f, 0.22f),
        MotionClipFeature("clip_run_sprint", MotionGraphStateId.RUN, "ركض اندفاعي", 0.88f, 0f, 0.88f, 1.25f, 1.35f, 0.55f),
        MotionClipFeature("clip_run_bank", MotionGraphStateId.RUN, "ركض مع انعطاف", 0.82f, 48f, 0.90f, 1.20f, 1.28f, 0.48f),
        MotionClipFeature("clip_jump_vault", MotionGraphStateId.JUMP, "قفزة تخطّي", 0.90f, 0f, 0.95f, 1.15f, 1.10f, 1.4f),
        MotionClipFeature("clip_combat_aim", MotionGraphStateId.COMBAT_AIM, "ثبات وتصويب", 0.12f, 10f, 0.65f, 0.95f, 0.25f, 0.08f),
        MotionClipFeature("clip_interact_reach", MotionGraphStateId.INTERACT, "انحناء ومدّ يد", 0.06f, 0f, 0.40f, 1.10f, 0.20f, 0.1f),
        MotionClipFeature("clip_recover_breath", MotionGraphStateId.RECOVER, "التقاط أنفاس", 0.04f, -10f, 0.20f, 0.30f, 0.15f, 0.14f),
    )

    fun nodeFor(id: MotionGraphStateId): MotionGraphNode = nodesById[id] ?: nodes.first()

    /** Finds shortest transition path inside the precompiled Motion Graph via BFS. */
    fun findPath(from: MotionGraphStateId, to: MotionGraphStateId): List<MotionGraphStateId> {
        if (from == to) return listOf(from)
        val adj = edges.groupBy { it.from }
        val queue = ArrayDeque<List<MotionGraphStateId>>()
        val visited = HashSet<MotionGraphStateId>()
        queue.add(listOf(from))
        visited.add(from)
        while (queue.isNotEmpty()) {
            val path = queue.removeFirst()
            val last = path.last()
            for (e in adj[last].orEmpty()) {
                if (e.to == to) return path + e.to
                if (visited.add(e.to)) queue.add(path + e.to)
            }
        }
        return listOf(from, to)
    }

    /** Scores the clip library against current kinematics + previous state to select the best smooth transition. */
    fun matchBestMotion(component: MotionGraphComponent): MotionMatchResult {
        val speed = component.targetSpeed01.coerceIn(0f, 1f)
        val heading = component.desiredHeadingDeg.coerceIn(-90f, 90f)
        val intensity = component.intensity01.coerceIn(0f, 1f)

        if (!component.motionMatchingEnabled) {
            val clip = clipLibrary.find { it.stateId == component.activeState } ?: clipLibrary.first()
            return MotionMatchResult(
                selectedState = component.activeState,
                matchedClip = clip,
                runnerUpClip = null,
                matchCost = 0f,
                transitionBlendSec = 0.22f,
                recommendedPath = listOf(component.activeState),
                effectiveSpeedScale = (0.55f + speed * 0.9f) * (0.65f + intensity * 0.55f),
            )
        }

        val scored = clipLibrary.map { clip ->
            val speedDiff = abs(clip.idealSpeed01 - speed) * 2.4f
            val headingDiff = (abs(clip.idealHeadingDeg - heading) / 90f) * 0.85f
            val energyDiff = abs(clip.energy01 - (speed * 0.72f + intensity * 0.28f)) * 1.15f
            // Small continuity bonus so the character doesn't jitter between clips
            val continuityBias = if (clip.stateId == component.activeState) -0.18f else 0.08f
            val edgePenalty = if (clip.stateId != component.activeState &&
                edges.none { it.from == component.activeState && it.to == clip.stateId }
            ) 0.35f else 0f
            val totalCost = (speedDiff + headingDiff + energyDiff + continuityBias + edgePenalty).coerceAtLeast(0f)
            clip to totalCost
        }.sortedBy { it.second }

        val best = scored.first()
        val runnerUp = scored.getOrNull(1)?.first
        val edge = edges.find { it.from == component.activeState && it.to == best.first.stateId }
        val path = findPath(component.activeState, best.first.stateId)
        val blendSec = edge?.blendSec ?: if (best.first.stateId == component.activeState) 0.12f else 0.26f

        return MotionMatchResult(
            selectedState = best.first.stateId,
            matchedClip = best.first,
            runnerUpClip = runnerUp,
            matchCost = best.second,
            transitionBlendSec = blendSec,
            recommendedPath = path,
            effectiveSpeedScale = (0.5f + speed * 1.15f) * (0.65f + intensity * 0.55f),
        )
    }

    fun exportMotionGraphJson(): String {
        val root = JSONObject()
        root.put("schema", "rakan.motion_graph")
        root.put("version", 1)
        root.put("nodes", JSONArray().apply {
            nodes.forEach { n ->
                put(
                    JSONObject()
                        .put("id", n.id.name)
                        .put("labelAr", n.labelAr)
                        .put("speedMin", n.speedMin)
                        .put("speedMax", n.speedMax)
                        .put("cycleHz", n.cycleHz)
                        .put("strideDeg", n.strideDeg)
                        .put("bodyLeanDeg", n.bodyLeanDeg)
                        .put("crouchCm", n.crouchCm),
                )
            }
        })
        root.put("edges", JSONArray().apply {
            edges.forEach { e ->
                put(JSONObject().put("from", e.from.name).put("to", e.to.name).put("blendSec", e.blendSec))
            }
        })
        root.put("clips", JSONArray().apply {
            clipLibrary.forEach { c ->
                put(
                    JSONObject()
                        .put("clipId", c.clipId)
                        .put("stateId", c.stateId.name)
                        .put("labelAr", c.labelAr)
                        .put("idealSpeed01", c.idealSpeed01)
                        .put("idealHeadingDeg", c.idealHeadingDeg)
                        .put("energy01", c.energy01),
                )
            }
        })
        return root.toString(2)
    }
}
