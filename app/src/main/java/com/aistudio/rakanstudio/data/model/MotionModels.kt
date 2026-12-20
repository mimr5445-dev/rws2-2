package com.aistudio.rakanstudio.data.model

import kotlinx.serialization.Serializable

@Serializable
data class BonePoseOverride(
    val headYaw: Float? = null,
    val headPitch: Float? = null,
    val torsoLean: Float? = null,
    val armRaise: Float? = null,
)

@Serializable
data class CharacterAppearance(
    val jacketColor: String? = null,
    val pantsColor: String? = null,
    val skinColor: String? = null,
    val hairColor: String? = null,
    val accentColor: String? = null,
    val headgear: String? = null,
    val cloak: Boolean? = null,
    val scarfTail: Boolean? = null,
    val beard: Boolean? = null,
    val glasses: Boolean? = null,
    val heightScale: Float? = null,
    val buildScale: Float? = null,
    val emissiveAccent: Float? = null,
    val materialTintStrength: Float? = null,
    val outfitPreset: String? = null,
    val vehicleColor: String? = null,
    val propColor: String? = null,
    val cloakColor: String? = null,
    val jacketFinish: String? = null,
    val cloakFinish: String? = null,
    val cloakRoughness: Float? = null,
    val cloakEmissive: Float? = null,
    val garmentRoughness: Float? = null,
)

@Serializable
data class SmartRigConfig(
    val motionEnergy: Float = 1.0f,          // 0.2..1.8 amplitude of domino wave
    val animeSnap: Float = 0.55f,            // 0.0 (smooth realistic) .. 1.0 (snappy anime hold+overshoot)
    val waveDelay: Float = 0.14f,            // 0.0..0.35s domino phase offset cascading down bones
    val locomotionWeight: Float = 1.0f,      // 0..1 pelvis + legs + bounce layer
    val actionWeight: Float = 1.0f,          // 0..1 spine + chest + arms upper-body action layer
    val emotionWeight: Float = 0.85f,        // 0..1 breathing & emotion posture offset
    val secondaryPhysicsWeight: Float = 1.0f,// 0..1.5 cloak/scarf/hair spring chain lag
    val faceWeight: Float = 1.0f,            // 0..1 blink, brow tilt, gaze, jaw/mouth
    val autoBlink: Boolean = true,
    val lookAtIntensity: Float = 0.85f,      // 0..1 eye/head gaze intensity
    val activeCycle: String? = null,         // optional continuous preview/loop wave program
    val surfaceGrounding: Boolean = true,    // auto foot-locking & anti-penetration on ground/platforms
    val footLockStrength: Float = 1.0f,      // 0..1 strength of pelvis/ankle grounding solver
    val clothStiffness: Float = 0.55f,       // 0.15 (light silk) .. 1.0 (heavy armor cloak)
    val clothDamping: Float = 0.42f,         // 0.10 (bouncy anime) .. 0.90 (heavy damped)
    val windStrength: Float = 0.35f,         // 0.0 (calm) .. 1.5 (strong gale)
    val clothResponsiveness: Float = 1.15f,  // 0.3 (subtle) .. 2.0 (dramatic inertia whip)
    val clothPreset: String = "balanced",    // "silk" | "balanced" | "hero_anime" | "heavy" | "storm"
)

@Serializable
data class CastMember(
    val id: String,
    val asset: String,
    val kind: String, // "character" | "vehicle" | "prop"
    val label: String? = null,
    val x: Float = 0f,
    val y: Float? = null,
    val z: Float = 0f,
    val facing: Float = 0f,
    val scale: Float? = null,
    val material: String? = null,
    val emotion: String? = null,
    val bones: BonePoseOverride? = null,
    val appearance: CharacterAppearance? = null,
    val smartRig: SmartRigConfig? = null,
    val locked: Boolean? = null,
    val visible: Boolean? = null,
)

@Serializable
data class LightSpec(
    val id: String,
    val name: String,
    val type: String, // "ambient" | "directional" | "point" | "spot" | "area"
    val enabled: Boolean = true,
    val color: String = "#FFF0D6",
    val temperature: Int = 5500,
    val intensity: Float = 1f,
    val x: Float = 0f,
    val y: Float = 6f,
    val z: Float = 0f,
    val targetX: Float = 0f,
    val targetY: Float = 0f,
    val targetZ: Float = 0f,
    val distance: Float = 40f,
    val angle: Float = 45f,
    val penumbra: Float = 0.5f,
    val castShadow: Boolean = false,
)

@Serializable
data class ShadowSettings(
    val enabled: Boolean = true,
    val softShadows: Boolean = true,
    val resolution: Int = 1024,
    val bias: Float = -0.0008f,
    val intensity: Float = 0.85f,
)

@Serializable
data class StageLightingRig(
    val keyEnabled: Boolean = true,
    val keyIntensity: Float = 1.0f,
    val keyElevation: Float = 28f,
    val keyAzimuth: Float = 78f,
    val keyColorHex: String = "#FFF0D6",
    val backEnabled: Boolean = true,
    val backIntensity: Float = 0.85f,
    val backElevation: Float = 38f,
    val backAzimuth: Float = 235f,
    val backColorHex: String = "#40D2F2",
    val ambientIntensity: Float = 1.0f,
    val presetId: String? = null,
)

@Serializable
data class ShotLightingConfig(
    val preset: String = "studio",
    val lights: List<LightSpec> = emptyList(),
    val shadows: ShadowSettings = ShadowSettings(),
    val stageRig: StageLightingRig? = null,
)

@Serializable
data class ColorWheelValues(
    val r: Float = 0f,
    val g: Float = 0f,
    val b: Float = 0f,
)

@Serializable
data class ColorGradeSettings(
    val lut: String = "none",
    val exposure: Float = 0f,
    val contrast: Float = 0.05f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val whites: Float = 0f,
    val blacks: Float = 0f,
    val saturation: Float = 1f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val vibrance: Float = 0.05f,
    val gamma: Float = 1f,
    val hue: Float = 0f,
    val lift: ColorWheelValues = ColorWheelValues(),
    val gammaWheel: ColorWheelValues = ColorWheelValues(),
    val gain: ColorWheelValues = ColorWheelValues(),
    val curveMid: Float = 0.05f,
)

@Serializable
data class PostProcessSettings(
    val bloom: Boolean = true,
    val bloomStrength: Float = 0.28f,
    val bloomRadius: Float = 0.55f,
    val bloomThreshold: Float = 0.92f,
    val vignette: Boolean = true,
    val vignetteStrength: Float = 0.24f,
    val dof: Boolean = false,
    val dofFocus: Float = 9f,
    val dofAperture: Float = 0.00018f,
    val motionBlur: Boolean = false,
    val motionBlurAmount: Float = 0.25f,
    val ssao: Boolean = false,
    val ssaoIntensity: Float = 0.4f,
    val grain: Boolean = false,
    val grainAmount: Float = 0.05f,
    val chromaticAberration: Boolean = false,
    val chromaticAmount: Float = 0.002f,
    val sharpen: Boolean = false,
    val sharpenAmount: Float = 0.2f,
    val toneMapping: String = "aces",
    val fogEnabled: Boolean = true,
    val fogDensity: Float = 0.012f,
    val fogColor: String = "#1B2430",
    val colorCorrection: Boolean = true,
    val dofAutoFocus: Boolean = false,
    val volumetricLighting: Boolean = true,
    val volumetricIntensity: Float = 0.62f,
    val sunGlareEnabled: Boolean = true,
    val sunGlareIntensity: Float = 0.68f,
    val dustMotesEnabled: Boolean = true,
    val dustMotesDensity: Float = 0.65f,
)

@Serializable
data class LayerTransform(
    val x: Float = 0f,
    val y: Float = 0f,
    val scale: Float = 1f,
    val rotation: Float = 0f,
)

@Serializable
data class LayerCrop(
    val top: Float = 0f,
    val right: Float = 0f,
    val bottom: Float = 0f,
    val left: Float = 0f,
)

@Serializable
data class LayerSpec(
    val id: String,
    val name: String,
    val kind: String,
    val visible: Boolean = true,
    val locked: Boolean = false,
    val opacity: Float = 1f,
    val blendMode: String = "normal",
    val group: String? = null,
    val order: Int = 0,
    val transform: LayerTransform = LayerTransform(),
    val crop: LayerCrop = LayerCrop(),
    val maskShape: String = "none",
    val backdropColorA: String? = null,
    val backdropColorB: String? = null,
    val backdropImageUrl: String? = null,
    val titleText: String? = null,
    val titleSub: String? = null,
    val titleColor: String? = null,
)

@Serializable
data class ShotCameraSettings(
    val mode: String = "establishing",
    val target: String? = null,
    val focalLength: Float = 38f,
    val fov: Float? = null,
    val shake: Float = 0f,
)

@Serializable
data class CustomSetBlock(
    val id: String,
    val kind: String = "building", // building, tower, wall, arch, pillar, stage_platform, curtain, truss_light, street_lamp, tree, barrier, screen, bench, fountain
    val label: String = "مجسم",
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f,
    val rotY: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val scaleZ: Float = 1f,
    val colorHex: String = "#334155",
    val emissive: Boolean = false,
)

@Serializable
data class CustomLocationBundle(
    val format: String = "rakan.location",
    val version: Int = 1,
    val name: String,
    val category: String = "custom",
    val skyHex: String = "#1D2A3F",
    val groundHex: String = "#1E242E",
    val blocks: List<CustomSetBlock> = emptyList(),
)

@Serializable
data class SavedActorLook(
    val castId: String,
    val asset: String,
    val kind: String = "character",
    val label: String? = null,
    val material: String? = null,
    val appearance: CharacterAppearance? = null,
    val smartRig: SmartRigConfig? = null,
)

@Serializable
data class LookAndLightingBundle(
    val format: String = "rakan.lookpreset",
    val version: Int = 1,
    val name: String = "إعدادات المظهر والإضاءة",
    val savedAt: Long = 0L,
    val timeOfDay: String? = null,
    val stageRig: StageLightingRig? = null,
    val actors: List<SavedActorLook> = emptyList(),
)

@Serializable
data class ShotDefinition(
    val id: String,
    val title: String,
    val start: Float = 0f,
    val duration: Float = 4f,
    val transition: String = "cut",
    val transitionDur: Float = 0.4f,
    val camera: ShotCameraSettings = ShotCameraSettings(),
    val lighting: ShotLightingConfig = ShotLightingConfig(),
    val colorGrading: ColorGradeSettings = ColorGradeSettings(),
    val postProcessing: PostProcessSettings = PostProcessSettings(),
    val layers: List<LayerSpec> = emptyList(),
    val speed: Float = 1f,
    val speedCurve: String = "constant", // constant | slow_in | dip_mid
    val aspectMask: String = "none", // none | cinema_239 | wide_169 | vertical_916
    val cameraMove: String = "static", // static | dolly_in | dolly_out | orbit_360 | crane_rise | low_angle | over_shoulder | tracking | handheld | whip_pan | dutch_tilt | drone_top
)

@Serializable
data class CameraKeyframe(
    val id: String,
    val t: Float,
    val x: Float,
    val y: Float,
    val z: Float,
    val lookX: Float,
    val lookY: Float,
    val lookZ: Float,
    val focalLength: Float = 38f,
    val easing: String = "easeInOut",
)

@Serializable
data class AudioClipSpec(
    val id: String,
    val name: String,
    val bus: String = "music",
    val t: Float = 0f,
    val dur: Float = 4f,
    val volume: Float = 0.8f,
    val fadeIn: Float = 0.3f,
    val fadeOut: Float = 0.5f,
    val muted: Boolean = false,
    val solo: Boolean? = null,
    val storageKey: String? = null,
    val builtinTrack: String? = null,
    val filePath: String? = null,
)

@Serializable
data class MotionEvent(
    val id: String? = null,
    val t: Float = 0f,
    val type: String, // "move" | "action" | "vehicle_move" | "fire" | "vfx" | "camera" | "music" | "caption"
    val actor: String? = null,
    val toX: Float? = null,
    val toY: Float? = null,
    val toZ: Float? = null,
    val speed: String? = null,
    val dur: Float? = null,
    val emotion: String? = null,
    val anim: String? = null,
    val lookAt: String? = null,
    val weapon: String? = null,
    val targetX: Float? = null,
    val targetZ: Float? = null,
    val effect: String? = null,
    val x: Float? = null,
    val z: Float? = null,
    val scale: Float? = null,
    val intensity: Float? = null,
    val mode: String? = null,
    val target: String? = null,
    val focalLength: Float? = null,
    val track: String? = null,
    val volume: Float? = null,
    val fade: Float? = null,
    val text: String? = null,
    val easing: String? = null,
    val blendIn: Float? = null,
    val blendOut: Float? = null,
    val layerWeight: Float? = null,
)

@Serializable
data class MusicSettings(
    val track: String = "epic_tension",
    val volume: Float = 0.45f,
    val fadeIn: Float = 1.2f,
    val fadeOut: Float = 1.5f,
)

@Serializable
data class ProjectSettings(
    val fps: Int = 30,
    val aspect: String = "16:9",
    val quality: String = "preview",
    val loopEnabled: Boolean = false,
    val loopStart: Float = 0f,
    val loopEnd: Float = 16f,
    val showGrid: Boolean = false,
    val showGizmos: Boolean = true,
)

@Serializable
data class WeatherPhysicsSettings(
    val intensity: Float = 0.78f,
    val windDirectionDeg: Float = 35f,
    val windSpeed: Float = 0.68f,
    val fogDensity: Float = 0.35f,
    val wetnessAmount: Float = 0.70f,
    val snowAccumulation: Float = 0.58f,
    val physicalInteraction: Boolean = true,
    val allowOnStage: Boolean = true,
)

@Serializable
data class MotionScenario(
    val format: String = "rakan.motion",
    val version: Int = 5,
    val title: String,
    val environment: String,
    val timeOfDay: String? = null,
    val weather: String? = null,
    val weatherSettings: WeatherPhysicsSettings? = null,
    val duration: Float = 16f,
    val music: MusicSettings = MusicSettings(),
    val cast: List<CastMember> = emptyList(),
    val events: List<MotionEvent> = emptyList(),
    val shots: List<ShotDefinition>? = null,
    val cameraKeys: List<CameraKeyframe>? = null,
    val audioClips: List<AudioClipSpec>? = null,
    val settings: ProjectSettings? = null,
    val customBlocks: List<CustomSetBlock>? = null,
    val customLocationId: String? = null,
)

@Serializable
data class StudioPreset(
    val id: String,
    val studio: String,
    val category: String,
    val blurb: String,
    val scenario: MotionScenario,
)

sealed class ValidationResult {
    data class Valid(val scenario: MotionScenario) : ValidationResult()
    data class Invalid(val error: String) : ValidationResult()
}
