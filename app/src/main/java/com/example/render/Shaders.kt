package com.example.render

import android.opengl.GLES30
import android.util.Log

/**
 * OpenGL ES 3.0 GLSL shaders for Valoria's flat-shaded low-poly terrain,
 * GPU-instanced Nature kit props with 2D-Array texture maps, alpha-cutout leaf shadows,
 * volumetric underside/ground AO, interactive grass physics, water, and sunlit sky.
 */
object Shaders {

    private const val TAG = "ValoriaShaders"

    const val SHADOW_TERRAIN_VERT = """#version 300 es
precision highp float;

layout(location = 0) in vec3 aLocalPos;
layout(location = 1) in vec3 aColor;
layout(location = 2) in float aAo;

uniform mat4 uShadowViewProj;
uniform vec3 uChunkOffset;

void main() {
    vec3 relPos = aLocalPos + uChunkOffset;
    gl_Position = uShadowViewProj * vec4(relPos, 1.0);
}
"""

    const val SHADOW_PROP_VERT = """#version 300 es
precision highp float;

layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aColor;
layout(location = 2) in float aAo;
layout(location = 3) in vec4 aInstPosScale;
layout(location = 4) in vec4 aInstRotTint;
layout(location = 5) in vec2 aUv;
layout(location = 6) in float aTexLayer;

uniform mat4 uShadowViewProj;
uniform float uTime;

out vec2 vUv;
out float vTexLayer;

void main() {
    float sc = aInstPosScale.w;
    float sY = aInstRotTint.x;
    float cY = aInstRotTint.y;
    float windAmp = aInstRotTint.w;

    vec3 p = aPos * sc;
    if (windAmp > 0.001 && windAmp < 0.85 && aPos.y > 0.05) {
        float swayFactor = (windAmp > 0.085)
            ? clamp((aPos.y - 0.02) * 1.10, 0.0, 1.15)
            : clamp((aPos.y - 0.12) * 0.14, 0.0, 1.10);
        float phase = uTime * 1.9 + aInstPosScale.x * 0.22 + aInstPosScale.z * 0.19;
        p.x += sin(phase) * windAmp * swayFactor;
        p.z += cos(phase * 0.85) * windAmp * 0.65 * swayFactor;
    }

    vec3 rotated = vec3(p.x * cY - p.z * sY, p.y, p.x * sY + p.z * cY);
    vec3 relPos = rotated + aInstPosScale.xyz;
    vUv = aUv;
    vTexLayer = aTexLayer;
    gl_Position = uShadowViewProj * vec4(relPos, 1.0);
}
"""

    const val SHADOW_FRAG = """#version 300 es
precision mediump float;
void main() {
}
"""

    const val SHADOW_PROP_FRAG = """#version 300 es
precision highp float;

in vec2 vUv;
in float vTexLayer;

uniform highp sampler2DArray uNatureTex;

void main() {
    if (vTexLayer >= -0.5) {
        float a = texture(uNatureTex, vec3(vUv, floor(vTexLayer + 0.5))).a;
        if (a < 0.42) discard;
    }
}
"""

    const val TERRAIN_VERT = """#version 300 es
precision highp float;

layout(location = 0) in vec3 aLocalPos;
layout(location = 1) in vec3 aColor;
layout(location = 2) in float aAo;

uniform mat4 uViewProj;
uniform mat4 uShadowViewProj;
uniform vec3 uChunkOffset;

out vec3 vRelPos;
out vec3 vColor;
out float vAo;
out float vDist;
out vec4 vShadowCoord;

void main() {
    vec3 relPos = aLocalPos + uChunkOffset;
    vRelPos = relPos;
    vColor = aColor;
    vAo = aAo;
    vDist = length(relPos.xz);
    vShadowCoord = uShadowViewProj * vec4(relPos, 1.0);
    gl_Position = uViewProj * vec4(relPos, 1.0);
}
"""

    const val TERRAIN_FRAG = """#version 300 es
precision highp float;

in vec3 vRelPos;
in vec3 vColor;
in float vAo;
in float vDist;
in vec4 vShadowCoord;

uniform vec3 uSunDir;
uniform vec3 uFogColor;
uniform float uFogStart;
uniform float uFogEnd;
uniform float uShadowOpacity;
uniform int uHasShadowMap;
uniform highp sampler2DShadow uShadowMap;

out vec4 fragColor;

float sampleShadow(vec4 sc, float dist) {
    if (uHasShadowMap == 0) return 1.0;
    vec3 proj = sc.xyz / sc.w;
    proj = proj * 0.5 + 0.5;
    if (proj.x < 0.01 || proj.x > 0.99 || proj.y < 0.01 || proj.y > 0.99 || proj.z > 0.995) {
        return 1.0;
    }
    float texel = 1.0 / 1024.0;
    float s = 0.0;
    s += texture(uShadowMap, vec3(proj.xy + vec2(-texel, -texel), proj.z - 0.0012));
    s += texture(uShadowMap, vec3(proj.xy + vec2( texel, -texel), proj.z - 0.0012));
    s += texture(uShadowMap, vec3(proj.xy + vec2(-texel,  texel), proj.z - 0.0012));
    s += texture(uShadowMap, vec3(proj.xy + vec2( texel,  texel), proj.z - 0.0012));
    s *= 0.25;
    float boxFade = smoothstep(54.0, 68.0, dist);
    return mix(s, 1.0, boxFade);
}

void main() {
    vec3 dpdx = dFdx(vRelPos);
    vec3 dpdy = dFdy(vRelPos);
    vec3 faceNormal = normalize(cross(dpdx, dpdy));
    if (faceNormal.y < 0.0) {
        faceNormal = -faceNormal;
    }

    float nDotL = max(dot(faceNormal, uSunDir), 0.0);
    float hemi = clamp(faceNormal.y * 0.5 + 0.5, 0.0, 1.0);
    float shadowSample = sampleShadow(vShadowCoord, vDist);
    float sunVis = mix(1.0 - uShadowOpacity, 1.0, shadowSample);

    vec3 ambient = mix(vec3(0.32, 0.46, 0.52), vec3(0.47, 0.62, 0.62), hemi);
    vec3 sunLight = vec3(1.06, 0.99, 0.82) * (nDotL * 0.72 * sunVis);
    float aoShade = mix(1.0, vAo, 0.58);

    vec3 lit = vColor * (ambient + sunLight) * aoShade;
    lit = clamp(lit, 0.0, 1.0);

    float fogFactor = clamp((vDist - uFogStart) / (uFogEnd - uFogStart), 0.0, 1.0);
    fogFactor = fogFactor * fogFactor * 0.94;
    vec3 finalRgb = mix(lit, uFogColor, fogFactor);

    fragColor = vec4(finalRgb, 1.0);
}
"""

    const val PROP_VERT = """#version 300 es
precision highp float;

layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aColor;
layout(location = 2) in float aAo;

// Per-instance attributes (Camera-relative offset + scale, yaw + tint + wind phase)
layout(location = 3) in vec4 aInstPosScale; // xyz = relPos, w = scale
layout(location = 4) in vec4 aInstRotTint;  // x = sinYaw, y = cosYaw, z = tint, w = windAmp

// Nature texture array UV + layer index (-1.0 = pure vertex color)
layout(location = 5) in vec2 aUv;
layout(location = 6) in float aTexLayer;

uniform mat4 uViewProj;
uniform mat4 uShadowViewProj;
uniform float uTime;
uniform float uPropFadeStart;
uniform float uPropFadeEnd;
uniform vec4 uPlayerPhysics; // xy = moveDirXZ, z = walkCycleRad, w = moveSpeedNorm

out vec3 vRelPos;
out vec3 vColor;
out float vAo;
out float vDist;
out float vFoliageWrap;
out vec4 vShadowCoord;
out vec2 vUv;
out float vTexLayer;

void main() {
    float baseSc = aInstPosScale.w;
    float instDist = length(aInstPosScale.xz);
    float distScale = 1.0 - smoothstep(uPropFadeStart, uPropFadeEnd, instDist);
    float sc = baseSc * distScale;

    float sY = aInstRotTint.x;
    float cY = aInstRotTint.y;
    float tint = aInstRotTint.z;
    float windAmp = aInstRotTint.w;

    vec3 p = aPos * sc;

    // Wing animations: > 1.05 = butterfly flutter, 0.85..1.05 = gliding sky bird wingbeat
    if (windAmp > 1.05) {
        float flap = sin(uTime * 15.0 + aInstPosScale.x * 1.7 + aInstPosScale.z * 2.3);
        p.y += abs(p.x) * flap * 0.85;
    } else if (windAmp > 0.85) {
        float glideBeat = sin(uTime * 6.8 + aInstPosScale.x * 0.17 + aInstPosScale.z * 0.13);
        p.y += max(abs(p.x) - 0.12 * sc, 0.0) * glideBeat * 0.45;
    } else if (windAmp > 0.001 && aPos.y > 0.02) {
        // Gentle tree sway vs responsive grass/flower breeze sway anchored at ground root
        float swayFactor = (windAmp > 0.085)
            ? clamp((aPos.y - 0.02) * 1.10, 0.0, 1.15)
            : clamp((aPos.y - 0.12) * 0.14, 0.0, 1.15);
        float phase = uTime * 1.85 + aInstPosScale.x * 0.24 + aInstPosScale.z * 0.21;
        p.x += sin(phase) * windAmp * swayFactor * distScale;
        p.z += cos(phase * 0.85) * windAmp * 0.65 * swayFactor * distScale;
    }

    // Rotate around Y axis
    vec3 rotated = vec3(
        p.x * cY - p.z * sY,
        p.y,
        p.x * sY + p.z * cY
    );

    vec3 relPos = rotated + aInstPosScale.xyz;

    // Interactive grass & low-foliage walk physics around player feet (0, 0 in XZ)
    if (windAmp > 0.085 && windAmp < 0.85 && aPos.y > -0.05 && instDist < 4.4) {
        float playerDist = length(relPos.xz);
        if (playerDist < 2.40) {
            float push = smoothstep(2.40, 0.20, playerDist);
            vec2 away = playerDist > 0.02 ? (relPos.xz / playerDist) : uPlayerPhysics.xy;
            float flex = clamp((aPos.y + 0.05) * 2.1, 0.0, 1.0);
            float walkPulse = sin(uPlayerPhysics.z * 2.0 - playerDist * 3.4) * uPlayerPhysics.w;
            float bend = (push * 0.46 + walkPulse * push * 0.16) * flex;
            relPos.xz += away * bend;
            relPos.y -= push * 0.15 * flex;
        }
    }

    vRelPos = relPos;
    vColor = aColor * vec3(1.0 + tint, 1.0 + tint * 0.55, 1.0 - tint * 0.35);
    vAo = aAo;
    vDist = length(relPos.xz);
    float thinWrap = (windAmp > 0.085 && windAmp < 0.85) ? 1.0 : 0.0;
    float leafWrap = (aTexLayer >= 7.5) ? 0.65 : 0.0;
    vFoliageWrap = max(thinWrap, leafWrap);
    vUv = aUv;
    vTexLayer = aTexLayer;
    vShadowCoord = uShadowViewProj * vec4(relPos, 1.0);
    gl_Position = uViewProj * vec4(relPos, 1.0);
}
"""

    const val PROP_FRAG = """#version 300 es
precision highp float;

in vec3 vRelPos;
in vec3 vColor;
in float vAo;
in float vDist;
in float vFoliageWrap;
in vec4 vShadowCoord;
in vec2 vUv;
in float vTexLayer;

uniform vec3 uSunDir;
uniform vec3 uFogColor;
uniform float uFogStart;
uniform float uFogEnd;
uniform float uShadowOpacity;
uniform int uHasShadowMap;
uniform highp sampler2DShadow uShadowMap;
uniform highp sampler2DArray uNatureTex;

out vec4 fragColor;

float samplePropShadow(vec4 sc, float dist) {
    if (uHasShadowMap == 0) return 1.0;
    vec3 proj = sc.xyz / sc.w;
    proj = proj * 0.5 + 0.5;
    if (proj.x < 0.01 || proj.x > 0.99 || proj.y < 0.01 || proj.y > 0.99 || proj.z > 0.995) {
        return 1.0;
    }
    float texel = 1.0 / 1024.0;
    float s = 0.0;
    s += texture(uShadowMap, vec3(proj.xy + vec2(-texel, -texel), proj.z - 0.0022));
    s += texture(uShadowMap, vec3(proj.xy + vec2( texel, -texel), proj.z - 0.0022));
    s += texture(uShadowMap, vec3(proj.xy + vec2(-texel,  texel), proj.z - 0.0022));
    s += texture(uShadowMap, vec3(proj.xy + vec2( texel,  texel), proj.z - 0.0022));
    s *= 0.25;
    float boxFade = smoothstep(54.0, 68.0, dist);
    return mix(s, 1.0, boxFade);
}

void main() {
    vec3 albedo = vColor;
    if (vTexLayer >= -0.5) {
        vec4 tex = texture(uNatureTex, vec3(vUv, floor(vTexLayer + 0.5)));
        if (tex.a < 0.42) discard;
        albedo *= tex.rgb;
    }

    vec3 dpdx = dFdx(vRelPos);
    vec3 dpdy = dFdy(vRelPos);
    vec3 faceNormal = normalize(cross(dpdx, dpdy));

    float rawDot = dot(faceNormal, uSunDir);
    float nDotL = max(rawDot, 0.0);
    // Double-sided foliage & tree leaf cards get sunlit translucent wrap so canopies stay vibrant
    float foliageDiff = clamp(abs(rawDot) * 0.40 + 0.58, 0.44, 1.0);
    float diffTerm = mix(nDotL, foliageDiff, vFoliageWrap);

    float hemi = mix(clamp(faceNormal.y * 0.5 + 0.5, 0.0, 1.0), 0.76, vFoliageWrap);
    float shadowSample = samplePropShadow(vShadowCoord, vDist);
    float sunVis = mix(1.0 - uShadowOpacity, 1.0, shadowSample);

    vec3 shadowCol = mix(vec3(0.32, 0.46, 0.52), vec3(0.48, 0.63, 0.63), hemi);
    shadowCol = mix(shadowCol, vec3(0.48, 0.65, 0.44), vFoliageWrap * 0.55);
    vec3 sunCol = vec3(1.06, 0.99, 0.82) * (diffTerm * 0.74 * sunVis);
    float aoShade = mix(1.0, vAo, mix(0.65, 0.45, vFoliageWrap));

    vec3 lit = albedo * (shadowCol + sunCol) * aoShade;
    lit = clamp(lit, 0.0, 1.0);

    float fogFactor = clamp((vDist - uFogStart) / (uFogEnd - uFogStart), 0.0, 1.0);
    fogFactor = fogFactor * fogFactor * 0.94;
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

    vec3 shallowCol = vec3(0.18, 0.84, 0.78);
    vec3 deepCol = vec3(0.08, 0.46, 0.68);
    float depthMix = clamp(vDepth / 5.5, 0.0, 1.0);
    vec3 baseWater = mix(shallowCol, deepCol, depthMix);

    float foam = 1.0 - smoothstep(0.02, 0.62, vDepth);
    vec3 waterCol = mix(baseWater, vec3(0.95, 0.99, 1.0), foam * 0.90);

    vec3 viewDir = normalize(-vRelPos);
    vec3 halfVec = normalize(uSunDir + viewDir);
    float spec = pow(max(dot(normal, halfVec), 0.0), 42.0) * 0.50;
    float diff = max(dot(normal, uSunDir), 0.0) * 0.25 + 0.80;

    vec3 lit = waterCol * diff + vec3(1.0, 0.97, 0.90) * spec;
    float alpha = mix(0.64, 0.94, clamp(depthMix + foam * 0.5, 0.0, 1.0));

    float fogFactor = clamp((vDist - uFogStart) / (uFogEnd - uFogStart), 0.0, 1.0);
    fogFactor = fogFactor * fogFactor * 0.94;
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

    vec3 zenith = vec3(0.20, 0.60, 0.89);
    vec3 midSky = vec3(0.45, 0.80, 0.95);
    vec3 skyCol = mix(uFogColor, midSky, smoothstep(0.0, 0.20, elev));
    skyCol = mix(skyCol, zenith, smoothstep(0.18, 0.85, elev));

    float sunDot = max(dot(dir, normalize(uSunDir)), 0.0);
    float horizonGlow = pow(sunDot, 4.0) * (1.0 - smoothstep(0.0, 0.45, elev)) * 0.22;
    float halo = pow(sunDot, 11.0) * 0.26;
    float disc = smoothstep(0.9975, 0.9992, sunDot) * 0.95;
    skyCol += vec3(1.0, 0.92, 0.72) * (horizonGlow + halo + disc);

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
