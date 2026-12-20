package com.aistudio.rakanstudio.engine

import com.aistudio.rakanstudio.data.model.CastMember
import com.aistudio.rakanstudio.data.model.MotionEvent
import com.aistudio.rakanstudio.data.model.MotionScenario
import com.aistudio.rakanstudio.data.model.ShotDefinition
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class EvaluatedActor(
    val member: CastMember,
    val x: Float,
    val y: Float,
    val z: Float,
    val facing: Float,
    val anim: String,
    val emotion: String,
    val progress: Float,
    val isMoving: Boolean,
    val prevAnim: String? = null,
    val animBlend: Float = 1f,
    val moveSpeed: Float = 0f,
    val turnVelocity: Float = 0f,
    val lookAtDeltaYaw: Float = 0f,
    val groundY: Float = 0f,
    val activeClipId: String? = null,
)

data class ActiveFireEffect(
    val event: MotionEvent,
    val fromX: Float,
    val fromY: Float,
    val fromZ: Float,
    val toX: Float,
    val toZ: Float,
    val progress: Float,
)

data class ActiveVfxEffect(
    val event: MotionEvent,
    val x: Float,
    val z: Float,
    val progress: Float,
    val scale: Float,
)

data class EvaluatedFrame(
    val time: Float,
    val actors: Map<String, EvaluatedActor>,
    val activeCameraMode: String,
    val activeCameraTarget: String?,
    val activeShot: ShotDefinition?,
    val activeCaption: String?,
    val activeMusicTrack: String,
    val activeMusicVolume: Float,
    val fireEffects: List<ActiveFireEffect>,
    val vfxEffects: List<ActiveVfxEffect>,
    val transitionFade: Float,
    val effectiveSpeed: Float = 1f,
    val shotProgress: Float = 0f,
    val activeCameraMove: String = "static",
    val activeAspectMask: String = "none",
    val activeAudioClips: List<com.aistudio.rakanstudio.data.model.AudioClipSpec> = emptyList(),
)

object SceneEvaluator {
    private fun applyEasing(t: Float, easing: String?): Float =
        TransitionCurveCatalog.evaluate(t, easing)

    fun evaluate(scenario: MotionScenario, time: Float): EvaluatedFrame {
        val sorted = scenario.events.sortedBy { it.t }
        val actorState = mutableMapOf<String, EvaluatedActor>()

        // Initialize from base cast
        for (m in scenario.cast) {
            actorState[m.id] = EvaluatedActor(
                member = m,
                x = m.x,
                y = m.y ?: 0f,
                z = m.z,
                facing = m.facing,
                anim = "idle",
                emotion = m.emotion ?: "neutral",
                progress = 0f,
                isMoving = false,
            )
        }

        var cameraMode = "establishing"
        var cameraTarget: String? = scenario.cast.firstOrNull()?.id
        var caption: String? = null
        var musicTrack = scenario.music.track
        var musicVol = scenario.music.volume

        val activeFires = mutableListOf<ActiveFireEffect>()
        val activeVfx = mutableListOf<ActiveVfxEffect>()
        val explicitLookTargets = mutableMapOf<String, String>()

        // Pass 1: apply position & state progression up to current time
        for (ev in sorted) {
            if (ev.t > time) continue
            when (ev.type) {
                "move" -> {
                    val actorId = ev.actor ?: continue
                    val prev = actorState[actorId] ?: continue
                    val dur = (ev.dur ?: 2.5f).coerceAtLeast(0.1f)
                    val endX = ev.toX ?: prev.x
                    val endZ = ev.toZ ?: prev.z
                    val rawP = ((time - ev.t) / dur).coerceIn(0f, 1f)
                    val p = applyEasing(rawP, ev.easing)
                    val nx = prev.x + (endX - prev.x) * p
                    val nz = prev.z + (endZ - prev.z) * p
                    val dx = endX - prev.x
                    val dz = endZ - prev.z
                    val dist = hypot(dx, dz)
                    val facing = if (dx * dx + dz * dz > 0.01f) {
                        (atan2(dx, dz) * 180f / PI.toFloat())
                    } else prev.facing
                    val turnDelta = DominoMotionEngine.angleDeltaDeg(facing, prev.facing)
                    val moving = rawP < 1f
                    val nextAnim = if (moving) (ev.speed ?: "walk") else prev.anim
                    val blendInDur = (ev.blendIn ?: 0.28f).coerceAtLeast(0.05f)
                    val blendOutDur = (ev.blendOut ?: 0.24f).coerceAtLeast(0.05f)
                    val weight = (ev.layerWeight ?: 1f).coerceIn(0.05f, 1f)
                    val rawBlendIn = ((time - ev.t) / blendInDur).coerceIn(0f, 1f)
                    val rawBlendOut = (((ev.t + dur) - time) / blendOutDur).coerceIn(0f, 1f)
                    val envelope = minOf(rawBlendIn, rawBlendOut)
                    val blend = if (moving) (applyEasing(envelope, ev.easing) * weight).coerceIn(0f, 1f) else 1f
                    val prevAnimName = if (moving && prev.anim != nextAnim) prev.anim else prev.prevAnim
                    val eps = 0.02f
                    val pNext = applyEasing((rawP + eps).coerceIn(0f, 1f), ev.easing)
                    val dpDt = ((pNext - p) / (eps * dur)).coerceAtLeast(0f)
                    val speedMps = if (moving) (dist * dpDt).coerceIn(0f, 16f) else 0f
                    val turnVel = if (moving) (turnDelta * dpDt).coerceIn(-180f, 180f) else 0f
                    actorState[actorId] = prev.copy(
                        x = nx,
                        z = nz,
                        facing = facing,
                        anim = nextAnim,
                        emotion = ev.emotion ?: prev.emotion,
                        progress = if (moving) rawP else 0f,
                        isMoving = moving,
                        prevAnim = prevAnimName,
                        animBlend = blend,
                        moveSpeed = speedMps,
                        turnVelocity = turnVel,
                        activeClipId = if (moving) ev.id else prev.activeClipId,
                    )
                }
                "vehicle_move" -> {
                    val actorId = ev.actor ?: continue
                    val prev = actorState[actorId] ?: continue
                    val dur = (ev.dur ?: 3f).coerceAtLeast(0.1f)
                    val endX = ev.toX ?: prev.x
                    val endY = ev.toY ?: prev.y
                    val endZ = ev.toZ ?: prev.z
                    val rawP = ((time - ev.t) / dur).coerceIn(0f, 1f)
                    val p = applyEasing(rawP, ev.easing)
                    val nx = prev.x + (endX - prev.x) * p
                    val ny = prev.y + (endY - prev.y) * p
                    val nz = prev.z + (endZ - prev.z) * p
                    val dx = endX - prev.x
                    val dz = endZ - prev.z
                    val dist = hypot(dx, dz)
                    val facing = if (dx * dx + dz * dz > 0.01f) {
                        (atan2(dx, dz) * 180f / PI.toFloat())
                    } else prev.facing
                    val turnDelta = DominoMotionEngine.angleDeltaDeg(facing, prev.facing)
                    val moving = rawP < 1f
                    val eps = 0.02f
                    val pNext = applyEasing((rawP + eps).coerceIn(0f, 1f), ev.easing)
                    val dpDt = ((pNext - p) / (eps * dur)).coerceAtLeast(0f)
                    actorState[actorId] = prev.copy(
                        x = nx,
                        y = ny,
                        z = nz,
                        facing = facing,
                        isMoving = moving,
                        progress = if (moving) rawP else 0f,
                        moveSpeed = if (moving) (dist * dpDt).coerceIn(0f, 22f) else 0f,
                        turnVelocity = if (moving) (turnDelta * dpDt).coerceIn(-180f, 180f) else 0f,
                    )
                }
                "action" -> {
                    val actorId = ev.actor ?: continue
                    val prev = actorState[actorId] ?: continue
                    val dur = (ev.dur ?: 1.8f).coerceAtLeast(0.1f)
                    if (time <= ev.t + dur) {
                        val p = ((time - ev.t) / dur).coerceIn(0f, 1f)
                        val lookFacing = ev.lookAt?.let { targetId ->
                            explicitLookTargets[actorId] = targetId
                            actorState[targetId]?.let { tgt ->
                                atan2(tgt.x - prev.x, tgt.z - prev.z) * 180f / PI.toFloat()
                            }
                        } ?: prev.facing
                        val nextAnim = ev.anim ?: "idle"
                        val blendInDur = (ev.blendIn ?: 0.28f).coerceAtLeast(0.05f)
                        val blendOutDur = (ev.blendOut ?: 0.24f).coerceAtLeast(0.05f)
                        val weight = (ev.layerWeight ?: 1f).coerceIn(0.05f, 1f)
                        val rawBlendIn = ((time - ev.t) / blendInDur).coerceIn(0f, 1f)
                        val rawBlendOut = (((ev.t + dur) - time) / blendOutDur).coerceIn(0f, 1f)
                        val envelope = minOf(rawBlendIn, rawBlendOut)
                        val blend = (applyEasing(envelope, ev.easing) * weight).coerceIn(0f, 1f)
                        val prevAnimName = if (prev.anim != nextAnim) prev.anim else prev.prevAnim
                        val turnDelta = DominoMotionEngine.angleDeltaDeg(lookFacing, prev.facing)
                        actorState[actorId] = prev.copy(
                            anim = nextAnim,
                            emotion = ev.emotion ?: prev.emotion,
                            facing = lookFacing,
                            progress = p,
                            prevAnim = prevAnimName,
                            animBlend = blend,
                            turnVelocity = (turnDelta / dur).coerceIn(-90f, 90f),
                            activeClipId = ev.id,
                        )
                    } else if (ev.emotion != null) {
                        actorState[actorId] = prev.copy(emotion = ev.emotion)
                    }
                }
                "camera" -> {
                    cameraMode = ev.mode ?: "establishing"
                    if (ev.target != null) cameraTarget = ev.target
                }
                "music" -> {
                    musicTrack = ev.track ?: "silence"
                    musicVol = ev.volume ?: 0.45f
                }
                "caption" -> {
                    val dur = (ev.dur ?: 2.5f).coerceAtLeast(0.2f)
                    if (time <= ev.t + dur && !ev.text.isNullOrBlank()) {
                        caption = ev.text
                    }
                }
            }
        }

        // Compute natural look-at yaw deltas for living gaze & head tracking
        val snapshotActors = actorState.toMap()
        for ((id, act) in snapshotActors) {
            if (act.member.kind != "character") continue
            val explicitId = explicitLookTargets[id]
            val target = if (explicitId != null) {
                snapshotActors[explicitId]
            } else {
                // Subtle natural attention toward nearest other character within 9m
                snapshotActors.values
                    .filter { it.member.id != id && it.member.kind == "character" && it.member.visible != false }
                    .minByOrNull { hypot(it.x - act.x, it.z - act.z) }
                    ?.takeIf { hypot(it.x - act.x, it.z - act.z) < 9f }
            }
            if (target != null) {
                val delta = DominoMotionEngine.computeLookDeltaYaw(
                    fromX = act.x,
                    fromZ = act.z,
                    facingDeg = act.facing,
                    targetX = target.x,
                    targetZ = target.z,
                )
                val scaled = if (explicitId != null) delta else delta.coerceIn(-36f, 36f) * 0.55f
                actorState[id] = act.copy(lookAtDeltaYaw = scaled)
            }
        }

        // Compute exact surface grounding elevation beneath every grounded actor
        for ((id, act) in actorState.toMap()) {
            val isFlying = act.member.kind == "vehicle" && (act.member.y ?: 0f) > 1.2f
            if (isFlying) continue
            val groundY = StageSurfacePhysics.sampleSurfaceHeight(
                scenario = scenario,
                x = act.x,
                z = act.z,
                actorBaseY = act.y,
            )
            val grounded = act.member.smartRig?.surfaceGrounding ?: true
            val resolvedY = if (grounded && act.member.kind == "character") {
                maxOf(act.y, groundY)
            } else {
                act.y
            }
            actorState[id] = act.copy(y = resolvedY, groundY = groundY)
        }

        // Pass 2: active fire & VFX overlays
        for (ev in sorted) {
            if (ev.t > time) continue
            when (ev.type) {
                "fire" -> {
                    val dur = (ev.dur ?: 1.2f).coerceAtLeast(0.3f)
                    if (time <= ev.t + dur) {
                        val shooter = ev.actor?.let { actorState[it] }
                        if (shooter != null) {
                            activeFires.add(
                                ActiveFireEffect(
                                    event = ev,
                                    fromX = shooter.x,
                                    fromY = shooter.y,
                                    fromZ = shooter.z,
                                    toX = ev.targetX ?: 0f,
                                    toZ = ev.targetZ ?: 0f,
                                    progress = ((time - ev.t) / dur).coerceIn(0f, 1f),
                                ),
                            )
                        }
                    }
                }
                "vfx" -> {
                    val dur = (ev.dur ?: when (ev.effect) {
                        "smoke_screen", "fog_bank", "rain_heavy", "dust_storm" -> 5.0f
                        "fire" -> 4.0f
                        "flare" -> 3.8f
                        "lightning" -> 0.55f
                        else -> 2.2f
                    }).coerceAtLeast(0.3f)
                    if (time <= ev.t + dur) {
                        activeVfx.add(
                            ActiveVfxEffect(
                                event = ev,
                                x = ev.x ?: 0f,
                                z = ev.z ?: 0f,
                                progress = ((time - ev.t) / dur).coerceIn(0f, 1f),
                                scale = ev.scale ?: 1f,
                            ),
                        )
                    }
                }
            }
        }

        val activeShot = scenario.shots?.firstOrNull { sh ->
            time >= sh.start && time < sh.start + sh.duration
        } ?: scenario.shots?.lastOrNull()

        val shotProg = if (activeShot != null && activeShot.duration > 0.05f) {
            ((time - activeShot.start) / activeShot.duration).coerceIn(0f, 1f)
        } else 0f

        val effectiveSpeed = if (activeShot != null) {
            val baseSpd = activeShot.speed.coerceIn(0.15f, 3f)
            when (activeShot.speedCurve) {
                "slow_in" -> {
                    // Ease smoothly from normal 1.0x into slow-mo target speed
                    1f + (baseSpd - 1f) * applyEasing(shotProg, "easeInOut")
                }
                "dip_mid" -> {
                    // Dip smoothly into slow-mo in the dramatic middle of the shot
                    val dip = sin(shotProg * PI.toFloat()).coerceIn(0f, 1f)
                    1f + (baseSpd - 1f) * dip
                }
                else -> baseSpd
            }
        } else 1f

        val activeAudioClips = scenario.audioClips.orEmpty().filter { clip ->
            !clip.muted && time >= clip.t && time <= clip.t + clip.dur
        }

        var transitionFade = 0f
        if (activeShot != null && (activeShot.transition == "fade" || activeShot.transition == "dissolve")) {
            val td = activeShot.transitionDur.coerceAtLeast(0.15f)
            val into = time - activeShot.start
            if (into < td) {
                transitionFade = (1f - into / td).coerceIn(0f, 1f) * 0.85f
            }
        }

        return EvaluatedFrame(
            time = time,
            actors = actorState,
            activeCameraMode = cameraMode,
            activeCameraTarget = cameraTarget,
            activeShot = activeShot,
            activeCaption = caption,
            activeMusicTrack = musicTrack,
            activeMusicVolume = musicVol,
            fireEffects = activeFires,
            vfxEffects = activeVfx,
            transitionFade = transitionFade,
            effectiveSpeed = effectiveSpeed,
            shotProgress = shotProg,
            activeCameraMove = activeShot?.cameraMove ?: "static",
            activeAspectMask = activeShot?.aspectMask ?: "none",
            activeAudioClips = activeAudioClips,
        )
    }
}
