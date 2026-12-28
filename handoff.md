# Neon City v32 Handoff

- Base repo: `AndroidAuroraOpenGL.zip` (`HEAD` `938c7eb8` / `finally`, Neon City unchanged in that batch).
- Drop-in patch files included in this zip:
  - `app/src/main/java/com/aom/auroravisualiser/gl/CityAtlas.kt`
  - `app/src/main/java/com/aom/auroravisualiser/gl/CityMesh.kt`
  - `app/src/main/java/com/aom/auroravisualiser/gl/NeonCityRenderer.kt`
- Remaining cleanup items from audit:
  - Remove dead/stale `render/NeonCityRenderer.kt`, `app/src/main/assets/shaders/neon_city.frag`, v29 docs.
  - Consolidate `AudioEngine.kt` silence callbacks and hoist `AuroraGLRenderer.kt` warp arrays.
