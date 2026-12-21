package com.aistudio.rakanstudio.film

import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Choreographs the complete 5-minute (300 s / 7,200 frame) battle timeline with STRICT
 * spatial continuity: every soldier follows a continuous piecewise waypoint track so nobody
 * ever teleports between camera cuts.
 */
class BattleCombatSystem(
    private val characters: FilmCharacterSystem,
    private val sceneManager: BedroomSceneManager,
    private val animSystem: FilmAnimationSystem,
    private val physicsSystem: FilmPhysicsSystem,
) {
    private data class Waypoint(
        val t: Float,
        val x: Float,
        val z: Float,
        val action: SoldierAction,
        val yawOverride: Float? = null,
        val wounded: Boolean = false,
        val firing: Float = 0f,
    )

    // Choreographed miniature explosions (relative to 10cm soldiers, 18-38cm blast radius feels massive!)
    val explosions: List<ExplosionEvent> = listOf(
        ExplosionEvent("ex_act2_pencil", 92.0f, 6f, 1.0f, 12f, 18f, 1.5f, 0.72f),
        ExplosionEvent("ex_act2_charger", 112.5f, 24f, 1.0f, 26f, 20f, 1.6f, 0.80f),
        ExplosionEvent("ex_act3_underbed_1", 136.0f, -54f, 0.5f, -52f, 22f, 1.8f, 0.88f),
        ExplosionEvent("ex_act3_underbed_2", 152.5f, -88f, 0.5f, -66f, 20f, 1.7f, 0.82f),
        ExplosionEvent("ex_act3_papers", 168.0f, -14f, 1.0f, -12f, 26f, 2.0f, 0.96f),
        ExplosionEvent("ex_act3_shoebox", 176.5f, 76f, 1.0f, 34f, 22f, 1.9f, 0.85f),
        ExplosionEvent("ex_act4_flank", 204.0f, -44f, 1.0f, 14f, 24f, 2.0f, 0.92f),
        ExplosionEvent("ex_act4_turning", 229.0f, 16f, 1.0f, 2f, 30f, 2.2f, 1.08f),
        ExplosionEvent("ex_act5_preclimax", 258.5f, 28f, 1.0f, -8f, 24f, 1.9f, 0.92f),
        ExplosionEvent("ex_act5_climax", 272.0f, 8f, 1.2f, 12f, 38f, 2.8f, 1.30f),
    )

    // Continuous waypoint timelines (0..300s) for all 10 soldiers
    private val tracks: Map<String, List<Waypoint>> = mapOf(
        // === RED TEAM ===
        "red_cmd" to listOf(
            Waypoint(0f, -64f, 36f, SoldierAction.IDLE_ALERT, 65f),
            Waypoint(32f, -58f, 32f, SoldierAction.WALK),
            Waypoint(58f, -48f, 26f, SoldierAction.CROUCH_COVER, 70f),
            Waypoint(76f, -34f, 18f, SoldierAction.RUN),
            Waypoint(96f, -28f, 12f, SoldierAction.AIM_FIRE, 68f, firing = 0.85f),
            Waypoint(122f, -48f, -22f, SoldierAction.RUN),
            Waypoint(148f, -68f, -48f, SoldierAction.AIM_FIRE, 50f, firing = 0.8f),
            Waypoint(172f, -38f, -8f, SoldierAction.RUN),
            Waypoint(196f, -52f, 22f, SoldierAction.CROUCH_COVER, 65f),
            Waypoint(216f, -30f, 16f, SoldierAction.RUN),
            Waypoint(232f, -12f, 10f, SoldierAction.AIM_FIRE, 78f, firing = 0.9f),
            Waypoint(246f, -2f, 12f, SoldierAction.DUEL_CLASH, 90f),
            Waypoint(262f, 2f, 14f, SoldierAction.DUEL_CLASH, 85f),
            Waypoint(271.5f, 3f, 13f, SoldierAction.DUEL_CLASH, 90f),
            Waypoint(273f, -12f, 18f, SoldierAction.HIT_STAGGER, 68f),
            Waypoint(277f, -16f, 20f, SoldierAction.CROUCH_COVER, 68f),
            Waypoint(284f, -10f, 16f, SoldierAction.WALK),
            Waypoint(300f, -8f, 14f, SoldierAction.FINAL_STAND, 82f),
        ),
        "red_scout" to listOf(
            Waypoint(0f, -52f, 12f, SoldierAction.IDLE_ALERT, 75f),
            Waypoint(28f, -40f, 10f, SoldierAction.WALK),
            Waypoint(54f, -24f, 8f, SoldierAction.CROUCH_COVER, 78f),
            Waypoint(68f, -10f, 4f, SoldierAction.RUN),
            Waypoint(82f, -6f, 6f, SoldierAction.AIM_FIRE, 80f, firing = 0.9f),
            Waypoint(93f, -14f, 10f, SoldierAction.ROLL_EVADE),
            Waypoint(118f, -36f, -32f, SoldierAction.RUN),
            Waypoint(145f, -52f, -56f, SoldierAction.CROUCH_COVER, 28f),
            Waypoint(168f, -26f, -20f, SoldierAction.RUN),
            Waypoint(190f, -18f, 14f, SoldierAction.HIT_STAGGER, 75f),
            Waypoint(193f, -18f, 16f, SoldierAction.FALL_DOWN, 140f, wounded = true),
            Waypoint(210f, -44f, 26f, SoldierAction.FALL_DOWN, 125f, wounded = true),
            Waypoint(238f, -52f, 34f, SoldierAction.FALL_DOWN, 90f, wounded = true),
            Waypoint(300f, -52f, 34f, SoldierAction.FALL_DOWN, 90f, wounded = true),
        ),
        "red_heavy" to listOf(
            Waypoint(0f, -78f, 48f, SoldierAction.IDLE_ALERT, 62f),
            Waypoint(38f, -68f, 44f, SoldierAction.WALK),
            Waypoint(64f, -52f, 42f, SoldierAction.CROUCH_COVER, 65f),
            Waypoint(88f, -46f, 34f, SoldierAction.AIM_FIRE, 60f, firing = 0.95f),
            Waypoint(114f, -42f, 24f, SoldierAction.AIM_FIRE, 64f, firing = 0.9f),
            Waypoint(138f, -76f, -38f, SoldierAction.RUN),
            Waypoint(162f, -60f, -18f, SoldierAction.AIM_FIRE, 58f, firing = 0.95f),
            Waypoint(188f, -56f, 20f, SoldierAction.CROUCH_COVER, 68f),
            Waypoint(224f, -34f, 22f, SoldierAction.RUN),
            Waypoint(242f, -28f, 24f, SoldierAction.AIM_FIRE, 72f, firing = 0.85f),
            Waypoint(272.5f, -34f, 28f, SoldierAction.HIT_STAGGER, 70f),
            Waypoint(280f, -32f, 26f, SoldierAction.FINAL_STAND, 76f),
            Waypoint(300f, -30f, 24f, SoldierAction.FINAL_STAND, 76f),
        ),
        "red_rifle" to listOf(
            Waypoint(0f, -72f, 20f, SoldierAction.IDLE_ALERT, 70f),
            Waypoint(34f, -62f, 18f, SoldierAction.WALK),
            Waypoint(60f, -42f, 18f, SoldierAction.AIM_FIRE, 72f, firing = 0.6f),
            Waypoint(90f, -22f, 20f, SoldierAction.RUN),
            Waypoint(108f, -18f, 24f, SoldierAction.AIM_FIRE, 65f, firing = 0.85f),
            Waypoint(132f, -56f, -44f, SoldierAction.RUN),
            Waypoint(156f, -46f, -30f, SoldierAction.AIM_FIRE, 55f, firing = 0.8f),
            Waypoint(180f, -34f, 4f, SoldierAction.RUN),
            Waypoint(206f, -44f, 10f, SoldierAction.CROUCH_COVER, 70f),
            Waypoint(230f, -24f, 6f, SoldierAction.RUN),
            Waypoint(256f, -26f, 4f, SoldierAction.AIM_FIRE, 78f, firing = 0.7f),
            Waypoint(275f, -34f, 8f, SoldierAction.CROUCH_COVER, 75f),
            Waypoint(300f, -32f, 6f, SoldierAction.FINAL_STAND, 78f),
        ),
        "red_medic" to listOf(
            Waypoint(0f, -86f, 32f, SoldierAction.IDLE_ALERT, 68f),
            Waypoint(45f, -72f, 36f, SoldierAction.WALK),
            Waypoint(84f, -60f, 38f, SoldierAction.CROUCH_COVER, 65f),
            Waypoint(126f, -74f, 12f, SoldierAction.RUN),
            Waypoint(166f, -64f, 28f, SoldierAction.CROUCH_COVER, 65f),
            Waypoint(194f, -22f, 18f, SoldierAction.RUN),
            Waypoint(196f, -21f, 18f, SoldierAction.EVAC_DRAG, 120f),
            Waypoint(210f, -46f, 28f, SoldierAction.EVAC_DRAG, 120f),
            Waypoint(238f, -56f, 36f, SoldierAction.CROUCH_COVER, 72f),
            Waypoint(300f, -56f, 36f, SoldierAction.CROUCH_COVER, 72f),
        ),

        // === BLUE TEAM ===
        "blue_cmd" to listOf(
            Waypoint(0f, 86f, -26f, SoldierAction.IDLE_ALERT, -112f),
            Waypoint(30f, 76f, -22f, SoldierAction.WALK),
            Waypoint(58f, 64f, -14f, SoldierAction.CROUCH_COVER, -115f),
            Waypoint(78f, 46f, -6f, SoldierAction.RUN),
            Waypoint(98f, 36f, -2f, SoldierAction.AIM_FIRE, -108f, firing = 0.85f),
            Waypoint(126f, 14f, -46f, SoldierAction.RUN),
            Waypoint(152f, -8f, -64f, SoldierAction.AIM_FIRE, -125f, firing = 0.85f),
            Waypoint(174f, 24f, -10f, SoldierAction.RUN),
            Waypoint(200f, 32f, 2f, SoldierAction.AIM_FIRE, -105f, firing = 0.9f),
            Waypoint(224f, 18f, 8f, SoldierAction.RUN),
            Waypoint(246f, 14f, 12f, SoldierAction.DUEL_CLASH, -90f),
            Waypoint(262f, 12f, 14f, SoldierAction.DUEL_CLASH, -95f),
            Waypoint(271.5f, 13f, 13f, SoldierAction.DUEL_CLASH, -90f),
            Waypoint(273f, 28f, 8f, SoldierAction.HIT_STAGGER, -108f),
            Waypoint(278f, 32f, 6f, SoldierAction.FALL_DOWN, -85f, wounded = true),
            Waypoint(286f, 28f, 8f, SoldierAction.CROUCH_COVER, -98f),
            Waypoint(300f, 24f, 10f, SoldierAction.FINAL_STAND, -98f),
        ),
        "blue_sniper" to listOf(
            Waypoint(0f, 98f, -42f, SoldierAction.IDLE_ALERT, -115f),
            Waypoint(42f, 88f, -34f, SoldierAction.CROUCH_COVER, -115f),
            Waypoint(82f, 76f, -22f, SoldierAction.AIM_FIRE, -112f, firing = 0.7f),
            Waypoint(124f, 66f, -18f, SoldierAction.AIM_FIRE, -110f, firing = 0.8f),
            Waypoint(158f, 52f, -32f, SoldierAction.CROUCH_COVER, -118f),
            Waypoint(188f, 62f, -12f, SoldierAction.AIM_FIRE, -108f, firing = 0.85f),
            Waypoint(228f, 56f, 14f, SoldierAction.ROLL_EVADE),
            Waypoint(250f, 54f, 8f, SoldierAction.AIM_FIRE, -102f, firing = 0.65f),
            Waypoint(275f, 60f, 12f, SoldierAction.CROUCH_COVER, -105f),
            Waypoint(300f, 58f, 10f, SoldierAction.FINAL_STAND, -105f),
        ),
        "blue_support" to listOf(
            Waypoint(0f, 82f, 4f, SoldierAction.IDLE_ALERT, -108f),
            Waypoint(34f, 70f, 12f, SoldierAction.WALK),
            Waypoint(64f, 54f, 18f, SoldierAction.CROUCH_COVER, -104f),
            Waypoint(96f, 42f, 16f, SoldierAction.AIM_FIRE, -100f, firing = 0.9f),
            Waypoint(130f, 34f, -24f, SoldierAction.RUN),
            Waypoint(156f, 18f, -38f, SoldierAction.AIM_FIRE, -115f, firing = 0.85f),
            Waypoint(178f, 44f, 14f, SoldierAction.HIT_STAGGER, -108f),
            Waypoint(204f, 48f, 22f, SoldierAction.AIM_FIRE, -100f, firing = 0.9f),
            Waypoint(234f, 46f, 20f, SoldierAction.CROUCH_COVER, -100f),
            Waypoint(274f, 52f, 26f, SoldierAction.CROUCH_COVER, -102f),
            Waypoint(300f, 48f, 24f, SoldierAction.FINAL_STAND, -102f),
        ),
        "blue_breach" to listOf(
            Waypoint(0f, 68f, -18f, SoldierAction.IDLE_ALERT, -118f),
            Waypoint(28f, 54f, -16f, SoldierAction.WALK),
            Waypoint(60f, 36f, -12f, SoldierAction.RUN),
            Waypoint(86f, 22f, -6f, SoldierAction.AIM_FIRE, -110f, firing = 0.85f),
            Waypoint(110f, 26f, 12f, SoldierAction.ROLL_EVADE),
            Waypoint(138f, -22f, -52f, SoldierAction.RUN),
            Waypoint(154f, -36f, -60f, SoldierAction.HIT_STAGGER, -120f),
            Waypoint(158f, -38f, -62f, SoldierAction.FALL_DOWN, -60f, wounded = true),
            Waypoint(205f, 18f, -40f, SoldierAction.FALL_DOWN, -80f, wounded = true),
            Waypoint(300f, 42f, -32f, SoldierAction.FALL_DOWN, -80f, wounded = true),
        ),
        "blue_medic" to listOf(
            Waypoint(0f, 102f, -14f, SoldierAction.IDLE_ALERT, -112f),
            Waypoint(46f, 88f, -10f, SoldierAction.WALK),
            Waypoint(90f, 74f, -4f, SoldierAction.CROUCH_COVER, -112f),
            Waypoint(140f, 32f, -28f, SoldierAction.RUN),
            Waypoint(164f, -30f, -56f, SoldierAction.RUN),
            Waypoint(168f, -32f, -56f, SoldierAction.EVAC_DRAG, 65f),
            Waypoint(206f, 22f, -38f, SoldierAction.EVAC_DRAG, 70f),
            Waypoint(238f, 46f, -30f, SoldierAction.CROUCH_COVER, -105f),
            Waypoint(300f, 48f, -28f, SoldierAction.CROUCH_COVER, -105f),
        ),
    )

    // Precomputed deterministic gunfire tracer bursts synchronized across Acts 2–5
    val tracers: List<TracerEvent> by lazy { buildTracerEvents() }

    private fun buildTracerEvents(): List<TracerEvent> {
        val list = ArrayList<TracerEvent>(240)
        // Act 2 opening skirmish (64..118s)
        addVolley(list, 64f, 118f, 0.85f, "red_scout", Faction.RED, "blue_breach", 101)
        addVolley(list, 67f, 116f, 1.05f, "blue_breach", Faction.BLUE, "red_scout", 202)
        addVolley(list, 80f, 118f, 0.72f, "red_heavy", Faction.RED, "blue_support", 303)
        addVolley(list, 84f, 119f, 0.90f, "blue_sniper", Faction.BLUE, "red_cmd", 404)

        // Act 3 under-bed & desk escalation (122..182s)
        addVolley(list, 122f, 178f, 0.62f, "red_cmd", Faction.RED, "blue_cmd", 505)
        addVolley(list, 124f, 178f, 0.58f, "blue_cmd", Faction.BLUE, "red_cmd", 606)
        addVolley(list, 126f, 176f, 0.66f, "red_rifle", Faction.RED, "blue_support", 707)
        addVolley(list, 129f, 179f, 0.70f, "blue_support", Faction.BLUE, "red_heavy", 808)

        // Act 4 retreat, evac cover fire & turning point counter-charge (184..238s)
        addVolley(list, 184f, 236f, 0.65f, "blue_cmd", Faction.BLUE, "red_scout", 909)
        addVolley(list, 186f, 238f, 0.56f, "red_heavy", Faction.RED, "blue_support", 1010)
        addVolley(list, 198f, 238f, 0.75f, "red_cmd", Faction.RED, "blue_cmd", 1111)
        addVolley(list, 200f, 238f, 0.80f, "blue_sniper", Faction.BLUE, "red_rifle", 1212)

        // Act 5 build-up before final captain duel (240..270s)
        addVolley(list, 240f, 266f, 0.95f, "red_heavy", Faction.RED, "blue_support", 1313)
        addVolley(list, 242f, 266f, 1.05f, "blue_sniper", Faction.BLUE, "red_rifle", 1414)
        return list.sortedBy { it.startTime }
    }

    private fun addVolley(
        out: MutableList<TracerEvent>,
        startT: Float,
        endT: Float,
        interval: Float,
        shooterId: String,
        faction: Faction,
        targetId: String,
        seedBase: Int,
    ) {
        var t = startT
        var i = 0
        while (t < endT) {
            val s = sampleRawPosition(shooterId, t)
            val tg = sampleRawPosition(targetId, t)
            val seed = seedBase * 313 + i * 37
            val spreadX = FilmRng.signed(seed) * 6.5f
            val spreadY = FilmRng.range(seed + 1, 2.5f, 7.8f)
            val spreadZ = FilmRng.signed(seed + 2) * 6.5f
            val dur = 0.22f + FilmRng.hash(seed + 3) * 0.14f
            out.add(
                TracerEvent(
                    startTime = t,
                    endTime = t + dur,
                    shooterId = shooterId,
                    faction = faction,
                    startX = s.first,
                    startY = sceneManager.groundHeightAt(s.first, s.second) + 6.8f,
                    startZ = s.second,
                    endX = tg.first + spreadX,
                    endY = sceneManager.groundHeightAt(tg.first, tg.second) + spreadY,
                    endZ = tg.second + spreadZ,
                ),
            )
            t += interval * FilmRng.range(seed + 4, 0.72f, 1.32f)
            i++
        }
    }

    private fun sampleRawPosition(soldierId: String, t: Float): Pair<Float, Float> {
        val wps = tracks[soldierId] ?: return 0f to 0f
        if (t <= wps.first().t) return wps.first().x to wps.first().z
        if (t >= wps.last().t) return wps.last().x to wps.last().z
        for (i in 0 until wps.size - 1) {
            val a = wps[i]
            val b = wps[i + 1]
            if (t in a.t..b.t) {
                val u = FilmRng.smoothstep((t - a.t) / (b.t - a.t).coerceAtLeast(0.01f))
                return FilmRng.lerp(a.x, b.x, u) to FilmRng.lerp(a.z, b.z, u)
            }
        }
        return wps.last().x to wps.last().z
    }

    fun evaluateSoldiers(
        timeSec: Float,
        selectedSoldierId: String? = null,
        actionOverride: SoldierActionOverride = SoldierActionOverride.FILM,
    ): List<SoldierState> {
        data class RawSoldier(
            val spec: SoldierSpec,
            var x: Float,
            var z: Float,
            val yaw: Float,
            val speed: Float,
            val action: SoldierAction,
            val firingAmt: Float,
            val wounded: Boolean,
        )

        val raws = characters.allSoldiers.map { spec ->
            val wps = tracks[spec.id] ?: emptyList()
            var prev = wps.first()
            var next = wps.last()
            for (i in 0 until wps.size - 1) {
                if (timeSec >= wps[i].t && timeSec <= wps[i + 1].t) {
                    prev = wps[i]
                    next = wps[i + 1]
                    break
                }
            }
            val span = (next.t - prev.t).coerceAtLeast(0.01f)
            val rawU = ((timeSec - prev.t) / span).coerceIn(0f, 1f)
            val u = FilmRng.smoothstep(rawU)
            val rx = FilmRng.lerp(prev.x, next.x, u)
            val rz = FilmRng.lerp(prev.z, next.z, u)
            val (px, pz) = sceneManager.resolveSolidPushOut(rx, rz, 2.3f)
            val dist = hypot(next.x - prev.x, next.z - prev.z)
            val speed = dist / span

            val moveYaw = if (dist > 0.5f) {
                (atan2((next.x - prev.x).toDouble(), (next.z - prev.z).toDouble()) * 180.0 / Math.PI).toFloat()
            } else prev.yawOverride ?: 0f
            val targetYaw = prev.yawOverride ?: moveYaw
            val endYaw = next.yawOverride ?: moveYaw
            val yaw = FilmRng.lerpAngle(targetYaw, endYaw, u)

            val filmAction = if (rawU < 0.85f) prev.action else next.action
            val overrideAction = if (actionOverride.action != null && (selectedSoldierId == null || selectedSoldierId == spec.id)) {
                actionOverride.action
            } else null
            val activeAction = overrideAction ?: filmAction
            val firing = tracers.any { it.shooterId == spec.id && timeSec in it.startTime..it.endTime } ||
                overrideAction == SoldierAction.AIM_FIRE
            val firingAmt = if (firing) 1f else prev.firing * 0.25f

            RawSoldier(
                spec = spec,
                x = px,
                z = pz,
                yaw = yaw,
                speed = if (overrideAction == SoldierAction.RUN) 28f else if (overrideAction == SoldierAction.WALK) 12f else speed,
                action = activeAction,
                firingAmt = firingAmt,
                wounded = prev.wounded || (rawU > 0.85f && next.wounded),
            )
        }

        // Deterministic soldier-to-soldier separation pass (prevents any clipping during duels/evac)
        val minSep = 4.6f
        for (i in raws.indices) {
            for (j in i + 1 until raws.size) {
                val a = raws[i]
                val b = raws[j]
                val dx = b.x - a.x
                val dz = b.z - a.z
                val d = hypot(dx, dz)
                if (d < minSep && d > 0.001f) {
                    val push = (minSep - d) * 0.5f
                    val nx = dx / d
                    val nz = dz / d
                    a.x -= nx * push; a.z -= nz * push
                    b.x += nx * push; b.z += nz * push
                }
            }
        }

        return raws.map { r ->
            val (px, pz) = sceneManager.resolveSolidPushOut(r.x, r.z, 2.2f)
            val py = sceneManager.groundHeightAt(px, pz)
            val yawRad = r.yaw * Math.PI.toFloat() / 180f
            val sideX = kotlin.math.cos(yawRad)
            val sideZ = -kotlin.math.sin(yawRad)
            val footLeftY = sceneManager.groundHeightAt(px - sideX * 0.9f, pz - sideZ * 0.9f)
            val footRightY = sceneManager.groundHeightAt(px + sideX * 0.9f, pz + sideZ * 0.9f)
            val surfaceLabel = sceneManager.surfaceLabelAt(px, pz)
            val cover = sceneManager.findNearestCover(px, pz, maxRangeCm = 14f)

            val blast = physicsSystem.blastWaveAt(explosions, timeSec, px, pz)
            val hitFlash = if (r.action == SoldierAction.HIT_STAGGER) 1f else (blast * 0.6f).coerceIn(0f, 1f)

            // Subtle crouch adaptation when near cover during alert/idle
            val effectiveAction = if (r.action == SoldierAction.IDLE_ALERT && cover != null && cover.distCm < 10f) {
                SoldierAction.CROUCH_COVER
            } else r.action

            val pose = animSystem.computePose(
                spec = r.spec,
                action = effectiveAction,
                timeSec = timeSec,
                speedCmS = r.speed,
                firingIntensity = r.firingAmt,
                hitFlash = hitFlash,
                blastBoost = blast,
            )

            SoldierState(
                spec = r.spec,
                x = px,
                y = py,
                z = pz,
                yawDeg = r.yaw,
                speedCmS = r.speed,
                action = effectiveAction,
                firingIntensity = r.firingAmt,
                hitFlash = hitFlash,
                wounded = r.wounded,
                pose = pose,
                surfaceLabel = surfaceLabel,
                coverPropId = cover?.propId,
                coverPropLabel = cover?.propLabel,
                coverDistCm = cover?.distCm ?: 99f,
                coverNormalX = cover?.normalX ?: 0f,
                coverNormalZ = cover?.normalZ ?: 0f,
                footLeftY = footLeftY,
                footRightY = footRightY,
                blastImpulse = blast,
                alive = !r.wounded || r.action != SoldierAction.FALL_DOWN,
            )
        }
    }
}
