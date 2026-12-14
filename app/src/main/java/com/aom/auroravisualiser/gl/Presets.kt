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
            float halo = pow(clamp(1.0 - d, 0.0, 1.0), 2.6);
            float core = smoothstep(0.28 + uBeat * 0.08, 0.0, d);

            vec3 tint = mix(uPalette[1], uPalette[2], vColorMix);
            tint = mix(tint, uPalette[3], smoothstep(0.65, 1.0, vColorMix) * 0.65);
            vec3 finalCol = mix(tint, vec3(1.0, 0.98, 0.90), core * 0.72);

            float intensity = (halo * 0.85 + core * 1.35) * vAlpha;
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
        VisualPreset("Harmonic Plasma", PLASMA_SHADER),
        VisualPreset("Eclipse Flare", ECLIPSE_FLARE_SHADER)
    )

    // Highly reactive, frequency-mapped Borealis curtains with dancing vertical magnetic pillars
    private const val AURORA_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uBass, uMid, uHigh, uBeat;
        uniform vec3 uPalette[4];
        uniform sampler2D uFft;

        float hash11(float p) {
            p = fract(p * 0.1031);
            p *= p + 33.33;
            return fract(p * (p + p));
        }

        float noise1D(float x) {
            float i = floor(x);
            float f = fract(x);
            float u = f * f * (3.0 - 2.0 * f);
            return mix(hash11(i), hash11(i + 1.0), u);
        }

        void main() {
            vec2 uv = gl_FragCoord.xy / uResolution.xy;
            // Deep midnight sky gradient with subtle bass horizon glow
            vec3 col = uPalette[0] * (0.22 + (1.0 - uv.y) * 0.25) + uPalette[1] * (1.0 - uv.y) * uBass * 0.08;

            // Twinkling stars
            vec2 starCell = floor(uv * vec2(120.0, 68.0));
            float starRnd = hash11(starCell.x * 13.7 + starCell.y * 91.3);
            if (starRnd > 0.985) {
                vec2 starF = fract(uv * vec2(120.0, 68.0)) - 0.5;
                float twinkle = 0.5 + 0.5 * sin(uPhase * 2.5 + starRnd * 40.0);
                col += vec3(0.75, 0.85, 1.0) * smoothstep(0.28, 0.0, length(starF)) * twinkle * 0.45;
            }

            // Sample live FFT across horizontal screen position (mirrored slightly so both sides dance)
            float fftCoord = abs(uv.x - 0.5) * 1.6 + 0.04;
            float localFft = texture(uFft, vec2(clamp(fftCoord, 0.02, 0.92), 0.5)).r;

            // 3 distinct, frequency-driven Borealis ribbon curtains
            for (int i = 0; i < 3; i++) {
                float fi = float(i);
                float t = uPhase * (0.38 + fi * 0.14 + uMid * 0.15) + fi * 2.3;

                // Sinuous folding ribbon path lifted dynamically by bass + local FFT energy
                float fold = sin(uv.x * (2.6 + fi * 0.9) + t) * (0.10 + uBass * 0.065)
                           + sin(uv.x * 6.4 - t * 1.35 + fi) * (0.035 + uMid * 0.055)
                           + (noise1D(uv.x * 5.5 + t * 0.85) - 0.5) * (0.05 + localFft * 0.07);

                float baseH = 0.27 + fi * 0.15 + fold + localFft * (0.06 - fi * 0.012);
                float dy = uv.y - baseH;

                // Curtain height surges upward on bass, beats, and local frequency spikes
                float curtainHeight = 0.20 + uBass * 0.22 + uBeat * 0.14 + localFft * 0.18;
                float lowerEdge = smoothstep(-0.012, 0.008, dy);
                float upperFade = exp(-max(dy, 0.0) / curtainHeight) * step(-0.015, dy);

                // Shimmering vertical magnetic rays (pillars of light) driven by highs & local FFT
                float rayShimmer = noise1D(uv.x * (46.0 + fi * 18.0) + t * 2.1) * 0.62
                                 + noise1D(uv.x * 125.0 - t * 2.8) * 0.38;
                rayShimmer = pow(clamp(rayShimmer, 0.0, 1.0), 1.35);

                // Bright razor rim along the bottom fold that pulses on kicks/beats
                float bottomRim = exp(-abs(dy) * (95.0 - uBeat * 30.0)) * (0.75 + uBeat * 0.75 + localFft * 0.45);

                float intensity = (lowerEdge * upperFade * (0.32 + rayShimmer * (1.1 + uHigh * 0.9 + localFft * 0.8)) + bottomRim)
                                * (0.65 + uBass * 0.45 + uBeat * 0.45);

                vec3 baseCol = (i == 0) ? uPalette[1] : ((i == 1) ? uPalette[2] : uPalette[1]);
                vec3 tipCol  = mix(uPalette[2], uPalette[3], clamp(0.45 + uHigh * 0.55, 0.0, 1.0));
                vec3 ribbonCol = mix(baseCol, tipCol, clamp(dy / (curtainHeight * 1.05), 0.0, 1.0));

                col += ribbonCol * intensity * (0.88 - fi * 0.14);
            }

            // Gentle tone-mapping so bright peaks stay saturated and vivid
            col = col / (1.0 + col * 0.30);
            fragColor = vec4(col, 1.0);
        }
    """

    // 3D Parallax Rain with ballistic spray particles, drifting mist motes, and water reflections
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

        vec2 hash22(vec2 p) {
            vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.xx + p3.yz) * p3.zy);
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

        // Drifting bokeh mist & glowing rain-spray particles suspended in the air
        vec3 atmosphericParticles(vec2 uv, float scale, float driftSpeed, vec3 tintA, vec3 tintB) {
            vec2 p = uv * scale + vec2(uPhase * driftSpeed, -uPhase * driftSpeed * 0.55);
            vec2 id = floor(p);
            vec2 f = fract(p) - 0.5;
            vec2 rnd = hash22(id);

            if (rnd.x < 0.58) return vec3(0.0);

            vec2 orbit = vec2(sin(uPhase * 1.2 + rnd.y * 12.0), cos(uPhase * 0.9 + rnd.x * 12.0)) * 0.24;
            float d = length(f - orbit);
            float pulse = 0.4 + 0.6 * sin(uPhase * 2.2 + rnd.x * 25.0);
            float radius = mix(0.04, 0.14, rnd.y) * (1.0 + uHigh * 0.35);
            float mote = smoothstep(radius, 0.0, d) * pulse;

            return mix(tintA, tintB, rnd.y) * mote * (0.45 + uMid * 0.55);
        }

        vec3 groundSplashesAndSpray(vec2 screenUv, float aspect, vec3 tintA, vec3 tintB) {
            vec3 splashCol = vec3(0.0);
            float groundZone = smoothstep(0.26, 0.0, screenUv.y);
            if (groundZone <= 0.001) return splashCol;

            vec2 p = vec2(screenUv.x * aspect * 13.0, screenUv.y * 26.0);
            vec2 cell = floor(p);
            vec2 f = fract(p) - 0.5;

            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    vec2 neighbor = vec2(float(dx), float(dy));
                    vec2 id = cell + neighbor;
                    if (id.y > 5.0) continue;

                    float rnd = hash12(id + 19.3);
                    if (rnd > 0.34 - uBass * 0.22) {
                        float cycle = fract(uPhase * (1.25 + rnd * 1.35) + rnd * 7.0);
                        vec2 origin = neighbor + (vec2(rnd, fract(rnd * 17.3)) - 0.5) * 0.7 - f;
                        vec2 ringOffset = vec2(origin.x, origin.y * 2.4);
                        float dist = length(ringOffset);

                        // Concentric expanding water ripples
                        float radius = cycle * (0.50 + uBass * 0.35);
                        float ring1 = smoothstep(0.048, 0.0, abs(dist - radius)) * (1.0 - cycle);
                        float ring2 = smoothstep(0.036, 0.0, abs(dist - radius * 0.58)) * (1.0 - cycle) * 0.65;

                        // Multi-droplet ballistic spray crown bursting upward on impact
                        float sprayT = clamp(cycle * 2.1, 0.0, 1.0);
                        float arcY = sin(sprayT * 3.14159) * (0.34 + uBeat * 0.24 + uBass * 0.14);
                        float spreadX = sprayT * (0.28 + rnd * 0.18);
                        float fadeSpray = 1.0 - sprayT;

                        float dCenter = length(origin - vec2(0.0, arcY * 1.15));
                        float dLeft   = length(origin - vec2(-spreadX, arcY * 0.85));
                        float dRight  = length(origin - vec2( spreadX, arcY * 0.85));
                        float dMist   = length(origin - vec2(spreadX * 0.45 * (rnd - 0.5), arcY * 1.35));

                        float droplets = (
                            smoothstep(0.065, 0.0, dCenter) +
                            smoothstep(0.055, 0.0, dLeft) +
                            smoothstep(0.055, 0.0, dRight) +
                            smoothstep(0.045, 0.0, dMist) * 0.85
                        ) * fadeSpray;

                        vec3 c = mix(tintA, tintB, rnd);
                        splashCol += c * ((ring1 + ring2) * 1.35 + droplets * 1.45);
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

            vec3 col = uPalette[0] * (0.30 + uBeat * 0.22);

            // Subtle shimmering water horizon reflection in lower 22%
            float waterMask = smoothstep(0.24, 0.0, screenUv.y);
            float waterRipple = sin(screenUv.x * 45.0 + uPhase * 2.4) * cos(screenUv.y * 140.0 - uPhase * 3.2);
            col += mix(uPalette[2], uPalette[1], 0.5 + 0.5 * waterRipple) * waterMask * (0.08 + uBass * 0.16);

            // 4 parallax rain layers
            col += rainLayer(uv, 28.0, 1.3, wind * 0.6, uPalette[3] * 0.35);
            col += rainLayer(uv, 18.0, 2.0, wind * 0.8, uPalette[2] * 0.60);
            col += rainLayer(uv, 11.0, 2.9, wind * 1.0, uPalette[1] * 0.90);
            col += rainLayer(uv,  6.5, 4.1, wind * 1.2, mix(uPalette[1], vec3(1.0), 0.35) * (1.0 + uBeat * 0.55));

            // Floating mist / spray bokeh particles
            col += atmosphericParticles(uv, 9.5, 0.18, uPalette[2], uPalette[3]) * 0.7;
            col += atmosphericParticles(uv, 5.2, 0.32, uPalette[1], mix(uPalette[1], vec3(1.0), 0.4)) * (0.85 + uBeat * 0.4);

            // Ground ripples & multi-particle splash crowns
            col += groundSplashesAndSpray(screenUv, aspect, uPalette[1], uPalette[2]) * (0.90 + uBass * 0.75 + uBeat * 0.5);

            float mist = smoothstep(0.18, 0.0, screenUv.y);
            col += uPalette[2] * mist * (0.12 + uBass * 0.35);
            fragColor = vec4(col, 1.0);
        }
    """

    // VZX-inspired Incandescent Filament Oscilloscope:
    // - Blazing horizontal waveform core with jagged upward flame-like spikes
    // - Perspective foreground wave ripples beneath the horizon beam
    // - Diagonal color-shifting FBM smoke wisps rising into a pitch-black void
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

        float hash21(vec2 p) {
            p = fract(p * vec2(127.1, 311.7));
            p += dot(p, p + 34.23);
            return fract(p.x * p.y);
        }

        float valueNoise(vec2 p) {
            vec2 i = floor(p);
            vec2 f = fract(p);
            vec2 u = f * f * (3.0 - 2.0 * f);
            return mix(
                mix(hash21(i + vec2(0.0, 0.0)), hash21(i + vec2(1.0, 0.0)), u.x),
                mix(hash21(i + vec2(0.0, 1.0)), hash21(i + vec2(1.0, 1.0)), u.x),
                u.y
            );
        }

        float fbm(vec2 p) {
            float v = 0.0;
            float amp = 0.5;
            mat2 rot = mat2(0.80, -0.60, 0.60, 0.80);
            for (int i = 0; i < 4; i++) {
                v += amp * valueNoise(p);
                p = rot * p * 2.04 + vec2(1.7, 9.2);
                amp *= 0.5;
            }
            return v;
        }

        void main() {
            vec2 uv = gl_FragCoord.xy / uResolution.xy;
            float aspect = uResolution.x / uResolution.y;
            vec2 p = vec2((uv.x - 0.5) * aspect, uv.y);

            // 1. Pitch-black OLED background with faint diagonal color-shifting smoke plumes
            vec3 col = vec3(0.0);
            float tSmoke = uPhase * 0.14;
            vec2 smokeUv = vec2(p.x - uv.y * 0.55, uv.y * 1.15);
            float n1 = fbm(smokeUv * 2.4 + vec2(tSmoke, -tSmoke * 0.8));
            float n2 = fbm(smokeUv * 4.2 + vec2(-tSmoke * 0.6 + n1 * 1.6, -tSmoke * 1.1));
            float smokeMask = smoothstep(0.36, 0.88, n2) * smoothstep(0.05, 0.45, uv.y) * smoothstep(1.0, 0.35, uv.y);

            float palShift = 0.5 + 0.5 * sin(uPhase * 0.25 + n1 * 3.5);
            vec3 smokeTint = mix(uPalette[3], uPalette[2], palShift);
            col += smokeTint * smokeMask * (0.14 + uBass * 0.12 + uBeat * 0.08);

            // 2. Horizon filament baseline (positioned slightly below vertical center like VZX)
            float horizonY = 0.34;
            float edgeFade = smoothstep(0.0, 0.08, uv.x) * smoothstep(1.0, 0.92, uv.x);
            float flankBoost = 0.65 + 1.45 * pow(abs(uv.x - 0.5) * 2.0, 1.7);

            // Sample live PCM waveform + high-frequency FFT spikes
            float pcm = texture(uWaveform, vec2(uv.x, 0.5)).r - 0.5;
            float symX = abs(uv.x - 0.5) * 1.9;
            float fftMag = texture(uFft, vec2(clamp(symX, 0.01, 0.96), 0.5)).r;

            // Fine vertical needle spikes above the filament (oscilloscope + spectral flame needles)
            float fineWave = texture(uWaveform, vec2(fract(uv.x * 3.0 + uPhase * 0.04), 0.5)).r - 0.5;
            float spikeJitter = hash11(floor(uv.x * 360.0) + floor(uPhase * 24.0) * 0.13);
            float spikeHeight = (abs(pcm) * 0.28 + fftMag * 0.22 + abs(fineWave) * 0.14)
                              * flankBoost * (0.55 + spikeJitter * 0.95) * (0.65 + uBass * 0.55 + uBeat * 0.35);

            // Main incandescent core ribbon with subtle organic micro-turbulence
            float microJitter = (valueNoise(vec2(uv.x * 48.0, uPhase * 4.5)) - 0.5) * (0.012 + uMid * 0.016);
            float beamY = horizonY + pcm * 0.075 * edgeFade + microJitter;
            float dy = uv.y - beamY;

            // Thick glowing core + intense white-hot inner filament
            float coreBeam = smoothstep(0.013 + uBeat * 0.004, 0.001, abs(dy)) * edgeFade;
            float innerBloom = exp(-abs(dy) * (24.0 - uBass * 7.0)) * edgeFade;

            // Upward jagged flame/oscilloscope needles rising off the main beam
            float inSpike = step(0.0, dy) * smoothstep(spikeHeight + 0.015, 0.0, dy);
            float needleMod = 0.45 + 0.55 * sin(uv.x * 260.0 + pcm * 18.0 + uPhase * 3.0);
            float upwardSpikes = inSpike * needleMod * smoothstep(0.0, 0.04, uv.x) * smoothstep(1.0, 0.96, uv.x);

            // 3. Cascading perspective foreground wave ripples below the horizon beam
            float fgFloor = 0.0;
            if (uv.y < horizonY + 0.02) {
                for (int layer = 0; layer < 6; layer++) {
                    float fl = float(layer);
                    float tLayer = (fl + 0.5) / 6.0;
                    float rowY = horizonY - pow(tLayer, 1.45) * 0.27;
                    float wSample = texture(uWaveform, vec2(fract(uv.x * (1.2 + fl * 0.25) + fl * 0.17), 0.5)).r - 0.5;
                    float rippleNoise = (valueNoise(vec2(uv.x * (18.0 - fl * 1.5) + uPhase * (1.2 + fl * 0.3), fl * 7.3)) - 0.5);
                    float strandY = rowY + (wSample * 0.032 + rippleNoise * 0.022) * (0.5 + uBass * 0.6);
                    float strandDist = abs(uv.y - strandY);
                    float strandLine = exp(-strandDist * (150.0 - fl * 10.0)) * (1.0 - tLayer * 0.55);
                    fgFloor += strandLine;
                }
            }

            // 4. Color grading: rich palette primary/secondary body + white-hot incandescent core
            vec3 outerGlowCol = mix(uPalette[1], uPalette[2], clamp(abs(uv.x - 0.5) * 1.8 + palShift * 0.35, 0.0, 1.0));
            vec3 hotCoreCol = mix(uPalette[1], vec3(1.0, 0.96, 0.86), 0.82);

            col += outerGlowCol * (innerBloom * (0.85 + uBeat * 0.35) + upwardSpikes * (0.72 + uHigh * 0.45));
            col += mix(uPalette[2], uPalette[1], 0.6) * fgFloor * (0.55 + uBass * 0.45);
            col += hotCoreCol * coreBeam * (1.45 + uBeat * 0.45);

            // Gentle highlight compression so the core glows white-hot while spikes stay richly saturated
            col = col / (1.0 + col * 0.28);
            fragColor = vec4(col, 1.0);
        }
    """

    // Dark nocturnal meadow backdrop rendered behind the VBO Firefly particle system
    private const val FIREFLIES_BACKDROP_SHADER = """#version 300 es
        precision highp float;
        out vec4 fragColor;
        uniform vec2 uResolution;
        uniform float uPhase;
        uniform float uBass, uBeat;
        uniform vec3 uPalette[4];

        void main() {
            vec2 uv = gl_FragCoord.xy / uResolution.xy;
            float horizonGlow = smoothstep(0.45, 0.0, uv.y);
            vec3 col = uPalette[0] * (0.12 + horizonGlow * 0.28)
                     + uPalette[3] * horizonGlow * (0.04 + uBass * 0.06 + uBeat * 0.04);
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

                float mountainH = horizon + 0.015 + fftMag * (0.28 + uBass * 0.14);
                if (uv.y < mountainH) {
                    float distFromRidge = mountainH - uv.y;
                    float ridgeGlow = exp(-distFromRidge * 45.0);
                    float contour = smoothstep(0.92, 1.0, sin(uv.y * 140.0));
                    col = mix(col, uPalette[0] * 0.4, smoothstep(0.0, 0.015, distFromRidge));
                    col += mix(uPalette[1], uPalette[2], fftMag) * (ridgeGlow * 1.6 + contour * 0.25 * (0.4 + uHigh));
                }
            }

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

    // VZX-inspired Eclipse Flare: pitch-black core, incandescent rim, stepped radial EQ towers & directional light streak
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

            // Slight organic rotation driven by phase
            float rot = uPhase * 0.18;
            float c = cos(rot);
            float s = sin(rot);
            vec2 rUv = vec2(uv.x * c - uv.y * s, uv.x * s + uv.y * c);
            float angle = atan(rUv.y, rUv.x);
            float normAngle = (angle + 3.14159265) / 6.2831853;

            // Quantize into 72 crisp stepped radial EQ towers
            float numBars = 72.0;
            float barIndex = floor(normAngle * numBars);
            float barLocal = fract(normAngle * numBars);
            float symBin = abs(fract((barIndex / numBars) * 2.0) - 0.5) * 1.75 + 0.03;
            float fftVal = texture(uFft, vec2(clamp(symBin, 0.02, 0.92), 0.5)).r;

            // Eclipse radius pulses with bass & beat
            float coreRadius = 0.145 + uBass * 0.032 + uBeat * 0.018;
            float barHeight = 0.025 + fftVal * (0.24 + uBass * 0.10 + uBeat * 0.06);
            float outerRadius = coreRadius + barHeight;

            // Crisp rectangular bar mask + glowing wireframe outline
            float sideGap = smoothstep(0.04, 0.14, barLocal) * smoothstep(0.96, 0.86, barLocal);
            float radialFill = step(coreRadius - 0.005, r) * step(r, outerRadius) * sideGap;

            float edgeSide = smoothstep(0.16, 0.04, barLocal) + smoothstep(0.84, 0.96, barLocal);
            float edgeTip = smoothstep(0.012, 0.0, abs(r - outerRadius)) * sideGap;
            float wireframe = clamp((edgeSide * step(coreRadius, r) * step(r, outerRadius) + edgeTip), 0.0, 1.0);

            // Directional radial motion-blur / light rays streaking outward behind the bars
            float streakBin = texture(uFft, vec2(clamp(symBin, 0.02, 0.92), 0.5)).r;
            float rayFade = exp(-max(r - coreRadius, 0.0) * (7.5 - uBass * 2.5)) * step(coreRadius * 0.92, r);
            float rayStreaks = rayFade * (0.22 + streakBin * 0.85) * (0.65 + 0.35 * sin(normAngle * numBars * 6.28318));

            // Dual-hemisphere color split
            float splitMask = smoothstep(-0.35, 0.35, sin(angle + 0.55));
            vec3 sideACol = mix(uPalette[1], uPalette[3], clamp((r - coreRadius) * 3.8, 0.0, 1.0));
            vec3 sideBCol = mix(uPalette[2], vec3(0.75, 0.92, 1.0), 0.35);
            vec3 barCol = mix(sideACol, sideBCol, splitMask);

            float fillWeight = mix(0.95, 0.32, splitMask);
            float wireWeight = mix(0.45, 1.25, splitMask);

            vec3 col = vec3(0.0);

            // Soft horizontal anamorphic flare streaking across the screen
            float horizStreak = exp(-abs(uv.y) * (22.0 - uBass * 7.0)) * exp(-abs(uv.x) * 2.4);
            col += mix(uPalette[1], uPalette[2], smoothstep(-0.4, 0.4, uv.x)) * horizStreak * (0.22 + uBass * 0.35 + uBeat * 0.25);

            // Radial light-ray streaks
            col += barCol * rayStreaks * (0.75 + uBeat * 0.45);

            // Stepped radial EQ bars + neon vector edges
            col += barCol * (radialFill * fillWeight + wireframe * wireWeight) * (1.05 + uHigh * 0.35);

            // Intense incandescent ring around the eclipse event horizon
            float rimDist = abs(r - coreRadius);
            float innerCorona = exp(-rimDist * (48.0 - uBeat * 14.0));
            float whiteHotRim = smoothstep(0.014 + uBeat * 0.006, 0.0, rimDist);
            col += barCol * innerCorona * (1.35 + uBass * 0.6);
            col += vec3(1.0, 0.97, 0.92) * whiteHotRim * (1.1 + uBeat * 0.5);

            // Pitch-black eclipse center mask
            float centerMask = smoothstep(coreRadius - 0.008, coreRadius + 0.004, r);
            col *= centerMask;

            col = col / (1.0 + col * 0.25);
            fragColor = vec4(col, 1.0);
        }
    """
}
