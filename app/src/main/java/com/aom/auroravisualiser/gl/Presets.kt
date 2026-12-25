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

    // 10 presets (reverted cleanly to v4 baseline)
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
        VisualPreset("Neon City", NEON_TRAFFIC_SHADER)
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

    // 3. Oscilloscope Beam (88% width floating beam with tapered fade & wispy watery smoke)
    private const val OSCILLOSCOPE_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uFlowTime;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];
        uniform sampler2D uWaveform;

        // Watery ridged silk filaments (only 7 trig ops total vs 16 in v10 — faster & zero blocky blobs)
        float wateryWisp(float x, float dy, float t) {
            // Anisotropic coords + trailing shear so wisps drift backward/upward like ink in water
            vec2 q = vec2(x * 1.90 - dy * 1.05 - t * 0.25, dy * 4.10 - t * 0.54);
            // Smooth two-pass fluid curl warp
            q.x += sin(q.y * 1.75 + t * 0.34) * 0.50;
            q.y += cos(q.x * 2.05 - t * 0.28) * 0.34;
            q.x += sin(q.y * 2.95 - q.x * 0.65 - t * 0.44) * 0.36;
            q.y += cos(q.x * 2.35 + q.y * 0.80 + t * 0.36) * 0.26;
            // Thin folded liquid ribbons + gentle break-up into delicate wisps
            float w1 = 1.0 - abs(sin(q.y * 1.90 + q.x * 0.80));
            float w2 = 1.0 - abs(sin(q.y * 3.05 - q.x * 1.15 + t * 0.26));
            float wispBreak = 0.26 + 0.74 * (0.5 + 0.5 * sin(q.x * 1.55 - q.y * 1.15 - t * 0.20));
            float ribbons = pow(max(w1, 0.0), 3.0) * 0.72
                          + pow(max(w2, 0.0), 3.8) * 0.56
                          + pow(max(w1 * w2, 0.0), 1.35) * 0.16;
            return ribbons * wispBreak;
        }

        // Uniform cubic B-spline value (x) and analytical derivative dVal/dwx (y)
        // Uses only 4 texture fetches per pixel (3x faster than finite differences!)
        vec2 sampleWaveBSplineWithDeriv(float x) {
            float pos = clamp(x, 0.0, 1.0) * 255.0;
            float i = floor(pos);
            float f = pos - i;
            float f2 = f * f;
            float f3 = f2 * f;

            float inv256 = 1.0 / 256.0;
            float t0 = (clamp(i - 1.0, 0.0, 255.0) + 0.5) * inv256;
            float t1 = (clamp(i,       0.0, 255.0) + 0.5) * inv256;
            float t2 = (clamp(i + 1.0, 0.0, 255.0) + 0.5) * inv256;
            float t3 = (clamp(i + 2.0, 0.0, 255.0) + 0.5) * inv256;

            float s0 = texture(uWaveform, vec2(t0, 0.5)).r;
            float s1 = texture(uWaveform, vec2(t1, 0.5)).r;
            float s2 = texture(uWaveform, vec2(t2, 0.5)).r;
            float s3 = texture(uWaveform, vec2(t3, 0.5)).r;

            float oneMinusF = 1.0 - f;
            float b0 = (-f3 + 3.0 * f2 - 3.0 * f + 1.0) / 6.0;
            float b1 = (3.0 * f3 - 6.0 * f2 + 4.0) / 6.0;
            float b2 = (-3.0 * f3 + 3.0 * f2 + 3.0 * f + 1.0) / 6.0;
            float b3 = f3 / 6.0;

            float db0 = -0.5 * oneMinusF * oneMinusF;
            float db1 = 1.5 * f2 - 2.0 * f;
            float db2 = -1.5 * f2 + f + 0.5;
            float db3 = 0.5 * f2;

            float val = (s0 * b0 + s1 * b1 + s2 * b2 + s3 * b3) - 0.5;
            float dValDwx = (s0 * db0 + s1 * db1 + s2 * db2 + s3 * db3) * 255.0;
            return vec2(val, dValDwx);
        }

        void main() {
            float aspect = uResolution.x / max(uResolution.y, 1.0);
            vec2 p = (gl_FragCoord.xy - 0.5 * uResolution.xy) / max(uResolution.y, 1.0);

            // Gentle see-saw tilt (~±8° cruise to ~±14.5° peak), framing an 88% beam cleanly inside screen
            float tiltAmp = 0.145 + clamp(uBass, 0.0, 1.0) * 0.055;
            float tilt = sin(uPhase * 0.44) * tiltAmp
                       + cos(uPhase * 0.27) * 0.026
                       + sin(uPhase * 0.92) * clamp(uBeat, 0.0, 1.0) * 0.028;
            float ca = cos(tilt);
            float sa = sin(tilt);
            vec2 rp = vec2(p.x * ca + p.y * sa, -p.x * sa + p.y * ca);
            rp.y += sin(uPhase * 0.36) * 0.018;

            // 88% screen width floating beam + immediate early-out to pure OLED black outside span
            float halfSpan = 0.5 * aspect * 0.88;
            float wx = (rp.x + halfSpan) / (2.0 * halfSpan);
            if (wx <= 0.0 || wx >= 1.0) {
                fragColor = vec4(0.0, 0.0, 0.0, 1.0);
                return;
            }

            float bassC = clamp(uBass, 0.0, 1.45);
            float midC = clamp(uMid, 0.0, 1.45);
            float highC = clamp(uHigh, 0.0, 1.45);
            float beatC = clamp(uBeat, 0.0, 1.0);

            // Smooth tapered envelope on both ends: amplitude & glow pinch gently into OLED black
            float uL = clamp(wx / 0.11, 0.0, 1.0);
            float uR = clamp((1.0 - wx) / 0.11, 0.0, 1.0);
            float envL = uL * uL * (3.0 - 2.0 * uL);
            float envR = uR * uR * (3.0 - 2.0 * uR);
            float ampEnv = envL * envR;
            float dEnvL = (6.0 * uL * (1.0 - uL)) / 0.11;
            float dEnvR = -(6.0 * uR * (1.0 - uR)) / 0.11;
            float dAmpEnvDwx = dEnvL * envR + envL * dEnvR;

            float endFade = smoothstep(0.0, 0.095, wx) * (1.0 - smoothstep(0.905, 1.0, wx));

            float waveAmp = 0.25 + bassC * 0.12 + beatC * 0.05;
            vec2 waveSample = sampleWaveBSplineWithDeriv(wx);
            float wVal = waveSample.x;
            float dwDwx = waveSample.y;

            float yCenter = wVal * waveAmp * ampEnv;
            float dWaveDwx = waveAmp * (dwDwx * ampEnv + wVal * dAmpEnvDwx);
            float slope = dWaveDwx / (2.0 * halfSpan);

            float dy = rp.y - yCenter;
            float perpDist = abs(dy) / sqrt(1.0 + slope * slope);

            vec3 col = vec3(0.0);

            // Gate watery silk wisps strictly behind plumeMask so outer black pixels skip all trig ops
            float absDy = abs(dy);
            float upBias = smoothstep(-0.025, 0.05, dy);
            float decayRate = mix(9.2 - bassC * 1.3, 4.7 - midC * 0.75, upBias);
            float outerVertFade = 1.0 - smoothstep(0.28, 0.44, absDy);
            float plumeMask = exp(-absDy * decayRate)
                            * smoothstep(0.003, 0.035, absDy)
                            * outerVertFade
                            * mix(0.45, 1.0, upBias)
                            * endFade;

            if (plumeMask > 0.015) {
                float smokeFade = smoothstep(0.015, 0.065, plumeMask);
                float tSmoke = uFlowTime * 0.56;
                float smokeTex = wateryWisp(rp.x, dy, tSmoke);
                float smokeVal = plumeMask * smokeFade * smokeTex * (0.50 + midC * 0.38 + highC * 0.26 + beatC * 0.16);
                // Shift color gently from beam accent near the wave into deeper cool tone as wisps dissolve
                vec3 nearTint = mix(uPalette[2], uPalette[1], 0.28 + 0.22 * sin(uPhase * 0.24 + rp.x * 2.2));
                vec3 smokeCol = mix(nearTint, uPalette[3], smoothstep(0.02, 0.26, absDy));
                col += smokeCol * smokeVal * 0.58;
            }

            // Razor-crisp constant-width beam pinching gently down toward both faded tips
            float px = 1.0 / max(uResolution.y, 1.0);
            float aa = max(px * 1.15, 0.00075);
            float coreHalf = 0.00145 * mix(0.45, 1.0, endFade);
            float coreBeam = (1.0 - smoothstep(max(coreHalf - aa, 0.0), coreHalf + aa, perpDist)) * endFade;
            float innerGlow = exp(-perpDist * (115.0 - bassC * 20.0)) * endFade;
            float outerAura = exp(-perpDist * (24.0 - bassC * 4.5)) * endFade;

            vec3 glowCol = mix(uPalette[1], uPalette[2], wx);
            vec3 hotCore = mix(uPalette[1], vec3(1.0, 0.99, 0.96), 0.86);

            col += glowCol * (outerAura * (0.14 + bassC * 0.10) + innerGlow * (0.58 + beatC * 0.22));
            col += hotCore * coreBeam * (1.28 + beatC * 0.26);

            col = col / (1.0 + col * 0.24);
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

    // 5. Stardust Warp (OLED Deep-Space Starfield + Subtle Subspace Ripples + Native 3D Starship)
    private const val STARDUST_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uStarFlowPhase;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform float uWarpSurge;
        uniform float uWarpFlash;
        uniform vec3 uPalette[4];
        uniform vec3 uCamRight;
        uniform vec3 uCamUp;
        uniform vec3 uCamFwd;
        uniform vec3 uWarpRight;
        uniform vec3 uWarpUp;
        uniform vec3 uWarpFwd;
        uniform float uFovScale;
        uniform vec4 uShockRings[2];

        float hash21(vec2 p) {
            p = fract(p * vec2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        void main() {
            vec2 uv = (gl_FragCoord.xy - 0.5 * uResolution.xy) / max(uResolution.y, 1.0);
            vec3 rd = normalize(uCamRight * uv.x + uCamUp * uv.y + uCamFwd * uFovScale);

            vec3 rdW = vec3(dot(rd, uWarpRight), dot(rd, uWarpUp), dot(rd, uWarpFwd));
            vec2 tunnelPlane = rdW.xy / max(rdW.z, 0.24);
            float rad = length(tunnelPlane);

            float bassC = clamp(uBass, 0.0, 1.45);
            float highC = clamp(uHigh, 0.0, 1.45);
            float beatC = clamp(uBeat, 0.0, 1.0);
            float surgeC = clamp(uWarpSurge, 0.0, 2.2);
            float flashC = clamp(uWarpFlash, 0.0, 1.2);

            vec3 col = vec3(0.0);

            vec3 coreWarpCol = mix(uPalette[1], vec3(0.92, 0.97, 1.0), 0.58);
            vec3 haloWarpCol = mix(uPalette[2], uPalette[3], 0.42);
            float innerCore = exp(-rad * mix(7.4, 3.8, clamp(flashC, 0.0, 1.0))) * (0.16 + bassC * 0.24 + beatC * 0.20 + flashC * 1.45);
            float outerHalo = exp(-rad * mix(2.35, 1.35, clamp(flashC, 0.0, 1.0))) * (0.05 + bassC * 0.095 + beatC * 0.065 + flashC * 0.52);
            col += coreWarpCol * innerCore + haloWarpCol * outerHalo;

            if (flashC > 0.02) {
                float burstRing = exp(-pow((rad - 0.14 - flashC * 0.28) * 6.5, 2.0));
                col += mix(vec3(0.82, 0.94, 1.0), uPalette[1], 0.35) * burstRing * flashC * 0.55;
            }

            vec2 radialDir = (rad > 0.0001) ? (tunnelPlane / rad) : vec2(0.0, 1.0);

            float ringStarBoost = 0.0;
            for (int i = 0; i < 2; i++) {
                float r = uShockRings[i].x;
                float amp = uShockRings[i].y;
                float w = max(uShockRings[i].z, 0.04);
                if (amp > 0.002 && r > 0.0 && abs(rad - r) < w * 3.5) {
                    float age = uShockRings[i].w;
                    float dist = rad - r;
                    float effW = (dist > 0.0) ? (w * 0.95) : (w * 1.45);
                    float shell = exp(-(dist * dist) / (effW * effW));
                    float radFade = 1.0 - smoothstep(0.30, 0.78, r);
                    float breakup = 0.72 + 0.28 * sin(radialDir.x * 3.1 + age * 4.2)
                        - cos(radialDir.y * 2.7 - uPhase * 0.35);

                    vec3 ringTint = mix(uPalette[3], uPalette[1], 0.38 * (1.0 - age));
                    ringTint = mix(ringTint, uPalette[2], age * 0.22);

                    col += ringTint * shell * breakup * radFade * amp * 0.14;
                    ringStarBoost += shell * radFade * amp;
                }
            }
            vec2 tangDir = vec2(-radialDir.y, radialDir.x);

            float streakBoost = 1.0 + surgeC * 1.95;
            for (int layer = 0; layer < 5; layer++) {
                float fl = float(layer);
                float depth = fract(fl * 0.20 + uStarFlowPhase);
                float zScale = mix(19.0, 1.05, depth);
                float fade = smoothstep(0.0, 0.14, depth) * (1.0 - smoothstep(0.84, 1.0, depth));

                vec2 starSpace = tunnelPlane * zScale + fl * 19.7;
                vec2 id = floor(starSpace);
                vec2 gv = fract(starSpace) - 0.5;
                float rnd = hash21(id + fl * 11.3);

                if (rnd > 0.58) {
                    vec2 offset = vec2(rnd - 0.5, fract(rnd * 27.3) - 0.5) * 0.66;
                    vec2 delta = gv - offset;
                    float along = dot(delta, radialDir);
                    float perp = dot(delta, tangDir);

                    float streakLen = (0.026 + depth * (0.145 + bassC * 0.160 + beatC * 0.140) * min(rad, 1.8) * 1.50) * streakBoost;
                    float width = mix(0.013, 0.025, depth) * (1.0 + surgeC * 0.18);
                    float dStreak = length(vec2(max(abs(along) - streakLen, 0.0), perp));
                    float starMask = (1.0 - smoothstep(0.0, width, dStreak)) * fade;
                    float hotCore = (1.0 - smoothstep(0.0, width * 0.40, dStreak)) * fade;

                    vec3 starTint = (rnd > 0.90) ? uPalette[1] : ((rnd > 0.78) ? uPalette[2] : mix(uPalette[3], vec3(0.86, 0.94, 1.0), 0.62));
                    float boost = 1.18 + highC * 0.62 + beatC * 0.55 + ringStarBoost * 0.36 + surgeC * 0.48;
                    col += mix(starTint, vec3(1.0), hotCore * 0.88) * starMask * boost;
                }
            }

            col = col / (1.0 + col * 0.24);
            fragColor = vec4(col, 1.0);
        }
    """

    const val STARSHIP_VERTEX_SHADER = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in float aPartId;

        uniform mat4 uViewProj;
        uniform mat4 uModel;
        uniform vec2 uNacelleCS;
        uniform float uShipType;

        out vec3 vLocalPos;
        out vec3 vLocalNorm;
        out vec3 vWorldPos;
        out vec3 vWorldNorm;
        out vec3 vPivPos;
        out float vPartId;

        void main() {
            vec3 p = aPos;
            vec3 n = aNormal;
            float part = floor(aPartId + 0.5);

            if (uShipType < 0.5) {
                float c = uNacelleCS.x;
                float sn = uNacelleCS.y;
                float s = (aPos.x >= 0.0) ? 1.0 : -1.0;

                if (abs(part - 6.0) < 0.2) {
                    vec2 rel = vec2(aPos.x - s * 0.23, aPos.y + 0.02);
                    p.x = s * 0.23 + rel.x * c - (s * rel.y) * sn;
                    p.y = -0.02 + (s * rel.x) * sn + rel.y * c;

                    float nx0 = aNormal.x;
                    float ny0 = aNormal.y;
                    n.x = nx0 * c - (s * ny0) * sn;
                    n.y = (s * nx0) * sn + ny0 * c;
                } else if (part > 6.8 && part < 9.5) {
                    p.x += s * 0.43 * (c - 1.0);
                    p.y += 0.43 * sn;
                }
            }

            vec4 wp = uModel * vec4(p, 1.0);
            vLocalPos = aPos;
            vLocalNorm = aNormal;
            vPivPos = p;
            vWorldPos = wp.xyz;
            vWorldNorm = mat3(uModel) * n;
            vPartId = aPartId;
            gl_Position = uViewProj * wp;
        }
    """

    const val STARSHIP_FRAGMENT_SHADER = """#version 300 es
        precision highp float;

        in vec3 vLocalPos;
        in vec3 vLocalNorm;
        in vec3 vWorldPos;
        in vec3 vWorldNorm;
        in vec3 vPivPos;
        in float vPartId;

        out vec4 fragColor;

        uniform vec3 uCamPos;
        uniform float uSinPhase15;
        uniform float uFlowTime;
        uniform vec2 uNacelleCS;
        uniform float uShipType;
        uniform float uWarpGlow;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];
        uniform sampler2D uDecalAtlas;

        float hash21(vec2 p) {
            p = fract(p * vec2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        float voyagerSaucerHalfW(float z) {
            float u = clamp((z + 0.24) / 1.88, 0.0, 1.0);
            if (u < 0.34) {
                float s = u / 0.34;
                return max(0.025, 0.25 + 0.44 * pow(max(sin(s * 1.5707963), 0.0), 0.72));
            }
            float s = (u - 0.34) / 0.66;
            return max(0.025, 0.69 * pow(max(1.0 - pow(s, 1.92), 0.0), 0.50));
        }

        vec4 sampleShipDecal(float ship, float part, vec3 p, vec3 nLoc) {
            float col = mod(ship, 2.0);
            float row = floor(ship * 0.5);
            float bandLeftU = (col * 1024.0) / 2048.0;
            float bandTopV = (row * 682.0) / 2048.0;
            float saucerUW = 512.0 / 2048.0;
            float saucerVH = 512.0 / 2048.0;
            float stripUW = 1024.0 / 2048.0;
            float stripTopV = bandTopV + saucerVH;
            float stripVH = 128.0 / 2048.0;

            float zCenter;
            float halfW;
            float halfZ;
            if (ship < 0.5) {
                zCenter = 0.70; halfW = 0.69; halfZ = 0.94;
            } else if (ship < 1.5) {
                zCenter = 0.58; halfW = 0.72; halfZ = 0.72;
            } else if (ship < 2.5) {
                zCenter = 0.58; halfW = 0.98; halfZ = 0.68;
            } else {
                zCenter = 0.86; halfW = 0.82; halfZ = 0.82;
            }

            if (part < 0.5) {
                if (nLoc.y > 0.48) {
                    float u01 = 0.5 - (p.x / halfW) * 0.48;
                    float v01 = 0.5 - ((p.z - zCenter) / halfZ) * 0.48;
                    if (u01 > 0.02 && u01 < 0.98 && v01 > 0.02 && v01 < 0.98) {
                        vec2 uv = vec2(bandLeftU + u01 * saucerUW, bandTopV + v01 * saucerVH);
                        return texture(uDecalAtlas, uv) * smoothstep(0.48, 0.76, nLoc.y);
                    }
                } else if (nLoc.y < -0.48) {
                    float u01 = 0.5 + (p.x / halfW) * 0.48;
                    float v01 = 0.5 - ((p.z - zCenter) / halfZ) * 0.48;
                    if (u01 > 0.02 && u01 < 0.98 && v01 > 0.02 && v01 < 0.98) {
                        vec2 uv = vec2(bandLeftU + saucerUW + u01 * saucerUW, bandTopV + v01 * saucerVH);
                        return texture(uDecalAtlas, uv) * smoothstep(-0.48, -0.76, nLoc.y);
                    }
                }
            } else if (ship > 0.5 && ship < 1.5 && abs(part - 7.0) < 0.2) {
                if (abs(nLoc.x) > 0.55 && abs(p.x) > 0.62 && p.z > -1.24 && p.z < -0.02) {
                    float uStrip = (nLoc.x > 0.0) ? ((-0.02 - p.z) / 1.22) : ((p.z + 1.24) / 1.22);
                    float vStrip = clamp((0.49 - p.y) / 0.18, 0.04, 0.96);
                    vec2 uv = vec2(bandLeftU + clamp(uStrip, 0.01, 0.99) * stripUW, stripTopV + vStrip * stripVH);
                    return texture(uDecalAtlas, uv) * smoothstep(0.55, 0.80, abs(nLoc.x));
                }
            } else if (abs(part - 4.0) < 0.2 && abs(nLoc.x) > 0.52) {
                float zMin = (ship < 0.5) ? -0.92 : ((ship < 2.5) ? -0.88 : -0.68);
                float zMax = (ship < 0.5) ? 0.34 : ((ship < 2.5) ? 0.28 : 0.22);
                float yMin = (ship < 2.5) ? -0.14 : -0.055;
                float yMax = (ship < 0.5) ? 0.07 : ((ship < 2.5) ? 0.06 : 0.058);
                if (p.z > zMin && p.z < zMax && p.y > yMin && p.y < yMax) {
                    float uStrip = (nLoc.x > 0.0) ? ((zMax - p.z) / (zMax - zMin)) : ((p.z - zMin) / (zMax - zMin));
                    float vStrip = clamp((yMax - p.y) / (yMax - yMin), 0.04, 0.96);
                    vec2 uv = vec2(bandLeftU + clamp(uStrip, 0.01, 0.99) * stripUW, stripTopV + vStrip * stripVH);
                    return texture(uDecalAtlas, uv) * smoothstep(0.52, 0.80, abs(nLoc.x)) * 0.92;
                }
            }
            return vec4(0.0);
        }

        void main() {
            vec3 p = vLocalPos;
            vec3 nLoc = normalize(vLocalNorm);
            vec3 nW = normalize(vWorldNorm);
            vec3 viewDir = normalize(uCamPos - vWorldPos);
            vec3 symP = vec3(abs(p.x), p.y, p.z);
            float part = floor(vPartId + 0.5);
            float ship = floor(uShipType + 0.5);
            float warpBoost = clamp(uWarpGlow, 0.0, 2.0);

            vec3 enginePlasmaCol = mix(uPalette[1], vec3(0.32, 0.80, 1.0), 0.48 + 0.14 * uSinPhase15);

            float hullAztec = 1.0;
            if (part < 1.5 || (ship > 2.5 && part > 9.5)) {
                float sCenterZ = (ship < 0.5) ? 0.44 : ((ship < 2.5) ? 0.58 : 0.86);
                float sScaleZ = (ship < 0.5) ? 0.72 : ((ship < 1.5) ? 1.0 : ((ship < 2.5) ? 1.44 : 1.0));
                vec2 sRel = vec2(p.x, (p.z - sCenterZ) * sScaleZ);
                float freqAng = (ship > 0.5 && ship < 1.5) ? 8.0 : ((ship > 2.5) ? 14.0 : 12.0);
                float freqRad = (ship > 0.5 && ship < 1.5) ? 10.0 : ((ship > 2.5) ? 18.0 : 15.0);
                vec2 sPolar = vec2(atan(sRel.x, sRel.y) * freqAng, length(sRel) * freqRad);
                float panel = hash21(floor(sPolar));
                float ringLine = smoothstep(0.91, 0.98, abs(fract(sPolar.y) - 0.5) * 2.0);
                float seamAng = smoothstep(0.93, 0.99, abs(fract(sPolar.x) - 0.5) * 2.0);
                if (ship > 0.5 && ship < 1.5) {
                    hullAztec = mix(0.96, 1.03, panel) * (1.0 - max(ringLine, seamAng * 0.5) * 0.07);
                } else {
                    hullAztec = mix(0.85, 1.12, panel) * (1.0 - max(ringLine, seamAng * 0.65) * 0.14);
                }
            } else if (abs(part - 5.0) > 0.2 && abs(part - 8.0) > 0.2 && abs(part - 9.0) > 0.2 && part < 9.5) {
                vec2 axialUv = vec2(p.z * 10.5, atan(p.y, p.x) * 4.5);
                float panel = hash21(floor(axialUv));
                float seamZ = smoothstep(0.92, 0.98, abs(fract(axialUv.x) - 0.5) * 2.0);
                hullAztec = (ship > 0.5 && ship < 1.5)
                    ? mix(0.95, 1.04, panel) * (1.0 - seamZ * 0.06)
                    : mix(0.86, 1.11, panel) * (1.0 - seamZ * 0.10);
            }

            vec3 rawHull = (ship < 0.5) ? vec3(0.58, 0.64, 0.74)
                         : (ship < 1.5) ? vec3(0.71, 0.74, 0.78)
                         : (ship < 2.5) ? vec3(0.66, 0.70, 0.77)
                         : vec3(0.68, 0.56, 0.46);
            float palTintAmt = ((ship > 0.5 && ship < 1.5) || ship > 2.5) ? 0.08 : 0.13;
            vec3 baseHull = mix(rawHull, uPalette[2], palTintAmt) * hullAztec;
            if (abs(part - 2.0) < 0.2) {
                baseHull *= 0.74;
            } else if (abs(part - 6.0) < 0.2) {
                baseHull *= 0.85;
            } else if (abs(part - 9.0) < 0.2 && ship > 0.5 && ship < 1.5) {
                baseHull *= 0.28;
            }

            vec4 decal = sampleShipDecal(ship, part, p, nLoc);
            if (decal.a > 0.01) {
                baseHull = mix(baseHull, decal.rgb, decal.a * 0.92);
            }

            float ao = 1.0;
            if (abs(part - 3.0) < 0.2) ao = 0.76 + 0.24 * smoothstep(-0.08, 0.18, p.y);
            if (part < 0.5 && p.y < 0.24) ao = 0.78 + 0.22 * smoothstep(0.18, 0.54, abs(p.x));
            if (abs(part - 6.0) < 0.2) ao = 0.76 + 0.24 * smoothstep(0.18, 0.44, symP.x);

            vec3 keyDir = normalize(vec3(-0.60, 0.76, -0.24));
            vec3 fillDir = normalize(vec3(0.55, -0.32, -0.68));
            float keyDiff = max(dot(nW, keyDir), 0.0);
            float fillDiff = max(dot(nW, fillDir), 0.0) * 0.30;
            float sp = max(dot(reflect(-keyDir, nW), viewDir), 0.0);
            float sp2 = sp * sp;
            float sp4 = sp2 * sp2;
            float sp8 = sp4 * sp4;
            float sp16 = sp8 * sp8;
            float spec = sp16 * sp16;
            float fr = clamp(1.0 - max(dot(nW, viewDir), 0.0), 0.0, 1.0);
            float fresnel = fr * fr * fr;

            vec3 pivSym = vec3(abs(vPivPos.x), vPivPos.y, vPivPos.z);
            vec3 nacCenter;
            if (ship < 0.5) {
                nacCenter = vec3(0.68 + 0.43 * (uNacelleCS.x - 1.0), -0.02 + 0.43 * uNacelleCS.y, -0.88);
            } else if (ship < 1.5) {
                nacCenter = vec3(0.62, 0.40, -0.64);
            } else if (ship < 2.5) {
                nacCenter = vec3(0.86, 0.18, -0.68);
            } else {
                nacCenter = vec3(0.78, 0.165, -0.87);
            }
            float dNacLight = length(pivSym - nacCenter);
            float plasmaBounce = (dNacLight < 2.2)
                ? exp(-dNacLight * 2.05) * (0.68 + uBass * 0.46 + uBeat * 0.62 + warpBoost * 0.55)
                : 0.0;

            vec3 defCenter = (ship < 0.5) ? vec3(0.0, -0.05, 0.49)
                           : (ship < 1.5) ? vec3(0.0, -0.14, 0.35)
                           : (ship < 2.5) ? vec3(0.0, -0.068, 0.44)
                           : vec3(0.0, -0.015, 0.582);
            vec3 defBounceTint = (ship > 0.5 && ship < 1.5)
                ? vec3(1.0, 0.66, 0.28)
                : mix(uPalette[1], vec3(0.32, 0.82, 1.0), 0.62);
            float dDefLight = length(vPivPos - defCenter);
            float defBounce = (vPivPos.y <= 0.22 && dDefLight < 1.5)
                ? exp(-dDefLight * 3.1) * (0.35 + uBass * 0.25)
                : 0.0;

            float minAmbient = (decal.a > 0.25) ? 0.18 : 0.12;
            vec3 litCol = baseHull * (minAmbient + keyDiff * 0.80 + fillDiff) * ao
                        + enginePlasmaCol * baseHull * plasmaBounce * (ship > 0.5 && ship < 1.5 ? 0.42 : 0.86)
                        + defBounceTint * baseHull * defBounce * 0.52
                        + vec3(0.93, 0.97, 1.0) * spec * (0.72 + uHigh * 0.26) * ao
                        + mix(uPalette[2], vec3(0.78, 0.90, 1.0), 0.55) * fresnel * (0.36 + uHigh * 0.24);

            vec3 emissive = vec3(0.0);

            if (part < 0.5) {
                if (ship < 0.5) {
                    float hwHere = voyagerSaucerHalfW(p.z);
                    float edgeNorm = abs(p.x) / hwHere;
                    float uBow = clamp((p.z + 0.24) / 1.88, 0.0, 1.0);
                    float winRim = smoothstep(0.66, 0.90, edgeNorm) * (1.0 - smoothstep(0.022, 0.055, abs(p.y - 0.225)));
                    float zWin = p.z * 26.0;
                    float yDeck = floor(p.y * 46.0);
                    float winLit = step(0.45, hash21(vec2(floor(zWin), yDeck)))
                        * smoothstep(0.28, 0.40, fract(zWin))
                        * (1.0 - smoothstep(0.68, 0.80, fract(zWin)));
                    emissive += vec3(0.97, 0.93, 0.82) * winRim * winLit * 1.05;

                    float phaserArc = (1.0 - smoothstep(0.012, 0.036, abs(edgeNorm - 0.72)))
                        * smoothstep(0.42, 0.52, uBow) * (1.0 - smoothstep(0.94, 0.99, uBow))
                        * smoothstep(0.245, 0.275, p.y);
                    emissive += mix(vec3(1.0, 0.56, 0.28), uPalette[3], 0.35) * phaserArc * 0.36;
                } else if (ship < 1.5) {
                    float ang = atan(p.x, p.z - 0.58);
                    float rN = length(vec2(p.x, p.z - 0.58)) / 0.72;
                    float winRim = smoothstep(0.86, 0.97, rN) * (1.0 - smoothstep(0.015, 0.042, abs(p.y - 0.30)));
                    float aWin = ang * 18.0;
                    float winLit = step(0.48, hash21(vec2(floor(aWin), 1.3))) * smoothstep(0.28, 0.42, fract(aWin)) * (1.0 - smoothstep(0.68, 0.80, fract(aWin)));
                    emissive += vec3(0.98, 0.94, 0.84) * winRim * winLit * 1.05;
                } else if (ship < 2.5) {
                    float ang = atan(p.x, p.z - 0.58);
                    float rN = length(vec2(p.x / 0.98, (p.z - 0.58) / 0.68));
                    float winRim = smoothstep(0.76, 0.95, rN) * (1.0 - smoothstep(0.022, 0.056, abs(p.y - 0.28)));
                    float aWin = ang * 26.0;
                    float yDeck = floor(p.y * 42.0);
                    float winLit = step(0.42, hash21(vec2(floor(aWin), yDeck))) * smoothstep(0.26, 0.38, fract(aWin)) * (1.0 - smoothstep(0.70, 0.82, fract(aWin)));
                    emissive += vec3(0.97, 0.92, 0.80) * winRim * winLit * 1.10;

                    float phaserRing = (1.0 - smoothstep(0.010, 0.028, abs(rN - 0.76)))
                        * smoothstep(0.300, 0.326, p.y);
                    emissive += mix(vec3(1.0, 0.58, 0.26), uPalette[3], 0.30) * phaserRing * 0.40;
                } else {
                    float ang = atan(p.x, p.z - 0.86);
                    float rN = length(vec2(p.x, p.z - 0.86)) / 0.82;
                    float winRim = smoothstep(0.88, 0.98, rN) * (1.0 - smoothstep(0.015, 0.040, abs(p.y - 0.25)));
                    float aWin = ang * 24.0;
                    float yDeck = floor(p.y * 44.0);
                    float winLit = step(0.44, hash21(vec2(floor(aWin), yDeck)))
                        * smoothstep(0.28, 0.40, fract(aWin))
                        * (1.0 - smoothstep(0.68, 0.80, fract(aWin)));
                    emissive += vec3(0.95, 0.96, 1.0) * winRim * winLit * 1.05;

                    float phaserRing = (1.0 - smoothstep(0.010, 0.026, abs(rN - 0.86)))
                        * smoothstep(0.270, 0.292, p.y);
                    emissive += mix(vec3(1.0, 0.62, 0.30), uPalette[3], 0.28) * phaserRing * 0.38;
                }
            } else if (abs(part - 1.0) < 0.2) {
                float bZ = (ship < 0.5) ? 0.44 : ((ship < 1.5) ? 0.58 : ((ship < 2.5) ? 0.54 : 0.87));
                float bY = (ship < 0.5) ? 0.358 : ((ship < 1.5) ? 0.405 : ((ship < 2.5) ? 0.408 : 0.375));
                float bridgeCrown = (1.0 - smoothstep(0.0, 0.088, length((p.xz - vec2(0.0, bZ)) / vec2(0.85, 1.15))))
                    * smoothstep(bY - 0.01, bY + 0.022, p.y);
                emissive += mix(uPalette[1], vec3(0.94, 0.98, 1.0), 0.74) * bridgeCrown * (1.05 + uBeat * 0.45);

                float loungeWin = smoothstep(0.42, 0.76, abs(nLoc.x))
                    * step(-0.18, p.z) * step(p.z, 0.65)
                    * step(0.44, fract(p.z * 22.0));
                emissive += vec3(0.96, 0.91, 0.80) * loungeWin * 0.52;
            } else if (abs(part - 2.0) < 0.2) {
                float rearFace = smoothstep(0.45, 0.84, -nLoc.z);
                float ventBand;
                if (ship > 0.5 && ship < 1.5) {
                    ventBand = (1.0 - smoothstep(0.145, 0.175, symP.x))
                        * smoothstep(0.018, 0.042, symP.x)
                        * (1.0 - smoothstep(0.011, 0.025, abs(p.y - 0.308)));
                } else {
                    float cxImp = (ship < 0.5) ? 0.328 : ((ship < 2.5) ? 0.340 : 0.410);
                    float cyImp = (ship < 0.5) ? 0.228 : ((ship < 2.5) ? 0.275 : 0.095);
                    ventBand = (1.0 - smoothstep(0.068, 0.105, abs(symP.x - cxImp)))
                        * (1.0 - smoothstep(0.011, 0.026, abs(p.y - cyImp)));
                }
                emissive += mix(vec3(1.0, 0.34, 0.10), uPalette[1], 0.20) * rearFace * ventBand * (2.35 + uBeat * 0.90 + warpBoost * 0.65);
            } else if (abs(part - 4.0) < 0.2) {
                float engSide = smoothstep(0.44, 0.78, abs(nLoc.x)) * step(-0.85, p.z) * step(p.z, 0.30);
                float yRef = (ship > 0.5 && ship < 1.5) ? -0.14 : ((ship < 2.5) ? -0.055 : 0.025);
                float rowBand = (1.0 - smoothstep(0.014, 0.036, abs(p.y - yRef))) * (1.0 - decal.a * 0.90);
                float zCell = p.z * 28.0;
                float winLit = step(0.44, hash21(vec2(floor(zCell), 3.7)))
                    * smoothstep(0.30, 0.42, fract(zCell))
                    * (1.0 - smoothstep(0.68, 0.78, fract(zCell)));
                emissive += vec3(0.96, 0.92, 0.82) * engSide * rowBand * winLit * 0.95;

                float sternZ = (ship < 0.5) ? -1.03 : ((ship < 1.5) ? -0.92 : ((ship < 2.5) ? -1.00 : -0.78));
                float sternY = (ship < 0.5) ? 0.032 : ((ship < 1.5) ? -0.108 : ((ship < 2.5) ? 0.012 : 0.042));
                float bayHalfW = (ship > 2.5) ? 0.100 : 0.052;
                float sternFace = smoothstep(0.55, 0.88, -nLoc.z) * step(p.z, sternZ);
                float bayRect = (1.0 - smoothstep(bayHalfW, bayHalfW + 0.026, symP.x))
                    * (1.0 - smoothstep(0.020, 0.038, abs(p.y - sternY)));
                float baySlit = (1.0 - smoothstep(bayHalfW - 0.008, bayHalfW + 0.008, symP.x))
                    * (1.0 - smoothstep(0.005, 0.014, abs(p.y - sternY)));
                litCol *= (1.0 - sternFace * bayRect * 0.72);
                emissive += mix(vec3(0.75, 0.90, 1.0), uPalette[1], 0.28) * sternFace * baySlit * 1.15;
            } else if (abs(part - 5.0) < 0.2) {
                float dR;
                if (ship < 0.5) dR = length(vec2(p.x / 0.172, (p.y + 0.050) / 0.102));
                else if (ship < 1.5) dR = length(vec2(p.x / 0.188, (p.y + 0.140) / 0.188));
                else if (ship < 2.5) dR = length(vec2(p.x / 0.224, (p.y + 0.068) / 0.105));
                else dR = length(vec2(p.x / 0.152, (p.y + 0.015) / 0.088));

                if (dR > 0.78) {
                    vec3 collar = vec3(0.58, 0.36, 0.18) * (0.28 + keyDiff * 0.85 + fillDiff);
                    litCol = collar + vec3(1.0, 0.82, 0.58) * spec * 0.55;
                } else {
                    float dIn = dR / 0.78;
                    float dishGlow = 1.0 - smoothstep(0.10, 0.98, dIn);
                    float core = 1.0 - smoothstep(0.0, 0.30, dIn);
                    float ring = 1.0 - smoothstep(0.0, 0.14, abs(dIn - 0.62));
                    vec3 defCol = (ship > 0.5 && ship < 1.5)
                        ? vec3(1.0, 0.64, 0.22)
                        : mix(uPalette[1], vec3(0.24, 0.78, 1.0), (ship < 0.5) ? 0.72 : 0.80);
                    emissive += defCol * (dishGlow * 1.65 + ring * 1.05) * (1.0 + uBass * 0.62 + warpBoost * 0.75)
                              + vec3(0.95, 0.98, 1.0) * core * (1.45 + uBeat * 0.85 + warpBoost * 0.65);
                }
            } else if (abs(part - 7.0) < 0.2) {
                float plasmaWave = 0.74 + 0.26 * sin(p.z * 28.0 + uFlowTime * 22.0);
                float grilleGlow = 0.0;
                if (ship < 0.5) {
                    float inNacZ = smoothstep(-1.29, -1.21, p.z) * (1.0 - smoothstep(-0.52, -0.44, p.z));
                    float sideGrille = inNacZ * (1.0 - smoothstep(0.016, 0.036, abs(p.y + 0.02))) * smoothstep(0.42, 0.80, abs(nLoc.x));
                    float topGrille = inNacZ * (1.0 - smoothstep(0.008, 0.022, abs(symP.x - 0.68))) * smoothstep(0.60, 0.88, nLoc.y);
                    grilleGlow = max(sideGrille, topGrille * 0.58) * plasmaWave;
                } else if (ship < 1.5) {
                    float inNacZ = smoothstep(-1.24, -1.14, p.z) * (1.0 - smoothstep(-0.10, 0.0, p.z));
                    float innerFace = (symP.x < 0.61) ? smoothstep(0.42, 0.78, abs(nLoc.x)) : 0.0;
                    float slat = 0.65 + 0.35 * step(0.35, fract(p.z * 14.0));
                    grilleGlow = inNacZ * innerFace * (1.0 - smoothstep(0.014, 0.032, abs(p.y - 0.40))) * slat * plasmaWave * 0.88;
                } else if (ship < 2.5) {
                    float inNacZ = smoothstep(-1.18, -1.10, p.z) * (1.0 - smoothstep(-0.24, -0.15, p.z));
                    float sideGrille = inNacZ * (1.0 - smoothstep(0.020, 0.044, abs(p.y - 0.18))) * smoothstep(0.38, 0.78, abs(nLoc.x));
                    float topGrille = inNacZ * (1.0 - smoothstep(0.022, 0.058, abs(symP.x - 0.86))) * smoothstep(0.50, 0.84, nLoc.y);
                    grilleGlow = max(sideGrille, topGrille * 0.82) * plasmaWave;
                } else {
                    float inNacZ = smoothstep(-1.74, -1.64, p.z) * (1.0 - smoothstep(-0.14, -0.02, p.z));
                    float sideGrille = inNacZ * (1.0 - smoothstep(0.018, 0.040, abs(p.y - 0.165))) * smoothstep(0.42, 0.80, abs(nLoc.x));
                    float topGrille = inNacZ * (1.0 - smoothstep(0.016, 0.042, abs(symP.x - 0.78))) * smoothstep(0.54, 0.86, nLoc.y);
                    grilleGlow = max(sideGrille, topGrille * 0.78) * plasmaWave;
                }
                emissive += mix(enginePlasmaCol, vec3(1.0), 0.38) * grilleGlow * (2.05 + uHigh * 0.68 + uBeat * 1.05 + warpBoost * 1.15);
            } else if (abs(part - 8.0) < 0.2) {
                float bX = (ship < 0.5) ? 0.68 : ((ship < 1.5) ? 0.62 : ((ship < 2.5) ? 0.86 : 0.78));
                float bY = (ship < 0.5) ? -0.02 : ((ship < 1.5) ? 0.40 : ((ship < 2.5) ? 0.18 : 0.165));
                vec3 bussardCol = (ship < 0.5)
                    ? mix(vec3(1.0, 0.28, 0.10), uPalette[3], 0.28)
                    : (ship < 1.5) ? vec3(1.0, 0.34, 0.06)
                    : (ship < 2.5) ? vec3(1.0, 0.12, 0.10)
                    : mix(vec3(0.22, 0.74, 1.0), uPalette[1], 0.25);
                float frontFactor = smoothstep(-0.22, 0.52, nLoc.z);
                float swirl = 0.82 + 0.18 * sin(atan(p.y - bY, symP.x - bX) * 5.0 - uFlowTime * 9.5);
                litCol *= 0.28;
                emissive += mix(bussardCol, vec3(1.0, 0.80, 0.45), 0.28 + 0.22 * frontFactor)
                    * (0.98 + frontFactor * 0.80) * swirl * (1.0 + uBass * 0.48 + warpBoost * 0.55);
            } else if (abs(part - 9.0) < 0.2) {
                float nX = (ship < 0.5) ? 0.68 : ((ship < 1.5) ? 0.62 : ((ship < 2.5) ? 0.86 : 0.78));
                float nY = (ship < 0.5) ? -0.02 : ((ship < 1.5) ? 0.40 : ((ship < 2.5) ? 0.18 : 0.165));
                float rxN = (ship < 0.5) ? 0.056 : ((ship < 1.5) ? 0.068 : ((ship < 2.5) ? 0.082 : 0.050));
                float ryN = (ship < 0.5) ? 0.040 : ((ship < 1.5) ? 0.068 : ((ship < 2.5) ? 0.044 : 0.040));
                float dNoz = length(vec2((symP.x - nX) / rxN, (p.y - nY) / ryN));
                if (ship > 0.5 && ship < 1.5) {
                    float rearFace = smoothstep(0.25, 0.80, -nLoc.z);
                    float core = (1.0 - smoothstep(0.10, 0.62, dNoz)) * rearFace;
                    emissive += mix(enginePlasmaCol, vec3(0.82, 0.94, 1.0), 0.55) * core * (1.85 + uBass * 0.60 + uBeat * 0.72 + warpBoost * 1.15);
                } else {
                    float core = 1.0 - smoothstep(0.0, 0.88, dNoz);
                    litCol *= 0.15;
                    emissive += mix(enginePlasmaCol, vec3(1.0, 0.98, 1.0), 0.72 * core)
                        * (2.15 + core * 1.60) * (1.0 + uBass * 0.56 + uBeat * 0.68 + warpBoost * 1.05);
                }
            } else if (part > 9.5) {
                if (ship > 0.5 && ship < 1.5) {
                    float tipGlow = smoothstep(0.46, 0.58, p.z);
                    litCol = vec3(0.75, 0.58, 0.34) * (0.35 + keyDiff * 0.75);
                    emissive += vec3(1.0, 0.82, 0.42) * tipGlow * (1.2 + uBeat * 0.55);
                } else if (ship > 2.5) {
                    float rRing = length(vec2(p.x, p.z - 0.86));
                    float ang = atan(p.x, p.z - 0.86);
                    float edgeGlow = max(smoothstep(0.402, 0.426, rRing), 1.0 - smoothstep(0.272, 0.296, rRing));
                    float spinWave = 0.5 + 0.5 * sin(ang * 6.0 - uFlowTime * (3.2 + uBass * 2.2));
                    float spinPulse = 0.42 + 0.58 * (spinWave * spinWave);
                    vec3 sporeCol = mix(vec3(0.18, 0.78, 1.0), uPalette[1], 0.25);
                    emissive += sporeCol * edgeGlow * spinPulse * (1.65 + uBass * 0.70 + uBeat * 0.90);
                } else {
                    float slit = smoothstep(0.55, 0.90, nLoc.z) * (1.0 - smoothstep(0.025, 0.045, abs(p.x)));
                    emissive += vec3(1.0, 0.42, 0.16) * slit * (1.35 + uBeat * 0.55);
                }
            }

            vec3 col = litCol + emissive;
            col = col / (1.0 + col * 0.24);
            fragColor = vec4(col, 1.0);
        }
    """

    const val WARP_TRAIL_VERTEX_SHADER = """#version 300 es
        layout(location = 0) in vec3 aAnchor;
        layout(location = 1) in vec4 aParams;
        layout(location = 2) in vec4 aStyle;

        uniform mat4 uViewProj;
        uniform mat4 uModel;
        uniform vec3 uCamPos;
        uniform vec2 uNacelleCS;
        uniform vec2 uTurnCurve;
        uniform float uShipType;
        uniform float uWarpSurge;
        uniform float uBass, uBeat;

        out float vS;
        out float vSide;
        out vec4 vStyle;

        void main() {
            float s = aParams.x;
            float side = aParams.y;
            float baseWidth = aParams.z;
            float spreadScale = aParams.w;
            float type = aStyle.w;

            vec3 anchor = aAnchor;
            if (uShipType < 0.5 && type < 1.5) {
                float signX = (anchor.x >= 0.0) ? 1.0 : -1.0;
                anchor.x += signX * 0.43 * (uNacelleCS.x - 1.0);
                anchor.y += 0.43 * uNacelleCS.y;
            }

            float surgeLen = 1.0 + clamp(uWarpSurge, 0.0, 2.2) * ((type < 1.5) ? 0.95 : 0.35);
            float stretch = (1.0 + uBass * 0.14 + uBeat * 0.10) * surgeLen;

            float len = aStyle.x * stretch;
            vec2 bend = (type < 1.5) ? uTurnCurve : (uTurnCurve * 0.25);
            vec3 localCenter = anchor + vec3(bend.x * s * s, bend.y * s * s, -s * len);
            vec3 localTan = normalize(vec3(2.0 * bend.x * s, 2.0 * bend.y * s, -len));

            vec3 worldCenter = (uModel * vec4(localCenter, 1.0)).xyz;
            vec3 worldTan = normalize(mat3(uModel) * localTan);

            vec3 toCam = uCamPos - worldCenter;
            float dCam = length(toCam);
            toCam = (dCam > 0.001) ? (toCam / dCam) : vec3(0.0, 1.0, 0.0);
            vec3 sideRaw = cross(toCam, worldTan);
            float sideLen = length(sideRaw);
            vec3 sideDir = (sideLen > 0.001) ? (sideRaw / sideLen) : vec3(1.0, 0.0, 0.0);

            float width = baseWidth * (1.0 + s * spreadScale) * (1.0 + uBass * 0.04 + uBeat * 0.03 + clamp(uWarpSurge, 0.0, 2.0) * 0.18);
            vec3 worldPos = worldCenter + sideDir * (side * width);

            vS = s;
            vSide = side;
            vStyle = aStyle;
            gl_Position = uViewProj * vec4(worldPos, 1.0);
        }
    """

    const val WARP_TRAIL_FRAGMENT_SHADER = """#version 300 es
        precision mediump float;

        in float vS;
        in float vSide;
        in vec4 vStyle;

        out vec4 fragColor;

        uniform float uSinPhase15;
        uniform highp float uFlowTime;
        uniform highp float uBass, uBeat;
        uniform float uWarpGlow;
        uniform vec3 uPalette[4];

        void main() {
            float s = clamp(vS, 0.0, 1.0);
            float dist = abs(vSide);
            float len = vStyle.x;
            float fadeRate = vStyle.y;
            float surgeSpeed = vStyle.z;
            float type = vStyle.w;

            float worldS = s * len;
            float nozzleIn = smoothstep(0.0, 0.045, s);
            float tailFade = max(1.0 - smoothstep(0.74, 1.0, s), 0.0);
            float tailOut = (1.0 / (1.0 + worldS * fadeRate * 0.92)) * tailFade;

            highp float rippleArg = worldS * 5.8 - uFlowTime * surgeSpeed;
            float plasmaRipple = 0.78 + 0.22 * sin(rippleArg);
            highp float pulseArg = worldS * 3.1 - uFlowTime * (surgeSpeed * 1.25);
            float sp = 0.5 + 0.5 * sin(pulseArg);
            float sp2 = sp * sp;
            float shockPulse = (sp2 * sp2 * sp2) * (0.30 + uBeat * 0.88);

            float coreBase = max(1.0 - dist * 1.65, 0.0);
            float core2 = coreBase * coreBase;
            float core = (core2 * core2) * (plasmaRipple + shockPulse);

            float haloBase = max(1.0 - dist * 1.12, 0.0);
            float halo = (haloBase * haloBase) * (0.45 + uBass * 0.26 + shockPulse * 0.44);

            vec3 enginePlasmaCol = mix(uPalette[1], vec3(0.32, 0.80, 1.0), 0.48 + 0.14 * uSinPhase15);
            vec3 coreCol;
            vec3 haloCol;
            float gain;

            if (type < 0.5) {
                coreCol = mix(enginePlasmaCol, vec3(1.0, 0.98, 1.0), 0.62);
                haloCol = mix(uPalette[1], uPalette[3], 0.35);
                gain = 1.32 + clamp(uWarpGlow, 0.0, 2.0) * 0.85;
            } else if (type < 1.5) {
                coreCol = mix(uPalette[2], vec3(0.85, 0.94, 1.0), 0.40);
                haloCol = enginePlasmaCol;
                gain = 0.74 + clamp(uWarpGlow, 0.0, 2.0) * 0.55;
            } else {
                coreCol = mix(vec3(1.0, 0.48, 0.20), uPalette[1], 0.25);
                haloCol = mix(vec3(1.0, 0.24, 0.10), uPalette[3], 0.32);
                gain = 1.18;
            }

            vec3 col = (coreCol * core * 1.35 + haloCol * halo * 0.72) * nozzleIn * tailOut * gain;
            fragColor = vec4(col, 1.0);
        }
    """

    const val BEACON_VERTEX_SHADER = """#version 300 es
        layout(location = 0) in vec3 aCenter;
        layout(location = 1) in vec2 aCorner;
        layout(location = 2) in vec2 aMeta;

        uniform mat4 uViewProj;
        uniform mat4 uModel;
        uniform vec2 uNacelleCS;
        uniform vec3 uCamRight;
        uniform vec3 uCamUp;
        uniform float uShipType;
        uniform float uWarpGlow;
        uniform float uBass, uBeat;

        out vec2 vCorner;
        out float vType;

        void main() {
            vec3 localCenter = aCenter;
            float scale = aMeta.x;
            if (aMeta.y > 2.5) {
                if (uShipType < 0.5) {
                    float signX = (localCenter.x >= 0.0) ? 1.0 : -1.0;
                    localCenter.x += signX * 0.43 * (uNacelleCS.x - 1.0);
                    localCenter.y += 0.43 * uNacelleCS.y;
                }
                scale *= (1.0 + uBass * 0.16 + uBeat * 0.20 + clamp(uWarpGlow, 0.0, 2.0) * 0.55);
            } else if (aMeta.y > 1.5) {
                scale *= (1.0 + uBeat * 0.10);
            }
            vec3 worldCenter = (uModel * vec4(localCenter, 1.0)).xyz;
            vec3 pos = worldCenter + (uCamRight * aCorner.x + uCamUp * aCorner.y) * scale;
            vCorner = aCorner;
            vType = aMeta.y;
            gl_Position = uViewProj * vec4(pos, 1.0);
        }
    """

    const val BEACON_FRAGMENT_SHADER = """#version 300 es
        precision highp float;

        in vec2 vCorner;
        in float vType;

        out vec4 fragColor;

        uniform float uPhase;
        uniform float uSinPhase15;
        uniform float uBass, uBeat;
        uniform float uWarpGlow;
        uniform vec3 uPalette[4];

        void main() {
            float d = length(vCorner);
            float pin = exp(-d * d * 24.0) * (1.0 - smoothstep(0.82, 1.0, d));
            float glow = exp(-d * 4.0) * (1.0 - smoothstep(0.80, 1.0, d));

            float blinkNav = 0.52 + 0.48 * pow(max(sin(uPhase * 2.8), 0.0), 4.0);
            float whiteStrobe = pow(max(sin(uPhase * 4.2 + 0.6), 0.0), 18.0) * (1.15 + uBeat * 0.60);

            vec3 tint;
            float amp;
            if (vType < 0.5) {
                tint = vec3(1.0, 0.14, 0.14);
                amp = blinkNav;
            } else if (vType < 1.5) {
                tint = vec3(0.14, 1.0, 0.42);
                amp = blinkNav;
            } else if (vType < 2.5) {
                tint = vec3(0.95, 0.98, 1.0);
                amp = whiteStrobe;
            } else {
                vec3 enginePlasmaCol = mix(uPalette[1], vec3(0.32, 0.80, 1.0), 0.48 + 0.14 * uSinPhase15);
                tint = mix(enginePlasmaCol, vec3(1.0, 0.98, 1.0), 0.62);
                amp = 0.98 + uBass * 0.48 + uBeat * 0.65 + clamp(uWarpGlow, 0.0, 2.0) * 1.15;
            }

            vec3 col = tint * (pin * 1.65 + glow * 0.45) * amp;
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

    // 8. Liquid Magma (v4 baseline)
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

            vec2 p = uv * 2.05;
            p.x += sin(uv.y * 2.6 + t * 0.9) * 0.45 + cos(uv.y * 1.5 - t * 0.5) * 0.24;
            p.y += cos(uv.x * 2.4 - t * 0.8) * 0.40 + sin(uv.x * 1.8 + t * 0.6) * 0.22;

            float waveA = sin(p.x * 2.1 + sin(p.y * 1.9 + t * 0.7) * 1.25);
            float waveB = cos(p.y * 2.2 - cos(p.x * 1.7 - t * 0.6) * 1.15);
            float field = (waveA + waveB) * 0.5;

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

    // 10. Neon Traffic (v4 baseline)
    private const val NEON_TRAFFIC_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uFlowTime;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];

        // ------------------------------------------------------------------
        // Deterministic hashes
        // ------------------------------------------------------------------
        float hash12(vec2 p) {
            vec3 p3 = fract(vec3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }

        vec2 hash22(vec2 p) {
            vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.xx + p3.yz) * p3.zy);
        }

        // ------------------------------------------------------------------
        // Spacious city layout constants (wider avenues, fewer/cleaner blocks)
        // ------------------------------------------------------------------
        const float CELL_SIZE = 7.6;    // larger city blocks so roads & traffic breathe
        const float ROAD_HALF = 1.45;   // wide 2.9-unit boulevards (4 distinct lanes)
        const float WALK_HALF = 1.72;   // crisp sidewalk kerb edge

        // Analytic ray-AABB intersection
        vec2 intersectBox(vec3 ro, vec3 rdInv, vec3 bMin, vec3 bMax, out vec3 nNear) {
            vec3 t0 = (bMin - ro) * rdInv;
            vec3 t1 = (bMax - ro) * rdInv;
            vec3 tSmall = min(t0, t1);
            vec3 tBig   = max(t0, t1);

            float tNear = max(max(tSmall.x, tSmall.y), tSmall.z);
            float tFar  = min(min(tBig.x, tBig.y), tBig.z);

            nNear = vec3(0.0);
            if (tNear == tSmall.x)      nNear.x = (rdInv.x < 0.0) ? 1.0 : -1.0;
            else if (tNear == tSmall.y) nNear.y = (rdInv.y < 0.0) ? 1.0 : -1.0;
            else                        nNear.z = (rdInv.z < 0.0) ? 1.0 : -1.0;

            return vec2(tNear, tFar);
        }

        // Procedural facade windows + neon architectural trim
        vec3 shadeBuilding(vec3 pos, vec3 normal, vec2 cellId, float bHeight, float bHalfX, float bHalfZ, float rnd1, float rnd2) {
            vec3 baseColor = mix(vec3(0.022, 0.028, 0.048), uPalette[0] * 0.16, 0.42);
            vec2 center = (cellId + 0.5) * CELL_SIZE;

            if (normal.y > 0.5) {
                vec2 localXZ = pos.xz - center;
                vec2 edgeDist = abs(localXZ) / max(vec2(bHalfX, bHalfZ), vec2(0.1));
                float rim = smoothstep(0.86, 0.98, max(edgeDist.x, edgeDist.y));
                vec3 roofCol = baseColor * 1.15;

                // Subtle rooftop HVAC boxes
                vec2 acUv = fract(localXZ * 1.25);
                float acBox = step(0.18, acUv.x) * step(acUv.x, 0.45) * step(0.22, acUv.y) * step(acUv.y, 0.55);
                roofCol += vec3(0.018, 0.022, 0.032) * acBox;

                vec3 trimColor = mix(uPalette[1], uPalette[2], rnd2);
                if (rnd1 > 0.25) {
                    roofCol += trimColor * rim * (0.55 + uBeat * 0.45);
                }

                // Helipad on taller hero towers
                if (bHeight > 4.0 && rnd1 > 0.58) {
                    float d = length(localXZ);
                    float ring = exp(-abs(d - 0.55) * 28.0);
                    float hBar1 = exp(-abs(abs(localXZ.x) - 0.18) * 34.0) * step(abs(localXZ.y), 0.24);
                    float hBar2 = exp(-abs(localXZ.y) * 34.0) * step(abs(localXZ.x), 0.18);
                    roofCol += mix(vec3(1.0, 0.92, 0.65), uPalette[3], 0.35) * (ring + max(hBar1, hBar2)) * 0.95;
                }

                // Aviation beacon
                if (bHeight > 3.2 && rnd2 > 0.4) {
                    float blink = smoothstep(0.35, 0.95, sin(uFlowTime * 3.0 + rnd1 * 18.0));
                    vec2 corner = vec2(sign(rnd1 - 0.5) * bHalfX * 0.72, sign(rnd2 - 0.5) * bHalfZ * 0.72);
                    float bd = length(localXZ - corner);
                    roofCol += vec3(1.0, 0.14, 0.20) * exp(-bd * 16.0) * blink * 2.1;
                }
                return roofCol;
            }

            // Facade window grid
            float horiz = (abs(normal.x) > 0.5) ? pos.z : pos.x;
            float u = horiz * 3.8;
            float v = pos.y * 3.6;
            vec2 wId = floor(vec2(u, v));
            vec2 wUv = fract(vec2(u, v));

            float wx = smoothstep(0.14, 0.24, wUv.x) * (1.0 - smoothstep(0.76, 0.86, wUv.x));
            float wy = smoothstep(0.18, 0.30, wUv.y) * (1.0 - smoothstep(0.74, 0.86, wUv.y));
            float winMask = wx * wy;

            float winRnd = hash12(wId + cellId * 17.3);
            float rowBand = hash12(vec2(wId.y, cellId.x * 7.1 + cellId.y * 13.7));
            float lit = step(0.56 - 0.16 * rowBand, winRnd);

            float normY = clamp(pos.y / max(bHeight, 0.1), 0.0, 1.0);
            float eqBand = step(normY, 0.18 + uBass * 0.42 + uMid * 0.22) * step(0.68, rnd1);
            vec3 warmWin = vec3(1.0, 0.86, 0.62);
            vec3 coolWin = mix(uPalette[1], uPalette[2], winRnd);
            vec3 winCol = mix(coolWin, warmWin, step(0.58, hash12(wId + 3.1)));

            if (eqBand > 0.5) {
                winCol = mix(winCol, uPalette[3], 0.55 + uBeat * 0.45);
            }

            float ao = mix(0.45, 1.0, smoothstep(0.0, 0.9, pos.y));
            float streetSpill = exp(-pos.y * 1.2) * (0.30 + uBass * 0.18);

            float topBand = exp(-abs(pos.y - (bHeight - 0.18)) * 16.0);
            float midBand = exp(-abs(pos.y - bHeight * 0.52) * 22.0) * step(0.45, rnd2);
            vec3 neonTrim = mix(uPalette[2], uPalette[3], rnd1) * (topBand * 1.2 + midBand * 0.55) * (0.72 + uBeat * 0.65);

            float sideShade = (abs(normal.x) > 0.5) ? 0.92 : 0.72;

            vec3 col = baseColor * ao * sideShade;
            col += winCol * winMask * lit * (0.58 + 0.35 * hash12(wId * 2.3 + cellId)) * ao;
            col += mix(uPalette[1], vec3(0.9, 0.85, 1.0), 0.35) * streetSpill * 0.48;
            col += neonTrim;
            return col;
        }

        // Detailed vehicles: dark car body, roof/cabin, dual headlights, dual taillights,
        // ground light cones, and audio-reactive shifting/speed-up on the beat.
        vec3 evalLaneTraffic(float along, float across, float laneId, float dir, float speedBoost) {
            float laneRnd = hash12(vec2(laneId, 9.7));
            bool isSlowLane = laneRnd < 0.28;

            // Smooth audio-reactive speed surge: cars visibly accelerate on bass/mid hits
            float baseSpeed = isSlowLane
                ? (0.28 + laneRnd * 0.42 + uBass * 0.55)
                : (1.55 + laneRnd * 2.15) * speedBoost;

            // Spacing scale along the road
            float spacing = 2.65;
            float carCoord = (along - uFlowTime * dir * baseSpeed) / spacing + laneId * 3.7;
            float cell = floor(carCoord);
            float localAlong = (fract(carCoord) - 0.5) * spacing; // world units relative to car center
            float carRnd = hash12(vec2(laneId * 11.3, cell));

            if (carRnd < 0.38) return vec3(0.0);

            // Cars can subtly change lane position (shift) in sync with uBeat / uMid
            float shiftPhase = sin(uFlowTime * 1.15 + carRnd * 18.0 + uMid * 2.4);
            float beatShift = step(0.62, fract(carRnd * 7.3)) * shiftPhase * (0.04 + uBeat * 0.14);
            float y = across + beatShift;

            // Vehicle half-dimensions in world units
            float halfLen = 0.38 + fract(carRnd * 3.1) * 0.14;
            float halfWid = 0.155;

            // Orientation: nose points in travel direction `dir`
            float x = localAlong * dir;

            // Crisp rounded-box SDF for car chassis
            vec2 q = abs(vec2(x, y)) - vec2(halfLen, halfWid);
            float bodyDist = length(max(q, vec2(0.0))) + min(max(q.x, q.y), 0.0) - 0.04;
            float bodyMask = 1.0 - smoothstep(-0.015, 0.02, bodyDist);

            // Windshield / cabin silhouette (slightly inset, shifted toward rear)
            vec2 qc = abs(vec2(x + 0.04, y)) - vec2(halfLen * 0.52, halfWid * 0.72);
            float cabinDist = length(max(qc, vec2(0.0))) + min(max(qc.x, qc.y), 0.0) - 0.025;
            float cabinMask = 1.0 - smoothstep(-0.015, 0.02, cabinDist);

            // Car paint color (sleek dark metallic shades with subtle palette tint)
            vec3 paintCol = mix(vec3(0.045, 0.052, 0.075), uPalette[int(mod(carRnd * 4.0, 4.0))] * 0.32, 0.45);
            vec3 roofSpec = mix(vec3(0.16, 0.19, 0.28), uPalette[1] * 0.5, 0.35);

            vec3 outCol = vec3(0.0);
            if (bodyMask > 0.01) {
                // Darken ground under/around body slightly and draw crisp shell + cabin highlight
                outCol += paintCol * bodyMask;
                outCol += roofSpec * cabinMask * 0.65;
            }

            // Dual headlights (front edges) + twin forward light beams on wet asphalt
            float headX = halfLen + 0.01;
            float lightY = halfWid * 0.66;
            float hlL = exp(-length(vec2(x - headX, y - lightY)) * 18.0);
            float hlR = exp(-length(vec2(x - headX, y + lightY)) * 18.0);
            float beamForward = smoothstep(-0.05, 0.05, x - halfLen) * exp(-(x - halfLen) * (1.75 - uBass * 0.45));
            float beamSpread = exp(-abs(y) * (8.5 / (1.0 + max(x - halfLen, 0.0) * 1.4)));
            vec3 headCol = mix(vec3(1.0, 0.96, 0.86), uPalette[1], 0.28);
            outCol += headCol * ((hlL + hlR) * 1.9 + beamForward * beamSpread * 0.65);

            // Dual taillights (rear edges) + subtle hyperlapse trail when moving fast
            float tailX = -halfLen - 0.01;
            float tlL = exp(-length(vec2(x - tailX, y - lightY)) * 18.0);
            float tlR = exp(-length(vec2(x - tailX, y + lightY)) * 18.0);
            bool isStopped = (carRnd > 0.78) && isSlowLane;
            float trailFactor = isStopped ? 0.08 : (0.55 + uBass * 0.65 + uBeat * 0.55);
            float trailLen = isStopped ? 0.12 : (0.75 + uBass * 0.45 + uBeat * 0.35);
            float trailMask = smoothstep(0.05, -0.08, x + halfLen) * exp(-abs(x + halfLen) / trailLen);
            float trailY = exp(-abs(abs(y) - lightY) * 26.0);
            vec3 tailCol = mix(vec3(1.0, 0.12, 0.20), uPalette[2], 0.32);

            if (isStopped) {
                tailCol *= (1.1 + 0.35 * sin(uFlowTime * 5.0 + carRnd * 20.0));
            } else if (uBeat > 0.18 && fract(carRnd * 4.7) > 0.55) {
                tailCol = mix(tailCol, uPalette[3], uBeat * 0.55);
            }

            outCol += tailCol * ((tlL + tlR) * 1.85 + trailMask * trailY * trailFactor * 1.45);
            return outCol;
        }

        // Ground plane: wide wet-asphalt boulevards, crisp lane markings, crosswalks, detailed traffic
        vec3 shadeGround(vec3 pos) {
            vec2 cell = floor(pos.xz / CELL_SIZE);
            vec2 local = pos.xz - (cell + 0.5) * CELL_SIZE;

            float ax = abs(local.x);
            float az = abs(local.y);
            float halfCell = CELL_SIZE * 0.5;

            bool onRoadX = (halfCell - az) < ROAD_HALF;
            bool onRoadZ = (halfCell - ax) < ROAD_HALF;
            bool onRoad = onRoadX || onRoadZ;

            float speedBoost = 0.85 + uBass * 0.55 + uMid * 0.35;

            if (onRoad) {
                vec3 roadCol = vec3(0.020, 0.023, 0.036);
                float grain = hash12(floor(pos.xz * 14.0));
                roadCol += vec3(0.010, 0.012, 0.020) * grain;

                // Boulevard running along X axis
                if (onRoadX && !onRoadZ) {
                    float dEdge = halfCell - az; // 0 at yellow centerline, ROAD_HALF at kerb
                    float side = sign(local.y);
                    float dash = step(0.45, fract(pos.x * 1.15));
                    float centerLine = exp(-dEdge * 42.0);
                    float laneLine = exp(-abs(dEdge - ROAD_HALF * 0.5) * 44.0) * dash;

                    roadCol += mix(vec3(0.95, 0.78, 0.30), uPalette[3], 0.30) * centerLine * 0.32;
                    roadCol += vec3(0.70, 0.76, 0.88) * laneLine * 0.22;

                    // Zebra crosswalk near intersections
                    float crossZone = smoothstep(WALK_HALF + 0.45, WALK_HALF + 0.08, halfCell - ax);
                    float zebra = step(0.5, fract(dEdge * 3.8));
                    roadCol += vec3(0.78, 0.82, 0.92) * crossZone * zebra * 0.24;

                    // 2 distinct lanes per side (4 lanes total)
                    float laneId = cell.y * 4.0 + (side > 0.0 ? 1.0 : 0.0);
                    roadCol += evalLaneTraffic(pos.x, dEdge - ROAD_HALF * 0.26, laneId, 1.0, speedBoost);
                    roadCol += evalLaneTraffic(pos.x, dEdge - ROAD_HALF * 0.74, laneId + 2.0, -1.0, speedBoost);
                }
                // Boulevard running along Z axis
                else if (onRoadZ && !onRoadX) {
                    float dEdge = halfCell - ax;
                    float side = sign(local.x);
                    float dash = step(0.45, fract(pos.z * 1.15));
                    float centerLine = exp(-dEdge * 42.0);
                    float laneLine = exp(-abs(dEdge - ROAD_HALF * 0.5) * 44.0) * dash;

                    roadCol += mix(vec3(0.95, 0.78, 0.30), uPalette[3], 0.30) * centerLine * 0.32;
                    roadCol += vec3(0.70, 0.76, 0.88) * laneLine * 0.22;

                    float crossZone = smoothstep(WALK_HALF + 0.45, WALK_HALF + 0.08, halfCell - az);
                    float zebra = step(0.5, fract(dEdge * 3.8));
                    roadCol += vec3(0.78, 0.82, 0.92) * crossZone * zebra * 0.24;

                    float laneId = cell.x * 4.0 + 101.0 + (side > 0.0 ? 1.0 : 0.0);
                    roadCol += evalLaneTraffic(pos.z, dEdge - ROAD_HALF * 0.26, laneId, 1.0, speedBoost);
                    roadCol += evalLaneTraffic(pos.z, dEdge - ROAD_HALF * 0.74, laneId + 2.0, -1.0, speedBoost);
                }
                // Wide intersection box
                else {
                    float dx = halfCell - ax;
                    float dz = halfCell - az;
                    float cornerLamp = exp(-length(vec2(dx - ROAD_HALF, dz - ROAD_HALF)) * 2.8);
                    roadCol += mix(uPalette[1], vec3(1.0, 0.90, 0.70), 0.5) * cornerLamp * 0.26;
                    roadCol += evalLaneTraffic(pos.x, dz - ROAD_HALF * 0.28, cell.y * 4.0, 1.0, speedBoost) * 0.85;
                    roadCol += evalLaneTraffic(pos.z, dx - ROAD_HALF * 0.28, cell.x * 4.0 + 101.0, -1.0, speedBoost) * 0.85;
                }

                // Subtle wet neon shimmer
                float puddle = smoothstep(0.4, 0.85, hash12(floor(pos.xz * 2.0)));
                roadCol += mix(uPalette[1], uPalette[2], 0.5) * puddle * (0.035 + uBeat * 0.035);
                return roadCol;
            }

            // Wide plaza/sidewalk around buildings
            bool onWalk = (halfCell - ax) < WALK_HALF || (halfCell - az) < WALK_HALF;
            if (onWalk) {
                vec3 walkCol = vec3(0.052, 0.058, 0.082);
                float cDist = length(vec2(halfCell - ax - WALK_HALF * 0.85, halfCell - az - WALK_HALF * 0.85));
                walkCol += mix(vec3(1.0, 0.86, 0.62), uPalette[1], 0.35) * exp(-cDist * 2.8) * 0.40;
                return walkCol;
            }

            // Open city plaza ground between sparser buildings
            return vec3(0.032, 0.038, 0.054);
        }

        void main() {
            vec2 uv = (gl_FragCoord.xy - 0.5 * uResolution.xy) / uResolution.y;

            // Truly locked, rock-steady helicopter camera — zero shake, zero beat-zoom
            vec3 ro = vec3(3.8, 12.6, 17.8);
            vec3 target = vec3(3.8, 0.5, -2.5);
            vec3 forward = normalize(target - ro);
            vec3 right = normalize(cross(forward, vec3(0.0, 1.0, 0.0)));
            vec3 up = cross(right, forward);

            float fov = 1.46;
            vec3 rd = normalize(forward * fov + right * uv.x + up * uv.y);
            vec3 rdInv = 1.0 / max(abs(rd), vec3(1e-5)) * sign(rd);

            // Night sky gradient with twinkling stars
            float skyT = clamp(rd.y * 2.2 + 0.35, 0.0, 1.0);
            vec3 skyCol = mix(uPalette[0] * 0.35, vec3(0.012, 0.016, 0.038), skyT);
            skyCol += mix(uPalette[1], uPalette[2], 0.5) * exp(-abs(rd.y + 0.02) * 9.0) * 0.20;

            if (rd.y > 0.03) {
                vec2 starUv = floor(uv * 180.0);
                float sr = hash12(starUv);
                if (sr > 0.9965) {
                    float twinkle = 0.5 + 0.5 * sin(uFlowTime * 2.4 + sr * 90.0);
                    skyCol += vec3(0.95, 0.96, 1.0) * twinkle * 0.85;
                }
            }

            float tGround = (rd.y < -1e-4) ? (-ro.y / rd.y) : 1e5;
            if (tGround < 0.0) tGround = 1e5;

            float bestT = min(tGround, 110.0);
            vec3 hitColor = skyCol;
            bool hitAny = (tGround < 110.0);
            if (hitAny) {
                hitColor = shadeGround(ro + rd * tGround);
            }

            // Fast 2D DDA grid traversal with sparser building density (40% open plazas/boulevards)
            vec2 mapCell = floor(ro.xz / CELL_SIZE);
            vec2 stepDir = sign(rd.xz);
            vec2 tDelta = CELL_SIZE / max(abs(rd.xz), vec2(1e-4));
            vec2 nextBoundary = (mapCell + step(vec2(0.0), rd.xz)) * CELL_SIZE;
            vec2 tMax = (nextBoundary - ro.xz) / (rd.xz + sign(rd.xz + 1e-6) * 1e-6);
            if (abs(rd.x) < 1e-5) tMax.x = 1e9;
            if (abs(rd.z) < 1e-5) tMax.y = 1e9;

            for (int i = 0; i < 24; i++) {
                float cellEnterT = min(tMax.x, tMax.y);
                if (cellEnterT > bestT + CELL_SIZE * 1.5) break;

                vec2 rnd = hash22(mapCell);

                // Leave ~38% of blocks open as plazas/intersections so the road network clearly shines
                bool hasBuilding = rnd.x > 0.36;
                if (hasBuilding) {
                    float bHeight = 1.4 + pow((rnd.x - 0.36) / 0.64, 1.25) * 6.2;
                    float bHalfX = 1.05 + rnd.y * 0.45;
                    float bHalfZ = 1.05 + fract(rnd.x * 3.7) * 0.45;

                    vec2 center = (mapCell + 0.5) * CELL_SIZE;
                    vec3 bMin = vec3(center.x - bHalfX, 0.0, center.y - bHalfZ);
                    vec3 bMax = vec3(center.x + bHalfX, bHeight, center.y + bHalfZ);

                    vec3 nHit;
                    vec2 hit = intersectBox(ro, rdInv, bMin, bMax, nHit);
                    if (hit.x > 0.0 && hit.x < hit.y && hit.x < bestT) {
                        bestT = hit.x;
                        hitAny = true;
                        vec3 hitPos = ro + rd * hit.x;
                        hitColor = shadeBuilding(hitPos, nHit, mapCell, bHeight, bHalfX, bHalfZ, rnd.x, rnd.y);
                    }

                    // Optional upper setback spire on tall skyscrapers
                    if (bHeight > 4.2 && rnd.y > 0.40) {
                        float spireH = bHeight + 1.0 + rnd.x * 1.4;
                        float sHalfX = bHalfX * 0.58;
                        float sHalfZ = bHalfZ * 0.58;
                        vec3 sMin = vec3(center.x - sHalfX, bHeight, center.y - sHalfZ);
                        vec3 sMax = vec3(center.x + sHalfX, spireH, center.y + sHalfZ);
                        vec3 snHit;
                        vec2 sHit = intersectBox(ro, rdInv, sMin, sMax, snHit);
                        if (sHit.x > 0.0 && sHit.x < sHit.y && sHit.x < bestT) {
                            bestT = sHit.x;
                            hitAny = true;
                            vec3 hitPos = ro + rd * sHit.x;
                            hitColor = shadeBuilding(hitPos, snHit, mapCell + 0.5, spireH, sHalfX, sHalfZ, rnd.y, rnd.x);
                        }
                    }
                }

                if (tMax.x < tMax.y) {
                    tMax.x += tDelta.x;
                    mapCell.x += stepDir.x;
                } else {
                    tMax.y += tDelta.y;
                    mapCell.y += stepDir.y;
                }
            }

            // Atmospheric city haze & soft tone mapping
            float fog = 1.0 - exp(-bestT * 0.017);
            vec3 fogColor = mix(uPalette[0] * 0.40, uPalette[1] * 0.25, 0.35);
            vec3 col = hitAny ? mix(hitColor, fogColor, fog) : skyCol;

            float vig = 1.0 - smoothstep(0.58, 1.42, length(uv));
            col *= mix(0.72, 1.0, vig);
            col = col / (1.0 + col * 0.25);

            fragColor = vec4(col, 1.0);
        }
    """
}
