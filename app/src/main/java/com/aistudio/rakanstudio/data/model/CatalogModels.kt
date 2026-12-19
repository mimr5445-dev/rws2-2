package com.aistudio.rakanstudio.data.model

import kotlinx.serialization.Serializable

@Serializable
data class StudioProfile(
    val id: String,
    val name: String,
    val en: String,
    val tagline: String,
    val desc: String,
    val accent: String,
    val characters: List<String> = emptyList(),
    val vehicles: List<String> = emptyList(),
    val props: List<String> = emptyList(),
    val environments: List<String> = emptyList(),
    val cameras: List<String> = emptyList(),
    val music: List<String> = emptyList(),
    val animCategory: String = "express",
)

@Serializable
data class CharacterSpec(
    val id: String,
    val name: String,
    val en: String,
    val role: String,
    val group: String,
    val sidecar: String,
    val height: Float = 1f,
    val build: Float = 1f,
    val jacket: Int = 0x25282E,
    val shirt: Int = 0x1A1C20,
    val pants: Int = 0x191B1F,
    val skin: Int = 0xC28F66,
    val hair: Int = 0x161210,
    val accent: Int = 0xD46A29,
    val headgear: String = "none",
    val hairStyle: String = "short",
    val beard: Boolean = false,
    val beardWhite: Boolean = false,
    val cloak: Boolean = false,
    val scarfTail: Boolean = false,
    val robe: Boolean = false,
    val glasses: Boolean = false,
    val prop: String = "none",
    val defaultEmotion: String = "neutral",
)

@Serializable
data class VehicleSpec(
    val id: String,
    val name: String,
    val en: String,
    val role: String,
    val cls: String,
    val sidecar: String,
    val flying: Boolean = false,
    val armed: Boolean = false,
    val defaultWeapon: String = "cannon",
    val speed: Float = 5f,
)

@Serializable
data class PropSpec(
    val id: String,
    val name: String,
    val sidecar: String,
    val destructible: Boolean = false,
)

@Serializable
data class MaterialPresetSpec(
    val id: String,
    val name: String,
    val desc: String,
    val color: String,
    val roughness: Float = 0.5f,
    val metalness: Float = 0.25f,
    val opacity: Float? = null,
)

@Serializable
data class EnvironmentSpec(
    val id: String,
    val name: String,
    val en: String,
    val desc: String,
    val mood: String,
    val time: String,
    val weather: String,
    val indoor: Boolean = false,
    val swatch: List<String> = listOf("#1F1C1A", "#18171A"),
)

@Serializable
data class AnimSpec(
    val id: String,
    val name: String,
    val category: String,
    val desc: String,
)

@Serializable
data class EmotionSpec(
    val id: String,
    val name: String,
    val desc: String,
)

@Serializable
data class CameraModeSpec(
    val id: String,
    val name: String,
    val desc: String,
)

@Serializable
data class MusicTrackSpec(
    val id: String,
    val name: String,
    val sidecar: String,
)

@Serializable
data class VfxEffectSpec(
    val id: String,
    val name: String,
    val desc: String,
)

@Serializable
data class LibraryCounts(
    val characters: Int = 28,
    val vehicles: Int = 15,
    val environments: Int = 16,
    val props: Int = 14,
    val animations: Int = 32,
    val emotions: Int = 8,
    val cameras: Int = 22,
    val music: Int = 14,
    val effects: Int = 12,
    val materials: Int = 9,
)

@Serializable
data class CatalogBundle(
    val version: String,
    val counts: LibraryCounts,
    val productionModeOrder: List<String>,
    val studioOrder: List<String>,
    val studios: Map<String, StudioProfile>,
    val characters: Map<String, CharacterSpec>,
    val characterGroups: Map<String, String>,
    val vehicles: Map<String, VehicleSpec>,
    val vehicleClasses: Map<String, String>,
    val props: Map<String, PropSpec>,
    val materials: Map<String, MaterialPresetSpec>,
    val environments: Map<String, EnvironmentSpec>,
    val timesOfDay: Map<String, String>,
    val weathers: Map<String, String>,
    val animations: Map<String, AnimSpec>,
    val animCategories: Map<String, String>,
    val emotions: Map<String, EmotionSpec>,
    val cameras: Map<String, CameraModeSpec>,
    val musicTracks: Map<String, MusicTrackSpec>,
    val vfxEffects: Map<String, VfxEffectSpec>,
    val scenarioCategories: Map<String, String> = emptyMap(),
    val presets: List<StudioPreset> = emptyList(),
)
