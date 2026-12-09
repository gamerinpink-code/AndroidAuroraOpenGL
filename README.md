# AuroraVisualiser TV v2.0 (OpenGL ES 3.0)

Hardware-accelerated 60fps 4K audio visualizer for Android TV & Google TV by **AoM**.

## Features
- **OpenGL ES 3.0 Fragment Shader Pipeline:** 60fps 4K rendering with native GPU glow and zero CPU bottlenecks.
- **6 Audio-Reactive Presets:** Aurora Borealis, 3D Parallax Rain, Oscilloscope Beam, Fireflies Drift, Stardust Warp, and Harmonic Plasma.
- **Fixed Oscilloscope:** Direct 256-sample GPU texture upload with automatic harmonic synthesis fallback when HDMI passthrough mutes raw PCM audio.
- **12 OLED Color Palettes:** Saved automatically per preset across sessions.
- **Automated CI/CD:** GitHub Actions automatically generates the AoM Aurora app icons and 320x180 Android TV Leanback banner, signs the APK, and publishes a GitHub Release on push.

## Remote Controls
- **D-Pad Left / Right:** Switch visual preset
- **D-Pad Up / Down:** Switch color palette (saved per preset)
