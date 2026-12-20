#version 300 es
precision highp float;

out vec4 fragColor;

uniform vec2 uResolution;
uniform float uFlowTime;
uniform float uBass;
uniform float uMid;
uniform vec3 uColorPrimary;
uniform vec3 uColorSecondary;
uniform vec3 uColorAccent;

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(hash(i + vec2(0.0, 0.0)), hash(i + vec2(1.0, 0.0)), u.x),
        mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), u.x),
        u.y
    );
}

float fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    mat2 rot = mat2(0.8, 0.6, -0.6, 0.8);
    for (int i = 0; i < 5; i++) {
        v += a * noise(p);
        p = rot * p * 2.02 + vec2(1.7, 9.2);
        a *= 0.5;
    }
    return v;
}

void main() {
    vec2 uv = (gl_FragCoord.xy - 0.5 * uResolution.xy) / uResolution.y;
    vec2 p = uv * 2.4;

    float t = uFlowTime;
    vec2 q = vec2(
        fbm(p + vec2(0.0, -t * 0.22)),
        fbm(p + vec2(5.2, 1.3 - t * 0.18))
    );

    vec2 r = vec2(
        fbm(p + 3.2 * q + vec2(1.7, 9.2) + 0.15 * t),
        fbm(p + 3.2 * q + vec2(8.3, 2.8) - 0.12 * t)
    );

    float magma = fbm(p + 2.8 * r);

    float crust = smoothstep(0.28, 0.68, magma);
    float core  = smoothstep(0.62, 0.92, magma + uBass * 0.14);

    vec3 col = mix(vec3(0.0), uColorPrimary * 0.85, crust);
    col = mix(col, uColorSecondary * 1.25, smoothstep(0.48, 0.78, magma));
    col += uColorAccent * core * (0.65 + uBass * 0.75 + uMid * 0.25);

    fragColor = vec4(col, 1.0);
}
