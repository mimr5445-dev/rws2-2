# Rakan Studio (Android)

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

## Persistence & Storage

- **Device-local only (Room + KSP)**: Because Firebase setup was declined, cloud sync and authentication are omitted. Projects, chapter notes, check states, and custom ledger entries are stored locally on the device using Room.

## Known Limitations

- The studio viewport uses a 2.5D Jetpack Compose `Canvas` preview instead of the web app's Three.js WebGL 3D renderer.
- Video file export (MP4/WebM) is not implemented in this rewrite.
- No cloud backup, multi-device sync, or Google Sign-In is configured.

## Tech Stack

- Kotlin 2.2.10, AGP 9.1.1, Jetpack Compose + Material 3
- Navigation Compose (type-safe `@Serializable` routes)
- `kotlinx.serialization`, Coroutines / `StateFlow`
- Room 2.7.2 + KSP
- Local bundled fonts: `IBM Plex Sans Arabic` and `Outfit`
- RTL Arabic layout (`LayoutDirection.Rtl`) with dark obsidian & warm amber/brass palette
