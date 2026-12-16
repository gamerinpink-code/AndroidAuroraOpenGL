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

            float halo = pow(clamp(1.0 - d, 0.0, 1.0), 2.5);
            float core = smoothstep(0.30 + uBeat * 0.10, 0.0, d);

            vec3 tint = mix(uPalette[1], uPalette[2], vColorMix);
            tint = mix(tint, uPalette[3], smoothstep(0.65, 1.0, vColorMix) * 0.65);
            vec3 finalCol = mix(tint, vec3(1.0, 0.98, 0.90), core * 0.75);

            float intensity = (halo * 0.85 + core * 1.40) * vAlpha;
            fragColor = vec4(finalCol * intensity, clamp(intensity, 0.0, 1.0));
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
        VisualPreset("Fireflies Meadow", FIREFLIES_BACKDROP_SHADER),
        VisualPreset("Stardust Warp", STARDUST_SHADER),
        VisualPreset("Neon Spectrum", SPECTRUM_BARS_SHADER),
        VisualPreset("Solar Halo", RADIAL_HALO_SHADER),
        VisualPreset("Cyber Grid Horizon", CYBER_GRID_SHADER),
        VisualPreset("Liquid Magma", LIQUID_MAGMA_SHADER),
        VisualPreset("Eclipse Flare", ECLIPSE_FLARE_SHADER)
    )

    // 1. Aurora Borealis (Total Rewrite — Sweeping 3D Perspective Borealis Sky Ribbons):
    // True northern lights arcs sweeping overhead in perspective with silky vertical curtain striation,
    // soft organic wave drift, and smooth bass/beat harmonic radiance (zero harsh cutoffs or jitter).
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

        // Pure trigonometric multi-harmonic wave (100% artifact-free, silky smooth)
        float ribbonWave(float x, float t) {
            return sin(x * 1.35 + t) * 0.50
                 + sin(x * 2.75 - t * 0.68 + 1.2) * 0.30
                 + cos(x * 4.60 + t * 0.42 + 2.5) * 0.20;
        }

        void main() {
            vec2 screenUv = gl_FragCoord.xy / uResolution.xy;
            float aspect = uResolution.x / uResolution.y;
            vec2 uv = vec2((screenUv.x - 0.5) * aspect, screenUv.y);

            // Deep starlit polar night sky
            vec3 col = uPalette[0] * (0.14 + (1.0 - screenUv.y) * 0.20);

            // Crisp background stars in the upper sky
            vec2 starGrid = floor(screenUv * vec2(115.0, 64.0));
            float starRnd = hash11(starGrid.x * 19.7 + starGrid.y * 83.1);
            if (starRnd > 0.985) {
                vec2 sf = fract(screenUv * vec2(115.0, 64.0)) - 0.5;
                float twinkle = 0.55 + 0.45 * sin(uPhase * 2.1 + starRnd * 50.0);
                col += vec3(0.82, 0.90, 1.0) * smoothstep(0.24, 0.0, length(sf)) * twinkle * 0.45 * smoothstep(0.18, 0.55, screenUv.y);
            }

            // 3 Sweeping perspective Borealis curtains arcing gracefully across the sky
            for (int i = 0; i < 3; i++) {
                float fi = float(i);
                float t = uPhase * (0.30 + fi * 0.09) + fi * 2.094;

                // Gentle perspective S-curve sweeping across the sky
                float arcOffset = (screenUv.x - 0.5) * (0.16 - fi * 0.05) + sin((screenUv.x - 0.5) * 2.8 + fi) * 0.07;
                float pathY = 0.30 + fi * 0.14 + arcOffset + ribbonWave(uv.x * (1.2 + fi * 0.25), t) * (0.11 + uMid * 0.03);

                float dy = screenUv.y - pathY;

                // Softly feathered bottom edge + tall upward vertical light veil (no hard step line!)
                float veilHeight = 0.26 + uBass * 0.15 + uBeat * 0.11;
                float softBottom = smoothstep(-0.045, 0.025, dy);
                float verticalFade = exp(-max(dy, 0.0) / veilHeight);
                float ribbonMask = softBottom * verticalFade;

                // Shimmering vertical curtain folds / magnetic rays
                float foldCoord = uv.x * (14.0 + fi * 5.0) + ribbonWave(uv.x * 2.2, t * 1.15) * 2.8 + t * 0.85;
                float shimmerA = 0.5 + 0.5 * sin(foldCoord * 3.14159);
                float shimmerB = 0.5 + 0.5 * sin(foldCoord * 7.3 - t * 1.6);
                float curtainRays = mix(0.35, 1.0, pow(shimmerA * 0.65 + shimmerB * 0.35, 1.4));

                // Luminous lower ribbon core that breathes cleanly with bass & beats
                float coreGlow = exp(-abs(dy) * (34.0 - uBeat * 9.0)) * (0.55 + uBass * 0.45 + uBeat * 0.65);

                // Vertical color transition: bright primary at base -> secondary/violet at upper tips
                float heightFrac = clamp(dy / (veilHeight * 1.25), 0.0, 1.0);
                vec3 baseTint = (i == 1) ? mix(uPalette[1], uPalette[2], 0.45) : uPalette[1];
                vec3 upperTint = mix(uPalette[2], uPalette[3], 0.60 + uHigh * 0.25);
                vec3 auroraCol = mix(baseTint, upperTint, smoothstep(0.0, 0.85, heightFrac));

                float brightness = (ribbonMask * curtainRays * (0.75 + uHigh * 0.45) + coreGlow)
                                 * (0.62 + uBass * 0.38 + uBeat * 0.42)
                                 * (0.85 - fi * 0.14);

                col += auroraCol * brightness;
            }

            // Subtle atmospheric horizon reflection
            col += uPalette[1] * pow(1.0 - screenUv.y, 3.0) * (0.04 + uBass * 0.08 + uBeat * 0.05);

            // Smooth filmic compression
            col = col / (1.0 + col * 0.30);
            fragColor = vec4(col, 1.0);
        }
    """

    // 2. 3D Rain & Splashes (Fixed perspective overlap so rain falls INTO the water surface):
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

        // Depth-aware rain layer: 'maxWaterDepth' lets foreground layers fall across the water surface
        // into the splash zones instead of getting clipped behind the horizon!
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
            float head = smoothstep(width, 0.0, length(f * vec2(1.0, 0.24)));
            float tail = smoothstep(width * 0.70, 0.0, abs(f.x)) * smoothstep(-streakLen, 0.1, f.y) * step(f.y, 0.1);

            float visible = step(densityThreshold - uMid * 0.10, dropRand);
            // Softly fade the drop right as it strikes its depth plane on the water
            float impactFade = smoothstep(bottomLimit, bottomLimit + 0.025, screenY);
            return tint * (head * 1.45 + tail * 0.80) * visible * impactFade;
        }

        vec3 waterRipplesAndSplashes(vec2 screenUv, float aspect, float waterLine, vec3 tintA, vec3 tintB) {
            vec3 outCol = vec3(0.0);
            float waterDepth = clamp((waterLine - screenUv.y) / waterLine, 0.0, 1.0);
            if (waterDepth <= 0.0) return outCol;

            vec2 p = vec2(screenUv.x * aspect * 11.0, (waterLine - screenUv.y) * 32.0);
            vec2 cell = floor(p);
            vec2 f = fract(p) - 0.5;

            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    vec2 neighbor = vec2(float(dx), float(dy));
                    vec2 id = cell + neighbor;
                    if (id.y < 0.0 || id.y > 6.0) continue;

                    float rnd = hash12(id + 23.7);
                    if (rnd > 0.50 - uBass * 0.16) {
                        float cycle = fract(uPhase * (1.10 + rnd * 1.15) + rnd * 9.0);
                        vec2 origin = neighbor + (vec2(rnd, fract(rnd * 19.1)) - 0.5) * 0.65 - f;
                        float dist = length(vec2(origin.x, origin.y * 2.8));

                        float radius = cycle * (0.52 + uBass * 0.28);
                        float fade = (1.0 - cycle) * (1.0 - cycle);
                        float ring1 = smoothstep(0.042, 0.0, abs(dist - radius)) * fade;
                        float ring2 = smoothstep(0.032, 0.0, abs(dist - radius * 0.55)) * fade * 0.65;

                        float splashT = clamp(cycle * 2.8, 0.0, 1.0);
                        float arcY = sin(splashT * 3.14159) * (0.30 + uBeat * 0.18);
                        float spreadX = splashT * 0.22;
                        float dropFade = (1.0 - splashT);
                        float crown = (
                            smoothstep(0.055, 0.0, length(origin - vec2(0.0, arcY))) +
                            smoothstep(0.045, 0.0, length(origin - vec2(-spreadX, arcY * 0.78))) +
                            smoothstep(0.045, 0.0, length(origin - vec2( spreadX, arcY * 0.78)))
                        ) * dropFade * 0.95;

                        vec3 rippleTint = mix(tintA, tintB, rnd);
                        outCol += rippleTint * ((ring1 + ring2) * 1.25 + crown);
                    }
                }
            }
            return outCol * smoothstep(0.0, 0.08, waterDepth);
        }

        void main() {
            vec2 screenUv = gl_FragCoord.xy / uResolution.xy;
            float aspect = uResolution.x / uResolution.y;
            vec2 uv = vec2(screenUv.x * aspect, screenUv.y);
            float wind = -0.09 - uMid * 0.12;
            float waterLine = 0.24;

            // Sky atmosphere
            vec3 col = uPalette[0] * (0.20 + uBeat * 0.12);

            if (screenUv.y < waterLine) {
                // Dark reflective water surface base + wave-distorted sky reflections
                float depthBelow = waterLine - screenUv.y;
                float waveDistortX = sin(screenUv.x * 38.0 + depthBelow * 95.0 + uPhase * 2.2) * (0.008 + uBass * 0.008)
                                   + cos(screenUv.x * 19.0 - depthBelow * 60.0 - uPhase * 1.6) * 0.005;
                float waveDistortY = sin(depthBelow * 160.0 - uPhase * 3.5) * 0.006;

                vec2 reflectedUv = vec2((screenUv.x + waveDistortX) * aspect, waterLine + depthBelow * 1.35 + waveDistortY);
                col = uPalette[0] * (0.14 + (1.0 - depthBelow / waterLine) * 0.12);

                // Reflected rain streaks shimmering inside the water
                col += rainLayer(reflectedUv, 1.0, 0.0, 0.0, 17.0, 2.05, wind * 0.8, 0.74, uPalette[2] * 0.26);
                col += rainLayer(reflectedUv, 1.0, 0.0, 0.0, 10.5, 2.95, wind * 1.0, 0.72, uPalette[1] * 0.34);

                float glint = smoothstep(0.88, 1.0, sin(screenUv.x * 24.0 + waveDistortX * 180.0 + uPhase * 1.8) * cos(depthBelow * 130.0 - uPhase * 2.6));
                col += mix(uPalette[2], uPalette[1], 0.5) * glint * (0.08 + uHigh * 0.14);

                // Expanding concentric raindrop ripples & splash crowns
                col += waterRipplesAndSplashes(screenUv, aspect, waterLine, uPalette[1], uPalette[2]) * (0.85 + uBass * 0.55 + uBeat * 0.40);

                float shoreLine = exp(-depthBelow * 140.0);
                col += mix(uPalette[2], vec3(1.0), 0.25) * shoreLine * (0.15 + uBeat * 0.15);
            } else {
                float horizonMist = exp(-(screenUv.y - waterLine) * 28.0);
                col += mix(uPalette[2], uPalette[1], 0.4) * horizonMist * (0.10 + uBass * 0.14);
            }

            // Falling 3D parallax rain layers rendered OVER the water plane with depth-matched landing points
            // Distant drops hit near the far shore (maxDepthFrac = 0.12), closest drops fall all the way to the foreground (0.95)!
            col += rainLayer(uv, screenUv.y, waterLine, 0.12, 26.0, 1.35, wind * 0.6, 0.76, uPalette[3] * 0.35);
            col += rainLayer(uv, screenUv.y, waterLine, 0.38, 17.0, 2.05, wind * 0.8, 0.74, uPalette[2] * 0.62);
            col += rainLayer(uv, screenUv.y, waterLine, 0.68, 10.5, 2.95, wind * 1.0, 0.72, uPalette[1] * 0.92);
            col += rainLayer(uv, screenUv.y, waterLine, 0.96,  6.2, 4.05, wind * 1.2, 0.78, mix(uPalette[1], vec3(1.0), 0.35) * (1.0 + uBeat * 0.45));

            fragColor = vec4(col, 1.0);
        }
    """

    // 3. Oscilloscope Beam (Razor-sharp filament & needles + silky trigonometric nebula smoke with zero grid lines):
    private const val OSCILLOSCOPE_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];
        uniform sampler2D uWaveform;
        uniform sampler2D uFft;

        float hash11(float p) {
            p = fract(p * 0.1031);
            p *= p + 33.33;
            return fract(p * (p + p));
        }

        // Pure continuous trigonometric curl-like mist (completely free of grid cells or solid lines!)
        float silkySmoke(vec2 p, float t) {
            vec2 q = p;
            q.x += sin(p.y * 2.1 + t * 0.7) * 0.45 + cos(p.y * 3.7 - t * 0.5) * 0.25;
            q.y += cos(p.x * 1.9 - t * 0.6) * 0.40 + sin(p.x * 3.3 + t * 0.8) * 0.22;

            float w1 = sin(q.x * 2.3 + t * 0.55) * cos(q.y * 2.1 - t * 0.45);
            float w2 = sin((q.x + q.y) * 3.4 - t * 0.75) * 0.5;
            float w3 = cos((q.x - q.y) * 4.8 + t * 0.65) * 0.25;
            return clamp(0.5 + 0.45 * (w1 + w2 + w3), 0.0, 1.0);
        }

        void main() {
            vec2 uv = gl_FragCoord.xy / uResolution.xy;
            float aspect = uResolution.x / uResolution.y;
            vec2 p = vec2((uv.x - 0.5) * aspect, uv.y);

            // 1. Pitch-black OLED background with silky, blended diagonal smoke wisps
            vec3 col = vec3(0.0);
            float tSmoke = uPhase * 0.28;
            vec2 smokeUv = vec2(p.x - uv.y * 0.45, uv.y * 1.35);
            float s1 = silkySmoke(smokeUv * 1.35, tSmoke);
            float s2 = silkySmoke(smokeUv * 2.15 + vec2(1.7, -0.9), -tSmoke * 0.85);
            float smokeDensity = pow(s1 * s2, 1.55) * smoothstep(0.08, 0.42, uv.y) * smoothstep(1.0, 0.28, uv.y);

            float palShift = 0.5 + 0.5 * sin(uPhase * 0.22 + s1 * 3.14159);
            vec3 smokeTint = mix(uPalette[3], uPalette[2], palShift);
            col += smokeTint * smokeDensity * (0.28 + uBass * 0.22 + uBeat * 0.14);

            // 2. Crisp, razor-sharp incandescent oscilloscope filament
            float horizonY = 0.35;
            float edgeFade = smoothstep(0.0, 0.08, uv.x) * smoothstep(1.0, 0.92, uv.x);
            float flankBoost = 0.65 + 1.40 * pow(abs(uv.x - 0.5) * 2.0, 1.7);

            float pcm = texture(uWaveform, vec2(uv.x, 0.5)).r - 0.5;
            float symX = abs(uv.x - 0.5) * 1.9;
            float fftMag = texture(uFft, vec2(clamp(symX, 0.01, 0.96), 0.5)).r;

            // Crisp vertical oscilloscope needles rising off the beam
            float fineWave = texture(uWaveform, vec2(fract(uv.x * 3.0 + uPhase * 0.04), 0.5)).r - 0.5;
            float spikeJitter = hash11(floor(uv.x * 380.0) + floor(uPhase * 24.0) * 0.13);
            float spikeHeight = (abs(pcm) * 0.26 + fftMag * 0.21 + abs(fineWave) * 0.13)
                              * flankBoost * (0.55 + spikeJitter * 0.90) * (0.65 + uBass * 0.50 + uBeat * 0.35);

            float beamY = horizonY + pcm * 0.080 * edgeFade;
            float dy = uv.y - beamY;

            // Tight, sharp core line + controlled tight halo (less blurry!)
            float coreBeam = smoothstep(0.0065 + uBeat * 0.002, 0.0008, abs(dy)) * edgeFade;
            float tightGlow = exp(-abs(dy) * (46.0 - uBass * 10.0)) * edgeFade;

            float inSpike = step(0.0, dy) * smoothstep(spikeHeight + 0.008, 0.0, dy);
            float needleMod = smoothstep(0.25, 0.95, 0.5 + 0.5 * sin(uv.x * 280.0 + pcm * 18.0 + uPhase * 3.0));
            float upwardSpikes = inSpike * needleMod * smoothstep(0.0, 0.04, uv.x) * smoothstep(1.0, 0.96, uv.x);

            // 2 crisp perspective wave reflections beneath the main filament
            float fgFloor = 0.0;
            if (uv.y < horizonY + 0.01) {
                for (int layer = 0; layer < 2; layer++) {
                    float fl = float(layer);
                    float tLayer = (fl + 0.65) / 2.2;
                    float rowY = horizonY - pow(tLayer, 1.35) * 0.22;
                    float wSample = texture(uWaveform, vec2(fract(uv.x * (1.15 + fl * 0.2) + fl * 0.23), 0.5)).r - 0.5;
                    float strandY = rowY + wSample * 0.028 * (0.5 + uBass * 0.55) * edgeFade;
                    float strandDist = abs(uv.y - strandY);
                    fgFloor += exp(-strandDist * (175.0 - fl * 25.0)) * (0.68 - fl * 0.25) * edgeFade;
                }
            }

            vec3 outerGlowCol = mix(uPalette[1], uPalette[2], clamp(abs(uv.x - 0.5) * 1.8 + palShift * 0.35, 0.0, 1.0));
            vec3 hotCoreCol = mix(uPalette[1], vec3(1.0, 0.97, 0.90), 0.85);

            col += outerGlowCol * (tightGlow * (0.85 + uBeat * 0.35) + upwardSpikes * (0.82 + uHigh * 0.45));
            col += mix(uPalette[2], uPalette[1], 0.55) * fgFloor * (0.52 + uBass * 0.40);
            col += hotCoreCol * coreBeam * (1.65 + uBeat * 0.50);

            col = col / (1.0 + col * 0.24);
            fragColor = vec4(col, 1.0);
        }
    """

    // 4. Fireflies Meadow Backdrop (Clean nocturnal meadow + subtle fairy sparkles, no weird center bloom):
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

            // Deep nocturnal meadow mist along bottom horizon
            float horizonGlow = smoothstep(0.42, 0.0, screenUv.y);
            vec3 col = uPalette[0] * (0.10 + horizonGlow * 0.24)
                     + uPalette[3] * horizonGlow * (0.03 + uBass * 0.06 + uBeat * 0.05);

            // Delicate drifting fairy-dust sparkles across the meadow
            vec2 dustUv = vec2(screenUv.x * (uResolution.x / uResolution.y) * 14.0, screenUv.y * 14.0 - uPhase * 0.42);
            vec2 dustId = floor(dustUv);
            vec2 dustF = fract(dustUv) - 0.5;
            float rnd = hash12(dustId);
            if (rnd > 0.78) {
                vec2 offset = vec2(sin(uPhase * 1.4 + rnd * 20.0), cos(uPhase * 1.1 + rnd * 14.0)) * 0.28;
                float d = length(dustF - offset);
                float sparklePulse = pow(0.5 + 0.5 * sin(uPhase * 3.0 + rnd * 40.0), 3.0);
                float star = smoothstep(0.085, 0.0, d) * sparklePulse * (0.22 + uBeat * 0.75 + uHigh * 0.45);
                col += mix(uPalette[2], uPalette[1], fract(rnd * 7.3)) * star;
            }

            fragColor = vec4(col, 1.0);
        }
    """

    // 5. Stardust Warp (Pinpoint hyperspace stars + rotating Starfleet-inspired saucer/nacelle silhouette in center):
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

        float sdSegment(vec2 p, vec2 a, vec2 b) {
            vec2 pa = p - a, ba = b - a;
            float h = clamp(dot(pa, ba) / dot(ba, ba), 0.0, 1.0);
            return length(pa - ba * h);
        }

        float sdBox(vec2 p, vec2 b) {
            vec2 d = abs(p) - b;
            return length(max(d, 0.0)) + min(max(d.x, d.y), 0.0);
        }

        void main() {
            vec2 uv = (gl_FragCoord.xy - 0.5 * uResolution.xy) / uResolution.y;
            float r = length(uv);
            vec2 radialDir = (r > 0.0001) ? (uv / r) : vec2(0.0, 1.0);
            vec2 tangentDir = vec2(-radialDir.y, radialDir.x);

            vec3 col = uPalette[0] * 0.22 + uPalette[3] * exp(-r * 3.5) * (0.05 + uBass * 0.08);

            // 5 depth layers of sharp pinpoint stars elongating into hyperspace streaks
            for (int layer = 0; layer < 5; layer++) {
                float fl = float(layer);
                float depth = fract(fl * 0.20 + uPhase * 0.28);
                float scale = mix(24.0, 1.6, depth);
                float fade = smoothstep(0.0, 0.22, depth) * smoothstep(1.0, 0.82, depth);

                vec2 gridUv = uv * scale + fl * 17.3;
                vec2 id = floor(gridUv);
                vec2 gv = fract(gridUv) - 0.5;
                float rnd = hash21(id);

                if (rnd > 0.72) {
                    vec2 offset = vec2(rnd - 0.5, fract(rnd * 31.7) - 0.5) * 0.68;
                    vec2 delta = gv - offset;

                    float alongRay = dot(delta, radialDir);
                    float perpRay  = dot(delta, tangentDir);

                    float streakLen = 0.018 + depth * (0.045 + uBass * 0.14 + uBeat * 0.16) * r * 2.2;
                    float coreWidth = mix(0.012, 0.024, depth);

                    float dStreak = length(vec2(max(abs(alongRay) - streakLen, 0.0), perpRay));
                    float pinpoint = smoothstep(coreWidth, 0.0, dStreak) * fade;
                    float hotCenter = smoothstep(coreWidth * 0.42, 0.0, dStreak) * fade;

                    vec3 tint = (rnd > 0.90) ? uPalette[1] : ((rnd > 0.80) ? uPalette[2] : uPalette[3]);
                    vec3 starCol = mix(tint, vec3(1.0), hotCenter * 0.75);
                    col += starCol * pinpoint * (1.15 + uHigh * 0.65 + uBeat * 0.45);
                }
            }

            // Star Trek-inspired Starship (Saucer + Engineering Neck + Twin Warp Nacelles) rotating in center!
            // uPhase already scales smoothly with track tempo/energy
            float shipAngle = uPhase * 0.72;
            float cs = cos(shipAngle);
            float sn = sin(shipAngle);
            vec2 sp = vec2(uv.x * cs - uv.y * sn, uv.x * sn + uv.y * cs);
            // Subtle beat zoom pulse
            sp /= (1.0 + uBass * 0.08 + uBeat * 0.06);

            // Mirror X for symmetrical hull & twin nacelles
            vec2 symP = vec2(abs(sp.x), sp.y);

            // 1. Primary Saucer Section (forward at +Y)
            float dSaucer = length((sp - vec2(0.0, 0.055)) * vec2(1.0, 1.08)) - 0.078;
            // 2. Engineering Hull / Neck (aft along -Y)
            float dNeck = sdBox(sp - vec2(0.0, -0.045), vec2(0.015, 0.055)) - 0.004;
            // 3. Pylons connecting engineering hull to twin nacelles
            float dPylon = sdSegment(symP, vec2(0.012, -0.058), vec2(0.064, -0.036)) - 0.0045;
            // 4. Twin Warp Nacelles
            float dNacelle = sdBox(symP - vec2(0.066, -0.062), vec2(0.0075, 0.052)) - 0.004;

            float shipDist = min(min(dSaucer, dNeck), min(dPylon, dNacelle));

            // Hull metallic body & neon rim outline that shifts color to the beat
            float hullFill = smoothstep(0.003, -0.002, shipDist);
            float hullRim  = smoothstep(0.0045, 0.0, abs(shipDist));
            float outerAura = exp(-max(shipDist, 0.0) * 34.0);

            vec3 beatHullCol = mix(uPalette[2], uPalette[1], clamp(uBeat * 0.85 + uBass * 0.35, 0.0, 1.0));
            vec3 nacelleGlowCol = mix(uPalette[1], uPalette[3], 0.5 + 0.5 * sin(uPhase * 2.0));

            // Warp nacelle plasma strips + forward Bussard collector tips + bridge dome
            float nacelleStrip = smoothstep(0.0045, 0.0, sdBox(symP - vec2(0.066, -0.064), vec2(0.0028, 0.040)));
            float bussardTip   = smoothstep(0.011, 0.0, length(symP - vec2(0.066, -0.010)));
            float bridgeDome   = smoothstep(0.018, 0.0, length(sp - vec2(0.0, 0.055)));
            float deflectorDish = smoothstep(0.012, 0.0, length(sp - vec2(0.0, -0.015)));

            // Darken stars cleanly behind the ship hull silhouette
            col *= (1.0 - hullFill * 0.88);
            col += beatHullCol * outerAura * (0.35 + uBeat * 0.55);
            col += mix(vec3(0.10, 0.13, 0.18), beatHullCol, 0.25) * hullFill;
            col += mix(beatHullCol, vec3(1.0), 0.45) * hullRim * (1.15 + uBeat * 0.65);
            col += nacelleGlowCol * nacelleStrip * (1.45 + uHigh * 0.8 + uBeat * 0.6);
            col += uPalette[1] * (bussardTip * 1.4 + bridgeDome * (0.9 + uBeat * 0.7) + deflectorDish * (1.1 + uBass * 0.7));

            fragColor = vec4(col, 1.0);
        }
    """

    // 6. Neon Spectrum (Thinner bars, boosted neon glow, capped max height so >2.0x gain never clips):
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

            // Symmetrical distance from horizontal center (0.0 at center -> 1.0 at left/right edges)
            float symX = abs(uv.x - 0.5) * 2.0;

            float halfBars = 42.0; // More bars = sleeker, thinner individual columns
            float barId = floor(symX * halfBars);
            float barLocal = fract(symX * halfBars);

            float binCoord = clamp((barId + 0.5) / halfBars, 0.01, 0.94);
            float rawMag = texture(uFft, vec2(binCoord * 0.88, 0.5)).r;

            // Soft knee compression so high gain (>2.0x) stays punchy without slamming into the top/bottom edges
            float mag = rawMag / (1.0 + rawMag * 0.48);
            float centerWeight = 1.05 - binCoord * 0.22;
            float barHeight = min(0.035 + mag * centerWeight * (0.64 + uBeat * 0.08), 0.74);

            float distCenterY = abs(uv.y - 0.5);
            // Thinner bar width (0.28..0.72 instead of 0.16..0.84) with wider spacing for crisp glow
            float barMask = smoothstep(0.24, 0.30, barLocal) * smoothstep(0.76, 0.70, barLocal);
            float inBar = barMask * step(distCenterY, barHeight * 0.5);

            // Boosted vertical & horizontal neon bloom around each slender bar
            float horizGlow = exp(-abs(barLocal - 0.5) * 5.2);
            float vertGlow  = exp(-max(distCenterY - barHeight * 0.5, 0.0) * 19.0);
            float glow = horizGlow * vertGlow;

            vec3 barCol = mix(uPalette[1], uPalette[2], smoothstep(0.0, 0.65, binCoord));
            barCol = mix(barCol, uPalette[3], smoothstep(0.55, 1.0, binCoord));
            barCol = mix(barCol, vec3(1.0), smoothstep(0.55, 0.90, mag) * 0.38);

            col += barCol * (inBar * 1.30 + glow * (0.82 + uBeat * 0.52));

            // Crisp glowing center axis line
            float centerLine = exp(-distCenterY * 170.0);
            col += mix(uPalette[1], uPalette[2], binCoord) * centerLine * (0.32 + uBeat * 0.38);

            col = col / (1.0 + col * 0.22);
            fragColor = vec4(col, 1.0);
        }
    """

    // 7. Solar Halo (True Solar Corona Halo: blazing eclipse ring, sweeping solar prominences, and radial corona rays):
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
            float normAngle = abs(angle) / 3.14159265;

            vec3 col = uPalette[0] * 0.16;

            // Smoothly filtered FFT contour around the solar limb (no harsh spikes!)
            float f1 = texture(uFft, vec2(clamp(normAngle * 0.85, 0.02, 0.90), 0.5)).r;
            float f2 = texture(uFft, vec2(clamp(normAngle * 0.85 + 0.04, 0.02, 0.90), 0.5)).r;
            float f3 = texture(uFft, vec2(clamp(max(normAngle * 0.85 - 0.04, 0.02), 0.02, 0.90), 0.5)).r;
            float smoothFreq = (f1 * 0.5 + f2 * 0.25 + f3 * 0.25);

            // Flowing solar prominence waves around the corona circumference
            float prominence = sin(angle * 3.0 + uPhase * 0.9) * 0.018
                             + cos(angle * 5.0 - uPhase * 1.3) * 0.012
                             + smoothFreq * (0.075 + uMid * 0.055);

            float haloRadius = 0.22 + uBass * 0.055 + uBeat * 0.032 + prominence;
            float distToRing = abs(r - haloRadius);

            // Blazing incandescent solar ring + wide atmospheric corona bloom
            float whiteCore = smoothstep(0.011 + uBeat * 0.004, 0.0, distToRing);
            float innerHalo = exp(-distToRing * (22.0 - uBass * 6.0));
            float outerCorona = exp(-max(r - haloRadius, 0.0) * (6.2 - uBass * 1.8)) * step(haloRadius * 0.85, r);

            // Soft rotating solar corona light rays
            float rayPattern = 0.55 + 0.45 * sin(angle * 16.0 + uPhase * 0.8) * cos(angle * 9.0 - uPhase * 0.5);
            float coronaRays = outerCorona * rayPattern * (0.55 + uHigh * 0.65 + uBeat * 0.35);

            // Warm inner solar disk glow inside the halo
            float innerDisk = smoothstep(haloRadius, 0.0, r) * (0.28 + uBass * 0.25 + uBeat * 0.25);

            vec3 haloCol = mix(uPalette[1], uPalette[2], clamp(smoothFreq * 1.2 + 0.5 * sin(angle + uPhase * 0.4), 0.0, 1.0));
            col += uPalette[3] * innerDisk;
            col += mix(haloCol, uPalette[3], 0.45) * (outerCorona * 0.65 + coronaRays * 0.70);
            col += haloCol * innerHalo * (1.15 + uBeat * 0.45);
            col += mix(haloCol, vec3(1.0, 0.97, 0.90), 0.78) * whiteCore * (1.55 + uBeat * 0.50);

            col = col / (1.0 + col * 0.25);
            fragColor = vec4(col, 1.0);
        }
    """

    // 8. Cyber Grid Horizon (Restored original v2.4.1 FFT peaks with thicker, bolder ridge lines!):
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
                float sun = smoothstep(sunRadius + 0.008, sunRadius - 0.005, sunDist);
                float scanline = step(0.22 - uMid * 0.12, fract(sunUv.y * 26.0 - uPhase * 0.35));
                vec3 sunCol = mix(uPalette[2], uPalette[1], clamp(sunUv.y * 2.8 + 0.5, 0.0, 1.0));
                col += sunCol * sun * scanline * (1.15 + uBeat * 0.45);

                float shockR = sunRadius + 0.03 + uBeat * 0.14;
                float shockRing = smoothstep(0.012, 0.0, abs(sunDist - shockR)) * uBeat;
                col += uPalette[1] * shockRing * 1.4;
                col += uPalette[3] * exp(-sunDist * (5.5 - uBass * 2.0)) * (0.45 + uBeat * 0.45);

                // Original FFT mountain peaks with thicker, bolder ridge stroke & glow!
                float mountainH = horizon + 0.015 + fftMag * (0.28 + uBass * 0.14);
                if (uv.y < mountainH) {
                    float distFromRidge = mountainH - uv.y;
                    float thickRidge = smoothstep(0.022, 0.0, distFromRidge);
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

    // 9. Liquid Magma (Rewritten using pure multi-octave trigonometric domain warping — zero grid cells or straight lines!):
    private const val LIQUID_MAGMA_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];

        // Organic fluid lava potential using rotated trigonometric waves (completely free of grid artifacts!)
        float magmaPotential(vec2 p, float t) {
            vec2 q = p;
            q += 0.35 * vec2(sin(p.y * 2.1 + t * 0.55), cos(p.x * 2.3 - t * 0.48));
            q += 0.18 * vec2(cos((p.x + p.y) * 3.4 - t * 0.72), sin((p.x - p.y) * 3.1 + t * 0.65));

            float v = 0.0;
            float amp = 0.52;
            mat2 rot = mat2(0.80, -0.60, 0.60, 0.80);
            for (int i = 0; i < 4; i++) {
                v += amp * sin(q.x * 2.4 + t * 0.4) * cos(q.y * 2.4 - t * 0.35);
                q = rot * q * 1.72 + vec2(1.3, -1.9);
                amp *= 0.52;
            }
            return v;
        }

        void main() {
            vec2 uv = (gl_FragCoord.xy - 0.5 * uResolution.xy) / uResolution.y;
            float t = uPhase * 0.42;

            float field = magmaPotential(uv * 2.4, t);
            float detail = magmaPotential(uv * 4.8 + vec2(2.1, -1.4), -t * 1.2);

            // Narrow, glowing molten veins where field crosses zero + broad convective lava pools
            float veinMask = 1.0 - smoothstep(0.0, 0.24 + uBass * 0.12 + uBeat * 0.08, abs(field + detail * 0.22));
            float poolHeat = clamp(0.5 + field * 1.25 + detail * 0.35, 0.0, 1.0);

            float heat = clamp(veinMask * 0.82 + pow(poolHeat, 2.2) * 0.58, 0.0, 1.4);
            heat *= (0.76 + uBass * 0.48 + uBeat * 0.55);

            // Dark cooled volcanic crust
            vec3 crustCol = uPalette[0] * (0.14 + poolHeat * 0.14);

            // Deep ember -> glowing molten lava -> white-hot beat core
            vec3 emberCol  = uPalette[3];
            vec3 moltenCol = mix(uPalette[1], uPalette[2], clamp(poolHeat * 0.9 + uMid * 0.25, 0.0, 1.0));
            vec3 whiteHot  = mix(moltenCol, vec3(1.0, 0.96, 0.84), 0.80);

            vec3 col = mix(crustCol, emberCol, smoothstep(0.14, 0.42, heat));
            col = mix(col, moltenCol, smoothstep(0.38, 0.78, heat));
            col = mix(col, whiteHot, smoothstep(0.76, 1.22, heat) * (0.65 + uBeat * 0.55));

            // Shimmering hot plasma embers along active fissures
            float spark = smoothstep(0.84, 0.98, veinMask * (0.5 + 0.5 * sin(uv.x * 35.0 + uv.y * 29.0 + uPhase * 4.0)));
            col += moltenCol * spark * (0.25 + uHigh * 0.65 + uBeat * 0.45);

            col = col / (1.0 + col * 0.22);
            fragColor = vec4(col, 1.0);
        }
    """

    // 10. Eclipse Flare (Same awesome look with sleeker, thinner radial EQ bars!):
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
            float c = cos(rot);
            float s = sin(rot);
            vec2 rUv = vec2(uv.x * c - uv.y * s, uv.x * s + uv.y * c);
            float angle = atan(rUv.y, rUv.x);
            float normAngle = (angle + 3.14159265) / 6.2831853;

            // 84 sleeker, thinner radial EQ towers around the eclipse
            float numBars = 84.0;
            float barIndex = floor(normAngle * numBars);
            float barLocal = fract(normAngle * numBars);
            float symBin = abs(fract((barIndex / numBars) * 2.0) - 0.5) * 1.75 + 0.03;
            float fftVal = texture(uFft, vec2(clamp(symBin, 0.02, 0.92), 0.5)).r;

            float coreRadius = 0.145 + uBass * 0.032 + uBeat * 0.018;
            float barHeight = 0.025 + fftVal * (0.24 + uBass * 0.10 + uBeat * 0.06);
            float outerRadius = coreRadius + barHeight;

            // Thinner radial bar width (0.24..0.76) with clean gaps between towers
            float sideGap = smoothstep(0.18, 0.28, barLocal) * smoothstep(0.82, 0.72, barLocal);
            float radialFill = step(coreRadius - 0.005, r) * step(r, outerRadius) * sideGap;

            float edgeSide = smoothstep(0.30, 0.18, barLocal) + smoothstep(0.70, 0.82, barLocal);
            float edgeTip = smoothstep(0.010, 0.0, abs(r - outerRadius)) * sideGap;
            float wireframe = clamp((edgeSide * step(coreRadius, r) * step(r, outerRadius) + edgeTip), 0.0, 1.0);

            float streakBin = texture(uFft, vec2(clamp(symBin, 0.02, 0.92), 0.5)).r;
            float rayFade = exp(-max(r - coreRadius, 0.0) * (7.5 - uBass * 2.5)) * step(coreRadius * 0.92, r);
            float rayStreaks = rayFade * (0.22 + streakBin * 0.85) * (0.65 + 0.35 * sin(normAngle * numBars * 6.28318));

            float splitMask = smoothstep(-0.35, 0.35, sin(angle + 0.55));
            vec3 sideACol = mix(uPalette[1], uPalette[3], clamp((r - coreRadius) * 3.8, 0.0, 1.0));
            vec3 sideBCol = mix(uPalette[2], vec3(0.75, 0.92, 1.0), 0.35);
            vec3 barCol = mix(sideACol, sideBCol, splitMask);

            float fillWeight = mix(0.95, 0.32, splitMask);
            float wireWeight = mix(0.45, 1.25, splitMask);

            vec3 col = vec3(0.0);

            float horizStreak = exp(-abs(uv.y) * (22.0 - uBass * 7.0)) * exp(-abs(uv.x) * 2.4);
            col += mix(uPalette[1], uPalette[2], smoothstep(-0.4, 0.4, uv.x)) * horizStreak * (0.22 + uBass * 0.35 + uBeat * 0.25);

            col += barCol * rayStreaks * (0.75 + uBeat * 0.45);
            col += barCol * (radialFill * fillWeight + wireframe * wireWeight) * (1.05 + uHigh * 0.35);

            float rimDist = abs(r - coreRadius);
            float innerCorona = exp(-rimDist * (48.0 - uBeat * 14.0));
            float whiteHotRim = smoothstep(0.014 + uBeat * 0.006, 0.0, rimDist);
            col += barCol * innerCorona * (1.35 + uBass * 0.6);
            col += vec3(1.0, 0.97, 0.92) * whiteHotRim * (1.1 + uBeat * 0.5);

            float centerMask = smoothstep(coreRadius - 0.008, coreRadius + 0.004, r);
            col *= centerMask;

            col = col / (1.0 + col * 0.25);
            fragColor = vec4(col, 1.0);
        }
    """
}
