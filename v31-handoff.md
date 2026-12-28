# AuroraVisualiser Android OpenGL — v31 Handoff State

## Verified Baseline
- Source archive: `AndroidAuroraOpenGL.zip` (intact; 80 non-`.git` files)
- Branch/HEAD: `main`, latest commit msg `neonmakeorbreak`
- Build: `.github/workflows/build-release.yml` (`gradle assembleRelease`, JDK 17, Gradle 8.9, compileSdk/targetSdk 35, minSdk 26)
- Unused file: `app/src/main/java/com/aom/auroravisualiser/render/NeonCityRenderer.kt` (active renderer is `gl/NeonCityRenderer.kt`)
- Broken archive to ignore/delete: `AndroidAuroraOpenGL-patched.zip` (missing all 80 non-`.git` files)

## Delivery Rules
- Output drop-in overlay zip with ONLY modified files under `app/src/main/...` (NO `.git/` folder) so GitHub Desktop shows clean diffs immediately.
- Validate XML well-formedness, Kotlin syntax/braces/symbols, and zip entry hashes before handing over.
- Split into Batch 1 (Manifest/Audio/Media/MainActivity) and Batch 2 (CityAtlas/CityMesh/NeonCityRenderer/AuroraGLRenderer).

## Target Files & Pending v31 Spec
1. `AndroidManifest.xml` — currently `sensorLandscape`. Confirm: desired `screenOrientation` + automotive/distractionOptimized flags.
2. `audio/AudioEngine.kt` — currently `0.1f..3.0f`, linear `bandAvg`. Target: `0.2f..5.0f`, `tanh` soft-knee, RMS+peak blend.
3. `media/NowPlayingBus.kt` & `NowPlayingListenerService.kt` — add playback state tracking + `togglePlayPause`, `skipNext`, `skipPrevious`.
4. `MainActivity.kt` — currently `gainSteps` `0.2f..1.6f`, no overlay. Confirm: exact control panel layout, buttons, open/close trigger (tap/OK/Menu/long-press), D-pad focus highlight, and gain steps up to `5.0f`.
5. `gl/CityAtlas.kt`, `gl/CityMesh.kt`, `gl/NeonCityRenderer.kt` — currently `MAT_COUNT = 6`, fixed `CAM_FOV_DEG = 34f`. Confirm: what the 5 extra materials (`MAT_COUNT = 11`) are and any specific depth/streak/traffic tweaks.
6. `gl/AuroraGLRenderer.kt` — add portrait FOV guard.