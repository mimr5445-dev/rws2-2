package com.aistudio.rakanstudio.film

/**
 * Pure stateless timeline orchestrator for the 5-minute (7,200 frame) Giant Bedroom War Film.
 * Calling evaluateFrame(frameIndex) for ANY frame 0..7199 deterministically yields the complete
 * scene state with zero dependency on playback history.
 */
class FilmTimelineController {
    val sceneManager = BedroomSceneManager()
    val characterSystem = FilmCharacterSystem()
    val animationSystem = FilmAnimationSystem()
    val physicsSystem = FilmPhysicsSystem(sceneManager)
    val combatSystem = BattleCombatSystem(characterSystem, sceneManager, animationSystem, physicsSystem)
    val cameraDirector = FilmCameraDirector()
    val lightingSystem = FilmLightingSystem()
    val vfxSystem = BattleVfxSystem(sceneManager)

    fun evaluateFrame(
        rawFrameIndex: Int,
        selectedSoldierId: String? = null,
        actionOverride: SoldierActionOverride = SoldierActionOverride.FILM,
    ): FilmFrameState {
        val frameIndex = rawFrameIndex.coerceIn(0, FilmSpecs.TOTAL_FRAMES - 1)
        val timeSec = frameIndex.toFloat() / FilmSpecs.FPS.toFloat()
        val act = FilmAct.forFrame(frameIndex)

        val soldiers = combatSystem.evaluateSoldiers(timeSec, selectedSoldierId, actionOverride)
        val activeTracers = vfxSystem.evaluateActiveTracers(combatSystem.tracers, timeSec)
        val activeExplosions = vfxSystem.evaluateActiveExplosions(combatSystem.explosions, timeSec)
        val smoke = vfxSystem.evaluateSmoke(combatSystem.explosions, timeSec)
        val sparks = vfxSystem.evaluateSparks(combatSystem.explosions, activeTracers, timeSec)
        val papers = physicsSystem.computeFlyingPapers(combatSystem.explosions, timeSec)
        val scorches = vfxSystem.evaluateScorchMarks(combatSystem.explosions, timeSec)
        val propShake = physicsSystem.computePropShake(combatSystem.explosions, timeSec)
        val (curtainWave, curtainBlast) = physicsSystem.computeCurtainMotion(combatSystem.explosions, timeSec)
        val camera = cameraDirector.evaluate(frameIndex, timeSec, soldiers, combatSystem.explosions)
        val lighting = lightingSystem.evaluate(act, timeSec, combatSystem.explosions)

        return FilmFrameState(
            frameIndex = frameIndex,
            timeSec = timeSec,
            act = act,
            soldiers = soldiers,
            activeTracers = activeTracers,
            activeExplosions = activeExplosions,
            smokePuffs = smoke,
            sparks = sparks,
            flyingPapers = papers,
            scorchMarks = scorches,
            propShakeOffset = propShake,
            curtainWave = curtainWave,
            curtainBlastBoost = curtainBlast,
            camera = camera,
            lighting = lighting,
        )
    }

    /** Representative keyframe indices for the in-app delivery preview gallery. */
    val previewKeyframes: List<Pair<String, Int>> = listOf(
        "المرحلة 1 · الغرفة العملاقة" to 120,
        "المرحلة 2 · بداية الاشتباك" to 2160,
        "المرحلة 3 · معركة تحت السرير" to 3260,
        "المرحلة 4 · لقطة علوية شاملة" to 5060,
        "المرحلة 5 · انفجار الذروة" to 6540,
    )
}
