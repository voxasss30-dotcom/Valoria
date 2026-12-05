package com.example.world

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Zero-allocation deterministic procedural noise and geometry utilities.
 * Uses Double world inputs so grid hashing remains exact across 32+ km.
 */
object TerrainMath {

    private const val SEED_A = 1371913L
    private const val SEED_B = 982451653L

    @Suppress("NOTHING_TO_INLINE")
    inline fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    @Suppress("NOTHING_TO_INLINE")
    inline fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    fun hash2D(ix: Long, iz: Long, seed: Long = SEED_A): Float {
        var h = ix * 374761393L + iz * 668265263L + seed * 1442695041L
        h = (h xor (h ushr 13)) * 1274126177L
        h = h xor (h ushr 16)
        return ((h and 0xFFFFFFL).toFloat() / 16777215f)
    }

    fun valueNoise2D(x: Double, z: Double, seed: Long = SEED_A): Float {
        val fx = floor(x)
        val fz = floor(z)
        val ix = fx.toLong()
        val iz = fz.toLong()
        val ux = (x - fx).toFloat()
        val uz = (z - fz).toFloat()

        val sx = ux * ux * (3f - 2f * ux)
        val sz = uz * uz * (3f - 2f * uz)

        val n00 = hash2D(ix, iz, seed)
        val n10 = hash2D(ix + 1L, iz, seed)
        val n01 = hash2D(ix, iz + 1L, seed)
        val n11 = hash2D(ix + 1L, iz + 1L, seed)

        val nx0 = n00 + (n10 - n00) * sx
        val nx1 = n01 + (n11 - n01) * sx
        return nx0 + (nx1 - nx0) * sz
    }

    /** Signed value noise in [-1, 1]. */
    fun signedNoise2D(x: Double, z: Double, seed: Long = SEED_A): Float {
        return valueNoise2D(x, z, seed) * 2f - 1f
    }

    /** Multi-octave fractional Brownian motion in [-1, 1]. */
    fun fbm(
        x: Double,
        z: Double,
        octaves: Int,
        lacunarity: Double = 2.04,
        gain: Float = 0.5f,
        seed: Long = SEED_A,
    ): Float {
        var amp = 1f
        var freq = 1.0
        var sum = 0f
        var norm = 0f
        for (i in 0 until octaves) {
            sum += signedNoise2D(x * freq, z * freq, seed + i * 7919L) * amp
            norm += amp
            amp *= gain
            freq *= lacunarity
        }
        return if (norm > 0f) sum / norm else 0f
    }

    /** Ridged multifractal noise in [0, 1] for crisp mountain spines and cliffs. */
    fun ridgedFbm(
        x: Double,
        z: Double,
        octaves: Int,
        lacunarity: Double = 2.12,
        gain: Float = 0.52f,
        seed: Long = SEED_B,
    ): Float {
        var amp = 0.5f
        var freq = 1.0
        var sum = 0f
        var weight = 1f
        var norm = 0f
        for (i in 0 until octaves) {
            val n = 1f - abs(signedNoise2D(x * freq, z * freq, seed + i * 104729L))
            val signal = n * n * weight
            weight = (signal * 1.8f).coerceIn(0.15f, 1f)
            sum += signal * amp
            norm += amp
            amp *= gain
            freq *= lacunarity
        }
        return if (norm > 0f) (sum / norm).coerceIn(0f, 1f) else 0f
    }

    /** Minimum distance from point (px, pz) to line segment (ax, az)-(bx, bz). */
    fun distanceToSegment(
        px: Double,
        pz: Double,
        ax: Double,
        az: Double,
        bx: Double,
        bz: Double,
    ): Float {
        val abx = bx - ax
        val abz = bz - az
        val lenSq = abx * abx + abz * abz
        if (lenSq <= 1e-6) {
            val dx = px - ax
            val dz = pz - az
            return sqrt(dx * dx + dz * dz).toFloat()
        }
        val t = (((px - ax) * abx + (pz - az) * abz) / lenSq).coerceIn(0.0, 1.0)
        val cx = ax + t * abx
        val cz = az + t * abz
        val dx = px - cx
        val dz = pz - cz
        return sqrt(dx * dx + dz * dz).toFloat()
    }

    /**
     * Applies soft low-poly terracing to elevation transitions while preserving
     * smooth walkable ramps between steps.
     */
    fun softTerrace(value: Float, stepHeight: Float, sharpness: Float): Float {
        if (stepHeight <= 0.001f) return value
        val scaled = value / stepHeight
        val base = floor(scaled)
        val frac = scaled - base
        val s = smoothstep(0.5f - sharpness, 0.5f + sharpness, frac)
        return (base + s) * stepHeight
    }

    fun max4(a: Float, b: Float, c: Float, d: Float): Float = max(max(a, b), max(c, d))
    fun min4(a: Float, b: Float, c: Float, d: Float): Float = min(min(a, b), min(c, d))
}
