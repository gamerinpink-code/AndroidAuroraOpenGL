# Neon City v33.1 Drop-In Patch (Hyperlapse Trails)

Drop these files over your `AndroidAuroraOpenGL` repo root (preserving paths):
- `app/src/main/java/com/aom/auroravisualiser/gl/CityAtlas.kt`
- `app/src/main/java/com/aom/auroravisualiser/gl/CityMesh.kt`
- `app/src/main/java/com/aom/auroravisualiser/gl/NeonCityRenderer.kt`

What changed:
1. Proper road surface: fine asphalt aggregate grain, manhole covers, curb bevels, richer puddle ripples, and contrast-tuned markings.
2. Building detail & skyline depth: overhead skybridges, vertical neon blade signs, and a 28-block outer horizon silhouette ring.
3. Non-twitchy hyperlapse traffic: low-pass `hyperlapseEnv` smoothing, gentler acceleration/deceleration envelopes, and stretched light ribbons.
4. OLED skybox & dressing: midnight-to-horizon gradient, twinkling starfield, and 4 drifting high-altitude aircraft beacons.
