package com.example.render

import android.opengl.GLES30
import android.util.Log

/**
 * OpenGL ES 3.0 GLSL shaders for Valoria's low-poly stylized terrain,
 * shallow-to-deep stylized water with shoreline foam, and sunlit sky dome.
 */
object Shaders {

    private const val TAG = "ValoriaShaders"

    const val TERRAIN_VERT = """#version 300 es
precision highp float;

layout(location = 0) in vec3 aLocalPos;
layout(location = 1) in vec3 aColor;
layout(location = 2) in float aAo;

uniform mat4 uViewProj;
uniform vec3 uChunkOffset;

out vec3 vRelPos;
out vec3 vColor;
out float vAo;
out float vDist;
out float vWorldY;

void main() {
    vec3 relPos = aLocalPos + uChunkOffset;
    vRelPos = relPos;
    vColor = aColor;
    vAo = aAo;
    vDist = length(relPos.xz);
    vWorldY = aLocalPos.y;
    gl_Position = uViewProj * vec4(relPos, 1.0);
}
"""

    const val TERRAIN_FRAG = """#version 300 es
precision highp float;

in vec3 vRelPos;
in vec3 vColor;
in float vAo;
in float vDist;
in float vWorldY;

uniform vec3 uSunDir;
uniform vec3 uFogColor;
uniform float uFogStart;
uniform float uFogEnd;

out vec4 fragColor;

void main() {
    // Screen-space derivatives produce crisp per-triangle flat normals
    vec3 dpdx = dFdx(vRelPos);
    vec3 dpdy = dFdy(vRelPos);
    vec3 faceNormal = normalize(cross(dpdx, dpdy));
    if (faceNormal.y < 0.0) {
        faceNormal = -faceNormal;
    }

    float nDotL = max(dot(faceNormal, uSunDir), 0.0);
    float hemi = clamp(faceNormal.y * 0.5 + 0.5, 0.0, 1.0);

    vec3 skyAmbient = mix(vec3(0.42, 0.49, 0.56), vec3(0.68, 0.80, 0.88), hemi);
    vec3 sunLight = vec3(1.06, 0.99, 0.88) * (nDotL * 0.68);
    vec3 bounceLight = vec3(0.22, 0.24, 0.18) * max(-faceNormal.y * 0.35 + 0.25, 0.0);

    vec3 lit = vColor * (skyAmbient * 0.62 + sunLight + bounceLight) * vAo;

    // Subtle sunlit atmospheric distance haze
    float fogFactor = clamp((vDist - uFogStart) / (uFogEnd - uFogStart), 0.0, 1.0);
    fogFactor = fogFactor * fogFactor * 0.92;
    vec3 finalRgb = mix(lit, uFogColor, fogFactor);

    fragColor = vec4(finalRgb, 1.0);
}
"""

    const val WATER_VERT = """#version 300 es
precision highp float;

layout(location = 0) in vec3 aLocalPos;
layout(location = 1) in float aDepth;

uniform mat4 uViewProj;
uniform vec3 uChunkOffset;
uniform float uTime;

out vec3 vRelPos;
out float vDepth;
out float vDist;

void main() {
    vec3 pos = aLocalPos;
    // Gentle stylized facet ripple scaled down near shoreline
    float rippleMask = clamp(aDepth * 0.45, 0.0, 1.0);
    float wave = sin(pos.x * 0.19 + uTime * 1.45) * 0.11 +
                 cos(pos.z * 0.17 + uTime * 1.15) * 0.10;
    pos.y += wave * rippleMask;

    vec3 relPos = pos + uChunkOffset;
    vRelPos = relPos;
    vDepth = aDepth;
    vDist = length(relPos.xz);
    gl_Position = uViewProj * vec4(relPos, 1.0);
}
"""

    const val WATER_FRAG = """#version 300 es
precision highp float;

in vec3 vRelPos;
in float vDepth;
in float vDist;

uniform vec3 uSunDir;
uniform vec3 uFogColor;
uniform float uFogStart;
uniform float uFogEnd;

out vec4 fragColor;

void main() {
    vec3 normal = normalize(cross(dFdx(vRelPos), dFdy(vRelPos)));
    if (normal.y < 0.0) {
        normal = -normal;
    }

    vec3 shallowCol = vec3(0.20, 0.80, 0.75);
    vec3 deepCol = vec3(0.09, 0.45, 0.64);
    float depthMix = clamp(vDepth / 5.5, 0.0, 1.0);
    vec3 baseWater = mix(shallowCol, deepCol, depthMix);

    // Crisp stylized shoreline foam band
    float foam = 1.0 - smoothstep(0.02, 0.58, vDepth);
    vec3 waterCol = mix(baseWater, vec3(0.93, 0.98, 0.99), foam * 0.88);

    vec3 viewDir = normalize(-vRelPos);
    vec3 halfVec = normalize(uSunDir + viewDir);
    float spec = pow(max(dot(normal, halfVec), 0.0), 42.0) * 0.45;
    float diff = max(dot(normal, uSunDir), 0.0) * 0.25 + 0.78;

    vec3 lit = waterCol * diff + vec3(1.0, 0.97, 0.90) * spec;
    float alpha = mix(0.62, 0.94, clamp(depthMix + foam * 0.5, 0.0, 1.0));

    float fogFactor = clamp((vDist - uFogStart) / (uFogEnd - uFogStart), 0.0, 1.0);
    fogFactor = fogFactor * fogFactor * 0.92;
    vec3 finalRgb = mix(lit, uFogColor, fogFactor);

    fragColor = vec4(finalRgb, mix(alpha, 1.0, fogFactor));
}
"""

    const val SKY_VERT = """#version 300 es
precision highp float;

layout(location = 0) in vec2 aNdc;

uniform mat4 uInvViewProj;

out vec3 vRayDir;

void main() {
    vec4 farPoint = uInvViewProj * vec4(aNdc, 1.0, 1.0);
    vRayDir = farPoint.xyz / farPoint.w;
    gl_Position = vec4(aNdc, 0.9999, 1.0);
}
"""

    const val SKY_FRAG = """#version 300 es
precision highp float;

in vec3 vRayDir;

uniform vec3 uSunDir;
uniform vec3 uFogColor;

out vec4 fragColor;

void main() {
    vec3 dir = normalize(vRayDir);
    float elev = clamp(dir.y, -0.2, 1.0);

    vec3 zenith = vec3(0.24, 0.64, 0.89);
    vec3 midSky = vec3(0.46, 0.80, 0.94);
    vec3 skyCol = mix(uFogColor, midSky, smoothstep(0.0, 0.22, elev));
    skyCol = mix(skyCol, zenith, smoothstep(0.18, 0.85, elev));

    // Soft stylized sun disc & warm halo
    float sunDot = max(dot(dir, normalize(uSunDir)), 0.0);
    float halo = pow(sunDot, 10.0) * 0.24;
    float disc = smoothstep(0.9975, 0.9992, sunDot) * 0.9;
    skyCol += vec3(1.0, 0.93, 0.72) * (halo + disc);

    fragColor = vec4(skyCol, 1.0);
}
"""

    fun compileProgram(vertSrc: String, fragSrc: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertSrc)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragSrc)
        val program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, vs)
        GLES30.glAttachShader(program, fs)
        GLES30.glLinkProgram(program)

        val linkStatus = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            val info = GLES30.glGetProgramInfoLog(program)
            Log.e(TAG, "Program link failed: $info")
            GLES30.glDeleteProgram(program)
        }
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        return program
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            val info = GLES30.glGetShaderInfoLog(shader)
            Log.e(TAG, "Shader compile failed: $info")
        }
        return shader
    }
}
