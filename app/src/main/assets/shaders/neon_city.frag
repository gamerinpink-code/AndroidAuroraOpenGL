#version 300 es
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
    float id = floor(x);
    float fx = fract(x);

    float h = baseHeight + hash(id + layerId * 7.1) * 0.34;
    if (uv.y > h) return vec3(0.0);

    vec3 col = vec3(0.01, 0.005, 0.02);

    if (uv.y > h - 0.008 && fx > 0.06 && fx < 0.94) {
        col += mix(uColorPrimary, uColorSecondary, hash(id)) * (0.9 + uBass * 0.6);
    }

    vec2 winUV = vec2(fx * 6.0, uv.y * 28.0);
    vec2 winId = floor(winUV);
    vec2 wf = fract(winUV);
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
        float rx = p.x * z;
        float rz = z + uTime * 3.8;

        float lane = smoothstep(0.06, 0.0, abs(fract(rx * 0.35) - 0.5));
        float dash = smoothstep(0.4, 0.45, fract(rz * 0.35));
        float roadFade = exp(-depth * 4.0);

        col += uColorAccent * lane * dash * roadFade * (0.7 + uBass * 0.6);
        float ripple = sin(rx * 4.0 + uTime * 2.0) * 0.5 + 0.5;
        col += uColorPrimary * horizon * ripple * 0.25;
    }

    fragColor = vec4(col, 1.0);
}
