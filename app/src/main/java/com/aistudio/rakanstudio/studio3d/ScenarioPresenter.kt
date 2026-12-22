package com.aistudio.rakanstudio.studio3d

import com.aistudio.rakanstudio.data.model.MotionScenario
import com.aistudio.rakanstudio.engine.EvaluatedFrame
import org.json.JSONObject

/**
 * مقدّم المشهد: يترجم [EvaluatedFrame] (منطق التقييم الزمني) إلى حالة المحرك الأصلي.
 *
 * المبدأ: منطق الإنتاج (المشهد، الأحداث، اللقطات) يبقى بيانات خالصة —
 * وهذا المقدّم هو الطبقة الوحيدة التي تعرف كيف تُمسك بالمحرك (rakan3d).
 * التزامن كسول وحدّي: يُنشئ الممثلين عند ظهورهم ويحدّث الحركة فقط عند تغيّرها.
 */
class ScenarioPresenter(
    private val controller: NativeStageController,
    private val loadBytes: (String) -> ByteArray?,
) {
    private data class LiveActor(
        val nativeId: Int,
        val modelPath: String,
        var lastAnim: String = "",
        var lastTint: FloatArray? = null,
    )

    private val actors = LinkedHashMap<String, LiveActor>()
    private val clipCache = HashMap<Int, List<String>>()
    private val loadedPaths = HashSet<String>()
    private var environmentKey: String? = null

    /** مزامنة إطار واحد (تُستدعى من خيط العرض أو الرئيسي — آمنة عبر أوامر JSON). */
    fun sync(scenario: MotionScenario?, frame: EvaluatedFrame) {
        if (scenario != null) syncEnvironment(scenario)

        val seen = HashSet<String>()
        for (a in frame.actors.values) {
            val id = a.member.id
            if (a.member.visible == false) continue
            seen.add(id)
            val persona = NativeAssetMap.persona(a.member.asset)
            val modelId = NativeAssetMap.modelFor(a.member.asset, a.member.kind)
            val path = NativeAssetMap.glbByModelId[modelId] ?: NativeAssetMap.glbByModelId.getValue("xbot")

            var live = actors[id]
            if (live == null || live.modelPath != path) {
                live?.let { controller.call("""{"cmd":"removeActor","actor":${it.nativeId}}""") }
                val nativeId = ensureActor(path, a.member.label ?: a.member.asset)
                if (nativeId < 0) continue
                live = LiveActor(nativeId, path)
                actors[id] = live
            }

            val scale = (a.member.scale ?: 1f) * (a.member.appearance?.heightScale ?: 1f)
            controller.call(
                """{"cmd":"transformActor","actor":${live.nativeId},"pos":[${a.x},${a.y},${a.z}],"yaw":${a.facing},"scale":$scale}""",
            )

            // اللون ( الشخصية ) — يُرسل مرة واحدة لكل تغيّر
            val tint = persona.tint
            if (tint != null && !tint.contentEquals(live.lastTint)) {
                controller.call(
                    """{"cmd":"setTint","actor":${live.nativeId},"color":[${tint[0]},${tint[1]},${tint[2]}]}""",
                )
                live.lastTint = tint
            }

            // الحركة — فقط عند التغيّر
            if (a.anim.isNotEmpty() && a.anim != live.lastAnim) {
                val clips = clipsFor(live.nativeId)
                val clip = NativeAssetMap.clipFor(a.anim, clips)
                val fade = (a.animBlend.takeIf { it in 0f..1f } ?: 0.25f) * 0.6f
                controller.call(
                    """{"cmd":"playClip","actor":${live.nativeId},"clip":"$clip","fade":$fade,"speed":1,"loop":true}""",
                )
                live.lastAnim = a.anim
            }
        }

        // إزالة من غادروا المشهد
        val gone = actors.keys - seen
        for (id in gone) {
            actors.remove(id)?.let {
                controller.call("""{"cmd":"removeActor","actor":${it.nativeId}}""")
            }
        }
    }

    /** ضبط الكاميرا من حالة مدار المستخدم. */
    fun setCamera(yaw: Float, pitch: Float, distance: Float, targetX: Float = 0f, targetZ: Float = 0f) {
        controller.call(
            """{"cmd":"camera","action":"set","yaw":$yaw,"pitch":$pitch,"distance":$distance,"target":[$targetX,1.0,$targetZ]}""",
        )
    }

    fun select(castId: String?) {
        val id = castId?.let { actors[it]?.nativeId } ?: -1
        controller.call("""{"cmd":"select","actor":$id}""")
    }

    fun clear() {
        for (a in actors.values) {
            controller.call("""{"cmd":"removeActor","actor":${a.nativeId}}""")
        }
        actors.clear()
        environmentKey = null
    }

    fun actorNativeId(castId: String): Int = actors[castId]?.nativeId ?: -1

    // ------------------------------------------------------------------

    private fun ensureActor(path: String, name: String): Int {
        val bytes = loadBytes(path) ?: return -1
        val key = path
        val id = controller.loadGlb(key, name, bytes)
        if (id >= 0) loadedPaths.add(key)
        return id
    }

    private fun clipsFor(nativeId: Int): List<String> =
        clipCache.getOrPut(nativeId) {
            val json = controller.call("""{"cmd":"actorClips","actor":$nativeId}""")
            runCatching {
                val arr = JSONObject(json).optJSONArray("clips") ?: return@runCatching emptyList<String>()
                buildList { for (i in 0 until arr.length()) add(arr.getString(i)) }
            }.getOrElse { emptyList() }
        }

    private fun syncEnvironment(scenario: MotionScenario) {
        val key = scenario.environment ?: return
        if (key == environmentKey) return
        environmentKey = key
        val env = NativeAssetMap.environmentFor(key)
        val path = env.modelId?.let { NativeAssetMap.glbByModelId[it] }
        if (path != null) {
            ensureActor(path, key)
        }
    }
}
