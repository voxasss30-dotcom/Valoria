package com.example.render

import com.example.world.WorldConfig
import com.example.world.WorldGeography
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Thread-safe first-person navigation & camera smoothing controller.
 * - Uses Double world coordinates (worldX, worldZ) for jitter-free traversal across 1,074 km².
 * - Smooths touch-look input exponentially to eliminate 60Hz/120Hz touch-vs-VSync judder.
 * - Handles grounded slope climbing (~42 deg) and lateral cliff/water wall sliding.
 */
class PlayerController {

    @Volatile
    var worldX: Double = WorldConfig.SPAWN_X
        private set

    @Volatile
    var worldZ: Double = WorldConfig.SPAWN_Z
        private set

    @Volatile
    var worldY: Double = (WorldGeography.sampleHeight(WorldConfig.SPAWN_X, WorldConfig.SPAWN_Z) + WorldConfig.PLAYER_EYE_HEIGHT_M).toDouble()
        private set

    @Volatile
    var yawRad: Float = WorldConfig.SPAWN_YAW_RAD
        private set

    @Volatile
    var pitchRad: Float = WorldConfig.SPAWN_PITCH_RAD
        private set

    @Volatile
    var moveSpeedNorm: Float = 0f
        private set

    @Volatile
    var moveDirX: Float = 0f
        private set

    @Volatile
    var moveDirZ: Float = -1f
        private set

    @Volatile
    var walkCycleRad: Float = 0f
        private set

    private var targetYawRad: Float = WorldConfig.SPAWN_YAW_RAD
    private var targetPitchRad: Float = WorldConfig.SPAWN_PITCH_RAD

    // Lock-free touch accumulator (scaled fixed-point ints to avoid object allocations)
    private val pendingYawMicroRad = AtomicInteger(0)
    private val pendingPitchMicroRad = AtomicInteger(0)

    // Analog stick vector in [-1..1]
    private val analogInput = AtomicReference(AnalogVector(0f, 0f))

    data class AnalogVector(val x: Float, val y: Float)

    fun setAnalogInput(x: Float, y: Float) {
        val lenSq = x * x + y * y
        if (lenSq > 1f) {
            val inv = 1f / sqrt(lenSq)
            analogInput.set(AnalogVector(x * inv, y * inv))
        } else {
            analogInput.set(AnalogVector(x, y))
        }
    }

    fun addLookDelta(deltaYawRad: Float, deltaPitchRad: Float) {
        val yawMicro = (deltaYawRad * 1_000_000f).toInt()
        val pitchMicro = (deltaPitchRad * 1_000_000f).toInt()
        if (yawMicro != 0) pendingYawMicroRad.addAndGet(yawMicro)
        if (pitchMicro != 0) pendingPitchMicroRad.addAndGet(pitchMicro)
    }

    fun update(dtSeconds: Float) {
        val dt = dtSeconds.coerceIn(0.001f, 0.05f)

        // 1. Drain accumulated touch deltas and apply smooth exponential camera damping
        val dYaw = pendingYawMicroRad.getAndSet(0) / 1_000_000f
        val dPitch = pendingPitchMicroRad.getAndSet(0) / 1_000_000f

        targetYawRad += dYaw
        targetPitchRad = (targetPitchRad + dPitch).coerceIn(-1.32f, 1.32f)

        val lookAlpha = 1f - exp(-28f * dt)
        yawRad += (targetYawRad - yawRad) * lookAlpha
        pitchRad += (targetPitchRad - pitchRad) * lookAlpha

        // Keep yaw bounded neatly to prevent float drift over long play sessions
        val twoPi = (PI * 2.0).toFloat()
        if (yawRad > twoPi && targetYawRad > twoPi) {
            yawRad -= twoPi
            targetYawRad -= twoPi
        } else if (yawRad < -twoPi && targetYawRad < -twoPi) {
            yawRad += twoPi
            targetYawRad += twoPi
        }

        // 2. Grounded first-person movement from left-bottom analog stick
        val stick = analogInput.get()
        val magSq = stick.x * stick.x + stick.y * stick.y
        var movedDist = 0.0
        if (magSq > 0.002f) {
            // Camera forward in XZ: (sin(yaw), -cos(yaw)); right: (cos(yaw), sin(yaw))
            val sinY = sin(yawRad.toDouble())
            val cosY = cos(yawRad.toDouble())

            // stick.y > 0 is forward (up on stick), stick.x > 0 is right strafe
            val dirX = sinY * stick.y + cosY * stick.x
            val dirZ = -cosY * stick.y + sinY * stick.x
            val dirLen = sqrt(dirX * dirX + dirZ * dirZ).coerceAtLeast(0.001)
            moveDirX = (dirX / dirLen).toFloat()
            moveDirZ = (dirZ / dirLen).toFloat()

            val stepDist = WorldConfig.WALK_SPEED_MPS * dt
            val currGround = WorldGeography.sampleHeight(worldX, worldZ)

            val candidateX = (worldX + dirX * stepDist).coerceIn(
                -WorldConfig.WORLD_HALF_EXTENT_M + 20.0,
                WorldConfig.WORLD_HALF_EXTENT_M - 20.0,
            )
            val candidateZ = (worldZ + dirZ * stepDist).coerceIn(
                -WorldConfig.WORLD_HALF_EXTENT_M + 20.0,
                WorldConfig.WORLD_HALF_EXTENT_M - 20.0,
            )

            val nextGround = WorldGeography.sampleHeight(candidateX, candidateZ)
            val moveDist = sqrt((candidateX - worldX) * (candidateX - worldX) + (candidateZ - worldZ) * (candidateZ - worldZ)).toFloat()
            val slopeTan = if (moveDist > 0.001f) (nextGround - currGround) / moveDist else 0f

            val prevX = worldX
            val prevZ = worldZ
            if (nextGround >= WorldConfig.SHALLOW_WATER_STOP_M && slopeTan <= WorldConfig.HARD_CLIFF_SLOPE_TAN) {
                // Smooth slope climbing speed attenuation on steep inclines
                val climbScale = if (slopeTan > WorldConfig.MAX_WALKABLE_SLOPE_TAN) {
                    0.35f
                } else if (slopeTan > 0.35f) {
                    1f - (slopeTan - 0.35f) * 0.45f
                } else {
                    1f
                }
                worldX += (candidateX - worldX) * climbScale
                worldZ += (candidateZ - worldZ) * climbScale
            } else {
                // Slide smoothly along cliff wall or shoreline by testing X and Z axes independently
                val hX = WorldGeography.sampleHeight(candidateX, worldZ)
                val dxAbs = absDelta(candidateX, worldX)
                val slopeX = if (dxAbs > 0.001f) (hX - currGround) / dxAbs else 99f
                if (hX >= WorldConfig.SHALLOW_WATER_STOP_M && slopeX <= WorldConfig.HARD_CLIFF_SLOPE_TAN) {
                    worldX = candidateX
                }

                val hZ = WorldGeography.sampleHeight(worldX, candidateZ)
                val dzAbs = absDelta(candidateZ, worldZ)
                val slopeZ = if (dzAbs > 0.001f) (hZ - currGround) / dzAbs else 99f
                if (hZ >= WorldConfig.SHALLOW_WATER_STOP_M && slopeZ <= WorldConfig.HARD_CLIFF_SLOPE_TAN) {
                    worldZ = candidateZ
                }
            }
            movedDist = sqrt((worldX - prevX) * (worldX - prevX) + (worldZ - prevZ) * (worldZ - prevZ))
        }

        val instantSpeedNorm = ((movedDist / (WorldConfig.WALK_SPEED_MPS * dt)).toFloat()).coerceIn(0f, 1.2f)
        val speedAlpha = 1f - exp(-12f * dt)
        moveSpeedNorm += (instantSpeedNorm - moveSpeedNorm) * speedAlpha
        if (moveSpeedNorm > 0.04f) {
            walkCycleRad = (walkCycleRad + moveSpeedNorm * dt * 7.2f) % twoPi
        }

        // 3. Smooth vertical ground-clamp so low-poly facet edges never cause vertical snap
        val targetEyeY = (max(WorldGeography.sampleHeight(worldX, worldZ), WorldConfig.SHALLOW_WATER_STOP_M) + WorldConfig.PLAYER_EYE_HEIGHT_M).toDouble()
        val yAlpha = 1f - exp(-18f * dt).toDouble()
        worldY += (targetEyeY - worldY) * yAlpha
    }

    private fun absDelta(a: Double, b: Double): Float {
        val d = a - b
        return if (d < 0.0) (-d).toFloat() else d.toFloat()
    }
}
