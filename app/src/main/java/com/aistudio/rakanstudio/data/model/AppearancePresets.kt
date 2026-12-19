package com.aistudio.rakanstudio.data.model

/**
 * Curated color palettes, headgear options, and 1-tap outfit presets
 * for customizing 3D characters, vehicles, and props inside the filming stage.
 */
data class OutfitPreset(
    val id: String,
    val name: String,
    val jacketHex: String,
    val pantsHex: String,
    val accentHex: String,
    val headgear: String? = null,
    val cloak: Boolean? = null,
    val scarfTail: Boolean? = null,
    val emissiveAccent: Float = 0.18f,
    val materialId: String = "default",
)

data class HeadgearOption(
    val id: String,
    val label: String,
)

enum class CharacterPart(val label: String) {
    JACKET("المعطف"),
    PANTS("البنطال"),
    SKIN("البشرة"),
    HAIR("الشعر"),
    ACCENT("التفاصيل"),
}

object AppearanceCatalog {
    val outfitPresets: List<OutfitPreset> = listOf(
        OutfitPreset(
            id = "tactical",
            name = "تكتيكي",
            jacketHex = "#28323B",
            pantsHex = "#1A2026",
            accentHex = "#F59E0B",
            headgear = "helmet",
            cloak = false,
            scarfTail = false,
            emissiveAccent = 0.15f,
            materialId = "tactical_polymer",
        ),
        OutfitPreset(
            id = "royal",
            name = "ملكي",
            jacketHex = "#6B1424",
            pantsHex = "#2B1117",
            accentHex = "#EAB308",
            headgear = "crown",
            cloak = true,
            scarfTail = false,
            emissiveAccent = 0.35f,
            materialId = "royal_gold",
        ),
        OutfitPreset(
            id = "desert",
            name = "صحراوي",
            jacketHex = "#B08962",
            pantsHex = "#5A4430",
            accentHex = "#0EA5E9",
            headgear = "keffiyeh",
            cloak = false,
            scarfTail = true,
            emissiveAccent = 0.10f,
            materialId = "desert_sand",
        ),
        OutfitPreset(
            id = "cyber",
            name = "سايبر",
            jacketHex = "#121B2E",
            pantsHex = "#0B101D",
            accentHex = "#22D3EE",
            headgear = "pilot",
            cloak = false,
            scarfTail = true,
            emissiveAccent = 0.85f,
            materialId = "brushed_steel",
        ),
        OutfitPreset(
            id = "stealth",
            name = "الظل",
            jacketHex = "#15171C",
            pantsHex = "#0D0F13",
            accentHex = "#EF4444",
            headgear = "hood",
            cloak = true,
            scarfTail = true,
            emissiveAccent = 0.55f,
            materialId = "tactical_polymer",
        ),
        OutfitPreset(
            id = "medic",
            name = "مسعف",
            jacketHex = "#E5E7EB",
            pantsHex = "#334155",
            accentHex = "#F43F5E",
            headgear = "cap",
            cloak = false,
            scarfTail = false,
            emissiveAccent = 0.25f,
            materialId = "default",
        ),
        OutfitPreset(
            id = "knight",
            name = "فارس",
            jacketHex = "#7C8794",
            pantsHex = "#475569",
            accentHex = "#B91C1C",
            headgear = "knight",
            cloak = true,
            scarfTail = false,
            emissiveAccent = 0.20f,
            materialId = "brushed_steel",
        ),
        OutfitPreset(
            id = "emerald",
            name = "زمردي",
            jacketHex = "#145345",
            pantsHex = "#132A24",
            accentHex = "#FBBF24",
            headgear = "turban",
            cloak = true,
            scarfTail = false,
            emissiveAccent = 0.22f,
            materialId = "default",
        ),
    )

    val headgearOptions: List<HeadgearOption> = listOf(
        HeadgearOption("none", "بلا"),
        HeadgearOption("cap", "قبعة"),
        HeadgearOption("beret", "بيريه"),
        HeadgearOption("helmet", "خوذة"),
        HeadgearOption("pilot", "طيار"),
        HeadgearOption("turban", "عمامة"),
        HeadgearOption("keffiyeh", "غترة"),
        HeadgearOption("hijab", "حجاب"),
        HeadgearOption("hood", "قلنسوة"),
        HeadgearOption("crown", "تاج"),
        HeadgearOption("knight", "فارس"),
        HeadgearOption("hat", "قبعة قش"),
    )

    val garmentSwatches: List<String> = listOf(
        "#1E242D", "#2E3A48", "#3F4E3A", "#6B1424",
        "#8A4B2A", "#B08962", "#145345", "#1D4E7A",
        "#3B2A5A", "#D97706", "#DC2626", "#E5E7EB",
        "#0F172A", "#4B5563", "#0E7490", "#7C8794",
    )

    val skinSwatches: List<String> = listOf(
        "#F3D5BE", "#E7BC99", "#D4A17A", "#C8966E",
        "#B57E55", "#9B6740", "#7D4E2D", "#5C3820",
        "#B8C2CC", "#8FA8B8",
    )

    val hairSwatches: List<String> = listOf(
        "#12100E", "#261B14", "#4A3222", "#6E4A2E",
        "#9A7045", "#C7A46B", "#8E939A", "#E5E7EB",
        "#7F1D1D", "#0E7490",
    )

    val accentSwatches: List<String> = listOf(
        "#FFB000", "#22D3EE", "#F43F5E", "#10B981",
        "#A855F7", "#F97316", "#3B82F6", "#EAB308",
        "#EF4444", "#F8FAFC", "#84CC16", "#06B6D4",
    )

    val objectSwatches: List<String> = listOf(
        "#475569", "#3B4A36", "#1D4E7A", "#6B1424",
        "#B08962", "#D4A644", "#0E7490", "#DC2626",
        "#F97316", "#E5E7EB", "#15171C", "#22D3EE",
    )

    fun swatchesFor(part: CharacterPart): List<String> = when (part) {
        CharacterPart.JACKET, CharacterPart.PANTS -> garmentSwatches
        CharacterPart.SKIN -> skinSwatches
        CharacterPart.HAIR -> hairSwatches
        CharacterPart.ACCENT -> accentSwatches
    }

    fun intToHex(rgb: Int): String = "#%06X".format(rgb and 0xFFFFFF)

    fun randomHexFrom(list: List<String>): String = list.random()
}
