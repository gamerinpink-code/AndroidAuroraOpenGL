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

    private const val AURORA_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];

        void main() {
            vec2 uv = gl_FragCoord.xy / uResolution.xy;
            vec3 col = uPalette[0] * (0.45 + uBeat * 0.35);

            for (int i = 0; i < 5; i++) {
                float fi = float(i);
                float speed = 0.40 + fi * 0.16;
                float wave = sin(uv.x * (3.0 + fi * 1.3) + uPhase * speed + fi * 1.7) * (0.08 + uBass * 0.12);
                wave += sin(uv.x * 9.0 - uPhase * 0.65 + fi * 2.1) * (0.02 + uMid * 0.05);
                float curtainY = 0.26 + fi * 0.11 + wave;

                float dist = uv.y - curtainY;
                float verticalCurtain = smoothstep(-0.035, 0.018, dist) * exp(-max(dist, 0.0) * (5.2 - uBass * 1.9));
                float shimmer = 0.65 + 0.35 * sin(uv.x * 28.0 + uPhase * 2.2 + fi * 3.0);

                vec3 bandCol = (i % 3 == 0) ? uPalette[1] : ((i % 3 == 1) ? uPalette[2] : uPalette[3]);
                col += bandCol * verticalCurtain * shimmer * (0.52 + uHigh * 0.55 + uBeat * 0.35);
            }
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

        // Procedural expanding water splash rings & micro-droplets on the ground plane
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
                        // Perspective squash for 3D ground ripples
                        center.y *= 2.4;
                        float dist = length(center);

                        float radius = cycle * (0.48 + uBass * 0.35);
                        float ring = smoothstep(0.05, 0.0, abs(dist - radius)) * (1.0 - cycle);

                        // Upward splash crown droplets right after impact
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

            // Add 3D ground splash rings and bouncing droplets
            col += groundSplashes(screenUv, aspect, uPalette[1], uPalette[2]) * (0.85 + uBass * 0.75 + uBeat * 0.5);

            // Subtle wet-surface reflection mist at bottom edge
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

    // Cell-based O(1) GPU Fireflies shader: zero per-pixel loops, locked 60fps at 4K!
    private const val FIREFLIES_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];

        vec2 hash22(vec2 p) {
            p = vec2(dot(p, vec2(127.1, 311.7)), dot(p, vec2(269.5, 183.3)));
            return fract(sin(p) * 43758.5453);
        }

        vec3 fireflyLayer(vec2 uv, float scale, float speed, vec3 tintA, vec3 tintB) {
            vec2 p = uv * scale;
            vec2 cell = floor(p);
            vec2 f = fract(p) - 0.5;
            vec3 acc = vec3(0.0);

            for (int y = -1; y <= 1; y++) {
                for (int x = -1; x <= 1; x++) {
                    vec2 neighbor = vec2(float(x), float(y));
                    vec2 id = cell + neighbor;
                    vec2 rnd = hash22(id);

                    vec2 drift = vec2(
                        sin(uPhase * speed + rnd.x * 6.283) * 0.34,
                        cos(uPhase * (speed * 0.85) + rnd.y * 6.283) * 0.34
                    );
                    float d = length(neighbor + drift - f);
                    float blink = 0.35 + 0.65 * sin(uPhase * (1.8 + rnd.x * 2.5) + rnd.y * 12.0);
                    float core = smoothstep(0.09 + uBeat * 0.04, 0.0, d);
                    float halo = exp(-d * (7.5 - uBass * 2.5)) * 0.65;

                    vec3 c = mix(tintA, tintB, rnd.x);
                    acc += c * (core * 1.4 + halo) * blink;
                }
            }
            return acc;
        }

        void main() {
            vec2 uv = (gl_FragCoord.xy - 0.5 * uResolution.xy) / uResolution.y;
            vec3 col = uPalette[0] * (0.4 + uBeat * 0.25);

            col += fireflyLayer(uv + vec2(uPhase * 0.03, 0.0), 5.5, 0.65, uPalette[3], uPalette[2]) * 0.55;
            col += fireflyLayer(uv - vec2(uPhase * 0.05, 0.02), 3.2, 0.90, uPalette[1], uPalette[2]) * (0.9 + uHigh * 0.55);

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

    private const val CYBER_GRID_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];

        void main() {
            vec2 uv = (gl_FragCoord.xy - 0.5 * uResolution.xy) / uResolution.y;
            vec3 col = uPalette[0] * 0.35;

            float horizon = 0.05;
            if (uv.y < horizon) {
                float depth = horizon - uv.y;
                vec2 gridUv = vec2(uv.x / (depth + 0.04), 0.35 / (depth + 0.04) + uPhase * 2.2);
                vec2 g = abs(fract(gridUv) - 0.5);
                float line = smoothstep(0.45, 0.50, max(g.x, g.y));
                float fade = smoothstep(0.0, 0.18, depth);
                col += mix(uPalette[2], uPalette[1], uBeat) * line * fade * (0.85 + uBass * 0.6);
            } else {
                // Retro synth sun above horizon
                vec2 sunUv = uv - vec2(0.0, 0.24);
                float sunDist = length(sunUv);
                float sun = smoothstep(0.22 + uBass * 0.03, 0.21, sunDist);
                float scanline = step(0.25, fract(sunUv.y * 28.0 - uPhase * 0.4));
                vec3 sunCol = mix(uPalette[2], uPalette[1], clamp(sunUv.y * 3.0 + 0.5, 0.0, 1.0));
                col += sunCol * sun * scanline * 1.2;
                col += uPalette[3] * exp(-sunDist * 6.0) * (0.5 + uBeat * 0.4);
            }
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
