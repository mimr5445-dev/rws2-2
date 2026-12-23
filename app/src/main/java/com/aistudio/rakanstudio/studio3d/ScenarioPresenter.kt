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
    private var environmentActorId: Int? = null
    private val knownBlocks = HashSet<String>()

    /**
     * مزامنة مكعبات الديكور/المباني (CustomSetBlock) — كل كتلة تصبح مكعباً في المحرك
     * بحجم غير منتظم ولون وإضاءة ذاتية. تُستدعى من خيط العرض.
     */
    fun syncBlocks(blocks: List<com.aistudio.rakanstudio.data.model.CustomSetBlock>?) {
        val list = blocks ?: return
        val seen = HashSet<String>()
        for (b in list) {
            seen.add(b.id)
            val hex = b.colorHex.trim().removePrefix("#")
            val rgb = try {
                val v = hex.toLong(16)
                val r = ((v shr 16) and 0xFF) / 255f
                val g = ((v shr 8) and 0xFF) / 255f
                val bl = (v and 0xFF) / 255f
                "$r,$g,$bl"
            } catch (_: Exception) {
                "0.2,0.25,0.33"
            }
            controller.call(
                """{"cmd":"box","key":"${b.id}","name":"${b.label}",""" +
                    """"pos":[${b.x},${b.y},${b.z}],"rotY":${b.rotY},""" +
                    """"size":[${b.scaleX},${b.scaleY},${b.scaleZ}],"color":[$rgb],"emissive":${b.emissive}}""",
            )
        }
        for (id in knownBlocks.toList()) {
            if (id !in seen) {
                controller.call("""{"cmd":"boxRemove","key":"$id"}""")
                knownBlocks.remove(id)
            }
        }
        knownBlocks.addAll(seen)
    }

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
        environmentActorId?.let { controller.call("""{"cmd":"removeActor","actor":$it}""") }
        environmentActorId = null
        knownBlocks.forEach { controller.call("""{"cmd":"boxRemove","key":"$it"}""") }
        knownBlocks.clear()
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
        // الإضاءة والخلفية — أثر مرئي فوري لكل بيئة (مع مراعاة وقت اليوم)
        val lighting = when (scenario.timeOfDay) {
            "night" -> 3
            "sunset", "dawn" -> 2
            "day", "noon" -> 1
            else -> env.lighting
        }
        controller.call("""{"cmd":"lighting","preset":$lighting}""")
        if (env.background != null) {
            controller.call("""{"cmd":"background","color":${env.background}}""")
        }
        // إزالة نموذج البيئة السابق (مدينة/طوكيو) عند التبديل
        environmentActorId?.let { controller.call("""{"cmd":"removeActor","actor":$it}""") }
        environmentActorId = null
        val path = env.modelId?.let { NativeAssetMap.glbByModelId[it] }
        if (path != null) {
            val id = ensureActor(path, key)
            if (id >= 0) environmentActorId = id
        }
    }
}
