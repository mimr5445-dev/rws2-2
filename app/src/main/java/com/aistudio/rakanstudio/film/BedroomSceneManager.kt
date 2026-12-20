package com.aistudio.rakanstudio.film

/**
 * Central spatial coordinator for the giant bedroom battlefield.
 * Provides consistent floor/rug/surface elevation queries and collision bounds in centimeters.
 */
class BedroomSceneManager(
    val environment: BedroomEnvironmentSystem = BedroomEnvironmentSystem(),
) {
    fun groundHeightAt(x: Float, z: Float): Float {
        var h = 0f
        if (x in environment.rugMinX..environment.rugMaxX && z in environment.rugMinZ..environment.rugMaxZ) {
            h = environment.rugThickness
        }
        return h
    }

    fun clampToRoom(x: Float, z: Float, margin: Float = 8f): Pair<Float, Float> {
        val hw = FilmSpecs.ROOM_W * 0.5f - margin
        val hd = FilmSpecs.ROOM_D * 0.5f - margin
        return x.coerceIn(-hw, hw) to z.coerceIn(-hd, hd)
    }

    fun resolveSolidPushOut(x: Float, z: Float, actorRadius: Float = 2.6f): Pair<Float, Float> {
        var rx = x
        var rz = z
        for (obs in environment.solidObstacles) {
            if (!obs.solidForSoldiers) continue
            if (obs.containsXZ(rx, rz, actorRadius)) {
                val dl = rx - (obs.minX - actorRadius)
                val dr = (obs.maxX + actorRadius) - rx
                val dt = rz - (obs.minZ - actorRadius)
                val db = (obs.maxZ + actorRadius) - rz
                val minPen = minOf(dl, dr, dt, db)
                when (minPen) {
                    dl -> rx = obs.minX - actorRadius
                    dr -> rx = obs.maxX + actorRadius
                    dt -> rz = obs.minZ - actorRadius
                    else -> rz = obs.maxZ + actorRadius
                }
            }
        }
        return clampToRoom(rx, rz)
    }
}
