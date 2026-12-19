package com.aistudio.rakanstudio.data

import android.content.Context
import com.aistudio.rakanstudio.data.model.*
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

class ConstitutionRepository(context: Context) {
    private val json = Json { ignoreUnknownKeys = true }

    val room: ConstitutionRoomData = loadRoom(context)

    private fun loadRoom(context: Context): ConstitutionRoomData {
        val assets = context.assets
        val version = assets.open("constitution/version.txt").bufferedReader().use { it.readText().trim() }
        val parts = assets.open("constitution/parts.json").bufferedReader().use {
            json.decodeFromString(ListSerializer(ConstitutionPart.serializer()), it.readText())
        }.sortedBy { it.sortOrder }
        val checks = assets.open("constitution/checks.json").bufferedReader().use {
            json.decodeFromString(ListSerializer(ConstitutionCheck.serializer()), it.readText())
        }.sortedBy { it.sortOrder }
        val seeds = assets.open("constitution/ledger.json").bufferedReader().use {
            json.decodeFromString(ListSerializer(ConstitutionLedgerSeed.serializer()), it.readText())
        }.sortedByDescending { it.sortOrder }
        val suggestions = assets.open("constitution/suggestions.json").bufferedReader().use {
            json.decodeFromString(ListSerializer(HouseSuggestion.serializer()), it.readText())
        }
        val chapterFiles = assets.list("constitution/chapters")
            ?.filter { it.endsWith(".md") }
            ?.sorted()
            ?: emptyList()
        val chapters = chapterFiles.mapNotNull { fileName ->
            val raw = assets.open("constitution/chapters/$fileName").bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseChapter(raw)
        }.sortedBy { it.order }

        return ConstitutionRoomData(
            version = version,
            parts = parts,
            chapters = chapters,
            checks = checks,
            ledgerSeeds = seeds,
            suggestions = suggestions,
        )
    }

    private fun parseChapter(raw: String): ConstitutionChapter? {
        val normalized = raw.removePrefix("\uFEFF").replace("\r\n", "\n")
        if (!normalized.startsWith("---\n")) return null
        val end = normalized.indexOf("\n---\n", 4)
        if (end == -1) return null
        val meta = mutableMapOf<String, String>()
        for (line in normalized.substring(4, end).split("\n")) {
            val splitAt = line.indexOf(':')
            if (splitAt == -1) continue
            meta[line.substring(0, splitAt).trim()] = line.substring(splitAt + 1).trim()
        }
        val slug = meta["slug"] ?: return null
        val part = meta["part"] ?: return null
        val title = meta["title"] ?: return null
        val order = meta["order"]?.toIntOrNull() ?: return null
        val minutes = meta["minutes"]?.toIntOrNull() ?: 5
        return ConstitutionChapter(
            slug = slug,
            partSlug = part,
            order = order,
            kicker = meta["kicker"] ?: "",
            title = title,
            summary = meta["summary"] ?: "",
            minutes = minutes,
            body = normalized.substring(end + 5).trim(),
        )
    }

    fun search(rawQuery: String): List<ConstitutionChapter> {
        val needle = rawQuery.trim().lowercase()
        if (needle.isEmpty()) return emptyList()
        return room.chapters.filter { ch ->
            ch.title.lowercase().contains(needle) ||
                ch.summary.lowercase().contains(needle) ||
                ch.body.lowercase().contains(needle) ||
                ch.kicker.lowercase().contains(needle)
        }
    }

    fun snippetFor(chapter: ConstitutionChapter, query: String): String {
        val needle = query.trim().lowercase()
        val at = chapter.body.lowercase().indexOf(needle)
        if (at < 0) return chapter.body.take(160).replace(Regex("\\s+"), " ")
        val start = (at - 40).coerceAtLeast(0)
        val end = (at + needle.length + 100).coerceAtMost(chapter.body.length)
        val prefix = if (start > 0) "…" else ""
        return prefix + chapter.body.substring(start, end).replace(Regex("\\s+"), " ") + "…"
    }

    fun buildFullExport(): String {
        val sb = StringBuilder()
        sb.appendLine("Rakan WS — غرفة الدستور")
        sb.appendLine("إعادة الصياغة والتكليف. هذه ليست شفرة المحرك، وليست إذناً ببناء لعبة.")
        sb.appendLine("الإصدار ${room.version}")
        sb.appendLine()
        sb.appendLine("اقرأ بالترتيب. لا تتخطَّ «ما هذا المشروع ليس إياه». اقتراح المستودعات غير ملزم. قيد الهاتف ملزم. ثبات العالم ملزم.")
        sb.appendLine()
        for (ch in room.chapters) {
            sb.appendLine("# ${ch.kicker} — ${ch.title}")
            sb.appendLine()
            sb.appendLine(ch.summary)
            sb.appendLine()
            sb.appendLine(ch.body)
            sb.appendLine()
            sb.appendLine("---")
            sb.appendLine()
        }
        return sb.toString().trim()
    }

    fun buildLetterExport(): String {
        val letter = room.chapters.find { it.slug == "letter" } ?: return buildFullExport()
        return "# ${letter.title}\n\n${letter.body}"
    }
}
