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
        VisualPreset("3D Parallax Rain", RAIN_SHADER),
        VisualPreset("Oscilloscope Beam", OSCILLOSCOPE_SHADER),
        VisualPreset("Fireflies Drift", FIREFLIES_SHADER),
        VisualPreset("Stardust Warp", STARDUST_SHADER),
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
            vec3 col = uPalette[0] * (0.5 + uBeat * 0.3);

            for (int i = 0; i < 4; i++) {
                float fi = float(i);
                float speed = 0.45 + fi * 0.18;
                float wave = sin(uv.x * (3.2 + fi * 1.4) + uPhase * speed + fi * 1.7) * (0.09 + uBass * 0.11);
                wave += sin(uv.x * 8.5 - uPhase * 0.7 + fi) * (0.025 + uMid * 0.045);
                float curtainY = 0.32 + fi * 0.12 + wave;

                float dist = uv.y - curtainY;
                float verticalCurtain = smoothstep(-0.04, 0.02, dist) * exp(-max(dist, 0.0) * (5.5 - uBass * 2.0));
                float shimmer = 0.65 + 0.35 * sin(uv.x * 26.0 + uPhase * 2.0 + fi * 3.0);

                vec3 bandCol = (i == 0) ? uPalette[1] : ((i == 1) ? uPalette[2] : uPalette[3]);
                col += bandCol * verticalCurtain * shimmer * (0.55 + uHigh * 0.5 + uBeat * 0.35);
            }
            fragColor = vec4(col, 1.0);
        }
    """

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

            float streakLen = 0.34 + uBass * 0.24;
            float width = mix(0.014, 0.042, dropRand) * (1.0 + uHigh * 0.45);
            float head = smoothstep(width, 0.0, length(f * vec2(1.0, 0.25)));
            float tail = smoothstep(width * 0.72, 0.0, abs(f.x)) * smoothstep(-streakLen, 0.1, f.y) * step(f.y, 0.1);

            float visible = step(0.44 - uMid * 0.22, dropRand);
            return tint * (head * 1.45 + tail * 0.85) * visible;
        }

        void main() {
            vec2 uv = gl_FragCoord.xy / uResolution.xy;
            uv.x *= uResolution.x / uResolution.y;
            float wind = -0.10 - uMid * 0.16;

            vec3 col = uPalette[0] * (0.4 + uBeat * 0.35);
            col += rainLayer(uv, 28.0, 1.3, wind * 0.6, uPalette[3] * 0.35);
            col += rainLayer(uv, 18.0, 2.0, wind * 0.8, uPalette[2] * 0.60);
            col += rainLayer(uv, 11.0, 2.9, wind * 1.0, uPalette[1] * 0.90);
            col += rainLayer(uv,  6.5, 4.1, wind * 1.2, mix(uPalette[1], vec3(1.0), 0.35) * (1.0 + uBeat * 0.55));

            float mist = smoothstep(0.24, 0.0, gl_FragCoord.y / uResolution.y);
            col += uPalette[2] * mist * (0.15 + uBass * 0.50);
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
            float yMain = 0.5 + sampleVal * (0.65 + uBass * 0.45);
            float yEcho = 0.5 - sampleVal * (0.42 + uMid * 0.35);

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

    private const val FIREFLIES_SHADER = """#version 300 es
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

        void main() {
            vec2 uv = (gl_FragCoord.xy - 0.5 * uResolution.xy) / uResolution.y;
            vec3 col = uPalette[0] * 0.4;

            for (int i = 0; i < 42; i++) {
                float fi = float(i);
                float r1 = hash11(fi * 1.13);
                float r2 = hash11(fi * 2.71);
                float r3 = hash11(fi * 4.19);

                vec2 pos = vec2(
                    sin(uPhase * (0.35 + r1 * 0.4) + r2 * 6.28) * 0.82,
                    cos(uPhase * (0.28 + r2 * 0.45) + r3 * 6.28) * 0.46
                );

                float d = length(uv - pos);
                float pulse = 0.5 + 0.5 * sin(uPhase * (2.0 + r3 * 3.0) + fi);
                float radius = (0.004 + r1 * 0.006) * (1.0 + uBeat * 0.8);
                float glow = (radius / (d + 0.002)) * pulse;

                vec3 tint = (i % 3 == 0) ? uPalette[1] : ((i % 3 == 1) ? uPalette[2] : uPalette[3]);
                col += tint * pow(glow, 1.65) * (0.35 + uHigh * 0.5);
            }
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
