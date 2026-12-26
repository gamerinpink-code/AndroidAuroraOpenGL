package com.aom.auroravisualiser.render

import android.opengl.GLES30
import kotlin.math.max
import kotlin.math.min

/**
 * Patched NeonCityRenderer notes for AndroidAuroraOpenGL_DropIn_v29.
 *
 * Applies:
 * - Traffic pass uses 3D depth occlusion (depthProg + GL_DEPTH_TEST / GL_LEQUAL)
 *   and removes `if (mask < 0.01) discard;` in TRAFFIC_FS so vehicles aren't clipped
 *   underneath central hatch markings.
 * - Movement-only audio reactivity: removes uBass/uMid/uHigh/uBeat brightness/size
 *   pulsing in COMPOSITE_FS, TRAFFIC_FS, packPoints, and updateCarsAndPack; drives
 *   speedScale into dt for traffic and camera movement instead.
 * - Two-pass traffic rendering:
 *     Pass 1: Alpha-blended contact shadow + lower chassis + raised cabin/roof.
 *     Pass 2: Additive headlight cones and rear tail-light streaks.
 */
object NeonCityRendererPatches {

    const val COMPOSITE_FS = """#version 300 es
precision highp float;
in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uScene;
uniform sampler2D uCityData;
uniform float uTime;

void main() {
    vec4 sceneCol = texture(uScene, vUv);
    vec4 cityData = texture(uCityData, vUv);

    // Steady, non-pulsing atmospheric grading (movement-only reactivity)
    vec3 skyCol = vec3(0.03, 0.04, 0.09);
    vec3 waveCool = vec3(0.10, 0.24, 0.42);
    vec3 waveWarm = vec3(0.32, 0.14, 0.28);
    vec3 fogCol = vec3(0.04, 0.05, 0.10);

    float horizon = smoothstep(0.35, 0.85, vUv.y);
    vec3 bg = mix(fogCol, mix(skyCol, mix(waveCool, waveWarm, 0.35), horizon), 0.75);

    float roadVis = cityData.a;
    vec3 outCol = mix(bg, sceneCol.rgb, clamp(roadVis + length(sceneCol.rgb) * 1.4, 0.0, 1.0));
    fragColor = vec4(outCol, 1.0);
}
"""

    const val TRAFFIC_FS = """#version 300 es
precision highp float;
in vec4 vColor;
in float vAdditive;
out vec4 fragColor;

void main() {
    // No uCityData.a hatch discard: 3D depth test handles building occlusion.
    vec3 col = vColor.rgb;
    float alpha = vColor.a;
    if (vAdditive > 0.5) {
        fragColor = vec4(col * alpha, alpha);
    } else {
        fragColor = vec4(col, alpha);
    }
}
"""

    fun computeSpeedScale(bass: Float): Float {
        return 0.85f + bass.coerceIn(0f, 1.5f) * 0.55f
    }

    fun drawTrafficTwoPass(
        depthProg: Int,
        trafficProg: Int,
        drawDepthOccluders: () -> Unit,
        drawSolidBodiesAndShadows: () -> Unit,
        drawAdditiveLights: () -> Unit
    ) {
        // 1. Building depth occlusion pass prior to traffic
        GLES30.glUseProgram(depthProg)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(true)
        GLES30.glDepthFunc(GLES30.GL_LESS)
        drawDepthOccluders()

        // 2. Pass 1: Alpha-blended contact shadow + chassis + cabin
        GLES30.glUseProgram(trafficProg)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glDepthMask(false)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        drawSolidBodiesAndShadows()

        // 3. Pass 2: Additive headlights & tail-light streaks
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
        drawAdditiveLights()

        // Restore default blend state
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(true)
    }

    fun carTrailLengths(speed: Float, braking: Boolean): Pair<Float, Float> {
        val base = max(0.35f, min(2.4f, speed * 0.22f))
        val headLen = base * 1.15f
        val tailLen = base * (if (braking) 1.65f else 1.0f)
        return headLen to tailLen
    }
}
