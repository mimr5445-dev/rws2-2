package com.aistudio.rakanstudio.studio3d

/**
 * واجهة JNI للمحرك الأصلي C++ (rakan3d) — OpenGL ES 3 + محاكاة عظمية وفيزياء.
 *
 * كل الدوال محمية: إذا لم تُحمَّل المكتبة الأصلية (جهاز قديم أو بناء بدون NDK)
 * تبقى [available] = false وتُعرض الواجهة الاحتياطية (الويب) بدلاً من الانهيار.
 */
object RakanNativeEngine {

    val available: Boolean = try {
        System.loadLibrary("rakan3d")
        true
    } catch (t: Throwable) {
        false
    }

    /** إنشاء مشهد جديد — يعيد مقبض المشهد (0 عند الفشل). */
    external fun nativeCreate(): Long

    external fun nativeDestroy(handle: Long)

    external fun nativeOnSurfaceCreated(handle: Long): Boolean

    external fun nativeSurfaceChanged(handle: Long, width: Int, height: Int)

    /** تحديث منطق + إطار رسم. dt بالثواني. capture = مصفوفة RGBA اختيارية لتلقي الإطار. */
    external fun nativeFrame(handle: Long, dt: Float, capture: ByteArray?)

    /** ناقل الأوامر: JSON داخل → JSON خارج. */
    external fun nativeCall(handle: Long, json: String): String

    /** تحميل ملف GLB من البايتات — يعيد معرف الممثل أو -1. */
    external fun nativeLoadAsset(
        handle: Long,
        path: String,
        name: String,
        data: ByteArray,
    ): Int

    /**
     * لمس/إيماءة: action = 0 مدار، 1 سحب (pan)، 2 تكبير/تصغير (dz)، 3 نقرة (اختيار).
     */
    external fun nativeTouch(
        handle: Long,
        action: Int,
        x: Float,
        y: Float,
        dx: Float,
        dy: Float,
        dz: Float,
    )
}
