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
        // Giant woven rug
        if (x in environment.rugMinX..environment.rugMaxX && z in environment.rugMinZ..environment.rugMaxZ) {
            h = environment.rugThickness
        }
        // Step up naturally onto the low open book in the middle of the battlefield
        if (x in -10f..22f && z in 58f..80f) {
            h = maxOf(h, environment.rugThickness + 2.3f)
        }
        // Slight bump when stepping across thick charging cables
        for (c in environment.cables) {
            val dist = pointToSegmentDistXZ(x, z, c.x0, c.z0, c.x1, c.z1)
            if (dist < c.radius * 1.6f) {
                h = maxOf(h, environment.rugThickness + c.radius * 1.15f)
            }
        }
        return h
    }

    fun surfaceLabelAt(x: Float, z: Float): String {
        if (x in -10f..22f && z in 58f..80f) return "فوق الكتاب المفتوح"
        if (x in environment.bedMinX..environment.bedMaxX && z in environment.bedMinZ..environment.bedMaxZ) return "أسفل السرير"
        for (c in environment.cables) {
            if (pointToSegmentDistXZ(x, z, c.x0, c.z0, c.x1, c.z1) < c.radius * 1.8f) return "فوق كابل شحن"
        }
        if (x in environment.rugMinX..environment.rugMaxX && z in environment.rugMinZ..environment.rugMaxZ) return "على السجادة"
        return "أرضية الخشب"
    }

    fun arabicPropLabel(id: String): String = when {
        id.startsWith("bed_leg") -> "رجل السرير"
        id.startsWith("book_stack_red") -> "كومة الكتب الحمراء"
        id.startsWith("book_stack_blue") -> "كومة الكتب الزرقاء"
        id.startsWith("book_center") -> "الكتاب المفتوح"
        id.startsWith("charger") -> "الشاحن"
        id.startsWith("coffee_mug") || id.startsWith("mug_") -> "الكوب العملاق"
        id.startsWith("shoebox") -> "العلبة الكرتونية"
        id.startsWith("wardrobe") -> "الخزانة"
        id.startsWith("desk_") -> "رجل المكتب"
        id.startsWith("chair_") -> "الكرسي"
        else -> "عائق منزلي"
    }

    data class CoverHit(val propId: String, val propLabel: String, val distCm: Float, val normalX: Float, val normalZ: Float)

    fun findNearestCover(x: Float, z: Float, maxRangeCm: Float = 16f): CoverHit? {
        var best: CoverHit? = null
        var bestDist = maxRangeCm
        for (obs in environment.solidObstacles) {
            val cx = x.coerceIn(obs.minX, obs.maxX)
            val cz = z.coerceIn(obs.minZ, obs.maxZ)
            val dx = x - cx
            val dz = z - cz
            val dist = kotlin.math.hypot(dx, dz)
            if (dist < bestDist) {
                val len = dist.coerceAtLeast(0.001f)
                bestDist = dist
                best = CoverHit(obs.id, arabicPropLabel(obs.id), dist, dx / len, dz / len)
            }
        }
        return best
    }

    private fun pointToSegmentDistXZ(px: Float, pz: Float, x0: Float, z0: Float, x1: Float, z1: Float): Float {
        val dx = x1 - x0
        val dz = z1 - z0
        val lenSq = dx * dx + dz * dz
        if (lenSq < 0.0001f) return kotlin.math.hypot(px - x0, pz - z0)
        val t = (((px - x0) * dx + (pz - z0) * dz) / lenSq).coerceIn(0f, 1f)
        return kotlin.math.hypot(px - (x0 + t * dx), pz - (z0 + t * dz))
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
