# Rakan Studio (Android)

> ### 🚫 قبل أي تعديل أو رفع — لا تحذف ملفات التحديث والنشر
> `.github/` · `scripts/ci/` · `AGENTS.md` · `GEMINI.md` · `restore-pipeline.sh` ·
> `release-notes.json` · `app/src/main/java/com/aistudio/rakanstudio/update/` ·
> `SettingsScreen.kt` · `UpdateViewModel.kt` · `app/src/main/res/xml/file_paths.xml`
>
> أدوات التصدير قد تحذفها عند رفع شجرة مشروع كاملة، فيتوقف وصول التحديثات للهاتف.
> **بعد كل تصدير:** `./restore-pipeline.sh --check` — وللاستعادة: `./restore-pipeline.sh`
>
> التفاصيل الكاملة: [`AGENTS.md`](AGENTS.md) · [`GEMINI.md`](GEMINI.md)

Native **Kotlin + Jetpack Compose** rewrite of `mimr5445-dev/rws2` (**Rakan Motion Studio v5.0.0**), preserving the Arabic RTL visual identity, production studios, catalog, interactive scene studio, and constitution room.

## Core Features

- **Studios Hub**
  - All 5 production modes (`storyboard`, `creator`, `cinematic`, `documentary`, `geopolitical`) and 7 specialized studios (`battle`, `action`, `story`, `strategy`, `explainer`, `history`, `free`).
  - Library statistics overview matching the bundled catalog (`28` characters, `15` vehicles, `16` environments, `14` props, `32` animations, `8` emotions, `22` cameras, `14` music tracks, `12` VFX effects, `9` materials).
  - Bundled studio cover photography and Rakan emblem.

- **Motion Studio**
  - Live interactive 2.5D Jetpack Compose `Canvas` stage driven by a deterministic `SceneEvaluator` (cast interpolation, vehicle motion, facing, actions, fire tracers, VFX bursts, captions, camera modes, and shot fade transitions).
  - Bundled full catalog and all 32 scenario presets loaded from `app/src/main/assets/motion/catalog_and_presets.json`.
  - Multi-shot timeline with lighting presets, LUT/color grading settings, layers, undo/redo history, JSON scenario validator (`rakan.motion` v4/v5), and auto-generated Arabic director guide.
  - Bundled ambient WAV playback (`crowd`, `drums`, `night`, `rain`, `score`, `wind`) via `AmbientAudioPlayer`.
  - Local project save, load, and delete backed by **Room**.

- **Constitution Room**
  - All 17 Arabic Markdown chapters grouped into 7 parts, loaded from `app/src/main/assets/constitution/`.
  - Toggleable understanding checks, seeded and user-authored ledger entries, and 9 suggested `RW-*` repository houses.
  - Per-chapter notes saved locally with **Room**.
  - Full-text search and Copy/Share export briefs.

## Real 3D Studio — استوديو ركان ثلاثي الأبعاد (`app/src/main/assets/studio3d/`)

A full **Three.js (WebGL) production studio** embedded in the app via `WebView` + `WebViewAssetLoader`
(works fully offline; accessible from the Hub card «استوديو ركان ثلاثي الأبعاد»).

- **Bundled asset packs** (free rigged models pulled from public GitHub repositories):
  10 rigged characters (Xbot/Soldier/Michelle Mixamo rigs, RobotExpressive, Quaternius Fox,
  CesiumMan, BrainStem, teaching rigs, ARKit face-capture with 52 blendshapes), 2 cities/places
  (LittlestTokyo, VirtualCity), a vehicle, and 4 HDRIs. See `studio3d/CREDITS.md` for licenses.
- **Smart bones**: auto-detected IK chains (arms/legs) with analytic two-bone IK and draggable
  targets, full skeleton tree, joint markers, SkeletonHelper overlays, direct bone posing.
- **Physics**: verlet spring-bone chains (hair/tails/capes), gravity/wind/stiffness/damping,
  ragdoll collapse with ground collision, morph-target (ARKit) facial controls.
- **Animation lab**: every embedded clip, crossfade blending, playback speed, root motion,
  pose snapshot/restore — a place to test movements and inspect bones/physics live.
- **Director room**: multi-shot timeline, camera keyframes with easing, actor animation cues,
  captions, lighting presets (studio/day/sunset/night/noir), fog & exposure — then play the
  film and **record it to WebM** (MediaRecorder) or export PNG frames / project JSON.
- **Import anything**: drag & drop or URL import for GLB/GLTF/FBX/OBJ/VRM (DRACO + KTX2 +
  Meshopt decoders bundled), auto-scaled and added to the session library.

Standalone development: `cd app/src/main/assets/studio3d && python3 -m http.server 8090`.

## Persistence & Storage

- **Device-local only (Room + KSP)**: Because Firebase setup was declined, cloud sync and authentication are omitted. Projects, chapter notes, check states, and custom ledger entries are stored locally on the device using Room.

## Known Limitations

- The studio viewport uses a 2.5D Jetpack Compose `Canvas` preview instead of the web app's Three.js WebGL 3D renderer.
- Video file export (MP4/WebM) is not implemented in this rewrite.
- No cloud backup, multi-device sync, or Google Sign-In is configured.


## Settings & In-App Updates

- **الإعدادات ← التحديثات** (Settings → Updates): a full update center inside the app.
  - Lists every published version with what was added (`update.json` manifest, newest first).
  - Shows the download size, a green progress bar (percentage + transferred/total + speed).
  - Tapping **«تحميل»** asks *«هل تريد التحديث؟»*, downloads with SHA-256 verification, then hands
    the APK to the **system package installer** via `FileProvider` + `ACTION_VIEW` — the install runs
    in the installer's own process, so it keeps going even if the app is paused or killed.
  - Signed with a single permanent release key, so updates install **over** the current app.

- **Automation**: every push to `main` builds, signs and publishes a new `vX.Y.Z` release plus
  `update.json` (see `.github/workflows/release.yml`). The app reads the stable URL
  `releases/latest/download/update.json` and notifies you when a newer `versionCode` exists.

- **Read this before changing anything**: [`AGENTS.md`](AGENTS.md) — pipeline, versioning rules,
  signing secrets, and the "install outside the app" rule.

## Tech Stack

- Kotlin 2.2.10, AGP 9.1.1, Jetpack Compose + Material 3
- Navigation Compose (type-safe `@Serializable` routes)
- `kotlinx.serialization`, Coroutines / `StateFlow`
- Room 2.7.2 + KSP
- Local bundled fonts: `IBM Plex Sans Arabic` and `Outfit`
- RTL Arabic layout (`LayoutDirection.Rtl`) with dark obsidian & warm amber/brass palette
