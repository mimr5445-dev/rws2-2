package com.aistudio.rakanstudio.data.model

/**
 * Curated cinematic lighting rigs and gel color swatches for Key (main) and Back (rim) stage lights.
 */
data class StageLightingPreset(
    val id: String,
    val name: String,
    val rig: StageLightingRig,
)

object StageLightingCatalog {
    val presets: List<StageLightingPreset> = listOf(
        StageLightingPreset(
            id = "cinema_teal_orange",
            name = "سينمائي متباين",
            rig = StageLightingRig(
                keyEnabled = true,
                keyIntensity = 1.35f,
                keyElevation = 32f,
                keyAzimuth = 60f,
                keyColorHex = "#FFD494",
                backEnabled = true,
                backIntensity = 1.25f,
                backElevation = 40f,
                backAzimuth = 235f,
                backColorHex = "#22D3EE",
                ambientIntensity = 0.85f,
                presetId = "cinema_teal_orange",
            ),
        ),
        StageLightingPreset(
            id = "warm_theater",
            name = "مسرح دافئ",
            rig = StageLightingRig(
                keyEnabled = true,
                keyIntensity = 1.45f,
                keyElevation = 48f,
                keyAzimuth = 25f,
                keyColorHex = "#FFE1A8",
                backEnabled = true,
                backIntensity = 1.0f,
                backElevation = 42f,
                backAzimuth = 195f,
                backColorHex = "#F59E0B",
                ambientIntensity = 0.72f,
                presetId = "warm_theater",
            ),
        ),
        StageLightingPreset(
            id = "cyber_neon",
            name = "نيون سايبر",
            rig = StageLightingRig(
                keyEnabled = true,
                keyIntensity = 1.25f,
                keyElevation = 28f,
                keyAzimuth = 88f,
                keyColorHex = "#38BDF8",
                backEnabled = true,
                backIntensity = 1.55f,
                backElevation = 36f,
                backAzimuth = 262f,
                backColorHex = "#F43F5E",
                ambientIntensity = 0.65f,
                presetId = "cyber_neon",
            ),
        ),
        StageLightingPreset(
            id = "golden_hour",
            name = "ساعة ذهبية",
            rig = StageLightingRig(
                keyEnabled = true,
                keyIntensity = 1.4f,
                keyElevation = 18f,
                keyAzimuth = 105f,
                keyColorHex = "#FFA852",
                backEnabled = true,
                backIntensity = 1.15f,
                backElevation = 26f,
                backAzimuth = 278f,
                backColorHex = "#FDE68A",
                ambientIntensity = 1.05f,
                presetId = "golden_hour",
            ),
        ),
        StageLightingPreset(
            id = "moonlit_noir",
            name = "قمري ليلي",
            rig = StageLightingRig(
                keyEnabled = true,
                keyIntensity = 0.95f,
                keyElevation = 52f,
                keyAzimuth = 140f,
                keyColorHex = "#93C5FD",
                backEnabled = true,
                backIntensity = 1.3f,
                backElevation = 38f,
                backAzimuth = 310f,
                backColorHex = "#6366F1",
                ambientIntensity = 0.55f,
                presetId = "moonlit_noir",
            ),
        ),
        StageLightingPreset(
            id = "studio_neutral",
            name = "استوديو محايد",
            rig = StageLightingRig(
                keyEnabled = true,
                keyIntensity = 1.1f,
                keyElevation = 36f,
                keyAzimuth = 45f,
                keyColorHex = "#FFF8EE",
                backEnabled = true,
                backIntensity = 0.7f,
                backElevation = 40f,
                backAzimuth = 220f,
                backColorHex = "#E0F2FE",
                ambientIntensity = 1.15f,
                presetId = "studio_neutral",
            ),
        ),
    )

    val keyColorSwatches: List<String> = listOf(
        "#FFF8EE", "#FFF0D6", "#FFD494", "#FFA852",
        "#FDE68A", "#93C5FD", "#38BDF8", "#A7F3D0",
        "#FBCFE8", "#FCA5A5",
    )

    val backColorSwatches: List<String> = listOf(
        "#40D2F2", "#22D3EE", "#38BDF8", "#6366F1",
        "#A855F7", "#F43F5E", "#F59E0B", "#10B981",
        "#FDE68A", "#FFFFFF",
    )
}
