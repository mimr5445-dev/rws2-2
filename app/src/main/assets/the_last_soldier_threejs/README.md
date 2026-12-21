# THE LAST SOLDIER (آخر جندي) — Three.js + Rakan Open Universal Engine

Complete modular Three.js production project implementing:
1. **Universal Entity System (ECS)** — `src/engine/EntitySystem.js`
2. **Capability Registry** — `src/engine/CapabilityRegistry.js`
3. **Hierarchical Scene Graph** — `src/engine/SceneGraph.js`
4. **Smart Prefabs** — `src/engine/SmartPrefabLibrary.js`
5. **Open Asset Importer (GLB / GLTF / OBJ)** — `src/engine/OpenAssetImporter.js`
6. **90-second (2,160 frames @ 24 FPS, 1920×1080) deterministic film pipeline** — `src/core/`, `src/environment/`, `src/characters/`, `src/cinematography/`, `src/physics/`, `src/effects/`, `src/lighting/`, `src/audio/`, `src/production/`, `src/timeline/`.

## Quick Start
```bash
npm install
npm run dev
```

## Final MP4 Assembly (FFmpeg H.264 + 48 kHz Stereo AAC)
```bash
npm run render:frames
npm run assemble:mp4
```
