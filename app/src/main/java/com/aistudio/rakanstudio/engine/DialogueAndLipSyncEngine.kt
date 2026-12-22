package com.aistudio.rakanstudio.engine

import kotlin.math.sin

/**
 * Dialogue, Lip Sync, Performance Director, Interaction & Listener Systems:
 *  - #23 Dialogue Engine: multi-character turn-taking timeline with pauses/interruptions.
 *  - #24 Automatic Lip Sync: deterministic Arabic & English text -> Viseme keyframes.
 *  - #25 Performance Director: maps delivery tone to coordinated face + emotion + posture.
 *  - #26 Character Interaction: synchronized contact intents between speaker & listener.
 *  - #27 Listener Behavior: live gaze lock, nodding & reaction shifts for non-speaking actors.
 */

enum class VisemeShape(val labelAr: String, val mouthOpen: Float, val mouthWidth: Float) {
    REST("سكون", 0.0f, 1.0f),
    AA("فتحة / A", 0.92f, 1.05f),
    EE("كسرة / E", 0.42f, 1.32f),
    OO("ضمة / O", 0.72f, 0.68f),
    MM("إطباق / م", 0.04f, 0.95f),
    FV("احتكاك / ف", 0.24f, 1.12f),
}

enum class DeliveryTone(
    val labelAr: String,
    val emotionWeights: Map<EmotionType, Float>,
    val gestureIntensity: Float,
    val speakingRateCharsPerSec: Float,
) {
    CALM("هادئ", mapOf(EmotionType.CALM to 0.8f, EmotionType.RESOLVE to 0.35f), 0.35f, 11f),
    ANGRY("غاضب", mapOf(EmotionType.ANGER to 0.9f, EmotionType.SURPRISE to 0.35f), 0.95f, 15f),
    SAD("حزين", mapOf(EmotionType.SADNESS to 0.88f, EmotionType.FEAR to 0.25f), 0.30f, 8.5f),
    FEARFUL("متردد / خائف", mapOf(EmotionType.FEAR to 0.85f, EmotionType.SURPRISE to 0.4f), 0.68f, 13f),
    RESOLUTE("حازم", mapOf(EmotionType.RESOLVE to 0.92f, EmotionType.CALM to 0.35f), 0.62f, 11.5f),
    WHISPER("همس", mapOf(EmotionType.FEAR to 0.45f, EmotionType.CALM to 0.5f), 0.22f, 8f),
}

data class VisemeKey(
    val timeSec: Float,
    val shape: VisemeShape,
)

data class DialogueLine(
    val id: String,
    val speakerId: String,
    val listenerId: String,
    val text: String,
    val tone: DeliveryTone = DeliveryTone.RESOLUTE,
    val startOffsetSec: Float = 0f,
    val durationSec: Float = 3.2f,
    val interruptPrevious: Boolean = false,
    val interaction: InteractionActionType = InteractionActionType.NONE,
)

data class ActiveDialogueState(
    val isPlaying: Boolean,
    val currentTimeSec: Float,
    val totalDurationSec: Float,
    val activeLine: DialogueLine?,
    val activeViseme: VisemeShape,
    val speakerMouthOpen: Float,
    val speakerMouthWidth: Float,
    val listenerNodDeg: Float,
    val listenerReactionPitchDeg: Float,
)

object DialogueAndLipSyncEngine {

    /** Deterministic Arabic & English character-to-viseme generator (no external TTS required). */
    fun generateVisemes(text: String, durationSec: Float): List<VisemeKey> {
        val clean = text.trim()
        if (clean.isEmpty()) return listOf(VisemeKey(0f, VisemeShape.REST))
        val chars = clean.filterNot { it.isWhitespace() && it == '\n' }
        val step = (durationSec / chars.length.coerceAtLeast(1)).coerceIn(0.06f, 0.24f)
        val keys = ArrayList<VisemeKey>(chars.length + 2)
        var t = 0f
        for (ch in chars) {
            val shape = when (ch.lowercaseChar()) {
                'م', 'ب', 'p', 'b', 'm' -> VisemeShape.MM
                'ف', 'ث', 'ذ', 'f', 'v' -> VisemeShape.FV
                'و', 'ُ', 'o', 'u', 'w' -> VisemeShape.OO
                'ي', 'ى', 'ِ', 'e', 'i', 'y' -> VisemeShape.EE
                'ا', 'أ', 'إ', 'آ', 'َ', 'ع', 'ح', 'ه', 'a' -> VisemeShape.AA
                ' ', '،', ',', '.', '!', '؟', '?' -> VisemeShape.REST
                else -> VisemeShape.AA
            }
            // Collapse duplicates so mouth transitions stay smooth
            if (keys.isEmpty() || keys.last().shape != shape) {
                keys.add(VisemeKey(t, shape))
            }
            t += step
            if (t >= durationSec) break
        }
        keys.add(VisemeKey(durationSec, VisemeShape.REST))
        return keys
    }

    /** Rebuilds sequential startOffsetSec values respecting interruption overlaps. */
    fun packTimeline(lines: List<DialogueLine>): List<DialogueLine> {
        var cursor = 0f
        return lines.map { line ->
            val dur = line.durationSec.coerceIn(1.2f, 12f)
            val start = if (line.interruptPrevious && cursor > 0.6f) (cursor - 0.45f).coerceAtLeast(0f) else cursor
            cursor = start + dur + 0.35f
            line.copy(startOffsetSec = start, durationSec = dur)
        }
    }

    fun totalDuration(lines: List<DialogueLine>): Float =
        lines.maxOfOrNull { it.startOffsetSec + it.durationSec + 0.35f } ?: 0f

    fun evaluate(lines: List<DialogueLine>, timeSec: Float, isPlaying: Boolean): ActiveDialogueState {
        val total = totalDuration(lines)
        if (!isPlaying || lines.isEmpty() || total <= 0.1f) {
            return ActiveDialogueState(false, timeSec, total, null, VisemeShape.REST, 0f, 1f, 0f, 0f)
        }
        val wrapped = timeSec % total
        val active = lines.lastOrNull { wrapped >= it.startOffsetSec && wrapped <= it.startOffsetSec + it.durationSec }
        if (active == null) {
            return ActiveDialogueState(true, wrapped, total, null, VisemeShape.REST, 0f, 1f, 0f, 0f)
        }
        val localT = (wrapped - active.startOffsetSec).coerceIn(0f, active.durationSec)
        val keys = generateVisemes(active.text, active.durationSec)
        val viseme = keys.lastOrNull { it.timeSec <= localT }?.shape ?: VisemeShape.REST

        // Subtle syllable rhythm so mouth animates organically even on long vowels
        val pulse = 0.72f + 0.28f * kotlin.math.abs(sin(localT * 13.5f))
        val mouthOpen = (viseme.mouthOpen * pulse).coerceIn(0f, 1f)

        // Live listener nodding & reaction shift
        val nod = sin(localT * 3.1f) * 6.5f * active.tone.gestureIntensity
        val reactionPitch = when (active.tone) {
            DeliveryTone.ANGRY -> -5f
            DeliveryTone.SAD -> 8f
            DeliveryTone.FEARFUL -> 4f
            DeliveryTone.CALM, DeliveryTone.RESOLUTE -> 2f
            DeliveryTone.WHISPER -> 5f
        }

        return ActiveDialogueState(
            isPlaying = true,
            currentTimeSec = wrapped,
            totalDurationSec = total,
            activeLine = active,
            activeViseme = viseme,
            speakerMouthOpen = mouthOpen,
            speakerMouthWidth = viseme.mouthWidth,
            listenerNodDeg = nod,
            listenerReactionPitchDeg = reactionPitch,
        )
    }

    /** Starter dramatic Arabic dialogue scene between the two hero soldiers (if present). */
    fun seedStarterDialogue(entities: List<EntityNode>): List<DialogueLine> {
        val actors = entities.filter { it.render.archetype == EntityArchetype.HUMANOID_RIG }
        if (actors.size < 2) return emptyList()
        val a = actors[0].id
        val b = actors[1].id
        return packTimeline(
            listOf(
                DialogueLine("dl_1", a, b, "توقف! هذا العالم أكبر مما نعتقد!", DeliveryTone.ANGRY, durationSec = 3.2f, interaction = InteractionActionType.CONFRONT),
                DialogueLine("dl_2", b, a, "أنا لست عدوك... انظر إلى الأعلى.", DeliveryTone.SAD, durationSec = 3.4f, interaction = InteractionActionType.HELP_UP),
                DialogueLine("dl_3", a, b, "هل تظن أننا سننجو معاً؟", DeliveryTone.FEARFUL, durationSec = 2.8f, interruptPrevious = true, interaction = InteractionActionType.NONE),
                DialogueLine("dl_4", b, a, "لن نبقى وحدنا، هيا نتمسك.", DeliveryTone.RESOLUTE, durationSec = 3.0f, interaction = InteractionActionType.HANDSHAKE),
            ),
        )
    }
}
