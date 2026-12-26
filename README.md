# AndroidAuroraOpenGL_DropIn_v29 — Patched Drop-In Files

This zip contains the patched drop-in source files addressing the 5 issues identified for `AndroidAuroraOpenGL_DropIn_v29.zip`:

1. **First-run `NO AUDIO DETECTED` fix** (`app/src/main/java/com/aom/auroravisualiser/audio/AudioEngine.kt`)
   - Gates silence detection behind `val vis = visualizer ?: return` so permission prompts do not trigger the banner.
   - Adds a 1000ms grace period on `start()`.
2. **Central hatch markings / 3D depth occlusion** (`app/src/main/java/com/aom/auroravisualiser/render/NeonCityRenderer.kt`)
   - Removes `uCityData.a` hatch discard in `TRAFFIC_FS` and uses `depthProg` + `GL_DEPTH_TEST` (`GL_LEQUAL`).
3. **Movement-only audio reactivity**
   - Removes `uBass` / `uMid` / `uHigh` / `uBeat` brightness/size pulsing and drives `speedScale` into `dt` for traffic and camera movement.
4. **Two-pass traffic silhouettes**
   - Pass 1: Alpha-blended contact shadow (`y = 0.015f`), lower chassis (`y = 0.04f..0.28f`), and raised cabin (`y = 0.28f..0.50f`).
   - Pass 2: Additive headlight cones and braking-aware tail-light streaks.
5. **Building variation notes** (`PATCH_NOTES_BUILDINGS.md`)
   - Summary of procedural roof profiles, seeded window occupancy/tints, and facade depth for `CityMesh.kt` and `CityAtlas.kt`.
