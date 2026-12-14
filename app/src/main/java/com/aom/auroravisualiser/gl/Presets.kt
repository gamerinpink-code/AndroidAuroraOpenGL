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

            // Soft outer bioluminescent aura + bright incandescent core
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

    // 1. Aurora Borealis (Rebuilt from scratch):
    // Silky, continuous phase-driven ribbons (zero per-frame FFT positional jitter)
    // with rich beat-reactive curtain luminance, vertical shimmer rays, and horizon glow.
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

        float smoothNoise1D(float x) {
            float i = floor(x);
            float f = fract(x);
            float u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0); // quintic C2 smooth interpolation
            return mix(hash11(i), hash11(i + 1.0), u);
        }

        void main() {
            vec2 uv = gl_FragCoord.xy / uResolution.xy;
            // Deep midnight sky gradient with gentle bass horizon illumination
            vec3 col = uPalette[0] * (0.18 + (1.0 - uv.y) * 0.24)
                     + uPalette[1] * pow(1.0 - uv.y, 2.2) * (0.04 + uBass * 0.10 + uBeat * 0.06);

            // Subtle twinkling stars in upper sky
            vec2 starCell = floor(uv * vec2(110.0, 62.0));
            float starRnd = hash11(starCell.x * 17.3 + starCell.y * 89.1);
            if (starRnd > 0.986) {
                vec2 starF = fract(uv * vec2(110.0, 62.0)) - 0.5;
                float twinkle = 0.5 + 0.5 * sin(uPhase * 1.8 + starRnd * 50.0);
                col += vec3(0.80, 0.88, 1.0) * smoothstep(0.25, 0.0, length(starF)) * twinkle * 0.42 * smoothstep(0.25, 0.65, uv.y);
            }

            // 3 silky, flowing Borealis ribbon curtains driven by smooth continuous waves
            for (int i = 0; i < 3; i++) {
                float fi = float(i);
                float flow = uPhase * (0.26 + fi * 0.08) + fi * 2.1;

                // Purely smooth C2-continuous curtain fold path (no jittery audio displacement)
                float waveA = sin(uv.x * (2.2 + fi * 0.65) + flow) * 0.095;
                float waveB = sin(uv.x * (4.7 - fi * 0.4) - flow * 0.72 + fi * 1.3) * 0.042;
                float waveC = (smoothNoise1D(uv.x * 3.8 + flow * 0.45 + fi * 11.0) - 0.5) * 0.065;

                float curtainBaseY = 0.26 + fi * 0.14 + waveA + waveB + waveC;
                float dy = uv.y - curtainBaseY;

                // Curtain height & brightness breathe smoothly with bass and pulse cleanly on beats
                float curtainHeight = 0.22 + uBass * 0.14 + uBeat * 0.12;
                float lowerFade = smoothstep(-0.018, 0.012, dy);
                float upperFade = exp(-max(dy, 0.0) / curtainHeight) * step(-0.02, dy);

                // Silky vertical magnetic rays drifting along the curtain
                float ray1 = smoothNoise1D(uv.x * (34.0 + fi * 12.0) + flow * 1.4);
                float ray2 = smoothNoise1D(uv.x * (82.0 + fi * 19.0) - flow * 1.9);
                float rays = mix(0.45, 1.0, ray1 * 0.65 + ray2 * 0.35);

                // Luminous lower edge ribbon that lights up crisply on beat detection
                float lowerRim = exp(-abs(dy) * (85.0 - uBeat * 24.0)) * (0.55 + uBeat * 0.85 + uBass * 0.30);

                float energy = (0.58 + uBass * 0.42 + uBeat * 0.55 + uMid * 0.20);
                float curtainAlpha = (lowerFade * upperFade * rays * (0.75 + uHigh * 0.45) + lowerRim) * energy;

                vec3 primaryCol = (i == 0) ? uPalette[1] : ((i == 1) ? uPalette[2] : mix(uPalette[1], uPalette[3], 0.5));
                vec3 upperCol   = mix(uPalette[2], uPalette[3], 0.65);
                vec3 ribbonCol  = mix(primaryCol, upperCol, clamp(dy / (curtainHeight * 1.15), 0.0, 1.0));

                col += ribbonCol * curtainAlpha * (0.72 - fi * 0.12);
            }

            // Soft filmic tone-mapping so overlapping curtains stay smooth and saturated
            col = col / (1.0 + col * 0.28);
            fragColor = vec4(col, 1.0);
        }
    """

    // 2. 3D Rain & Splashes:
    // Lighter, cleaner raindrop density (~55% sparser) + realistic dark water surface
    // in the lower 24% reflecting the rain/sky with wave distortion and expanding ripple rings.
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

        vec3 rainLayer(vec2 uv, float scale, float speed, float slant, float densityThreshold, vec3 tint) {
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

            // Higher threshold = cleaner, sparser rainfall without overcrowding the screen
            float visible = step(densityThreshold - uMid * 0.10, dropRand);
            return tint * (head * 1.45 + tail * 0.80) * visible;
        }

        vec3 waterRipplesAndSplashes(vec2 screenUv, float aspect, float waterLine, vec3 tintA, vec3 tintB) {
            vec3 outCol = vec3(0.0);
            float waterDepth = clamp((waterLine - screenUv.y) / waterLine, 0.0, 1.0);
            if (waterDepth <= 0.0) return outCol;

            // Perspective grid foreshortened across the water surface
            vec2 p = vec2(screenUv.x * aspect * 11.0, (waterLine - screenUv.y) * 32.0);
            vec2 cell = floor(p);
            vec2 f = fract(p) - 0.5;

            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    vec2 neighbor = vec2(float(dx), float(dy));
                    vec2 id = cell + neighbor;
                    if (id.y < 0.0 || id.y > 6.0) continue;

                    float rnd = hash12(id + 23.7);
                    if (rnd > 0.52 - uBass * 0.16) {
                        float cycle = fract(uPhase * (1.10 + rnd * 1.15) + rnd * 9.0);
                        vec2 origin = neighbor + (vec2(rnd, fract(rnd * 19.1)) - 0.5) * 0.65 - f;
                        // Elliptical perspective flattening for water ripples
                        float dist = length(vec2(origin.x, origin.y * 2.8));

                        float radius = cycle * (0.52 + uBass * 0.28);
                        float fade = (1.0 - cycle) * (1.0 - cycle);
                        float ring1 = smoothstep(0.042, 0.0, abs(dist - radius)) * fade;
                        float ring2 = smoothstep(0.032, 0.0, abs(dist - radius * 0.55)) * fade * 0.65;

                        // Subtle upward splash crown right at impact (first 35% of cycle)
                        float splashT = clamp(cycle * 2.8, 0.0, 1.0);
                        float arcY = sin(splashT * 3.14159) * (0.28 + uBeat * 0.18);
                        float spreadX = splashT * 0.22;
                        float dropFade = (1.0 - splashT);
                        float crown = (
                            smoothstep(0.055, 0.0, length(origin - vec2(0.0, arcY))) +
                            smoothstep(0.045, 0.0, length(origin - vec2(-spreadX, arcY * 0.78))) +
                            smoothstep(0.045, 0.0, length(origin - vec2( spreadX, arcY * 0.78)))
                        ) * dropFade * 0.9;

                        vec3 rippleTint = mix(tintA, tintB, rnd);
                        outCol += rippleTint * ((ring1 + ring2) * 1.25 + crown);
                    }
                }
            }
            return outCol * smoothstep(0.0, 0.12, waterDepth);
        }

        void main() {
            vec2 screenUv = gl_FragCoord.xy / uResolution.xy;
            float aspect = uResolution.x / uResolution.y;
            vec2 uv = vec2(screenUv.x * aspect, screenUv.y);
            float wind = -0.09 - uMid * 0.12;
            float waterLine = 0.23;

            // Sky / upper atmosphere
            vec3 skyCol = uPalette[0] * (0.22 + uBeat * 0.14);
            skyCol += rainLayer(uv, 26.0, 1.35, wind * 0.6, 0.76, uPalette[3] * 0.35);
            skyCol += rainLayer(uv, 17.0, 2.05, wind * 0.8, 0.74, uPalette[2] * 0.62);
            skyCol += rainLayer(uv, 10.5, 2.95, wind * 1.0, 0.72, uPalette[1] * 0.92);
            skyCol += rainLayer(uv,  6.2, 4.05, wind * 1.2, 0.78, mix(uPalette[1], vec3(1.0), 0.35) * (1.0 + uBeat * 0.45));

            if (screenUv.y >= waterLine) {
                // Subtle horizon mist right above the waterline
                float horizonMist = exp(-(screenUv.y - waterLine) * 28.0);
                vec3 col = skyCol + mix(uPalette[2], uPalette[1], 0.4) * horizonMist * (0.10 + uBass * 0.14);
                fragColor = vec4(col, 1.0);
            } else {
                // Realistic water surface: mirrored & wave-distorted reflection of the rainy sky + Fresnel darkening
                float depthBelow = waterLine - screenUv.y;
                float waveDistortX = sin(screenUv.x * 38.0 + depthBelow * 95.0 + uPhase * 2.2) * (0.008 + uBass * 0.008)
                                   + cos(screenUv.x * 19.0 - depthBelow * 60.0 - uPhase * 1.6) * 0.005;
                float waveDistortY = sin(depthBelow * 160.0 - uPhase * 3.5) * 0.006;

                vec2 reflectedUv = vec2((screenUv.x + waveDistortX) * aspect, waterLine + depthBelow * 1.35 + waveDistortY);
                vec3 waterCol = uPalette[0] * (0.14 + (1.0 - depthBelow / waterLine) * 0.12);

                // Reflected rain streaks shimmering in the dark water
                waterCol += rainLayer(reflectedUv, 17.0, 2.05, wind * 0.8, 0.74, uPalette[2] * 0.28);
                waterCol += rainLayer(reflectedUv, 10.5, 2.95, wind * 1.0, 0.72, uPalette[1] * 0.38);

                // Subtle horizontal water specular glints
                float glint = smoothstep(0.88, 1.0, sin(screenUv.x * 24.0 + waveDistortX * 180.0 + uPhase * 1.8) * cos(depthBelow * 130.0 - uPhase * 2.6));
                waterCol += mix(uPalette[2], uPalette[1], 0.5) * glint * (0.08 + uHigh * 0.14);

                // Expanding concentric raindrop ripples & splash crowns
                waterCol += waterRipplesAndSplashes(screenUv, aspect, waterLine, uPalette[1], uPalette[2]) * (0.85 + uBass * 0.55 + uBeat * 0.40);

                // Crisp waterline highlight
                float shoreLine = exp(-depthBelow * 140.0);
                waterCol += mix(uPalette[2], vec3(1.0), 0.25) * shoreLine * (0.18 + uBeat * 0.18);

                fragColor = vec4(waterCol, 1.0);
            }
        }
    """

    // 3. Oscilloscope Beam (Fast 60fps, silky smooth smoke, 2 subtle foreground wave echoes):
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

        // Smooth quintic 2D value noise (zero grid/blockiness)
        float hash21(vec2 p) {
            p = fract(p * vec2(127.1, 311.7));
            p += dot(p, p + 34.23);
            return fract(p.x * p.y);
        }

        float smoothNoise2D(vec2 p) {
            vec2 i = floor(p);
            vec2 f = fract(p);
            vec2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
            return mix(
                mix(hash21(i + vec2(0.0, 0.0)), hash21(i + vec2(1.0, 0.0)), u.x),
                mix(hash21(i + vec2(0.0, 1.0)), hash21(i + vec2(1.0, 1.0)), u.x),
                u.y
            );
        }

        void main() {
            vec2 uv = gl_FragCoord.xy / uResolution.xy;
            float aspect = uResolution.x / uResolution.y;
            vec2 p = vec2((uv.x - 0.5) * aspect, uv.y);

            // 1. Pitch-black OLED background with silky, fast 2-pass domain-warped smoke wisps
            vec3 col = vec3(0.0);
            float tSmoke = uPhase * 0.15;
            vec2 smokeUv = vec2(p.x - uv.y * 0.45, uv.y * 1.1);
            float warp = smoothNoise2D(smokeUv * 1.8 + vec2(tSmoke, -tSmoke * 0.7));
            float wisp = smoothNoise2D(smokeUv * 2.9 + vec2(warp * 1.4 - tSmoke * 0.5, warp * 1.1 - tSmoke * 0.9));
            float smokeDensity = smoothstep(0.32, 0.86, wisp) * smoothstep(0.06, 0.42, uv.y) * smoothstep(1.0, 0.32, uv.y);

            float palShift = 0.5 + 0.5 * sin(uPhase * 0.22 + warp * 3.14159);
            vec3 smokeTint = mix(uPalette[3], uPalette[2], palShift);
            col += smokeTint * smokeDensity * (0.16 + uBass * 0.12 + uBeat * 0.08);

            // 2. Horizon filament baseline
            float horizonY = 0.35;
            float edgeFade = smoothstep(0.0, 0.08, uv.x) * smoothstep(1.0, 0.92, uv.x);
            float flankBoost = 0.65 + 1.40 * pow(abs(uv.x - 0.5) * 2.0, 1.7);

            float pcm = texture(uWaveform, vec2(uv.x, 0.5)).r - 0.5;
            float symX = abs(uv.x - 0.5) * 1.9;
            float fftMag = texture(uFft, vec2(clamp(symX, 0.01, 0.96), 0.5)).r;

            // Fine vertical flame/oscilloscope needles rising off the filament
            float fineWave = texture(uWaveform, vec2(fract(uv.x * 3.0 + uPhase * 0.04), 0.5)).r - 0.5;
            float spikeJitter = hash11(floor(uv.x * 340.0) + floor(uPhase * 22.0) * 0.13);
            float spikeHeight = (abs(pcm) * 0.26 + fftMag * 0.21 + abs(fineWave) * 0.13)
                              * flankBoost * (0.55 + spikeJitter * 0.90) * (0.65 + uBass * 0.50 + uBeat * 0.35);

            float microJitter = (smoothNoise2D(vec2(uv.x * 36.0, uPhase * 4.0)) - 0.5) * (0.010 + uMid * 0.014);
            float beamY = horizonY + pcm * 0.075 * edgeFade + microJitter;
            float dy = uv.y - beamY;

            // Thick glowing core + white-hot inner filament
            float coreBeam = smoothstep(0.013 + uBeat * 0.004, 0.001, abs(dy)) * edgeFade;
            float innerBloom = exp(-abs(dy) * (24.0 - uBass * 7.0)) * edgeFade;

            float inSpike = step(0.0, dy) * smoothstep(spikeHeight + 0.015, 0.0, dy);
            float needleMod = 0.45 + 0.55 * sin(uv.x * 240.0 + pcm * 16.0 + uPhase * 2.8);
            float upwardSpikes = inSpike * needleMod * smoothstep(0.0, 0.04, uv.x) * smoothstep(1.0, 0.96, uv.x);

            // 3. Only 2 clean, subtle perspective reflection ripples underneath the beam (fast & uncluttered)
            float fgFloor = 0.0;
            if (uv.y < horizonY + 0.01) {
                for (int layer = 0; layer < 2; layer++) {
                    float fl = float(layer);
                    float tLayer = (fl + 0.65) / 2.2;
                    float rowY = horizonY - pow(tLayer, 1.35) * 0.22;
                    float wSample = texture(uWaveform, vec2(fract(uv.x * (1.15 + fl * 0.2) + fl * 0.23), 0.5)).r - 0.5;
                    float strandY = rowY + wSample * 0.028 * (0.5 + uBass * 0.55) * edgeFade;
                    float strandDist = abs(uv.y - strandY);
                    fgFloor += exp(-strandDist * (135.0 - fl * 25.0)) * (0.65 - fl * 0.25) * edgeFade;
                }
            }

            vec3 outerGlowCol = mix(uPalette[1], uPalette[2], clamp(abs(uv.x - 0.5) * 1.8 + palShift * 0.35, 0.0, 1.0));
            vec3 hotCoreCol = mix(uPalette[1], vec3(1.0, 0.96, 0.86), 0.82);

            col += outerGlowCol * (innerBloom * (0.85 + uBeat * 0.35) + upwardSpikes * (0.72 + uHigh * 0.45));
            col += mix(uPalette[2], uPalette[1], 0.55) * fgFloor * (0.50 + uBass * 0.40);
            col += hotCoreCol * coreBeam * (1.45 + uBeat * 0.45);

            col = col / (1.0 + col * 0.28);
            fragColor = vec4(col, 1.0);
        }
    """

    // 4. Fireflies Meadow Backdrop:
    // Renders pitch-black nocturnal meadow + expanding magical bioluminescent beat rings & rising fairy sparkles
    private const val FIREFLIES_BACKDROP_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform float uPulseRing;
        uniform vec3 uPalette[4];

        float hash12(vec2 p) {
            vec3 p3 = fract(vec3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }

        void main() {
            vec2 screenUv = gl_FragCoord.xy / uResolution.xy;
            vec2 centered = (gl_FragCoord.xy - 0.5 * uResolution.xy) / uResolution.y;

            // Deep nocturnal meadow mist along bottom horizon
            float horizonGlow = smoothstep(0.42, 0.0, screenUv.y);
            vec3 col = uPalette[0] * (0.10 + horizonGlow * 0.24)
                     + uPalette[3] * horizonGlow * (0.03 + uBass * 0.05 + uBeat * 0.05);

            // Magical expanding ethereal beat pulse ring & soft harmonic echo
            if (uPulseRing > 0.001) {
                float r = length(centered);
                float ringRadius = uPulseRing * 0.78;
                float fade = smoothstep(1.25, 0.0, uPulseRing) * smoothstep(0.0, 0.06, uPulseRing);

                float mainWave = exp(-abs(r - ringRadius) * 34.0) * fade;
                float innerWave = exp(-abs(r - ringRadius * 0.68) * 48.0) * fade * 0.55;

                // Delicate angular shimmer along the magical shockwave
                float angle = atan(centered.y, centered.x);
                float shimmer = 0.65 + 0.35 * sin(angle * 12.0 + uPhase * 3.0);

                vec3 waveCol = mix(uPalette[1], uPalette[2], 0.5 + 0.5 * sin(angle * 2.0 + uPhase));
                col += waveCol * (mainWave + innerWave) * shimmer * 0.55;
            }

            // Rising fairy-dust micro-sparkles across the meadow that twinkle on beats & highs
            vec2 dustUv = vec2(screenUv.x * (uResolution.x / uResolution.y) * 14.0, screenUv.y * 14.0 - uPhase * 0.45);
            vec2 dustId = floor(dustUv);
            vec2 dustF = fract(dustUv) - 0.5;
            float rnd = hash12(dustId);
            if (rnd > 0.76) {
                vec2 offset = vec2(sin(uPhase * 1.4 + rnd * 20.0), cos(uPhase * 1.1 + rnd * 14.0)) * 0.28;
                float d = length(dustF - offset);
                float sparklePulse = pow(0.5 + 0.5 * sin(uPhase * 3.2 + rnd * 40.0), 3.0);
                float star = smoothstep(0.09, 0.0, d) * sparklePulse * (0.25 + uBeat * 0.85 + uHigh * 0.45);
                col += mix(uPalette[2], uPalette[1], fract(rnd * 7.3)) * star;
            }

            fragColor = vec4(col, 1.0);
        }
    """

    // 5. Stardust Warp (Crisp pinpoint stars + radial hyperspace light-streaks on beats):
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
            float r = length(uv);
            vec2 radialDir = (r > 0.0001) ? (uv / r) : vec2(0.0, 1.0);
            vec2 tangentDir = vec2(-radialDir.y, radialDir.x);

            // Subtle deep-space nebula glow in the center
            vec3 col = uPalette[0] * 0.22 + uPalette[3] * exp(-r * 3.5) * (0.05 + uBass * 0.08);

            // 5 depth layers of sharp pinpoint stars that elongate into hyperspace streaks on bass/beats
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

                    // Project star offset onto radial & tangential axes to draw crisp streaks instead of blobs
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

            fragColor = vec4(col, 1.0);
        }
    """

    // 6. Neon Spectrum (Centered Symmetrical EQ — bass in the middle, fanning outward cleanly):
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
            vec3 col = uPalette[0] * 0.25;

            // Symmetrical distance from horizontal center (0.0 at center -> 1.0 at left/right edges)
            float symX = abs(uv.x - 0.5) * 2.0;

            float halfBars = 36.0; // 72 total symmetrical bars across the screen
            float barId = floor(symX * halfBars);
            float barLocal = fract(symX * halfBars);

            // Map center bars to low/sub-bass bins and outer bars to mids/highs
            float binCoord = clamp((barId + 0.5) / halfBars, 0.01, 0.94);
            float mag = texture(uFft, vec2(binCoord * 0.88, 0.5)).r;

            // Slight center boost so the middle bass core punches hard
            float centerWeight = 1.18 - binCoord * 0.28;
            float barHeight = 0.04 + mag * centerWeight * (0.76 + uBeat * 0.12);

            float distCenterY = abs(uv.y - 0.5);
            float barMask = step(0.16, barLocal) * step(barLocal, 0.84);
            float inBar = barMask * step(distCenterY, barHeight * 0.5);
            float glow = exp(-max(distCenterY - barHeight * 0.5, 0.0) * 30.0) * step(0.10, barLocal) * step(barLocal, 0.90);

            // Gradient radiates from palette[1] in the center to palette[2] and palette[3] at the wings
            vec3 barCol = mix(uPalette[1], uPalette[2], smoothstep(0.0, 0.65, binCoord));
            barCol = mix(barCol, uPalette[3], smoothstep(0.55, 1.0, binCoord));
            barCol = mix(barCol, vec3(1.0), smoothstep(0.65, 0.98, mag) * 0.35);

            col += barCol * (inBar * 1.25 + glow * (0.50 + uBeat * 0.38));

            // Crisp glowing center axis line
            float centerLine = exp(-distCenterY * 180.0);
            col += mix(uPalette[1], uPalette[2], binCoord) * centerLine * (0.28 + uBeat * 0.35);

            fragColor = vec4(col, 1.0);
        }
    """

    // 7. Solar Halo (Smooth Concentric Acoustic Ripples radiating from a glowing solar orb):
    private const val RADIAL_HALO_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];

        void main() {
            vec2 uv = (gl_FragCoord.xy - 0.5 * uResolution.xy) / uResolution.y;
            float r = length(uv);
            float angle = atan(uv.y, uv.x);

            vec3 col = uPalette[0] * 0.22;

            // Luminous pulsing solar core
            float coreRadius = 0.13 + uBass * 0.045 + uBeat * 0.025;
            float orbCore = smoothstep(coreRadius + 0.02, 0.0, r);
            float orbAura = exp(-max(r - coreRadius, 0.0) * (12.0 - uBass * 4.0));
            col += mix(uPalette[1], vec3(1.0, 0.96, 0.88), 0.55) * orbCore * (1.1 + uBeat * 0.45);
            col += uPalette[3] * orbAura * (0.45 + uBass * 0.45);

            // Smooth expanding acoustic water-like ripples (no spiky FFT distortion)
            float waveSpeed = uPhase * 1.65;
            float rippleField = sin(r * 34.0 - waveSpeed) * 0.65
                              + sin(r * 19.0 - waveSpeed * 0.7 + sin(angle * 3.0 + uPhase * 0.5) * 0.45) * 0.35;

            float ringEnvelope = smoothstep(coreRadius * 0.85, coreRadius + 0.06, r) * exp(-r * (2.6 - uBass * 0.7));
            float smoothRings = pow(clamp(0.5 + 0.5 * rippleField, 0.0, 1.0), 4.0) * ringEnvelope;

            // Fine harmonic shimmer ring driven by mid/high frequencies
            float harmonicRingR = coreRadius + 0.10 + uMid * 0.14;
            float harmonicRing = exp(-abs(r - harmonicRingR) * 42.0) * (0.45 + uHigh * 0.75 + uBeat * 0.45);

            vec3 rippleCol = mix(uPalette[1], uPalette[2], clamp(r * 2.1, 0.0, 1.0));
            col += rippleCol * smoothRings * (1.15 + uBass * 0.85 + uBeat * 0.65);
            col += mix(uPalette[2], uPalette[3], 0.4) * harmonicRing;

            col = col / (1.0 + col * 0.25);
            fragColor = vec4(col, 1.0);
        }
    """

    // 8. Cyber Grid Horizon (Smooth rolling synthwave hills at the back instead of jagged spikes):
    private const val CYBER_GRID_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];

        void main() {
            vec2 uv = (gl_FragCoord.xy - 0.5 * uResolution.xy) / uResolution.y;
            vec3 col = uPalette[0] * (0.28 + uBeat * 0.22);

            float horizon = -0.02;

            if (uv.y < horizon) {
                float depth = horizon - uv.y;
                float waveLift = sin(uv.x * 5.0 + uPhase * 1.2) * (0.012 + uBass * 0.028) * depth;
                float d = max(depth + waveLift, 0.012);

                vec2 gridUv = vec2(uv.x / d * 0.85, 0.42 / d + uPhase * 2.5);
                vec2 g = abs(fract(gridUv) - 0.5);

                float lineThickness = 0.038 + uBeat * 0.022;
                float line = smoothstep(0.5 - lineThickness, 0.5, max(g.x, g.y));
                float fade = smoothstep(0.0, 0.14, depth);

                float pulseWave = smoothstep(0.85, 1.0, sin(0.42 / d - uPhase * 3.2)) * (0.4 + uBass * 1.1);

                vec3 gridCol = mix(uPalette[2], uPalette[1], clamp(pulseWave + uBeat * 0.55, 0.0, 1.0));
                col += gridCol * line * fade * (0.9 + uBass * 0.75 + uBeat * 0.65);
                col += uPalette[3] * pulseWave * fade * 0.32;
            } else {
                // Retro synthwave sun with scanlines
                vec2 sunUv = uv - vec2(0.0, 0.21);
                float sunDist = length(sunUv);
                float sunRadius = 0.21 + uBass * 0.05 + uBeat * 0.03;
                float sun = smoothstep(sunRadius + 0.008, sunRadius - 0.005, sunDist);
                float scanline = step(0.22 - uMid * 0.10, fract(sunUv.y * 26.0 - uPhase * 0.35));
                vec3 sunCol = mix(uPalette[2], uPalette[1], clamp(sunUv.y * 2.8 + 0.5, 0.0, 1.0));
                col += sunCol * sun * scanline * (1.15 + uBeat * 0.45);

                float shockR = sunRadius + 0.03 + uBeat * 0.14;
                float shockRing = smoothstep(0.012, 0.0, abs(sunDist - shockR)) * uBeat;
                col += uPalette[1] * shockRing * 1.35;
                col += uPalette[3] * exp(-sunDist * (5.5 - uBass * 1.8)) * (0.42 + uBeat * 0.42);

                // Smooth, flowing twin-valley synthwave hills (no spiky FFT jitter)
                float valleyMask = smoothstep(0.08, 0.65, abs(uv.x));
                float rollingWave = sin(uv.x * 4.2 + uPhase * 0.45) * 0.038
                                  + cos(uv.x * 7.5 - uPhase * 0.32) * 0.020;
                float hillHeight = horizon + 0.018 + (valleyMask * (0.14 + uBass * 0.12 + uBeat * 0.05) + rollingWave * (0.7 + uMid * 0.6));

                if (uv.y < hillHeight) {
                    float distFromRidge = hillHeight - uv.y;
                    float ridgeGlow = exp(-distFromRidge * 48.0);
                    float contour = smoothstep(0.93, 1.0, sin(uv.y * 120.0 - uPhase * 0.8));
                    col = mix(col, uPalette[0] * 0.35, smoothstep(0.0, 0.015, distFromRidge));
                    col += mix(uPalette[1], uPalette[2], valleyMask) * (ridgeGlow * 1.55 + contour * 0.22 * (0.4 + uHigh));
                }
            }

            float horizonGlow = exp(-abs(uv.y - horizon) * (36.0 - uBass * 12.0));
            col += mix(uPalette[2], uPalette[1], uBeat) * horizonGlow * (0.68 + uBeat * 0.75);

            fragColor = vec4(col, 1.0);
        }
    """

    // 9. Liquid Magma (Replaces Harmonic Plasma):
    // Flowing dark obsidian crust with molten glowing veins that surge and ignite on every bass & beat hit.
    private const val LIQUID_MAGMA_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];

        float hash21(vec2 p) {
            p = fract(p * vec2(127.1, 311.7));
            p += dot(p, p + 34.23);
            return fract(p.x * p.y);
        }

        float smoothNoise(vec2 p) {
            vec2 i = floor(p);
            vec2 f = fract(p);
            vec2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
            return mix(
                mix(hash21(i + vec2(0.0, 0.0)), hash21(i + vec2(1.0, 0.0)), u.x),
                mix(hash21(i + vec2(0.0, 1.0)), hash21(i + vec2(1.0, 1.0)), u.x),
                u.y
            );
        }

        void main() {
            vec2 uv = (gl_FragCoord.xy - 0.5 * uResolution.xy) / uResolution.y;
            float flow = uPhase * 0.24;

            // Domain-warped convective magma flow
            vec2 p = uv * 3.2;
            float n1 = smoothNoise(p + vec2(flow, -flow * 0.6));
            float n2 = smoothNoise(p * 1.85 + vec2(-flow * 0.7 + n1 * 1.8, flow * 0.5 + n1 * 1.4));
            float n3 = smoothNoise(p * 3.4 + vec2(n2 * 2.1 - flow * 0.4, -n2 * 1.7));

            // Ridged turbulence creates organic molten magma rivers between cooled volcanic plates
            float ridge = 1.0 - abs(n2 * 2.0 - 1.0);
            float fineVeins = 1.0 - abs(n3 * 2.0 - 1.0);

            float heat = pow(clamp(ridge * 0.78 + fineVeins * 0.32, 0.0, 1.0), 3.4 - uBass * 1.1);
            heat *= (0.72 + uBass * 0.55 + uBeat * 0.65);

            // Cooled dark basalt/obsidian rock plates
            vec3 rockCol = uPalette[0] * (0.16 + n1 * 0.14);

            // Temperature ramp: deep smoldering ember -> bright molten lava -> white-hot beat core
            vec3 emberCol  = uPalette[3];
            vec3 moltenCol = mix(uPalette[1], uPalette[2], clamp(n1 * 0.8 + uMid * 0.3, 0.0, 1.0));
            vec3 whiteHot  = mix(moltenCol, vec3(1.0, 0.96, 0.85), 0.78);

            vec3 magmaCol = mix(rockCol, emberCol, smoothstep(0.12, 0.42, heat));
            magmaCol = mix(magmaCol, moltenCol, smoothstep(0.38, 0.78, heat));
            magmaCol = mix(magmaCol, whiteHot, smoothstep(0.75, 1.25, heat) * (0.65 + uBeat * 0.55));

            // Subtle shimmering heat-haze embers along fissure edges
            float emberSparks = smoothstep(0.82, 0.98, fineVeins * n1) * (0.25 + uHigh * 0.65 + uBeat * 0.45);
            magmaCol += moltenCol * emberSparks * 0.55;

            magmaCol = magmaCol / (1.0 + magmaCol * 0.22);
            fragColor = vec4(magmaCol, 1.0);
        }
    """

    // 10. Eclipse Flare (Kept exact per user feedback!):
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

            float numBars = 72.0;
            float barIndex = floor(normAngle * numBars);
            float barLocal = fract(normAngle * numBars);
            float symBin = abs(fract((barIndex / numBars) * 2.0) - 0.5) * 1.75 + 0.03;
            float fftVal = texture(uFft, vec2(clamp(symBin, 0.02, 0.92), 0.5)).r;

            float coreRadius = 0.145 + uBass * 0.032 + uBeat * 0.018;
            float barHeight = 0.025 + fftVal * (0.24 + uBass * 0.10 + uBeat * 0.06);
            float outerRadius = coreRadius + barHeight;

            float sideGap = smoothstep(0.04, 0.14, barLocal) * smoothstep(0.96, 0.86, barLocal);
            float radialFill = step(coreRadius - 0.005, r) * step(r, outerRadius) * sideGap;

            float edgeSide = smoothstep(0.16, 0.04, barLocal) + smoothstep(0.84, 0.96, barLocal);
            float edgeTip = smoothstep(0.012, 0.0, abs(r - outerRadius)) * sideGap;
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
