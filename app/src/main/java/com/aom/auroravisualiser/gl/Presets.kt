package com.aom.auroravisualiser.gl

data class NeonPalette(
    val id: String,
    val name: String,
    val primary: FloatArray,
    val secondary: FloatArray,
    val accent: FloatArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is NeonPalette) return false
        return id == other.id &&
            name == other.name &&
            primary.contentEquals(other.primary) &&
            secondary.contentEquals(other.secondary) &&
            accent.contentEquals(other.accent)
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + name.hashCode()
        result = 31 * result + primary.contentHashCode()
        result = 31 * result + secondary.contentHashCode()
        result = 31 * result + accent.contentHashCode()
        return result
    }
}

data class ShaderPreset(
    val id: String,
    val name: String,
    val fragmentShader: String
)

object Presets {

    private fun hex(rgb: Int): FloatArray = floatArrayOf(
        ((rgb shr 16) and 0xFF) / 255f,
        ((rgb shr 8) and 0xFF) / 255f,
        (rgb and 0xFF) / 255f
    )

    // 20 vibrant neon OLED palettes (all black & white / monochrome removed)
    val PALETTES: List<NeonPalette> = listOf(
        NeonPalette("cyber_violet",     "Cyber Violet",      hex(0x9D00FF), hex(0xFF007F), hex(0x00F0FF)),
        NeonPalette("acid_emerald",     "Acid Emerald",      hex(0x00FF66), hex(0x00E5FF), hex(0x00B894)),
        NeonPalette("solar_flare",      "Solar Flare",       hex(0xFF3D00), hex(0xFFB300), hex(0xFF0055)),
        NeonPalette("ice_nova",         "Ice Nova",          hex(0x00BFFF), hex(0x4D4DFF), hex(0x00FFEA)),
        NeonPalette("vaporwave",        "Vaporwave",         hex(0xFF71CE), hex(0x01CDFE), hex(0xB967FF)),
        NeonPalette("toxic_lime",       "Toxic Lime",        hex(0xCCFF00), hex(0x7A00FF), hex(0x00FFAA)),
        NeonPalette("blood_moon",       "Blood Moon",        hex(0xFF002B), hex(0x8B0000), hex(0xFF6A00)),
        NeonPalette("deep_ocean",       "Deep Ocean",        hex(0x0044FF), hex(0x00FFE5), hex(0x6A00F4)),
        NeonPalette("ultraviolet_gold", "Ultraviolet Gold",  hex(0x8A2BE2), hex(0xFFD700), hex(0xFF1493)),
        NeonPalette("plasma_berry",     "Plasma Berry",      hex(0xFF0099), hex(0x8E2DE2), hex(0xFF5E00)),
        NeonPalette("miami_sunset",     "Miami Sunset",      hex(0xFF2E63), hex(0xFF9A00), hex(0x08D9D6)),
        NeonPalette("neon_lotus",       "Neon Lotus",        hex(0xFF66C4), hex(0x5271FF), hex(0xCB6CE6)),
        NeonPalette("radioactive_mint", "Radioactive Mint",  hex(0x39FF14), hex(0x00FFD5), hex(0x008CFF)),
        NeonPalette("magma_core",       "Magma Core",        hex(0xFF1E00), hex(0xFF7B00), hex(0xFFE600)),
        NeonPalette("hyper_indigo",     "Hyper Indigo",      hex(0x5A00FF), hex(0xFF00C8), hex(0x00B7FF)),
        NeonPalette("cosmic_orchid",    "Cosmic Orchid",     hex(0xDA00FF), hex(0xFF4D8D), hex(0x4DFFFF)),
        NeonPalette("electric_peach",   "Electric Peach",    hex(0xFF6B6B), hex(0xFFA502), hex(0xA29BFE)),
        NeonPalette("laser_jade",       "Laser Jade",        hex(0x00FFA3), hex(0x00B8FF), hex(0x7000FF)),
        NeonPalette("cyber_cherry",     "Cyber Cherry",      hex(0xFF005C), hex(0xFF4D00), hex(0xB400FF)),
        NeonPalette("synth_lagoon",     "Synth Lagoon",      hex(0x00F5D4), hex(0x00BBF9), hex(0xF15BB5))
    )

    private val LIQUID_MAGMA_FRAG = """#version 300 es
precision highp float;
out vec4 fragColor;
uniform vec2 uResolution;
uniform float uFlowTime;
uniform float uBass;
uniform float uMid;
uniform vec3 uColorPrimary;
uniform vec3 uColorSecondary;
uniform vec3 uColorAccent;

float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123); }
float noise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), u.x),
               mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), u.x), u.y);
}
float fbm(vec2 p) {
    float v = 0.0, a = 0.5;
    mat2 rot = mat2(0.8, 0.6, -0.6, 0.8);
    for (int i = 0; i < 5; i++) { v += a * noise(p); p = rot * p * 2.02 + vec2(1.7, 9.2); a *= 0.5; }
    return v;
}
void main() {
    vec2 uv = (gl_FragCoord.xy - 0.5 * uResolution.xy) / uResolution.y;
    vec2 p = uv * 2.4;
    float t = uFlowTime;
    vec2 q = vec2(fbm(p + vec2(0.0, -t * 0.22)), fbm(p + vec2(5.2, 1.3 - t * 0.18)));
    vec2 r = vec2(fbm(p + 3.2 * q + vec2(1.7, 9.2) + 0.15 * t), fbm(p + 3.2 * q + vec2(8.3, 2.8) - 0.12 * t));
    float magma = fbm(p + 2.8 * r);
    float crust = smoothstep(0.28, 0.68, magma);
    float core  = smoothstep(0.62, 0.92, magma + uBass * 0.14);
    vec3 col = mix(vec3(0.0), uColorPrimary * 0.85, crust);
    col = mix(col, uColorSecondary * 1.25, smoothstep(0.48, 0.78, magma));
    col += uColorAccent * core * (0.65 + uBass * 0.75 + uMid * 0.25);
    fragColor = vec4(col, 1.0);
}""".trimIndent()

    private val FIREFLIES_FRAG = """#version 300 es
precision highp float;
out vec4 fragColor;
uniform vec2 uResolution;
uniform float uTime;
uniform float uBass;
uniform float uMid;
uniform vec3 uColorPrimary;
uniform vec3 uColorSecondary;
uniform vec3 uColorAccent;

float hash(float n) { return fract(sin(n) * 43758.5453); }
void main() {
    vec2 uv = (gl_FragCoord.xy - 0.5 * uResolution.xy) / uResolution.y;
    vec3 col = vec3(0.0);
    for (float i = 0.0; i < 36.0; i++) {
        float seed = i * 1.73;
        vec2 base = vec2(hash(seed) - 0.5, hash(seed + 4.1) - 0.5) * vec2(1.8, 1.0);
        // Calm ambient drift + heavily reduced bass nudge
        vec2 drift = vec2(sin(uTime * 0.45 + seed * 6.28), cos(uTime * 0.38 + seed * 9.42)) * 0.045;
        float nudge = min(uBass * 0.008, 0.01);
        vec2 shake = vec2(sin(uTime * 3.0 + seed * 12.0), cos(uTime * 2.6 + seed * 15.0)) * nudge;
        float d = length(uv - (base + drift + shake));
        float pulse = 0.6 + 0.4 * sin(uTime * 2.2 + seed * 5.0);
        vec3 c = mod(i, 3.0) < 1.0 ? uColorPrimary : (mod(i, 3.0) < 2.0 ? uColorSecondary : uColorAccent);
        col += c * (0.0022 / (d + 0.012)) * pulse * (0.85 + uMid * 0.35 + uBass * 0.25);
    }
    fragColor = vec4(col, 1.0);
}""".trimIndent()

    private val STARSHIP_WIPEOUT_FRAG = """#version 300 es
precision highp float;
out vec4 fragColor;
uniform vec2 uResolution;
uniform float uTime;
uniform float uBass;
uniform vec3 uColorPrimary;
uniform vec3 uColorSecondary;
uniform vec3 uColorAccent;

mat2 rot(float a) { float c = cos(a), s = sin(a); return mat2(c, -s, s, c); }
float sdBox(vec3 p, vec3 b) { vec3 q = abs(p) - b; return length(max(q, 0.0)) + min(max(q.x, max(q.y, q.z)), 0.0); }
float sdShip(vec3 p) {
    float taper = clamp(1.0 + p.z * 0.45, 0.22, 1.25);
    vec3 bodyP = p; bodyP.x /= taper; bodyP.y /= (0.55 + 0.45 * taper);
    float fuselage = sdBox(bodyP, vec3(0.28, 0.11, 0.85)) - 0.03;
    vec3 wingP = p; wingP.x = abs(wingP.x); wingP.xy *= rot(-0.22);
    float wings = sdBox(wingP - vec3(0.48, -0.04, 0.25), vec3(0.32, 0.035, 0.48)) - 0.015;
    float canopy = length((p - vec3(0.0, 0.13, -0.05)) * vec3(1.4, 2.2, 0.7)) - 0.16;
    return min(min(fuselage, wings), canopy);
}
vec3 calcNormal(vec3 p) {
    const float e = 0.0025; vec2 k = vec2(1, -1);
    return normalize(k.xyy * sdShip(p + k.xyy * e) + k.yyx * sdShip(p + k.yyx * e) +
                     k.yxy * sdShip(p + k.yxy * e) + k.xxx * sdShip(p + k.xxx * e));
}
void main() {
    vec2 uv = (gl_FragCoord.xy - 0.5 * uResolution.xy) / uResolution.y;
    float t = uTime;
    float targetX = sin(t * 0.75) * 0.36 + sin(t * 1.4) * 0.14;
    float targetY = cos(t * 0.95) * 0.16 - 0.06;
    float velX    = cos(t * 0.75) * 0.36 * 0.75 + cos(t * 1.4) * 0.14 * 1.4;
    float roll  = clamp(-velX * 1.25, -0.70, 0.70);
    float pitch = clamp(sin(t * 0.95) * 0.18, -0.22, 0.22);
    vec3 ro = vec3(0.0, 0.35, 3.2 - uBass * 0.25);
    vec3 rd = normalize(vec3(uv, -1.55));
    vec3 bg = vec3(0.0);
    if (rd.y < 0.0) {
        vec3 floorPos = ro + rd * (-1.1 - ro.y) / rd.y;
        float speed = t * 14.0;
        float lineX = smoothstep(0.06, 0.0, abs(fract(floorPos.x * 0.8) - 0.5));
        float lineZ = smoothstep(0.06, 0.0, abs(fract(floorPos.z * 0.45 + speed) - 0.5));
        float line = max(lineX, lineZ);
        float fade = exp(-abs(floorPos.z) * 0.045);
        bg += uColorPrimary * line * fade * (0.45 + uBass * 0.55);
    }
    float dist = 0.0; bool hit = false; vec3 p;
    for (int i = 0; i < 64; i++) {
        p = ro + rd * dist;
        vec3 sp = p - vec3(targetX, targetY, 0.2);
        sp.xy *= rot(-roll); sp.yz *= rot(-pitch);
        float d = sdShip(sp);
        if (d < 0.002) { hit = true; break; }
        dist += d; if (dist > 12.0) break;
    }
    vec3 col = bg;
    if (hit) {
        vec3 sp = p - vec3(targetX, targetY, 0.2);
        sp.xy *= rot(-roll); sp.yz *= rot(-pitch);
        vec3 n = calcNormal(sp);
        vec3 lightDir = normalize(vec3(0.6, 0.9, 0.7));
        float diff = max(dot(n, lightDir), 0.0);
        float rim  = pow(1.0 - max(dot(n, -rd), 0.0), 2.8);
        vec3 spec  = vec3(pow(max(dot(reflect(-lightDir, n), -rd), 0.0), 24.0));
        vec3 base = mix(vec3(0.05, 0.05, 0.09), uColorPrimary * 0.35, diff);
        col = base + uColorSecondary * rim * (1.2 + uBass * 0.8) + uColorAccent * spec * 0.9;
    }
    vec2 shipScreen = vec2(targetX, targetY) * 0.52;
    float dThrusterL = length(uv - (shipScreen + vec2(-0.08, -0.05) * rot(roll)));
    float dThrusterR = length(uv - (shipScreen + vec2( 0.08, -0.05) * rot(roll)));
    float glow = (0.006 / (dThrusterL + 0.015) + 0.006 / (dThrusterR + 0.015)) * (0.65 + uBass * 1.1);
    col += uColorAccent * glow * 0.45;
    fragColor = vec4(col, 1.0);
}""".trimIndent()

    private val NEON_CITY_FRAG = """#version 300 es
precision highp float;
out vec4 fragColor;
uniform vec2 uResolution;
uniform float uTime;
uniform float uBass;
uniform float uMid;
uniform float uHigh;
uniform vec3 uColorPrimary;
uniform vec3 uColorSecondary;
uniform vec3 uColorAccent;

float hash(float n) { return fract(sin(n) * 43758.5453123); }
float hash2(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123); }
vec3 buildingLayer(vec2 uv, float speed, float scaleX, float baseHeight, float layerId) {
    float x = uv.x * scaleX + uTime * speed + layerId * 13.7;
    float id = floor(x); float fx = fract(x);
    float h = baseHeight + hash(id + layerId * 7.1) * 0.34;
    if (uv.y > h) return vec3(0.0);
    vec3 col = vec3(0.01, 0.005, 0.02);
    if (uv.y > h - 0.008 && fx > 0.06 && fx < 0.94)
        col += mix(uColorPrimary, uColorSecondary, hash(id)) * (0.9 + uBass * 0.6);
    vec2 winUV = vec2(fx * 6.0, uv.y * 28.0);
    vec2 winId = floor(winUV); vec2 wf = fract(winUV);
    if (wf.x > 0.25 && wf.x < 0.75 && wf.y > 0.3 && wf.y < 0.75) {
        float rnd = hash2(winId + vec2(id, layerId));
        if (rnd > 0.62) {
            float twinkle = 0.5 + 0.5 * sin(uTime * 3.0 + rnd * 25.0);
            vec3 winCol = rnd > 0.85 ? uColorAccent : uColorSecondary;
            col += winCol * twinkle * (0.55 + uMid * 0.55 + uHigh * 0.35);
        }
    }
    return col;
}
void main() {
    vec2 uv = gl_FragCoord.xy / uResolution.xy;
    vec2 p = (uv - 0.5) * vec2(uResolution.x / uResolution.y, 1.0);
    vec3 col = vec3(0.0);
    float horizon = exp(-abs(p.y + 0.04) * 7.5);
    col += mix(uColorPrimary, uColorSecondary, 0.5) * horizon * (0.35 + uBass * 0.45);
    if (p.y >= -0.04) {
        vec3 b1 = buildingLayer(vec2(p.x, p.y + 0.04), 0.18, 9.0,  0.14, 1.0);
        vec3 b2 = buildingLayer(vec2(p.x, p.y + 0.04), 0.34, 12.0, 0.08, 2.0);
        vec3 b3 = buildingLayer(vec2(p.x, p.y + 0.04), 0.56, 16.0, 0.03, 3.0);
        if (length(b1) > 0.0) col = b1;
        if (length(b2) > 0.0) col = b2;
        if (length(b3) > 0.0) col = b3;
    } else {
        float depth = -0.04 - p.y;
        float z = 0.25 / max(depth, 0.005);
        float rx = p.x * z; float rz = z + uTime * 3.8;
        float lane = smoothstep(0.06, 0.0, abs(fract(rx * 0.35) - 0.5));
        float dash = smoothstep(0.4, 0.45, fract(rz * 0.35));
        float roadFade = exp(-depth * 4.0);
        col += uColorAccent * lane * dash * roadFade * (0.7 + uBass * 0.6);
        float ripple = sin(rx * 4.0 + uTime * 2.0) * 0.5 + 0.5;
        col += uColorPrimary * horizon * ripple * 0.25;
    }
    fragColor = vec4(col, 1.0);
}""".trimIndent()

    private val AURORA_FRAG = """#version 300 es
precision highp float;
out vec4 fragColor;
uniform vec2 uResolution;
uniform float uTime;
uniform float uBass;
uniform float uMid;
uniform vec3 uColorPrimary;
uniform vec3 uColorSecondary;
uniform vec3 uColorAccent;
void main() {
    vec2 uv = (gl_FragCoord.xy - 0.5 * uResolution.xy) / uResolution.y;
    float w1 = sin(uv.x * 3.2 + uTime * 0.6) * 0.18;
    float w2 = cos(uv.x * 2.4 - uTime * 0.45) * 0.14;
    float b1 = exp(-abs(uv.y - w1) * (6.0 - uBass * 2.0));
    float b2 = exp(-abs(uv.y - w2 + 0.15) * (7.0 - uMid * 2.0));
    vec3 col = uColorPrimary * b1 * 0.85 + uColorSecondary * b2 * 0.75 + uColorAccent * (b1 * b2) * 1.1;
    fragColor = vec4(col, 1.0);
}""".trimIndent()

    val ALL: List<ShaderPreset> = listOf(
        ShaderPreset("aurora",       "Aurora",              AURORA_FRAG),
        ShaderPreset("liquid_magma", "Liquid Magma",        LIQUID_MAGMA_FRAG),
        ShaderPreset("fireflies",    "Fireflies",           FIREFLIES_FRAG),
        ShaderPreset("starship",     "Starship (Wipeout)",  STARSHIP_WIPEOUT_FRAG),
        ShaderPreset("neon_city",    "Neon City at Night",  NEON_CITY_FRAG)
    )
}
