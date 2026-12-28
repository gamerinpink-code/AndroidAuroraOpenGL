# Neon City v33.1 Handoff

- **Base repo:** `AndroidAuroraOpenGL.zip` (`HEAD` `938c7eb8` / `finally`, Neon City unchanged in that batch).
- **Archive:** `AndroidAuroraOpenGL-NeonCity-v32-dropin.zip`
- **Drop-in files:**
  - `app/src/main/java/com/aom/auroravisualiser/gl/CityAtlas.kt`
  - `app/src/main/java/com/aom/auroravisualiser/gl/CityMesh.kt`
  - `app/src/main/java/com/aom/auroravisualiser/gl/NeonCityRenderer.kt`
  - `README_DROPPIN.md`
  - `handoff.md`

## Changes in v32
- **Road & Wet Surface (`CityAtlas.kt` + `NeonCityRenderer.kt`):** Added fine asphalt aggregate grain, manhole covers, curb bevels, richer puddle ripples, and contrast-tuned road markings/lamp pools.
- **Building Variation & Skyline Depth (`CityMesh.kt`):** Added overhead skybridges across the boulevard/cross-street canyons, emissive vertical neon blade signs, and a 28-block outer skyline silhouette ring.
- **Non-Twitchy Hyperlapse Traffic (`NeonCityRenderer.kt`):** Decoupled traffic kinematics from instantaneous audio peaks using a low-pass `hyperlapseEnv` envelope, gentler acceleration/deceleration limits, and stretched headlight/taillight ribbons.
- **OLED Skybox & Dressing (`NeonCityRenderer.kt`):** Upgraded `COMPOSITE_FS` with a pitch-black zenith-to-horizon gradient, twinkling starfield, palette-tinted horizon glow, and 4 drifting high-altitude aircraft/spinner beacons.

## Remaining Audit Cleanup
- Remove dead/stale `render/NeonCityRenderer.kt`, `app/src/main/assets/shaders/neon_city.frag`, and v29 docs.
- Consolidate `AudioEngine.kt` silence callbacks and hoist `AuroraGLRenderer.kt` warp arrays.

## v33 Hyperlapse Upgrade
- Lifted traffic speedScale to 3.2x-5.5x with simDt cap 0.18s.
- Stretched headlight/taillight ribbons (tailLen up to 24m) and flattened vUv.y falloff in TRAFFIC_LIGHT_FS.
- Fixed `coerceAtIn` typo in `NeonCityRenderer.kt` (`coerceIn(6.0f, 24.0f)`).
