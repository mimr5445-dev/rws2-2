package com.aistudio.rakanstudio.engine

import kotlin.math.PI
import kotlin.math.atan2

/**
 * دوال رياضيات صغيرة لمحرك التقييم الزمني ([SceneEvaluator]).
 * كانت جزءاً من DominoMotionEngine المحذوف — نُبقيت هنا لأنها منطق بيانات
 * (لا عرض ولا محاكاة) يحتاجها تقييم الحركة.
 */
object TimelineMath {

    /** فرق الزاوية بالدرجات ضمن (-180, 180]. */
    fun angleDeltaDeg(targetDeg: Float, currentDeg: Float): Float {
        var d = (targetDeg - currentDeg) % 360f
        if (d > 180f) d -= 360f
        if (d < -180f) d += 360f
        return d
    }

    /** يمين/يسار التفات النظر بالدرجات من موضع واتجاه نحو هدف. */
    fun computeLookDeltaYaw(
        fromX: Float,
        fromZ: Float,
        facingDeg: Float,
        targetX: Float,
        targetZ: Float,
    ): Float {
        val targetYaw = (atan2(targetX - fromX, targetZ - fromZ) * 180f / PI.toFloat())
        return angleDeltaDeg(targetYaw, facingDeg)
    }
}
