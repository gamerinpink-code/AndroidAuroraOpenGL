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

    const val FIREFLY_VERTEX_SHADER = """#version 300 es
        layout(location = 0) in vec2 aPos;
        layout(location = 1) in vec3 aMeta; // x = pointSize, y = alpha, z = colorMix
        out float vAlpha;
        out float vColorMix;
        void main() {
            gl_Position = vec4(aPos, 0.0, 1.0);
            gl_PointSize = aMeta.x;
            vAlpha = aMeta.y;
            vColorMix = aMeta.z;
        }
    """

    const val FIREFLY_FRAGMENT_SHADER = """#version 300 es
        precision highp float;
        in float vAlpha;
        in float vColorMix;
        out vec4 fragColor;
        uniform vec3 uPalette[4];
        uniform float uBeat;

        void main() {
            vec2 p = gl_PointCoord - vec2(0.5);
            float d = length(p) * 2.0;
            if (d > 1.0) discard;

            float halo = pow(clamp(1.0 - d, 0.0, 1.0), 2.3);
            float core = 1.0 - smoothstep(0.0, 0.34 + uBeat * 0.14, d);

            vec3 tint = mix(uPalette[1], uPalette[2], vColorMix);
            tint = mix(tint, uPalette[3], smoothstep(0.60, 1.0, vColorMix) * 0.70);
            vec3 finalCol = mix(tint, vec3(1.0, 0.98, 0.92), core * 0.85);

            float intensity = (halo * 0.95 + core * 1.65) * vAlpha;
            fragColor = vec4(finalCol * intensity, clamp(intensity, 0.0, 1.0));
        }
    """

    // 32 OLED-friendly color palettes (Pure Monochrome removed)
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
        ColorPalette("Ultraviolet",     floatArrayOf(0.01f,0.00f,0.04f, 0.55f,0.00f,1.00f, 0.00f,0.85f,1.00f, 0.95f,0.00f,0.80f)),
        ColorPalette("Blood Orange",    floatArrayOf(0.03f,0.00f,0.00f, 1.00f,0.26f,0.00f, 1.00f,0.60f,0.05f, 0.70f,0.02f,0.08f)),
        ColorPalette("Laser Teal",      floatArrayOf(0.00f,0.02f,0.02f, 0.00f,1.00f,0.82f, 0.00f,0.60f,0.95f, 0.10f,0.35f,0.85f)),
        ColorPalette("Rose Gold",       floatArrayOf(0.03f,0.01f,0.02f, 1.00f,0.55f,0.60f, 0.98f,0.78f,0.55f, 0.75f,0.28f,0.42f)),
        ColorPalette("Cotton Candy",    floatArrayOf(0.02f,0.01f,0.04f, 1.00f,0.45f,0.82f, 0.40f,0.82f,1.00f, 0.80f,0.55f,1.00f)),
        ColorPalette("Abyssal Indigo",  floatArrayOf(0.00f,0.00f,0.03f, 0.28f,0.22f,1.00f, 0.55f,0.15f,0.95f, 0.05f,0.45f,0.88f)),
        ColorPalette("Copper Flame",    floatArrayOf(0.02f,0.01f,0.00f, 0.95f,0.42f,0.15f, 0.85f,0.68f,0.35f, 0.52f,0.18f,0.08f)),
        ColorPalette("Cyber Mint",      floatArrayOf(0.00f,0.02f,0.02f, 0.18f,1.00f,0.72f, 0.00f,0.92f,0.95f, 0.55f,1.00f,0.25f)),
        ColorPalette("Synth Magenta",   floatArrayOf(0.03f,0.00f,0.03f, 1.00f,0.08f,0.72f, 0.78f,0.12f,1.00f, 1.00f,0.45f,0.88f)),
        ColorPalette("Plasma Core",     floatArrayOf(0.01f,0.00f,0.03f, 0.95f,0.15f,0.95f, 0.20f,0.92f,1.00f, 1.00f,0.85f,0.20f)),
        ColorPalette("Midnight Orchid", floatArrayOf(0.02f,0.00f,0.03f, 0.82f,0.30f,0.95f, 0.52f,0.18f,0.88f, 0.95f,0.52f,0.82f)),
        ColorPalette("Volcanic Ash",    floatArrayOf(0.02f,0.01f,0.01f, 1.00f,0.32f,0.08f, 0.95f,0.12f,0.05f, 1.00f,0.72f,0.18f)),
        ColorPalette("Electric Lime",   floatArrayOf(0.00f,0.02f,0.00f, 0.58f,1.00f,0.00f, 0.00f,1.00f,0.55f, 0.92f,1.00f,0.22f)),
        ColorPalette("Sapphire Glow",   floatArrayOf(0.00f,0.01f,0.04f, 0.12f,0.48f,1.00f, 0.00f,0.82f,1.00f, 0.45f,0.35f,1.00f)),
        ColorPalette("Amber Drift",     floatArrayOf(0.03f,0.01f,0.00f, 1.00f,0.68f,0.00f, 1.00f,0.36f,0.00f, 0.98f,0.88f,0.38f)),
        ColorPalette("Nebula Dust",     floatArrayOf(0.01f,0.00f,0.03f, 0.95f,0.22f,0.55f, 0.35f,0.25f,0.98f, 0.08f,0.85f,0.95f)),
        ColorPalette("Jade Serpent",    floatArrayOf(0.00f,0.02f,0.01f, 0.00f,0.92f,0.58f, 0.28f,1.00f,0.42f, 0.05f,0.55f,0.48f)),
        ColorPalette("Hyper Berry",     floatArrayOf(0.03f,0.00f,0.02f, 1.00f,0.12f,0.45f, 0.68f,0.08f,0.92f, 1.00f,0.45f,0.28f)),
        ColorPalette("Glacier Mist",    floatArrayOf(0.00f,0.02f,0.03f, 0.45f,0.95f,1.00f, 0.78f,0.92f,1.00f, 0.18f,0.58f,0.92f)),
        ColorPalette("Sunset Blvd",     floatArrayOf(0.03f,0.00f,0.02f, 1.00f,0.32f,0.22f, 1.00f,0.68f,0.12f, 0.72f,0.15f,0.78f)),
        ColorPalette("Biolume Sea",     floatArrayOf(0.00f,0.01f,0.03f, 0.00f,0.98f,0.92f, 0.12f,0.48f,1.00f, 0.42f,0.95f,0.68f))
    )

    // 10 presets (Solar Halo removed, Neon City redesigned as top-down speeding traffic blur)
    val ALL = listOf(
        VisualPreset("Aurora Borealis", AURORA_SHADER),
        VisualPreset("3D Rain & Splashes", RAIN_SHADER),
        VisualPreset("Oscilloscope Beam", OSCILLOSCOPE_SHADER),
        VisualPreset("Fireflies Meadow", FIREFLIES_BACKDROP_SHADER),
        VisualPreset("Stardust Warp", STARDUST_SHADER),
        VisualPreset("Neon Spectrum", SPECTRUM_BARS_SHADER),
        VisualPreset("Cyber Grid Horizon", CYBER_GRID_SHADER),
        VisualPreset("Liquid Magma", LIQUID_MAGMA_SHADER),
        VisualPreset("Eclipse Flare", ECLIPSE_FLARE_SHADER),
        VisualPreset("Neon Traffic", NEON_TRAFFIC_SHADER)
    )

    // 1. Aurora Borealis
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

        float ribbonWave(float x, float t) {
            return sin(x * 1.35 + t) * 0.50
                 + sin(x * 2.75 - t * 0.68 + 1.2) * 0.30
                 + cos(x * 4.60 + t * 0.42 + 2.5) * 0.20;
        }

        void main() {
            vec2 screenUv = gl_FragCoord.xy / uResolution.xy;
            float aspect = uResolution.x / uResolution.y;
            vec2 uv = vec2((screenUv.x - 0.5) * aspect, screenUv.y);

            vec3 col = uPalette[0] * (0.14 + (1.0 - screenUv.y) * 0.20);

            vec2 starGrid = floor(screenUv * vec2(115.0, 64.0));
            float starRnd = hash11(starGrid.x * 19.7 + starGrid.y * 83.1);
            if (starRnd > 0.985) {
                vec2 sf = fract(screenUv * vec2(115.0, 64.0)) - 0.5;
                float twinkle = 0.55 + 0.45 * sin(uPhase * 2.1 + starRnd * 50.0);
                col += vec3(0.82, 0.90, 1.0) * (1.0 - smoothstep(0.0, 0.24, length(sf))) * twinkle * 0.45 * smoothstep(0.18, 0.55, screenUv.y);
            }

            for (int i = 0; i < 3; i++) {
                float fi = float(i);
                float t = uPhase * (0.30 + fi * 0.09) + fi * 2.094;

                float arcOffset = (screenUv.x - 0.5) * (0.16 - fi * 0.05) + sin((screenUv.x - 0.5) * 2.8 + fi) * 0.07;
                float pathY = 0.30 + fi * 0.14 + arcOffset + ribbonWave(uv.x * (1.2 + fi * 0.25), t) * (0.11 + uMid * 0.03);
                float dy = screenUv.y - pathY;

                float veilHeight = 0.26 + uBass * 0.15 + uBeat * 0.11;
                float softBottom = smoothstep(-0.045, 0.025, dy);
                float verticalFade = exp(-max(dy, 0.0) / veilHeight);
                float ribbonMask = softBottom * verticalFade;

                float foldCoord = uv.x * (14.0 + fi * 5.0) + ribbonWave(uv.x * 2.2, t * 1.15) * 2.8 + t * 0.85;
                float shimmerA = 0.5 + 0.5 * sin(foldCoord * 3.14159);
                float shimmerB = 0.5 + 0.5 * sin(foldCoord * 7.3 - t * 1.6);
                float curtainRays = mix(0.35, 1.0, pow(shimmerA * 0.65 + shimmerB * 0.35, 1.4));

                float coreGlow = exp(-abs(dy) * (34.0 - uBeat * 9.0)) * (0.55 + uBass * 0.45 + uBeat * 0.65);

                float heightFrac = clamp(dy / (veilHeight * 1.25), 0.0, 1.0);
                vec3 baseTint = (i == 1) ? mix(uPalette[1], uPalette[2], 0.45) : uPalette[1];
                vec3 upperTint = mix(uPalette[2], uPalette[3], 0.60 + uHigh * 0.25);
                vec3 auroraCol = mix(baseTint, upperTint, smoothstep(0.0, 0.85, heightFrac));

                float brightness = (ribbonMask * curtainRays * (0.75 + uHigh * 0.45) + coreGlow)
                                 * (0.62 + uBass * 0.38 + uBeat * 0.42)
                                 * (0.85 - fi * 0.14);

                col += auroraCol * brightness;
            }

            col += uPalette[1] * pow(1.0 - screenUv.y, 3.0) * (0.04 + uBass * 0.08 + uBeat * 0.05);
            col = col / (1.0 + col * 0.30);
            fragColor = vec4(col, 1.0);
        }
    """

    // 2. 3D Rain & Splashes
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

        vec3 rainLayer(vec2 uv, float screenY, float waterLine, float maxDepthFrac, float scale, float speed, float slant, float densityThreshold, vec3 tint) {
            float bottomLimit = waterLine * (1.0 - maxDepthFrac);
            if (screenY < bottomLimit) return vec3(0.0);

            uv.x += uv.y * slant;
            uv *= scale;
            float colId = floor(uv.x);
            float colRand = hash12(vec2(colId, scale));
            uv.y += uPhase * speed * (0.80 + colRand * 0.45) + colRand * 100.0;

            float cellId = floor(uv.y);
            float dropRand = hash12(vec2(colId, cellId));
            vec2 f = fract(uv) - vec2(0.5, 0.5);

            float streakLen = 0.34 + uBass * 0.18;
            float width = mix(0.012, 0.032, dropRand) * (1.0 + uHigh * 0.35);
            float head = 1.0 - smoothstep(0.0, width, length(f * vec2(1.0, 0.24)));
            float tail = (1.0 - smoothstep(0.0, width * 0.70, abs(f.x))) * smoothstep(-streakLen, 0.1, f.y) * step(f.y, 0.1);

            float visible = step(densityThreshold - uMid * 0.10, dropRand);
            float impactFade = smoothstep(bottomLimit, bottomLimit + 0.025, screenY);
            return tint * (head * 1.45 + tail * 0.80) * visible * impactFade;
        }

        vec3 waterRipplesAndSplashes(vec2 screenUv, float aspect, float waterLine, vec3 tintA, vec3 tintB) {
            float waterDepth = clamp((waterLine - screenUv.y) / waterLine, 0.0, 1.0);
            if (waterDepth <= 0.0) return vec3(0.0);

            vec2 p = vec2(screenUv.x * aspect * 10.5, (waterLine - screenUv.y) * 28.0);
            vec2 id = floor(p);
            vec2 f = fract(p) - 0.5;

            float rnd = hash12(id + 23.7);
            if (rnd <= 0.46 - uBass * 0.16) return vec3(0.0);

            float cycle = fract(uPhase * (1.10 + rnd * 1.15) + rnd * 9.0);
            vec2 origin = (vec2(rnd, fract(rnd * 19.1)) - 0.5) * 0.42 - f;
            float dist = length(vec2(origin.x, origin.y * 2.5));

            float radius = cycle * (0.44 + uBass * 0.22);
            float fade = (1.0 - cycle) * (1.0 - cycle);
            float ring1 = (1.0 - smoothstep(0.0, 0.045, abs(dist - radius))) * fade;
            float ring2 = (1.0 - smoothstep(0.0, 0.034, abs(dist - radius * 0.55))) * fade * 0.65;

            float splashT = clamp(cycle * 2.8, 0.0, 1.0);
            float arcY = sin(splashT * 3.14159) * (0.28 + uBeat * 0.16);
            float spreadX = splashT * 0.20;
            float dropFade = (1.0 - splashT);
            float crown = (
                (1.0 - smoothstep(0.0, 0.055, length(origin - vec2(0.0, arcY)))) +
                (1.0 - smoothstep(0.0, 0.045, length(origin - vec2(-spreadX, arcY * 0.78)))) +
                (1.0 - smoothstep(0.0, 0.045, length(origin - vec2( spreadX, arcY * 0.78))))
            ) * dropFade * 0.95;

            vec3 rippleTint = mix(tintA, tintB, rnd);
            return rippleTint * ((ring1 + ring2) * 1.25 + crown) * smoothstep(0.0, 0.08, waterDepth);
        }

        void main() {
            vec2 screenUv = gl_FragCoord.xy / uResolution.xy;
            float aspect = uResolution.x / uResolution.y;
            vec2 uv = vec2(screenUv.x * aspect, screenUv.y);
            float wind = -0.09 - uMid * 0.12;
            float waterLine = 0.24;

            vec3 col = uPalette[0] * (0.20 + uBeat * 0.12);

            if (screenUv.y < waterLine) {
                float depthBelow = waterLine - screenUv.y;
                float waveDistortX = sin(screenUv.x * 36.0 + depthBelow * 90.0 + uPhase * 2.2) * (0.008 + uBass * 0.008);
                float waveDistortY = sin(depthBelow * 150.0 - uPhase * 3.5) * 0.005;

                vec2 reflectedUv = vec2((screenUv.x + waveDistortX) * aspect, waterLine + depthBelow * 1.35 + waveDistortY);
                col = uPalette[0] * (0.14 + (1.0 - depthBelow / waterLine) * 0.12);
                col += rainLayer(reflectedUv, 1.0, 0.0, 0.0, 11.0, 2.85, wind * 0.9, 0.72, uPalette[1] * 0.30);

                float glint = smoothstep(0.88, 1.0, sin(screenUv.x * 24.0 + waveDistortX * 180.0 + uPhase * 1.8) * cos(depthBelow * 130.0 - uPhase * 2.6));
                col += mix(uPalette[2], uPalette[1], 0.5) * glint * (0.08 + uHigh * 0.14);

                col += waterRipplesAndSplashes(screenUv, aspect, waterLine, uPalette[1], uPalette[2]) * (0.85 + uBass * 0.55 + uBeat * 0.40);
                float shoreLine = exp(-depthBelow * 140.0);
                col += mix(uPalette[2], vec3(1.0), 0.25) * shoreLine * (0.15 + uBeat * 0.15);
            } else {
                float horizonMist = exp(-(screenUv.y - waterLine) * 28.0);
                col += mix(uPalette[2], uPalette[1], 0.4) * horizonMist * (0.10 + uBass * 0.14);
            }

            col += rainLayer(uv, screenUv.y, waterLine, 0.12, 26.0, 1.35, wind * 0.6, 0.76, uPalette[3] * 0.35);
            col += rainLayer(uv, screenUv.y, waterLine, 0.38, 17.0, 2.05, wind * 0.8, 0.74, uPalette[2] * 0.62);
            col += rainLayer(uv, screenUv.y, waterLine, 0.68, 10.5, 2.95, wind * 1.0, 0.72, uPalette[1] * 0.92);
            col += rainLayer(uv, screenUv.y, waterLine, 0.96,  6.2, 4.05, wind * 1.2, 0.78, mix(uPalette[1], vec3(1.0), 0.35) * (1.0 + uBeat * 0.45));

            fragColor = vec4(col, 1.0);
        }
    """

    // 3. Oscilloscope Beam (Full screen edge-to-edge + billowing streaming smoke)
    private const val OSCILLOSCOPE_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uFlowTime;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];
        uniform sampler2D uWaveform;

        float smokeCurl(vec2 p, float t) {
            vec2 q = p;
            q.x += sin(p.y * 2.6 + t * 0.9) * 0.38 + cos(p.y * 4.1 - t * 0.6) * 0.22;
            q.y += cos(p.x * 2.2 - t * 0.7) * 0.30 + sin(p.x * 3.8 + t * 0.8) * 0.18;
            float w1 = sin(q.x * 2.8 + t * 0.65) * cos(q.y * 2.6 - t * 0.55);
            float w2 = sin((q.x + q.y) * 4.2 - t * 0.85) * 0.48;
            return clamp(0.5 + 0.48 * (w1 + w2), 0.0, 1.0);
        }

        float sampleSmoothWave(float x) {
            float dx = 0.008;
            float w = texture(uWaveform, vec2(clamp(x - dx * 2.0, 0.0, 1.0), 0.5)).r * 0.12;
            w += texture(uWaveform, vec2(clamp(x - dx, 0.0, 1.0), 0.5)).r * 0.22;
            w += texture(uWaveform, vec2(clamp(x, 0.0, 1.0), 0.5)).r * 0.32;
            w += texture(uWaveform, vec2(clamp(x + dx, 0.0, 1.0), 0.5)).r * 0.22;
            w += texture(uWaveform, vec2(clamp(x + dx * 2.0, 0.0, 1.0), 0.5)).r * 0.12;
            return w - 0.5;
        }

        void main() {
            vec2 uv = gl_FragCoord.xy / uResolution.xy;
            float aspect = uResolution.x / uResolution.y;

            // Gentle tilt across full 16:9 edge-to-edge width (no horizontal clipping!)
            vec2 center = vec2(0.5, 0.50);
            vec2 rel = uv - center;
            float tiltAngle = sin(uPhase * 0.32) * 0.065 + cos(uPhase * 0.19) * 0.025;
            float ca = cos(tiltAngle);
            float sa = sin(tiltAngle);
            vec2 ruv = vec2(rel.x * ca - rel.y * sa, rel.x * sa + rel.y * ca) + center;

            float pcm = sampleSmoothWave(clamp(ruv.x, 0.0, 1.0));
            float waveAmp = 0.26 + uBass * 0.14 + uBeat * 0.06;
            float beamY = center.y + pcm * waveAmp;
            float dy = ruv.y - beamY;

            // Streaming smoke drifting off the beam upward & downward
            float tSmoke = uFlowTime * 0.65;
            float driftUp = max(dy, 0.0);
            float driftDn = max(-dy, 0.0);
            vec2 smokeUvA = vec2(ruv.x * aspect * 2.1 - tSmoke * 0.45, dy * 3.8 - tSmoke * 0.95);
            vec2 smokeUvB = vec2(ruv.x * aspect * 3.2 + tSmoke * 0.30, dy * 5.2 - tSmoke * 1.25);

            float s1 = smokeCurl(smokeUvA, tSmoke);
            float s2 = smokeCurl(smokeUvB, -tSmoke * 0.8);
            float smokeShape = pow(s1 * s2, 1.25);

            float upPlume = exp(-driftUp * (4.6 - uMid * 1.6)) * smoothstep(0.0, 0.03, driftUp);
            float dnPlume = exp(-driftDn * (7.2 - uBass * 2.0)) * smoothstep(0.0, 0.03, driftDn) * 0.62;
            float smokeMask = (upPlume + dnPlume) * smokeShape * (0.55 + uMid * 0.65 + uHigh * 0.45 + uBeat * 0.35);

            vec3 col = vec3(0.0);
            float palShift = 0.5 + 0.5 * sin(uPhase * 0.22 + ruv.x * 2.6);
            vec3 smokeCol = mix(uPalette[3], uPalette[2], palShift);
            col += smokeCol * smokeMask * 1.15;

            // Crisp glowing full-width oscilloscope beam
            float thickness = 0.0080 + uBass * 0.0038 + uBeat * 0.0028;
            float coreBeam = 1.0 - smoothstep(thickness * 0.16, thickness, abs(dy));
            float midGlow = exp(-abs(dy) * (32.0 - uBass * 7.0));
            float outerAura = exp(-abs(dy) * (11.0 - uBass * 2.5));

            vec3 glowCol = mix(uPalette[1], uPalette[2], clamp(ruv.x, 0.0, 1.0));
            vec3 hotCore = mix(uPalette[1], vec3(1.0, 0.99, 0.95), 0.82);

            col += glowCol * (outerAura * (0.45 + uBass * 0.28) + midGlow * (0.85 + uBeat * 0.32));
            col += hotCore * coreBeam * (1.55 + uBeat * 0.48);

            col = col / (1.0 + col * 0.22);
            fragColor = vec4(col, 1.0);
        }
    """

    // 4. Fireflies Meadow Backdrop
    private const val FIREFLIES_BACKDROP_SHADER = """#version 300 es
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

        void main() {
            vec2 screenUv = gl_FragCoord.xy / uResolution.xy;
            float horizonGlow = 1.0 - smoothstep(0.0, 0.44, screenUv.y);
            vec3 col = uPalette[0] * (0.10 + horizonGlow * 0.26)
                     + uPalette[3] * horizonGlow * (0.04 + uBass * 0.08 + uBeat * 0.08);

            vec2 dustUv = vec2(screenUv.x * (uResolution.x / uResolution.y) * 14.0, screenUv.y * 14.0 - uPhase * 0.55);
            vec2 dustId = floor(dustUv);
            vec2 dustF = fract(dustUv) - 0.5;
            float rnd = hash12(dustId);
            if (rnd > 0.74) {
                vec2 offset = vec2(sin(uPhase * 1.6 + rnd * 20.0), cos(uPhase * 1.3 + rnd * 14.0)) * 0.28;
                float d = length(dustF - offset);
                float sparklePulse = pow(0.5 + 0.5 * sin(uPhase * 3.4 + rnd * 40.0), 2.5);
                float star = (1.0 - smoothstep(0.0, 0.095, d)) * sparklePulse * (0.28 + uBeat * 0.90 + uHigh * 0.55);
                col += mix(uPalette[2], uPalette[1], fract(rnd * 7.3)) * star;
            }

            fragColor = vec4(col, 1.0);
        }
    """

    // 5. Stardust Warp (Sleek, compact 2.5D analytical Star Trek ship — locked 60fps, blends inside warp!)
    private const val STARDUST_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uFlowTime;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];

        float hash21(vec2 p) {
            p = fract(p * vec2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        float sdSegment(vec2 p, vec2 a, vec2 b) {
            vec2 pa = p - a, ba = b - a;
            float h = clamp(dot(pa, ba) / dot(ba, ba), 0.0, 1.0);
            return length(pa - ba * h);
        }

        float sdRoundBox(vec2 p, vec2 b, float r) {
            vec2 q = abs(p) - b;
            return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
        }

        // Fast analytical Star Trek silhouette SDF
        float shipSdf(vec2 p) {
            vec2 sym = vec2(abs(p.x), p.y);
            // Sleek foreshortened oval saucer
            float saucer = length((p - vec2(0.0, 0.042)) * vec2(0.92, 1.42)) - 0.056;
            // Tapered secondary hull / neck
            float hull = sdRoundBox(p - vec2(0.0, -0.018), vec2(0.011, 0.036), 0.005);
            // Swept-back nacelle pylons
            float pylon = sdSegment(sym, vec2(0.010, -0.032), vec2(0.054, -0.008)) - 0.0032;
            // Twin warp nacelles
            float nacelle = sdRoundBox(sym - vec2(0.056, -0.026), vec2(0.006, 0.038), 0.003);
            return min(min(saucer, hull), min(pylon, nacelle));
        }

        void main() {
            vec2 uv = (gl_FragCoord.xy - 0.5 * uResolution.xy) / uResolution.y;

            vec2 sway = vec2(sin(uPhase * 0.42) * 0.04, cos(uPhase * 0.30) * 0.022);
            vec2 warpOrigin = uv - sway * 0.45;
            float r = length(warpOrigin);
            vec2 radialDir = (r > 0.0001) ? (warpOrigin / r) : vec2(0.0, 1.0);
            vec2 tangentDir = vec2(-radialDir.y, radialDir.x);

            vec3 col = uPalette[0] * 0.18 + uPalette[3] * exp(-r * 3.4) * (0.06 + uBass * 0.09);

            // 5 fast starfield warp layers
            for (int layer = 0; layer < 5; layer++) {
                float fl = float(layer);
                float depth = fract(fl * 0.20 + uFlowTime * 0.32);
                float scale = mix(24.0, 1.7, depth);
                float fade = smoothstep(0.0, 0.22, depth) * (1.0 - smoothstep(0.82, 1.0, depth));

                vec2 gridUv = warpOrigin * scale + fl * 17.3;
                vec2 id = floor(gridUv);
                vec2 gv = fract(gridUv) - 0.5;
                float rnd = hash21(id);

                if (rnd > 0.72) {
                    vec2 offset = vec2(rnd - 0.5, fract(rnd * 31.7) - 0.5) * 0.68;
                    vec2 delta = gv - offset;
                    float alongRay = dot(delta, radialDir);
                    float perpRay  = dot(delta, tangentDir);

                    float streakLen = 0.018 + depth * (0.052 + uBass * 0.16 + uBeat * 0.18) * r * 2.2;
                    float coreWidth = mix(0.012, 0.024, depth);
                    float dStreak = length(vec2(max(abs(alongRay) - streakLen, 0.0), perpRay));
                    float pinpoint = (1.0 - smoothstep(0.0, coreWidth, dStreak)) * fade;
                    float hotCenter = (1.0 - smoothstep(0.0, coreWidth * 0.42, dStreak)) * fade;

                    vec3 tint = (rnd > 0.90) ? uPalette[1] : ((rnd > 0.80) ? uPalette[2] : uPalette[3]);
                    col += mix(tint, vec3(1.0), hotCenter * 0.78) * pinpoint * (1.15 + uHigh * 0.60 + uBeat * 0.45);
                }
            }

            // Compact, sleek 2.5D Star Trek ship positioned cleanly inside the warp tunnel
            vec2 sp = uv - (sway + vec2(0.0, -0.02 + sin(uPhase * 0.65) * 0.01));
            float bank = sin(uPhase * 0.42) * 0.18;
            float cs = cos(bank), sn = sin(bank);
            sp = vec2(sp.x * cs - sp.y * sn, sp.x * sn + sp.y * cs);
            sp *= (1.0 + uBass * 0.10 + uBeat * 0.08); // Subtle forward lunge on beat

            float d = shipSdf(sp);
            float hullMask = 1.0 - smoothstep(-0.0015, 0.0018, d);
            float hullRim = 1.0 - smoothstep(0.0, 0.0032, abs(d));
            float aura = exp(-max(d, 0.0) * 42.0);

            // Cheap 2-tap analytical pseudo-normal for curved metallic 3D depth (zero raymarching!)
            float e = 0.004;
            vec2 grad = vec2(shipSdf(sp + vec2(e, 0.0)) - d, shipSdf(sp + vec2(0.0, e)) - d) / e;
            vec3 normal = normalize(vec3(-grad * 0.85, 1.0));
            vec3 lightDir = normalize(vec3(sin(uPhase * 0.5) * 0.5, 0.65, 0.75));
            float diff = clamp(dot(normal, lightDir), 0.15, 1.0);
            float spec = pow(clamp(dot(reflect(-lightDir, normal), vec3(0.0, 0.0, 1.0)), 0.0, 1.0), 18.0);

            // Saucer dome curvature highlight + bridge glow
            float saucerDist = length((sp - vec2(0.0, 0.042)) * vec2(0.92, 1.42));
            float domeShade = smoothstep(0.056, 0.0, saucerDist) * 0.35;
            float bridgeGlow = 1.0 - smoothstep(0.0, 0.011, saucerDist);

            // Twin nacelle plasma grilles & exhaust plumes
            vec2 sym = vec2(abs(sp.x), sp.y);
            float grille = 1.0 - smoothstep(0.0, 0.003, sdRoundBox(sym - vec2(0.056, -0.022), vec2(0.0018, 0.028), 0.001));
            vec2 exhaustP = sym - vec2(0.056, -0.064);
            float warpTrail = exp(-max(-exhaustP.y, 0.0) * (18.0 - uBass * 6.0))
                            * exp(-abs(exhaustP.x) * 95.0)
                            * step(exhaustP.y, 0.004);
            vec2 impulseP = sp - vec2(0.0, -0.054);
            float impulseTrail = exp(-max(-impulseP.y, 0.0) * (26.0 - uBeat * 8.0))
                               * exp(-abs(impulseP.x) * 85.0)
                               * step(impulseP.y, 0.004);

            vec3 hullTint = mix(vec3(0.14, 0.18, 0.25), uPalette[2], 0.28 + uBeat * 0.18);
            vec3 engineCol = mix(uPalette[1], uPalette[3], 0.35 + 0.35 * sin(uPhase * 2.0));

            col *= (1.0 - hullMask * 0.90);
            col += mix(engineCol, vec3(1.0), 0.45) * (warpTrail * (0.95 + uBass * 0.65 + uBeat * 0.5) + impulseTrail * (0.8 + uBeat * 0.45));
            col += uPalette[2] * aura * (0.28 + uBeat * 0.35);

            // 3D shaded hull integrated with warp light
            vec3 shadedHull = hullTint * (diff + domeShade) + vec3(0.85, 0.92, 1.0) * spec * 0.55;
            col += shadedHull * hullMask;
            col += mix(uPalette[1], vec3(1.0), 0.45) * hullRim * (0.95 + uBeat * 0.55);
            col += engineCol * grille * (1.35 + uHigh * 0.65 + uBeat * 0.45);
            col += mix(uPalette[1], vec3(1.0), 0.65) * bridgeGlow * (0.95 + uBeat * 0.55);

            col = col / (1.0 + col * 0.24);
            fragColor = vec4(col, 1.0);
        }
    """

    // 6. Neon Spectrum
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
            vec3 col = uPalette[0] * 0.24;

            float symX = abs(uv.x - 0.5) * 2.0;
            float halfBars = 42.0;
            float barId = floor(symX * halfBars);
            float barLocal = fract(symX * halfBars);

            float binCoord = clamp((barId + 0.5) / halfBars, 0.01, 0.94);
            float rawMag = texture(uFft, vec2(binCoord * 0.88, 0.5)).r;
            float mag = rawMag / (1.0 + rawMag * 0.48);
            float centerWeight = 1.05 - binCoord * 0.22;
            float barHeight = min(0.035 + mag * centerWeight * (0.64 + uBeat * 0.08), 0.74);

            float distCenterY = abs(uv.y - 0.5);
            float barMask = smoothstep(0.24, 0.30, barLocal) * (1.0 - smoothstep(0.70, 0.76, barLocal));
            float inBar = barMask * step(distCenterY, barHeight * 0.5);

            float horizGlow = exp(-abs(barLocal - 0.5) * 5.2);
            float vertGlow  = exp(-max(distCenterY - barHeight * 0.5, 0.0) * 19.0);
            float glow = horizGlow * vertGlow;

            vec3 barCol = mix(uPalette[1], uPalette[2], smoothstep(0.0, 0.65, binCoord));
            barCol = mix(barCol, uPalette[3], smoothstep(0.55, 1.0, binCoord));
            barCol = mix(barCol, vec3(1.0), smoothstep(0.55, 0.90, mag) * 0.38);

            col += barCol * (inBar * 1.30 + glow * (0.82 + uBeat * 0.52));

            float centerLine = exp(-distCenterY * 170.0);
            col += mix(uPalette[1], uPalette[2], binCoord) * centerLine * (0.32 + uBeat * 0.38);

            col = col / (1.0 + col * 0.22);
            fragColor = vec4(col, 1.0);
        }
    """

    // 7. Cyber Grid Horizon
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
            float symX = abs(screenX - 0.5) * 2.0;
            float fftMag = texture(uFft, vec2(symX * 0.85, 0.5)).r;

            if (uv.y < horizon) {
                float depth = horizon - uv.y;
                float waveLift = sin(uv.x * 6.0 + uPhase * 1.5) * (0.015 + uBass * 0.035) * depth;
                float d = max(depth + waveLift, 0.012);

                vec2 gridUv = vec2(uv.x / d * 0.85, 0.42 / d + uPhase * 2.6);
                vec2 g = abs(fract(gridUv) - 0.5);
                float lineThickness = 0.04 + uBeat * 0.025;
                float line = smoothstep(0.5 - lineThickness, 0.5, max(g.x, g.y));
                float fade = smoothstep(0.0, 0.14, depth);

                float pulseWave = smoothstep(0.85, 1.0, sin(0.42 / d - uPhase * 3.5)) * (0.4 + uBass * 1.2);
                vec3 gridCol = mix(uPalette[2], uPalette[1], clamp(pulseWave + uBeat * 0.6, 0.0, 1.0));
                col += gridCol * line * fade * (0.9 + uBass * 0.8 + uBeat * 0.7);
                col += uPalette[3] * pulseWave * fade * 0.35;
            } else {
                vec2 sunUv = uv - vec2(0.0, 0.20);
                float sunDist = length(sunUv);
                float sunRadius = 0.21 + uBass * 0.055 + uBeat * 0.035;
                float sun = 1.0 - smoothstep(sunRadius - 0.005, sunRadius + 0.008, sunDist);
                float scanline = step(0.22 - uMid * 0.12, fract(sunUv.y * 26.0 - uPhase * 0.35));
                vec3 sunCol = mix(uPalette[2], uPalette[1], clamp(sunUv.y * 2.8 + 0.5, 0.0, 1.0));
                col += sunCol * sun * scanline * (1.15 + uBeat * 0.45);

                float shockR = sunRadius + 0.03 + uBeat * 0.14;
                float shockRing = (1.0 - smoothstep(0.0, 0.012, abs(sunDist - shockR))) * uBeat;
                col += uPalette[1] * shockRing * 1.4;
                col += uPalette[3] * exp(-sunDist * (5.5 - uBass * 2.0)) * (0.45 + uBeat * 0.45);

                float mountainH = horizon + 0.015 + fftMag * (0.28 + uBass * 0.14);
                if (uv.y < mountainH) {
                    float distFromRidge = mountainH - uv.y;
                    float thickRidge = 1.0 - smoothstep(0.0, 0.022, distFromRidge);
                    float ridgeGlow  = exp(-distFromRidge * 26.0);
                    float contour = smoothstep(0.92, 1.0, sin(uv.y * 140.0));
                    col = mix(col, uPalette[0] * 0.4, smoothstep(0.0, 0.024, distFromRidge));
                    vec3 peakCol = mix(uPalette[1], uPalette[2], fftMag);
                    col += peakCol * (thickRidge * 1.25 + ridgeGlow * 1.35 + contour * 0.25 * (0.4 + uHigh));
                }
            }

            float horizonGlow = exp(-abs(uv.y - horizon) * (36.0 - uBass * 14.0));
            col += mix(uPalette[2], uPalette[1], uBeat) * horizonGlow * (0.7 + uBeat * 0.8);
            fragColor = vec4(col, 1.0);
        }
    """

    // 8. Liquid Magma (Silky smooth, anti-aliased, 60fps locked — zero lag & zero jagged edges!)
    private const val LIQUID_MAGMA_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uFlowTime;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];

        void main() {
            vec2 uv = (gl_FragCoord.xy - 0.5 * uResolution.xy) / uResolution.y;
            float t = uFlowTime * 0.36;

            // Lightweight single-pass organic fluid warp (fast on Mali GPU, silky smooth!)
            vec2 p = uv * 2.05;
            p.x += sin(uv.y * 2.6 + t * 0.9) * 0.45 + cos(uv.y * 1.5 - t * 0.5) * 0.24;
            p.y += cos(uv.x * 2.4 - t * 0.8) * 0.40 + sin(uv.x * 1.8 + t * 0.6) * 0.22;

            float waveA = sin(p.x * 2.1 + sin(p.y * 1.9 + t * 0.7) * 1.25);
            float waveB = cos(p.y * 2.2 - cos(p.x * 1.7 - t * 0.6) * 1.15);
            float field = (waveA + waveB) * 0.5;

            // Wide, anti-aliased molten channels (zero jagged stair-stepping)
            float mainRiver = exp(-abs(field) * (4.4 - uBass * 1.2));
            float softPool = smoothstep(-0.35, 0.55, 1.0 - abs(field)) * 0.32;
            float heat = clamp(mainRiver + softPool, 0.0, 1.30) * (0.72 + uBass * 0.45 + uBeat * 0.45);

            vec3 crustCol = uPalette[0] * 0.14 + uPalette[3] * pow(clamp(1.0 - abs(field), 0.0, 1.0), 2.5) * 0.18;
            vec3 emberCol = uPalette[3];
            vec3 moltenCol = mix(uPalette[1], uPalette[2], clamp(0.5 + 0.5 * sin(p.x * 1.4 - p.y * 1.4 + t), 0.0, 1.0));
            vec3 hotCore = mix(moltenCol, vec3(1.0, 0.96, 0.84), 0.78);

            vec3 col = mix(crustCol, emberCol, smoothstep(0.06, 0.42, heat));
            col = mix(col, moltenCol, smoothstep(0.28, 0.76, heat));
            col = mix(col, hotCore, smoothstep(0.66, 1.18, heat) * (0.65 + uBeat * 0.50));

            col = col / (1.0 + col * 0.24);
            fragColor = vec4(col, 1.0);
        }
    """

    // 9. Eclipse Flare
    private const val ECLIPSE_FLARE_SHADER = """#version 300 es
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

            float rot = uPhase * 0.18;
            float c = cos(rot), s = sin(rot);
            vec2 rUv = vec2(uv.x * c - uv.y * s, uv.x * s + uv.y * c);
            float angle = atan(rUv.y, rUv.x);
            float normAngle = (angle + 3.14159265) / 6.2831853;

            float numBars = 84.0;
            float barIndex = floor(normAngle * numBars);
            float barLocal = fract(normAngle * numBars);
            float symBin = abs(fract((barIndex / numBars) * 2.0) - 0.5) * 1.75 + 0.03;
            float fftVal = texture(uFft, vec2(clamp(symBin, 0.02, 0.92), 0.5)).r;

            float coreRadius = 0.145 + uBass * 0.032 + uBeat * 0.018;
            float barHeight = 0.025 + fftVal * (0.24 + uBass * 0.10 + uBeat * 0.06);
            float outerRadius = coreRadius + barHeight;

            float sideGap = smoothstep(0.18, 0.28, barLocal) * (1.0 - smoothstep(0.72, 0.82, barLocal));
            float radialFill = step(coreRadius - 0.005, r) * step(r, outerRadius) * sideGap;

            float edgeSide = (1.0 - smoothstep(0.18, 0.30, barLocal)) + smoothstep(0.70, 0.82, barLocal);
            float edgeTip = (1.0 - smoothstep(0.0, 0.010, abs(r - outerRadius))) * sideGap;
            float wireframe = clamp((edgeSide * step(coreRadius, r) * step(r, outerRadius) + edgeTip), 0.0, 1.0);

            float rayFade = exp(-max(r - coreRadius, 0.0) * (7.5 - uBass * 2.5)) * step(coreRadius * 0.92, r);
            float rayStreaks = rayFade * (0.22 + fftVal * 0.85) * (0.65 + 0.35 * sin(normAngle * numBars * 6.28318));

            float splitMask = smoothstep(-0.35, 0.35, sin(angle + 0.55));
            vec3 sideACol = mix(uPalette[1], uPalette[3], clamp((r - coreRadius) * 3.8, 0.0, 1.0));
            vec3 sideBCol = mix(uPalette[2], vec3(0.75, 0.92, 1.0), 0.35);
            vec3 barCol = mix(sideACol, sideBCol, splitMask);

            vec3 col = vec3(0.0);
            float horizStreak = exp(-abs(uv.y) * (22.0 - uBass * 7.0)) * exp(-abs(uv.x) * 2.4);
            col += mix(uPalette[1], uPalette[2], smoothstep(-0.4, 0.4, uv.x)) * horizStreak * (0.22 + uBass * 0.35 + uBeat * 0.25);

            col += barCol * rayStreaks * (0.75 + uBeat * 0.45);
            col += barCol * (radialFill * mix(0.95, 0.32, splitMask) + wireframe * mix(0.45, 1.25, splitMask)) * (1.05 + uHigh * 0.35);

            float rimDist = abs(r - coreRadius);
            float innerCorona = exp(-rimDist * (48.0 - uBeat * 14.0));
            float whiteHotRim = 1.0 - smoothstep(0.0, 0.014 + uBeat * 0.006, rimDist);
            col += barCol * innerCorona * (1.35 + uBass * 0.6);
            col += vec3(1.0, 0.97, 0.92) * whiteHotRim * (1.1 + uBeat * 0.5);

            col *= smoothstep(coreRadius - 0.008, coreRadius + 0.004, r);
            col = col / (1.0 + col * 0.25);
            fragColor = vec4(col, 1.0);
        }
    """

    // 10. Neon Traffic (Full Redesign: Top-down speeding highway light trails, audio velocity & beat color jumps!)
    private const val NEON_TRAFFIC_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uFlowTime;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];

        float hash12(vec2 p) {
            vec3 p3 = fract(vec3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }

        void main() {
            vec2 uv = gl_FragCoord.xy / uResolution.xy;
            float aspect = uResolution.x / uResolution.y;

            // OLED-black asphalt base
            vec3 col = uPalette[0] * 0.12;

            // 10 horizontal multi-lane expressway bands seen strictly from top-down
            float numLanes = 10.0;
            float laneY = uv.y * numLanes;
            float laneId = floor(laneY);
            float localY = fract(laneY) - 0.5;

            // Opposite directions split across the center median
            float dir = (laneId < numLanes * 0.5) ? 1.0 : -1.0;

            // Subtle dashed lane markings & central median glow
            float dash = step(0.35, fract(uv.x * aspect * 6.0));
            float laneLine = (1.0 - smoothstep(0.0, 0.032, abs(abs(localY) - 0.49))) * dash;
            col += mix(uPalette[2], vec3(0.35), 0.5) * laneLine * 0.14;

            float median = exp(-abs(uv.y - 0.5) * 90.0);
            col += uPalette[3] * median * (0.28 + uBeat * 0.35);

            // Speeding traffic blur driven directly by uFlowTime (surges on bass/mid, slows on breakdowns)
            float laneSpeed = (0.85 + hash12(vec2(laneId, 4.2)) * 1.45) * (0.90 + uBass * 0.75 + uMid * 0.45);
            float streamX = uv.x * aspect * 2.2 - uFlowTime * dir * laneSpeed + laneId * 7.3;

            float carCell = floor(streamX * 1.45);
            float carLocal = fract(streamX * 1.45) - 0.5;
            float carRnd = hash12(vec2(laneId * 13.7, carCell));

            if (carRnd > 0.28) {
                // Elongated long-exposure motion blur light streak
                float streakLen = 0.22 + carRnd * 0.26 + uBass * 0.14 + uBeat * 0.10;
                float blurX = 1.0 - smoothstep(0.0, streakLen, abs(carLocal));
                float coreY = exp(-abs(localY) * (16.0 - uBeat * 4.0));
                float haloY = exp(-abs(localY) * 6.2);

                // Base headlight / taillight colors + beat-triggered color jumps across active palette!
                vec3 baseCol = (dir > 0.0)
                    ? mix(uPalette[1], vec3(1.0, 0.96, 0.88), 0.45) // Bright headlights / primary
                    : mix(uPalette[2], vec3(1.0, 0.15, 0.25), 0.50); // Red taillights / secondary

                float jumpPick = step(0.55, fract(carRnd * 5.7 + uBeat * 0.9));
                vec3 trafficCol = mix(baseCol, uPalette[3], jumpPick * (0.35 + uBeat * 0.65));

                float intensity = (coreY * 1.25 + haloY * 0.45) * blurX * (0.75 + uBass * 0.55 + uBeat * 0.65);
                col += trafficCol * intensity;
            }

            // Crisp soft vignette at top/bottom road edges
            col *= smoothstep(0.0, 0.06, uv.y) * (1.0 - smoothstep(0.94, 1.0, uv.y));
            col = col / (1.0 + col * 0.24);
            fragColor = vec4(col, 1.0);
        }
    """
}
