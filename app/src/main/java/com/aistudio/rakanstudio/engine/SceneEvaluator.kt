package com.aistudio.rakanstudio.engine

import com.aistudio.rakanstudio.data.model.CastMember
import com.aistudio.rakanstudio.data.model.MotionEvent
import com.aistudio.rakanstudio.data.model.MotionScenario
import com.aistudio.rakanstudio.data.model.ShotDefinition
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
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
    private fun applyEasing(t: Float, easing: String?): Float {
        val u = t.coerceIn(0f, 1f)
        return when (easing) {
            "easeIn" -> u * u
            "easeOut" -> 1f - (1f - u) * (1f - u)
            "easeInOut" -> if (u < 0.5f) 2f * u * u else 1f - (-2f * u + 2f) * (-2f * u + 2f) / 2f
            "spring" -> {
                val c = 1f - cos(u * PI.toFloat() * 1.15f)
                (c * (1f + 0.1f * sin(u * PI.toFloat() * 2f))).coerceIn(0f, 1.08f)
            }
            else -> u
        }
    }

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
                    val facing = if (dx * dx + dz * dz > 0.01f) {
                        (atan2(dx, dz) * 180f / PI.toFloat())
                    } else prev.facing
                    val moving = rawP < 1f
                    actorState[actorId] = prev.copy(
                        x = nx,
                        z = nz,
                        facing = facing,
                        anim = if (moving) (ev.speed ?: "walk") else prev.anim,
                        emotion = ev.emotion ?: prev.emotion,
                        progress = if (moving) rawP else 0f,
                        isMoving = moving,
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
                    val facing = if (dx * dx + dz * dz > 0.01f) {
                        (atan2(dx, dz) * 180f / PI.toFloat())
                    } else prev.facing
                    actorState[actorId] = prev.copy(
                        x = nx,
                        y = ny,
                        z = nz,
                        facing = facing,
                        isMoving = rawP < 1f,
                        progress = if (rawP < 1f) rawP else 0f,
                    )
                }
                "action" -> {
                    val actorId = ev.actor ?: continue
                    val prev = actorState[actorId] ?: continue
                    val dur = (ev.dur ?: 1.8f).coerceAtLeast(0.1f)
                    if (time <= ev.t + dur) {
                        val p = ((time - ev.t) / dur).coerceIn(0f, 1f)
                        val lookFacing = ev.lookAt?.let { targetId ->
                            actorState[targetId]?.let { tgt ->
                                atan2(tgt.x - prev.x, tgt.z - prev.z) * 180f / PI.toFloat()
                            }
                        } ?: prev.facing
                        actorState[actorId] = prev.copy(
                            anim = ev.anim ?: "idle",
                            emotion = ev.emotion ?: prev.emotion,
                            facing = lookFacing,
                            progress = p,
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
