package com.example.world

/**
 * Core spatial constants for the Valoria 1,074 km² continuous landmass.
 * All horizontal coordinates use Double precision in meters around (0.0, 0.0)
 * so camera-relative rendering stays jitter-free across 32+ km.
 */
object WorldConfig {
    const val WORLD_HALF_EXTENT_M: Double = 16_384.0 // 32,768 m x 32,768 m = 1,073.74 km²
    const val OCEAN_HORIZON_HALF_M: Double = 24_000.0

    const val WATER_LEVEL_M: Float = 0.0f
    const val SHALLOW_WATER_STOP_M: Float = -0.85f

    const val PLAYER_EYE_HEIGHT_M: Float = 1.78f
    const val WALK_SPEED_MPS: Float = 11.0f
    const val MAX_WALKABLE_SLOPE_TAN: Float = 0.92f // ~42.6 degrees smooth slope climb
    const val HARD_CLIFF_SLOPE_TAN: Float = 1.18f   // ~49.7 degrees lateral wall slide

    // Elevated coastal valley terrace overlooking bay, river corridor, and distant mountain spine
    const val SPAWN_X: Double = 0.0
    const val SPAWN_Z: Double = 0.0
    const val SPAWN_YAW_RAD: Float = 0.18f // Facing north-northeast toward valley & ridges
    const val SPAWN_PITCH_RAD: Float = -0.06f
}
