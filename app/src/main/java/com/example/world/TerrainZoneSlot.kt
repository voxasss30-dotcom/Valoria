package com.example.world

/**
 * Neutral structural zone slot for shaping flat terraces, sheltered basins,
 * high plateaus, or recessed craters without locking narrative/lore details.
 * Stage 2+ asset kits and region definitions can query or extend these slots.
 */
enum class ZoneShape {
    FLAT_TERRACE,
    BASIN_CLEARING,
    RIDGE_PLATEAU,
    SUNKEN_CRATER,
}

data class TerrainZoneSlot(
    val id: String,
    val centerX: Double,
    val centerZ: Double,
    val flatRadiusM: Float,
    val blendRadiusM: Float,
    val targetElevationM: Float,
    val shape: ZoneShape,
)

enum class TerrainKind {
    OCEAN,
    SHORE_SAND,
    PLAINS_GRASS,
    DIRT_ROAD,
    WOODLAND_FLOOR,
    CLIFF_ROCK,
    CANYON_SLATE,
}

data class WorldSample(
    val height: Float,
    val roadWeight: Float,
    val slopeTan: Float,
    val ambientOcclusion: Float,
    val kind: TerrainKind,
    val r: Float,
    val g: Float,
    val b: Float,
)
