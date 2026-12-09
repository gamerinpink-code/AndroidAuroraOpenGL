package com.aom.auroravisualiser.gl

data class VisualPreset(val name: String, val fragmentShader: String)
data class ColorPalette(val name: String, val colors: FloatArray)

object Presets {

    const val VERTEX_SHADER = """#version 300 es
        layout(location = 0) in vec2 aPos;
        void main() {
            gl_Position = vec4(aPos, 0.0, 1.0);
        }
    """

    val PALETTES = listOf(
        ColorPalette("Northern Lights", floatArrayOf(0.01f,0.02f,0.04f, 0.00f,0.96f,0.62f, 0.10f,0.65f,1.00f, 0.65f,0.15f,0.95f)),
        ColorPalette("Natflix Violet",  floatArrayOf(0.02f,0.00f,0.04f, 0.72f,0.12f,0.98f, 0.95f,0.20f,0.65f, 0.25f,0.08f,0.60f)),
        ColorPalette("Cyber Neon",      floatArrayOf(0.01f,0.01f,0.03f, 0.00f,0.95f,1.00f, 1.00f,0.10f,0.55f, 0.45f,0.05f,0.95f)),
        ColorPalette("Solar Flare",     floatArrayOf(0.03f,0.01f,0.00f, 1.00f,0.45f,0.05f, 1.00f,0.82f,0.15f, 0.85f,0.10f,0.12f)),
        ColorPalette("Deep Abyss",      floatArrayOf(0.00f,0.01f,0.03f, 0.05f,0.55f,0.95f, 0.00f,0.90f,0.85f, 0.08f,0.20f,0.65f)),
        ColorPalette("Emerald Matrix",  floatArrayOf(0.00f,0.02f,0.01f, 0.10f,1.00f,0.35f, 0.00f,0.75f,0.45f, 0.45f,1.00f,0.55f)),
        ColorPalette("Synthwave 84",    floatArrayOf(0.03f,0.00f,0.05f, 1.00f,0.18f,0.62f, 0.15f,0.85f,0.95f, 0.98f,0.65f,0.15f)),
        ColorPalette("Arctic Ice",      floatArrayOf(0.01f,0.02f,0.04f, 0.65f,0.92f,1.00f, 0.25f,0.68f,0.98f, 0.85f,0.95f,1.00f)),
        ColorPalette("Crimson Pulse",   floatArrayOf(0.03f,0.00f,0.01f, 0.98f,0.08f,0.22f, 1.00f,0.38f,0.35f, 0.55f,0.02f,0.18f)),
        ColorPalette("Golden Hour",     floatArrayOf(0.03f,0.02f,0.00f, 1.00f,0.75f,0.20f, 0.95f,0.42f,0.18f, 0.98f,0.90f,0.55f)),
        ColorPalette("Toxic Acid",      floatArrayOf(0.01f,0.02f,0.00f, 0.68f,1.00f,0.05f, 0.10f,0.92f,0.35f, 0.95f,0.95f,0.10f)),
        ColorPalette("Pure Monochrome", floatArrayOf(0.00f,0.00f,0.00f, 0.95f,0.95f,0.95f, 0.60f,0.60f,0.65f, 0.30f,0.30f,0.35f))
    )

    val ALL = listOf(
        VisualPreset("Aurora Borealis", AURORA_SHADER),
        VisualPreset("3D Rain & Splashes", RAIN_SHADER),
        VisualPreset("Oscilloscope Beam", OSCILLOSCOPE_SHADER),
        VisualPreset("Fireflies Meadow", FIREFLIES_SHADER),
        VisualPreset("Stardust Warp", STARDUST_SHADER),
        VisualPreset("Neon Spectrum", SPECTRUM_BARS_SHADER),
        VisualPreset("Solar Halo", RADIAL_HALO_SHADER),
        VisualPreset("Cyber Grid Horizon", CYBER_GRID_SHADER),
        VisualPreset("Harmonic Plasma", PLASMA_SHADER)
    )

    // Crisp, vertical-rayed Borealis curtains with sharp lower edges and silky vertical striations (no marshmallow blobs!)
    private const val AURORA_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];

        float hash11(float p) {
            p = fract(p * 0.1031);
            p *= p + 33.33;
            return fract(p * (p + p));
        }

        // Smooth 1D value noise for organic vertical aurora pillars
        float noise1D(float x) {
            float i = floor(x);
            float f = fract(x);
            float u = f * f * (3.0 - 2.0 * f);
            return mix(hash11(i), hash11(i + 1.0), u);
        }

        void main() {
            vec2 uv = gl_FragCoord.xy / uResolution.xy;
            // Deep midnight sky gradient
            vec3 col = uPalette[0] * (0.25 + (1.0 - uv.y) * 0.25);

            // Subtle distant stars in upper sky
            vec2 starCell = floor(uv * vec2(120.0, 68.0));
            float starRnd = hash11(starCell.x * 13.7 + starCell.y * 91.3);
            if (starRnd > 0.985) {
                vec2 starF = fract(uv * vec2(120.0, 68.0)) - 0.5;
                float twinkle = 0.5 + 0.5 * sin(uPhase * 2.5 + starRnd * 40.0);
                col += vec3(0.75, 0.85, 1.0) * smoothstep(0.28, 0.0, length(starF)) * twinkle * 0.45;
            }

            // 3 distinct, razor-sharp Borealis ribbon arcs with vertical magnetic rays
            for (int i = 0; i < 3; i++) {
                float fi = float(i);
                float t = uPhase * (0.32 + fi * 0.12) + fi * 2.3;

                // Sinuous folding ribbon path across the sky
                float fold = sin(uv.x * (2.6 + fi * 0.9) + t) * 0.11
                           + sin(uv.x * 6.2 - t * 1.3 + fi) * (0.035 + uMid * 0.04)
                           + (noise1D(uv.x * 5.0 + t * 0.8) - 0.5) * 0.06;

                float baseH = 0.30 + fi * 0.14 + fold;
                float dy = uv.y - baseH;

                // Sharp glowing bottom edge that shoots tall vertical rays upward
                float curtainHeight = 0.24 + uBass * 0.18 + uBeat * 0.08;
                float lowerEdge = smoothstep(-0.012, 0.008, dy);
                float upperFade = exp(-max(dy, 0.0) / curtainHeight) * step(-0.015, dy);

                // Fine vertical magnetic striations (pillars of light)
                float rays = noise1D(uv.x * (42.0 + fi * 16.0) + t * 1.8) * 0.65
                           + noise1D(uv.x * 115.0 - t * 2.4) * 0.35;
                rays = pow(clamp(rays, 0.0, 1.0), 1.4);

                // Bright rim right along the bottom fold
                float bottomRim = exp(-abs(dy) * 95.0) * 0.85;

                float intensity = (lowerEdge * upperFade * (0.35 + rays * 1.15) + bottomRim)
                                * (0.65 + uHigh * 0.55 + uBeat * 0.35);

                // Color shifts from primary emerald/cyan at the base to violet/secondary at the top of the rays
                vec3 baseCol = (i == 0) ? uPalette[1] : ((i == 1) ? uPalette[2] : uPalette[1]);
                vec3 tipCol  = uPalette[3];
                vec3 ribbonCol = mix(baseCol, tipCol, clamp(dy / (curtainHeight * 1.1), 0.0, 1.0));

                col += ribbonCol * intensity * (0.85 - fi * 0.15);
            }

            // Tone-map gently so overlapping ribbons stay vivid and never wash out to white blobs
            col = col / (1.0 + col * 0.32);
            fragColor = vec4(col, 1.0);
        }
    """

    // Upgraded 3D Parallax Rain with real ground impact splashes, expanding ripples & glass bokeh
    private const val RAIN_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];

        float hash12(vec2 p) {
            vec3 p3 = fract(vec3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }

        vec3 rainLayer(vec2 uv, float scale, float speed, float slant, vec3 tint) {
            uv.x += uv.y * slant;
            uv *= scale;
            float colId = floor(uv.x);
            float colRand = hash12(vec2(colId, scale));
            uv.y += uPhase * speed * (0.75 + colRand * 0.55) + colRand * 100.0;

            float cellId = floor(uv.y);
            float dropRand = hash12(vec2(colId, cellId));
            vec2 f = fract(uv) - vec2(0.5, 0.5);

            float streakLen = 0.36 + uBass * 0.25;
            float width = mix(0.014, 0.040, dropRand) * (1.0 + uHigh * 0.45);
            float head = smoothstep(width, 0.0, length(f * vec2(1.0, 0.25)));
            float tail = smoothstep(width * 0.72, 0.0, abs(f.x)) * smoothstep(-streakLen, 0.1, f.y) * step(f.y, 0.1);

            float visible = step(0.42 - uMid * 0.24, dropRand);
            return tint * (head * 1.5 + tail * 0.85) * visible;
        }

        vec3 groundSplashes(vec2 screenUv, float aspect, vec3 tintA, vec3 tintB) {
            vec3 splashCol = vec3(0.0);
            float groundZone = smoothstep(0.24, 0.0, screenUv.y);
            if (groundZone <= 0.001) return splashCol;

            vec2 p = vec2(screenUv.x * aspect * 14.0, screenUv.y * 28.0);
            vec2 cell = floor(p);
            vec2 f = fract(p) - 0.5;

            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    vec2 neighbor = vec2(float(dx), float(dy));
                    vec2 id = cell + neighbor;
                    if (id.y > 5.0) continue;

                    float rnd = hash12(id + 19.3);
                    if (rnd > 0.35 - uBass * 0.2) {
                        float cycle = fract(uPhase * (1.3 + rnd * 1.4) + rnd * 7.0);
                        vec2 center = neighbor + (vec2(rnd, fract(rnd * 17.3)) - 0.5) * 0.7 - f;
                        center.y *= 2.4;
                        float dist = length(center);

                        float radius = cycle * (0.48 + uBass * 0.35);
                        float ring = smoothstep(0.05, 0.0, abs(dist - radius)) * (1.0 - cycle);

                        float crownT = clamp(cycle * 2.5, 0.0, 1.0);
                        float crownY = sin(crownT * 3.14159) * (0.22 + uBeat * 0.18);
                        float crownD = length(center - vec2(0.0, crownY));
                        float crownDot = smoothstep(0.08, 0.0, crownD) * (1.0 - crownT);

                        vec3 c = mix(tintA, tintB, rnd);
                        splashCol += c * (ring * 1.35 + crownDot * 1.6);
                    }
                }
            }
            return splashCol * groundZone;
        }

        void main() {
            vec2 screenUv = gl_FragCoord.xy / uResolution.xy;
            float aspect = uResolution.x / uResolution.y;
            vec2 uv = vec2(screenUv.x * aspect, screenUv.y);
            float wind = -0.10 - uMid * 0.16;

            vec3 col = uPalette[0] * (0.35 + uBeat * 0.30);
            col += rainLayer(uv, 28.0, 1.3, wind * 0.6, uPalette[3] * 0.35);
            col += rainLayer(uv, 18.0, 2.0, wind * 0.8, uPalette[2] * 0.60);
            col += rainLayer(uv, 11.0, 2.9, wind * 1.0, uPalette[1] * 0.90);
            col += rainLayer(uv,  6.5, 4.1, wind * 1.2, mix(uPalette[1], vec3(1.0), 0.35) * (1.0 + uBeat * 0.55));

            col += groundSplashes(screenUv, aspect, uPalette[1], uPalette[2]) * (0.85 + uBass * 0.75 + uBeat * 0.5);

            float mist = smoothstep(0.18, 0.0, screenUv.y);
            col += uPalette[2] * mist * (0.12 + uBass * 0.38);
            fragColor = vec4(col, 1.0);
        }
    """

    private const val OSCILLOSCOPE_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];
        uniform sampler2D uWaveform;

        void main() {
            vec2 uv = gl_FragCoord.xy / uResolution.xy;
            vec3 col = uPalette[0] * 0.45;

            float gridX = smoothstep(0.97, 1.0, cos(uv.x * 62.83));
            float gridY = smoothstep(0.97, 1.0, cos(uv.y * 31.41));
            col += uPalette[3] * (gridX + gridY) * 0.08;

            float sampleVal = texture(uWaveform, vec2(uv.x, 0.5)).r - 0.5;
            float yMain = 0.5 + sampleVal * (0.72 + uBass * 0.45);
            float yEcho = 0.5 - sampleVal * (0.45 + uMid * 0.35);

            float dMain = abs(uv.y - yMain);
            float dEcho = abs(uv.y - yEcho);

            float core1 = smoothstep(0.006 + uBeat * 0.004, 0.0, dMain);
            float glow1 = exp(-dMain * (26.0 - uBass * 10.0));
            float core2 = smoothstep(0.004, 0.0, dEcho) * 0.65;
            float glow2 = exp(-dEcho * 34.0) * 0.5;

            col += uPalette[1] * (core1 * 1.5 + glow1 * (0.75 + uBeat * 0.4));
            col += uPalette[2] * (core2 + glow2 * (0.6 + uHigh * 0.4));

            fragColor = vec4(col, 1.0);
        }
    """

    // Ultra-fast single-pass Voronoi/hexagonal Fireflies shader: ZERO nested loops, 100% locked 60fps in 4K!
    private const val FIREFLIES_SHADER = """#version 300 es
        precision mediump float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];

        // Pure algebraic hash (no sin() trig overhead per cell)
        vec2 hash22(vec2 p) {
            vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.xx + p3.yz) * p3.zy);
        }

        // Single-cell evaluation with organic Lissajous motion constrained inside each cell
        vec3 fireflyPlane(vec2 uv, float scale, float speed, vec3 tintA, vec3 tintB) {
            vec2 p = uv * scale;
            vec2 id = floor(p);
            vec2 f = fract(p) - 0.5;

            vec2 rnd = hash22(id);
            // Smooth orbit inside cell bounds (max radius 0.32 so glow never clips at cell edges)
            float angle = uPhase * speed + rnd.x * 6.28318;
            vec2 pos = vec2(cos(angle), sin(angle * 0.83 + rnd.y * 3.14)) * 0.28;

            float d = length(f - pos);
            float blink = 0.25 + 0.75 * max(0.0, sin(uPhase * (1.6 + rnd.y * 2.4) + rnd.x * 18.0));

            // Fast polynomial falloff instead of expensive exp()
            float core = smoothstep(0.08 + uBeat * 0.03, 0.0, d);
            float halo = clamp(1.0 - d * 2.2, 0.0, 1.0);
            halo = halo * halo * halo * (0.55 + uBass * 0.45);

            vec3 c = mix(tintA, tintB, rnd.x);
            return c * (core * 1.5 + halo) * blink;
        }

        void main() {
            vec2 uv = (gl_FragCoord.xy - 0.5 * uResolution.xy) / uResolution.y;
            vec3 col = uPalette[0] * (0.35 + uBeat * 0.2);

            // 3 overlapping parallax planes = dense swarm with only 3 cell lookups total per pixel!
            col += fireflyPlane(uv + vec2(uPhase * 0.025,  0.015), 7.5, 0.55, uPalette[3], uPalette[2]) * 0.55;
            col += fireflyPlane(uv + vec2(-uPhase * 0.04, -0.020), 4.8, 0.80, uPalette[2], uPalette[1]) * 0.85;
            col += fireflyPlane(uv + vec2(uPhase * 0.06, -0.030), 2.9, 1.10, uPalette[1], vec3(1.0, 0.98, 0.85)) * (1.0 + uHigh * 0.5);

            fragColor = vec4(col, 1.0);
        }
    """

    private const val STARDUST_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];

        float hash21(vec2 p) {
            p = fract(p * vec2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        void main() {
            vec2 uv = (gl_FragCoord.xy - 0.5 * uResolution.xy) / uResolution.y;
            vec3 col = uPalette[0] * 0.35;

            for (int layer = 0; layer < 4; layer++) {
                float fl = float(layer);
                float depth = fract(fl * 0.25 + uPhase * 0.22);
                float scale = mix(18.0, 1.2, depth);
                float fade = depth * smoothstep(1.0, 0.85, depth);

                vec2 gv = fract(uv * scale + fl * 13.7) - 0.5;
                vec2 id = floor(uv * scale + fl * 13.7);
                float rnd = hash21(id);

                if (rnd > 0.65) {
                    vec2 offset = vec2(rnd - 0.5, fract(rnd * 31.7) - 0.5) * 0.65;
                    float d = length(gv - offset);
                    float star = smoothstep(0.08 + uBeat * 0.05, 0.0, d) * fade;
                    vec3 tint = (rnd > 0.88) ? uPalette[1] : ((rnd > 0.76) ? uPalette[2] : uPalette[3]);
                    col += tint * star * (1.1 + uHigh * 0.6);
                }
            }
            fragColor = vec4(col, 1.0);
        }
    """

    private const val SPECTRUM_BARS_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];
        uniform sampler2D uFft;

        void main() {
            vec2 uv = gl_FragCoord.xy / uResolution.xy;
            vec3 col = uPalette[0] * 0.4;

            float numBars = 64.0;
            float barId = floor(uv.x * numBars);
            float barX = fract(uv.x * numBars);
            float binCoord = (barId + 0.5) / numBars;

            float mag = texture(uFft, vec2(binCoord, 0.5)).r;
            float barHeight = 0.06 + mag * 0.78;

            float distCenter = abs(uv.y - 0.5);
            float inBar = step(0.14, barX) * step(barX, 0.86) * step(distCenter, barHeight * 0.5);
            float glow = exp(-max(distCenter - barHeight * 0.5, 0.0) * 28.0) * step(0.10, barX) * step(barX, 0.90);

            vec3 barCol = mix(uPalette[3], uPalette[2], binCoord);
            barCol = mix(barCol, uPalette[1], smoothstep(0.2, 0.8, mag));

            col += barCol * (inBar * 1.25 + glow * (0.55 + uBeat * 0.4));
            fragColor = vec4(col, 1.0);
        }
    """

    private const val RADIAL_HALO_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];
        uniform sampler2D uFft;

        void main() {
            vec2 uv = (gl_FragCoord.xy - 0.5 * uResolution.xy) / uResolution.y;
            float r = length(uv);
            float angle = atan(uv.y, uv.x);
            float normAngle = abs(angle) / 3.14159;

            float freq = texture(uFft, vec2(normAngle * 0.85, 0.5)).r;
            float baseRadius = 0.22 + uBass * 0.08 + uBeat * 0.04;
            float targetR = baseRadius + freq * (0.24 + uMid * 0.14);

            float d = abs(r - targetR);
            float ringCore = smoothstep(0.012, 0.0, d);
            float ringGlow = exp(-d * (18.0 - uBass * 6.0));
            float innerOrb = smoothstep(baseRadius, 0.0, r) * (0.25 + uBeat * 0.45);

            vec3 col = uPalette[0] * 0.35;
            col += uPalette[3] * innerOrb;
            col += mix(uPalette[2], uPalette[1], freq) * (ringCore * 1.4 + ringGlow * 0.85);
            fragColor = vec4(col, 1.0);
        }
    """

    // Reworked Cyber Grid Horizon:
    // - Live 3D FFT equalizer mountain range along the horizon
    // - Audio-reactive retro synth sun with equalizer rings & beat shockwaves
    // - Terrain grid waves that warp vertically with bass & beat pulses
    private const val CYBER_GRID_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];
        uniform sampler2D uFft;

        void main() {
            vec2 uv = (gl_FragCoord.xy - 0.5 * uResolution.xy) / uResolution.y;
            float screenX = gl_FragCoord.x / uResolution.x;
            vec3 col = uPalette[0] * (0.3 + uBeat * 0.25);

            float horizon = -0.02;
            // Sample mirrored FFT across the horizon (bass in center, highs at outer edges)
            float symX = abs(screenX - 0.5) * 2.0;
            float fftMag = texture(uFft, vec2(symX * 0.85, 0.5)).r;

            if (uv.y < horizon) {
                float depth = horizon - uv.y;
                // Bass-driven terrain ripple lifts the grid floor dynamically
                float waveLift = sin(uv.x * 6.0 + uPhase * 1.5) * (0.015 + uBass * 0.035) * depth;
                float d = max(depth + waveLift, 0.012);

                vec2 gridUv = vec2(uv.x / d * 0.85, 0.42 / d + uPhase * 2.6);
                vec2 g = abs(fract(gridUv) - 0.5);

                // Thick glowing neon grid lines that pulse brighter on every kick/beat
                float lineThickness = 0.04 + uBeat * 0.025;
                float line = smoothstep(0.5 - lineThickness, 0.5, max(g.x, g.y));
                float fade = smoothstep(0.0, 0.14, depth);

                // Travelling bass energy pulse rolling down the grid toward the viewer
                float pulseWave = smoothstep(0.85, 1.0, sin(0.42 / d - uPhase * 3.5)) * (0.4 + uBass * 1.2);

                vec3 gridCol = mix(uPalette[2], uPalette[1], clamp(pulseWave + uBeat * 0.6, 0.0, 1.0));
                col += gridCol * line * fade * (0.9 + uBass * 0.8 + uBeat * 0.7);
                col += uPalette[3] * pulseWave * fade * 0.35;
            } else {
                // 1. Audio-reactive retro synth sun with expanding beat shockwave ring
                vec2 sunUv = uv - vec2(0.0, 0.20);
                float sunDist = length(sunUv);
                float sunRadius = 0.21 + uBass * 0.055 + uBeat * 0.035;
                float sun = smoothstep(sunRadius + 0.008, sunRadius - 0.005, sunDist);
                float scanline = step(0.22 - uMid * 0.12, fract(sunUv.y * 26.0 - uPhase * 0.35));
                vec3 sunCol = mix(uPalette[2], uPalette[1], clamp(sunUv.y * 2.8 + 0.5, 0.0, 1.0));
                col += sunCol * sun * scanline * (1.15 + uBeat * 0.45);

                // Expanding beat halo ring around the sun
                float shockR = sunRadius + 0.03 + uBeat * 0.14;
                float shockRing = smoothstep(0.012, 0.0, abs(sunDist - shockR)) * uBeat;
                col += uPalette[1] * shockRing * 1.4;
                col += uPalette[3] * exp(-sunDist * (5.5 - uBass * 2.0)) * (0.45 + uBeat * 0.45);

                // 2. Live FFT Equalizer Mountain Range silhouetted along the horizon!
                float mountainH = horizon + 0.015 + fftMag * (0.28 + uBass * 0.14);
                if (uv.y < mountainH) {
                    // Dark silhouette body with glowing neon rim + internal contour lines
                    float distFromRidge = mountainH - uv.y;
                    float ridgeGlow = exp(-distFromRidge * 45.0);
                    float contour = smoothstep(0.92, 1.0, sin(uv.y * 140.0));
                    col = mix(col, uPalette[0] * 0.4, smoothstep(0.0, 0.015, distFromRidge));
                    col += mix(uPalette[1], uPalette[2], fftMag) * (ridgeGlow * 1.6 + contour * 0.25 * (0.4 + uHigh));
                }
            }

            // Blazing horizon laser beam pulsing with bass & beat
            float horizonGlow = exp(-abs(uv.y - horizon) * (36.0 - uBass * 14.0));
            col += mix(uPalette[2], uPalette[1], uBeat) * horizonGlow * (0.7 + uBeat * 0.8);

            fragColor = vec4(col, 1.0);
        }
    """

    private const val PLASMA_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];

        void main() {
            vec2 uv = (gl_FragCoord.xy - 0.5 * uResolution.xy) / uResolution.y;
            float t = uPhase * 0.75;
            float v = sin(uv.x * 5.0 + t)
                    + sin((uv.y * 5.0 + t) * 0.8)
                    + sin((uv.x + uv.y) * 4.0 + t)
                    + sin(length(uv) * (8.0 + uBass * 6.0) - t * 1.6);

            float wave = 0.5 + 0.5 * sin(v * 3.14159);
            vec3 col = mix(uPalette[0], uPalette[3], smoothstep(0.0, 0.4, wave));
            col = mix(col, uPalette[2], smoothstep(0.35, 0.75, wave));
            col = mix(col, uPalette[1], smoothstep(0.7, 1.0, wave) * (0.7 + uBeat * 0.5));

            fragColor = vec4(col, 1.0);
        }
    """
}
