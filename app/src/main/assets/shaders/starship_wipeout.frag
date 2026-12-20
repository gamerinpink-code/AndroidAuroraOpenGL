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

mat2 rot(float a) {
    float c = cos(a), s = sin(a);
    return mat2(c, -s, s, c);
}

float sdBox(vec3 p, vec3 b) {
    vec3 q = abs(p) - b;
    return length(max(q, 0.0)) + min(max(q.x, max(q.y, q.z)), 0.0);
}

float sdShip(vec3 p) {
    float taper = clamp(1.0 + p.z * 0.45, 0.22, 1.25);
    vec3 bodyP = p;
    bodyP.x /= taper;
    bodyP.y /= (0.55 + 0.45 * taper);

    float fuselage = sdBox(bodyP, vec3(0.28, 0.11, 0.85)) - 0.03;

    vec3 wingP = p;
    wingP.x = abs(wingP.x);
    wingP.xy *= rot(-0.22);
    float wings = sdBox(wingP - vec3(0.48, -0.04, 0.25), vec3(0.32, 0.035, 0.48)) - 0.015;

    float canopy = length((p - vec3(0.0, 0.13, -0.05)) * vec3(1.4, 2.2, 0.7)) - 0.16;

    return min(min(fuselage, wings), canopy);
}

vec3 calcNormal(vec3 p) {
    const float e = 0.0025;
    vec2 k = vec2(1, -1);
    return normalize(
        k.xyy * sdShip(p + k.xyy * e) +
        k.yyx * sdShip(p + k.yyx * e) +
        k.yxy * sdShip(p + k.yxy * e) +
        k.xxx * sdShip(p + k.xxx * e)
    );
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

    float dist = 0.0;
    bool hit = false;
    vec3 p;
    for (int i = 0; i < 64; i++) {
        p = ro + rd * dist;
        vec3 sp = p - vec3(targetX, targetY, 0.2);
        sp.xy *= rot(-roll);
        sp.yz *= rot(-pitch);
        float d = sdShip(sp);
        if (d < 0.002) {
            hit = true;
            break;
        }
        dist += d;
        if (dist > 12.0) break;
    }

    vec3 col = bg;
    if (hit) {
        vec3 sp = p - vec3(targetX, targetY, 0.2);
        sp.xy *= rot(-roll);
        sp.yz *= rot(-pitch);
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
}
