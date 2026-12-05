package com.example.world

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * All 36 Nature.zip 3D assets & companion low-poly environment models for Valoria.
 * Trees/bushes use real alpha-masked foliage cards (doubleSided = true); thin grass,
 * ferns, clover, flowers & reeds use windAmp 0.10..0.16 (sunlit translucent wrap + walk physics);
 * SKY_BIRD uses 0.95 (wingbeat) and BUTTERFLY uses 1.20 (flutter).
 */
enum class PropSpecies(
    val assetFile: String,
    val baseRadiusM: Float,
    val minScale: Float,
    val maxScale: Float,
    val maxSlopeTan: Float,
    val windAmp: Float,
    val doubleSided: Boolean,
    val drawFarLod: Boolean,
    val castsShadow: Boolean,
) {
    COMMON_TREE_1("common_tree_1.vmesh", 1.85f, 0.88f, 1.26f, 0.42f, 0.058f, true, true, true),
    COMMON_TREE_2("common_tree_2.vmesh", 1.75f, 0.90f, 1.28f, 0.42f, 0.055f, true, true, true),
    COMMON_TREE_3("common_tree_3.vmesh", 1.80f, 0.88f, 1.24f, 0.42f, 0.056f, true, true, true),
    PINE_TALL("pine_tall.vmesh", 2.15f, 0.88f, 1.26f, 0.45f, 0.062f, true, true, true),
    PINE_SLIM("pine_slim.vmesh", 2.00f, 0.88f, 1.28f, 0.45f, 0.064f, true, true, true),
    TWISTED_ANCIENT("twisted_ancient.vmesh", 2.35f, 0.78f, 1.06f, 0.38f, 0.045f, true, true, true),
    PALM_TREE("palm_tree.vmesh", 1.45f, 0.92f, 1.32f, 0.36f, 0.072f, true, true, true),
    DEAD_TREE("dead_tree.vmesh", 1.40f, 0.75f, 1.15f, 0.56f, 0.025f, false, true, true),
    BUSH_COMMON("bush_common.vmesh", 0.85f, 0.90f, 1.45f, 0.48f, 0.055f, true, false, true),
    BUSH_FLOWERS("bush_flowers.vmesh", 0.85f, 0.92f, 1.40f, 0.46f, 0.055f, true, false, true),
    GRASS_CARPET("grass_carpet.vmesh", 0.36f, 1.18f, 1.44f, 0.52f, 0.120f, true, false, false),
    GRASS_SHORT("grass_short.vmesh", 0.25f, 0.90f, 1.35f, 0.48f, 0.115f, true, false, false),
    GRASS_TALL("grass_tall.vmesh", 0.34f, 0.85f, 1.30f, 0.48f, 0.150f, true, false, false),
    GRASS_WISPY("grass_wispy.vmesh", 0.34f, 0.95f, 1.42f, 0.48f, 0.130f, true, false, false),
    FERN("fern.vmesh", 0.46f, 1.85f, 2.75f, 0.48f, 0.125f, true, false, false),
    CLOVER("clover.vmesh", 0.28f, 1.10f, 1.65f, 0.46f, 0.105f, true, false, false),
    PLANT_TROPICAL("plant_tropical.vmesh", 0.56f, 0.72f, 1.15f, 0.40f, 0.115f, true, false, false),
    FLOWER_PATCH("flower_patch.vmesh", 0.36f, 0.76f, 1.18f, 0.44f, 0.105f, true, false, false),
    FLOWER_COLORFUL("flower_colorful.vmesh", 0.38f, 0.78f, 1.20f, 0.44f, 0.105f, true, false, false),
    REED_CLUSTER("reed_cluster.vmesh", 0.55f, 0.85f, 1.30f, 0.42f, 0.140f, true, false, true),
    LILY_PAD("lily_pad.vmesh", 0.45f, 0.85f, 1.35f, 0.25f, 0.0f, true, false, false),
    MUSHROOM("mushroom.vmesh", 0.30f, 0.90f, 1.45f, 0.38f, 0.0f, false, false, false),
    MUSHROOM_SHELF("mushroom_shelf.vmesh", 0.42f, 0.85f, 1.35f, 0.42f, 0.0f, false, false, false),
    ROCK_MEDIUM_1("rock_medium_1.vmesh", 1.40f, 0.75f, 1.48f, 0.90f, 0.0f, false, true, true),
    ROCK_MEDIUM_2("rock_medium_2.vmesh", 1.35f, 0.75f, 1.45f, 0.90f, 0.0f, false, true, true),
    ROCK_MEDIUM_3("rock_medium_3.vmesh", 1.55f, 0.82f, 1.68f, 0.94f, 0.0f, false, true, true),
    ROCK_PATH_WIDE("rock_path_wide.vmesh", 0.85f, 1.05f, 1.38f, 0.34f, 0.0f, false, false, false),
    ROCK_PATH_SMALL("rock_path_small.vmesh", 0.52f, 1.00f, 1.35f, 0.36f, 0.0f, false, false, false),
    PEBBLE_ROUND("pebble_round.vmesh", 0.34f, 0.95f, 1.65f, 0.65f, 0.0f, false, false, false),
    PEBBLE_SQUARE("pebble_square.vmesh", 0.34f, 0.95f, 1.65f, 0.65f, 0.0f, false, false, false),
    STONE_MONOLITH("stone_monolith.vmesh", 1.05f, 0.85f, 1.38f, 0.44f, 0.0f, false, true, true),
    FALLEN_LOG("fallen_log.vmesh", 1.25f, 0.85f, 1.20f, 0.28f, 0.0f, false, false, true),
    TREE_STUMP("tree_stump.vmesh", 0.65f, 0.88f, 1.28f, 0.38f, 0.0f, false, false, true),
    BUTTERFLY("butterfly.vmesh", 0.20f, 0.85f, 1.35f, 99f, 1.20f, true, false, false),
    SKY_BIRD("sky_bird.vmesh", 0.80f, 1.35f, 2.15f, 99f, 0.95f, true, false, false),
    CLOUD_CLUSTER("cloud_cluster.vmesh", 2.0f, 1.0f, 1.0f, 99f, 0.0f, false, false, false),
}

data class PropInstance(
    val species: PropSpecies,
    val worldX: Double,
    val worldY: Float,
    val worldZ: Double,
    val sinYaw: Float,
    val cosYaw: Float,
    val scale: Float,
    val tint: Float,
)

/**
 * Ultra-fast 64x64 toroidal cache for dense zero-gap full-ground Nature grass carpet (1.42 m grid
 * with 2.0..2.4 m overlapping turf clusters) that smoothly tapers along paths and slopes.
 */
class GrassCarpetField {
    companion object {
        const val STEP_M = 1.42
        private const val CACHE_DIM = 64
        private const val CACHE_MASK = CACHE_DIM - 1
    }

    private val cachedGx = LongArray(CACHE_DIM * CACHE_DIM) { Long.MIN_VALUE }
    private val cachedGz = LongArray(CACHE_DIM * CACHE_DIM) { Long.MIN_VALUE }
    private val active = BooleanArray(CACHE_DIM * CACHE_DIM)
    private val worldX = DoubleArray(CACHE_DIM * CACHE_DIM)
    private val worldY = FloatArray(CACHE_DIM * CACHE_DIM)
    private val worldZ = DoubleArray(CACHE_DIM * CACHE_DIM)
    private val scale = FloatArray(CACHE_DIM * CACHE_DIM)
    private val sinYaw = FloatArray(CACHE_DIM * CACHE_DIM)
    private val cosYaw = FloatArray(CACHE_DIM * CACHE_DIM)
    private val tint = FloatArray(CACHE_DIM * CACHE_DIM)

    fun forEachVisible(
        camX: Double,
        camZ: Double,
        hFwdX: Float,
        hFwdZ: Float,
        radiusM: Float,
        emit: (wx: Double, wy: Float, wz: Double, sc: Float, sy: Float, cy: Float, tn: Float) -> Unit,
    ) {
        val cGx = kotlin.math.floor(camX / STEP_M).toLong()
        val cGz = kotlin.math.floor(camZ / STEP_M).toLong()
        val cellRad = kotlin.math.ceil(radiusM / STEP_M).toInt().coerceAtMost(31)
        val maxDistSq = radiusM * radiusM

        for (dz in -cellRad..cellRad) {
            val gz = cGz + dz
            for (dx in -cellRad..cellRad) {
                val gx = cGx + dx
                val slot = ((gz.toInt() and CACHE_MASK) shl 6) or (gx.toInt() and CACHE_MASK)
                if (cachedGx[slot] != gx || cachedGz[slot] != gz) {
                    populateCell(slot, gx, gz)
                }
                if (!active[slot]) continue

                val rx = (worldX[slot] - camX).toFloat()
                val rz = (worldZ[slot] - camZ).toFloat()
                val distSq = rx * rx + rz * rz
                if (distSq > maxDistSq) continue

                if (distSq > 90f && (rx * hFwdX + rz * hFwdZ) < -5.5f) continue

                emit(worldX[slot], worldY[slot], worldZ[slot], scale[slot], sinYaw[slot], cosYaw[slot], tint[slot])
            }
        }
    }

    private fun populateCell(slot: Int, gx: Long, gz: Long) {
        cachedGx[slot] = gx
        cachedGz[slot] = gz
        val jx = (TerrainMath.hash2D(gx, gz, 4601L) - 0.5f) * 0.44f
        val jz = (TerrainMath.hash2D(gx, gz, 4701L) - 0.5f) * 0.44f
        val wx = (gx + 0.5 + jx) * STEP_M
        val wz = (gz + 0.5 + jz) * STEP_M

        val q = WorldGeography.sampleGroundQuick(wx, wz)
        if (q.height < 2.20f || q.height > 144f || q.slopeTan > 0.52f || q.roadWeight > 0.54f || q.inCanyonZone) {
            active[slot] = false
            return
        }

        // Smooth grass border tapering near stone paths & hillside edges for seamless transitions
        val roadFade = 1f - TerrainMath.smoothstep(0.20f, 0.54f, q.roadWeight)
        val slopeFade = 1f - TerrainMath.smoothstep(0.32f, 0.52f, q.slopeTan)
        val shoreFade = TerrainMath.smoothstep(2.20f, 3.10f, q.height)
        val edgeScale = 0.45f + 0.55f * roadFade * slopeFade * shoreFade

        val rScale = TerrainMath.hash2D(gx, gz, 8413L)
        val rYaw = TerrainMath.hash2D(gx, gz, 8427L)
        val rTint = TerrainMath.hash2D(gx, gz, 8439L)
        val baseSc = PropSpecies.GRASS_CARPET.minScale +
            (PropSpecies.GRASS_CARPET.maxScale - PropSpecies.GRASS_CARPET.minScale) * rScale
        val sc = baseSc * edgeScale
        val yaw = (rYaw * 2.0 * PI).toFloat()

        active[slot] = true
        worldX[slot] = wx
        worldY[slot] = q.height - 0.04f
        worldZ[slot] = wz
        scale[slot] = sc
        sinYaw[slot] = sin(yaw.toDouble()).toFloat()
        cosYaw[slot] = cos(yaw.toDouble()).toFloat()
        tint[slot] = (rTint - 0.45f) * 0.12f
    }
}

/**
 * Deterministic ecological placement engine utilizing all 36 Nature.zip species & companions:
 * - Natural stone paths (ROCK_PATH_WIDE / ROCK_PATH_SMALL) flanked by pebbles, clover & wispy grass.
 * - Clean emerald spawn glade framed nearby by wildflowers, oaks, pines & distant landmarks.
 * - Water lilies on shallow water, reeds & tropical plants on coves/banks, ferns/mushrooms in forests.
 */
object NaturePlacementEngine {

    private const val STONE_CIRCLE_X = 72.0
    private const val STONE_CIRCLE_Z = -115.0

    fun generatePropsForChunk(
        lod: Int,
        cx: Int,
        cz: Int,
        chunkSizeM: Double,
        out: MutableList<PropInstance>,
    ) {
        out.clear()
        if (lod > 1) return

        val originX = cx * chunkSizeM
        val originZ = cz * chunkSizeM

        if (lod == 0) {
            if (STONE_CIRCLE_X >= originX && STONE_CIRCLE_X < originX + chunkSizeM &&
                STONE_CIRCLE_Z >= originZ && STONE_CIRCLE_Z < originZ + chunkSizeM
            ) {
                emitStoneCircleLandmark(out)
            }

            // 1. Macro layer: trees, twisted ancient trees, palms, boulders, logs, bushes (8x8 cells)
            val macroCells = 8
            val macroStep = chunkSizeM / macroCells
            for (iz in 0 until macroCells) {
                for (ix in 0 until macroCells) {
                    val gx = cx.toLong() * macroCells + ix
                    val gz = cz.toLong() * macroCells + iz
                    val jx = (TerrainMath.hash2D(gx, gz, 4101L) - 0.5f) * 0.82f
                    val jz = (TerrainMath.hash2D(gx, gz, 4201L) - 0.5f) * 0.82f
                    val wx = originX + (ix + 0.5 + jx) * macroStep
                    val wz = originZ + (iz + 0.5 + jz) * macroStep
                    tryEmitMacroProp(wx, wz, gx, gz, out)
                }
            }

            // 2. Micro layer: stone paths, pebbles, clover, flowers, ferns, mushrooms, reeds, lilies (12x12)
            val microCells = 12
            val microStep = chunkSizeM / microCells
            for (iz in 0 until microCells) {
                for (ix in 0 until microCells) {
                    val gx = cx.toLong() * microCells + ix
                    val gz = cz.toLong() * microCells + iz
                    val jx = (TerrainMath.hash2D(gx, gz, 5101L) - 0.5f) * 0.86f
                    val jz = (TerrainMath.hash2D(gx, gz, 5201L) - 0.5f) * 0.86f
                    val wx = originX + (ix + 0.5 + jx) * microStep
                    val wz = originZ + (iz + 0.5 + jz) * microStep
                    tryEmitMicroProp(wx, wz, gx, gz, out)
                }
            }
        } else {
            val farCells = 7
            val farStep = chunkSizeM / farCells
            for (iz in 0 until farCells) {
                for (ix in 0 until farCells) {
                    val gx = cx.toLong() * farCells + ix
                    val gz = cz.toLong() * farCells + iz
                    val jx = (TerrainMath.hash2D(gx, gz, 6101L) - 0.5f) * 0.80f
                    val jz = (TerrainMath.hash2D(gx, gz, 6201L) - 0.5f) * 0.80f
                    val wx = originX + (ix + 0.5 + jx) * farStep
                    val wz = originZ + (iz + 0.5 + jz) * farStep
                    tryEmitFarLodProp(wx, wz, gx, gz, out)
                }
            }
        }
    }

    private fun emitStoneCircleLandmark(out: MutableList<PropInstance>) {
        val ringCount = 9
        val radius = 10.5
        for (i in 0 until ringCount) {
            val ang = (2.0 * PI * i) / ringCount
            val wx = STONE_CIRCLE_X + cos(ang) * radius
            val wz = STONE_CIRCLE_Z + sin(ang) * radius
            val s = WorldGeography.sampleSurface(wx, wz, 2.5f)
            if (s.height < 2.5f || s.slopeTan > 0.42f || s.roadWeight > 0.35f) continue
            val rScale = TerrainMath.hash2D(i.toLong(), 31L, 9701L)
            val rTint = TerrainMath.hash2D(i.toLong(), 37L, 9719L)
            emitProp(PropSpecies.STONE_MONOLITH, wx, wz, s.height, s.slopeTan, rScale, (ang / (2.0 * PI)).toFloat(), rTint, out)
        }
    }

    private fun tryEmitMacroProp(
        wx: Double,
        wz: Double,
        gx: Long,
        gz: Long,
        out: MutableList<PropInstance>,
    ) {
        val sample = WorldGeography.sampleSurface(wx, wz, 3.0f)
        val h = sample.height
        val slope = sample.slopeTan

        if (h < 0.15f) return

        val distToSpawnSq = (wx - WorldConfig.SPAWN_X) * (wx - WorldConfig.SPAWN_X) +
            (wz - WorldConfig.SPAWN_Z) * (wz - WorldConfig.SPAWN_Z)
        val inSpawnClearing = distToSpawnSq < 11.5 * 11.5

        val r0 = TerrainMath.hash2D(gx, gz, 7001L)
        val rScale = TerrainMath.hash2D(gx, gz, 7013L)
        val rYaw = TerrainMath.hash2D(gx, gz, 7027L)
        val rTint = TerrainMath.hash2D(gx, gz, 7039L)
        val woodland = WorldGeography.sampleWoodlandMask(wx, wz)

        if (sample.roadWeight > 0.24f) return

        // 1. Sandy coves & coastal shore: palms + coastal rock formations
        if (h < 3.6f) {
            if (!inSpawnClearing && h in 0.9f..3.6f && slope <= 0.34f && r0 < 0.16f) {
                emitProp(PropSpecies.PALM_TREE, wx, wz, h, slope, rScale, rYaw, rTint, out)
            } else if (!inSpawnClearing && slope <= 0.72f && r0 < 0.30f) {
                val sp = when {
                    rTint > 0.66f -> PropSpecies.ROCK_MEDIUM_3
                    rTint > 0.33f -> PropSpecies.ROCK_MEDIUM_2
                    else -> PropSpecies.ROCK_MEDIUM_1
                }
                emitProp(sp, wx, wz, h, slope, rScale, rYaw, rTint, out)
            }
            return
        }

        // 2. Steep cliff ledges, alpine stone, & canyon rims: boulders & canyon dead trees
        if (slope > 0.44f || sample.kind == TerrainKind.CLIFF_ROCK || sample.kind == TerrainKind.CANYON_SLATE) {
            if (slope <= 0.90f && r0 < 0.22f && !inSpawnClearing) {
                val sp = when {
                    sample.kind == TerrainKind.CANYON_SLATE && r0 < 0.04f && slope <= 0.56f -> PropSpecies.DEAD_TREE
                    rTint > 0.52f -> PropSpecies.ROCK_MEDIUM_3
                    rTint > 0.26f -> PropSpecies.ROCK_MEDIUM_1
                    else -> PropSpecies.ROCK_MEDIUM_2
                }
                emitProp(sp, wx, wz, h, slope, rScale, rYaw, rTint, out)
            }
            return
        }

        // 3. High mountain ridges (> 155m)
        if (h > 155f) {
            if (r0 < 0.18f) {
                val sp = if (rTint > 0.45f) PropSpecies.ROCK_MEDIUM_3 else PropSpecies.ROCK_MEDIUM_1
                emitProp(sp, wx, wz, h, slope, rScale, rYaw, rTint, out)
            }
            return
        }

        // 4. Forested groves, crimson twisted elders, alpine pines, & sunlit clearings
        val treeDensity = when {
            h > 78f -> 0.40f * (1f - TerrainMath.smoothstep(125f, 155f, h))
            woodland > 0.56f -> 0.54f
            woodland > 0.42f -> 0.28f
            else -> 0.12f
        }

        if (!inSpawnClearing && r0 < treeDensity && slope <= 0.44f) {
            val species = selectTreeSpecies(h, woodland, rTint, slope)
            if (slope <= species.maxSlopeTan) {
                emitProp(species, wx, wz, h, slope, rScale, rYaw, rTint, out)
            }
            return
        }

        // 5. Lush bushes, fallen logs, tree stumps, monoliths, & boulders
        val bushThreshold = treeDensity + if (woodland > 0.45f) 0.17f else 0.14f
        if (!inSpawnClearing && r0 < bushThreshold && slope <= 0.46f) {
            val sp = if (woodland < 0.56f && rTint > 0.42f) PropSpecies.BUSH_FLOWERS else PropSpecies.BUSH_COMMON
            emitProp(sp, wx, wz, h, slope, rScale, rYaw, rTint, out)
            return
        }

        val detailThreshold = bushThreshold + 0.06f
        if (!inSpawnClearing && r0 < detailThreshold) {
            if (woodland > 0.54f && slope <= 0.28f && rTint > 0.52f) {
                emitProp(PropSpecies.FALLEN_LOG, wx, wz, h, slope, rScale, rYaw, rTint, out)
                return
            } else if (woodland > 0.48f && slope <= 0.36f) {
                emitProp(PropSpecies.TREE_STUMP, wx, wz, h, slope, rScale, rYaw, rTint, out)
                return
            } else if (slope <= 0.42f && rTint < 0.22f) {
                emitProp(PropSpecies.STONE_MONOLITH, wx, wz, h, slope, rScale, rYaw, rTint, out)
                return
            }
        }

        val rockThreshold = detailThreshold + 0.08f
        if (!inSpawnClearing && r0 < rockThreshold) {
            val sp = when {
                h > 55f || rTint > 0.65f -> PropSpecies.ROCK_MEDIUM_3
                rTint > 0.32f -> PropSpecies.ROCK_MEDIUM_1
                else -> PropSpecies.ROCK_MEDIUM_2
            }
            emitProp(sp, wx, wz, h, slope, rScale, rYaw, rTint, out)
        }
    }

    private fun tryEmitMicroProp(
        wx: Double,
        wz: Double,
        gx: Long,
        gz: Long,
        out: MutableList<PropInstance>,
    ) {
        val sample = WorldGeography.sampleSurface(wx, wz, 2.5f)
        val h = sample.height
        val slope = sample.slopeTan

        val r0 = TerrainMath.hash2D(gx, gz, 8001L)
        val rScale = TerrainMath.hash2D(gx, gz, 8013L)
        val rYaw = TerrainMath.hash2D(gx, gz, 8027L)
        val rTint = TerrainMath.hash2D(gx, gz, 8039L)

        // 1. Calm shallow water lilies
        if (h in -1.75f..-0.10f) {
            if (sample.kind != TerrainKind.CANYON_SLATE && slope <= 0.25f && r0 < 0.26f) {
                val scale = PropSpecies.LILY_PAD.minScale +
                    (PropSpecies.LILY_PAD.maxScale - PropSpecies.LILY_PAD.minScale) * rScale
                val yaw = (rYaw * 2.0 * PI).toFloat()
                out.add(
                    PropInstance(
                        species = PropSpecies.LILY_PAD,
                        worldX = wx,
                        worldY = WorldConfig.WATER_LEVEL_M + 0.01f,
                        worldZ = wz,
                        sinYaw = sin(yaw.toDouble()).toFloat(),
                        cosYaw = cos(yaw.toDouble()).toFloat(),
                        scale = scale,
                        tint = (rTint - 0.5f) * 0.12f,
                    ),
                )
            }
            return
        }

        if (h < 0.08f || slope > 0.48f) return

        // 2. Trail stepping stones (Nature.zip RockPath_Round_Wide & RockPath_Round_Small)
        if (sample.roadWeight > 0.48f) {
            if (slope <= 0.32f && r0 < 0.38f) {
                val sp = if (rTint > 0.46f) PropSpecies.ROCK_PATH_WIDE else PropSpecies.ROCK_PATH_SMALL
                emitProp(sp, wx, wz, h, slope, rScale, rYaw, rTint, out)
            }
            return
        }

        // 3. Trail borders & shorelines: natural transition with clover, pebbles, wispy grass, reeds & tropical plants
        if (sample.roadWeight in 0.18f..0.48f) {
            when {
                r0 < 0.24f -> emitProp(if (rTint > 0.5f) PropSpecies.PEBBLE_ROUND else PropSpecies.PEBBLE_SQUARE, wx, wz, h, slope, rScale, rYaw, rTint, out)
                r0 < 0.46f -> emitProp(PropSpecies.CLOVER, wx, wz, h, slope, rScale, rYaw, rTint, out)
                r0 < 0.64f -> emitProp(PropSpecies.GRASS_WISPY, wx, wz, h, slope, rScale, rYaw, rTint, out)
                r0 < 0.78f && slope <= 0.38f -> emitProp(PropSpecies.FLOWER_PATCH, wx, wz, h, slope, rScale, rYaw, rTint, out)
            }
            return
        }

        if (h < 2.25f) {
            when {
                h in 0.08f..1.45f && slope <= 0.40f && r0 < 0.34f -> emitProp(PropSpecies.REED_CLUSTER, wx, wz, h, slope, rScale, rYaw, rTint, out)
                h in 1.15f..2.25f && slope <= 0.38f && r0 < 0.50f -> emitProp(PropSpecies.PLANT_TROPICAL, wx, wz, h, slope, rScale, rYaw, rTint, out)
                r0 < 0.64f -> emitProp(if (rTint > 0.5f) PropSpecies.PEBBLE_ROUND else PropSpecies.PEBBLE_SQUARE, wx, wz, h, slope, rScale, rYaw, rTint, out)
            }
            return
        }

        if (sample.kind == TerrainKind.CLIFF_ROCK || sample.kind == TerrainKind.CANYON_SLATE) {
            return
        }

        val woodland = WorldGeography.sampleWoodlandMask(wx, wz)

        if (woodland > 0.56f || h > 30f) {
            // Woodland floor: ferns, wispy/tall grass, common & shelf mushrooms, clover, pebbles
            when {
                r0 < 0.24f -> emitProp(PropSpecies.FERN, wx, wz, h, slope, rScale, rYaw, rTint, out)
                r0 < 0.36f -> emitProp(PropSpecies.GRASS_TALL, wx, wz, h, slope, rScale, rYaw, rTint, out)
                r0 < 0.46f -> emitProp(PropSpecies.GRASS_WISPY, wx, wz, h, slope, rScale, rYaw, rTint, out)
                r0 < 0.55f && slope <= 0.36f -> emitProp(
                    if (rTint > 0.42f) PropSpecies.MUSHROOM else PropSpecies.MUSHROOM_SHELF,
                    wx, wz, h, slope, rScale, rYaw, rTint, out,
                )
                r0 < 0.63f -> emitProp(PropSpecies.CLOVER, wx, wz, h, slope, rScale, rYaw, rTint, out)
                r0 < 0.70f -> emitProp(if (rTint > 0.5f) PropSpecies.PEBBLE_ROUND else PropSpecies.PEBBLE_SQUARE, wx, wz, h, slope, rScale, rYaw, rTint, out)
            }
        } else {
            // Sunlit bright meadows: colorful & white flower groups, clover carpets, wispy/tall/short grass & pebbles
            when {
                r0 < 0.28f && slope <= 0.42f -> {
                    val fl = if (rTint < 0.55f) PropSpecies.FLOWER_COLORFUL else PropSpecies.FLOWER_PATCH
                    emitProp(fl, wx, wz, h, slope, rScale, rYaw, rTint, out)
                }
                r0 < 0.44f -> emitProp(PropSpecies.CLOVER, wx, wz, h, slope, rScale, rYaw, rTint, out)
                r0 < 0.56f -> emitProp(PropSpecies.GRASS_WISPY, wx, wz, h, slope, rScale, rYaw, rTint, out)
                r0 < 0.66f -> emitProp(PropSpecies.GRASS_TALL, wx, wz, h, slope, rScale, rYaw, rTint, out)
                r0 < 0.74f -> emitProp(PropSpecies.GRASS_SHORT, wx, wz, h, slope, rScale, rYaw, rTint, out)
                r0 < 0.80f -> emitProp(if (rTint > 0.5f) PropSpecies.PEBBLE_ROUND else PropSpecies.PEBBLE_SQUARE, wx, wz, h, slope, rScale, rYaw, rTint, out)
            }
        }
    }

    private fun tryEmitFarLodProp(
        wx: Double,
        wz: Double,
        gx: Long,
        gz: Long,
        out: MutableList<PropInstance>,
    ) {
        val sample = WorldGeography.sampleSurface(wx, wz, 8.0f)
        val h = sample.height
        val slope = sample.slopeTan
        if (h < 1.2f || h > 152f || slope > 0.44f || sample.roadWeight > 0.25f) return

        val r0 = TerrainMath.hash2D(gx, gz, 9001L)
        val rScale = TerrainMath.hash2D(gx, gz, 9013L)
        val rYaw = TerrainMath.hash2D(gx, gz, 9027L)
        val rTint = TerrainMath.hash2D(gx, gz, 9039L)

        if (h < 3.6f) {
            if (slope <= 0.34f && r0 < 0.16f) {
                emitProp(PropSpecies.PALM_TREE, wx, wz, h, slope, rScale, rYaw, rTint, out)
            }
            return
        }

        val woodland = WorldGeography.sampleWoodlandMask(wx, wz)
        val density = if (woodland > 0.54f) 0.52f else 0.15f
        if (r0 < density) {
            val sp = selectTreeSpecies(h, woodland, rTint, slope)
            if (sp.drawFarLod && slope <= sp.maxSlopeTan) {
                emitProp(sp, wx, wz, h, slope, rScale, rYaw, rTint, out)
            }
        } else if (r0 < density + 0.065f) {
            val sp = if (rTint > 0.50f) PropSpecies.ROCK_MEDIUM_3 else PropSpecies.ROCK_MEDIUM_1
            emitProp(sp, wx, wz, h, slope, rScale, rYaw, rTint, out)
        }
    }

    private fun selectTreeSpecies(
        height: Float,
        woodland: Float,
        rTint: Float,
        slope: Float,
    ): PropSpecies {
        return when {
            height > 68f || slope > 0.34f -> {
                if (rTint > 0.48f) PropSpecies.PINE_TALL else PropSpecies.PINE_SLIM
            }
            woodland > 0.64f -> {
                when {
                    rTint < 0.13f && slope <= 0.36f -> PropSpecies.TWISTED_ANCIENT
                    rTint < 0.35f -> PropSpecies.PINE_TALL
                    rTint < 0.55f -> PropSpecies.COMMON_TREE_1
                    rTint < 0.78f -> PropSpecies.COMMON_TREE_2
                    else -> PropSpecies.COMMON_TREE_3
                }
            }
            else -> {
                when {
                    rTint < 0.09f && slope <= 0.36f -> PropSpecies.TWISTED_ANCIENT
                    rTint < 0.38f -> PropSpecies.COMMON_TREE_1
                    rTint < 0.66f -> PropSpecies.COMMON_TREE_2
                    rTint < 0.88f -> PropSpecies.COMMON_TREE_3
                    else -> PropSpecies.PINE_SLIM
                }
            }
        }
    }

    private fun emitProp(
        species: PropSpecies,
        wx: Double,
        wz: Double,
        groundH: Float,
        slopeTan: Float,
        rScale: Float,
        rYaw: Float,
        rTint: Float,
        out: MutableList<PropInstance>,
    ) {
        val scale = species.minScale + (species.maxScale - species.minScale) * rScale
        val yaw = (rYaw * 2.0 * PI).toFloat()
        val sink = when (species) {
            PropSpecies.GRASS_CARPET -> 0.04f
            PropSpecies.ROCK_PATH_WIDE,
            PropSpecies.ROCK_PATH_SMALL -> 0.01f
            PropSpecies.PEBBLE_ROUND,
            PropSpecies.PEBBLE_SQUARE -> 0.02f
            else -> species.baseRadiusM * scale * slopeTan * 0.68f + 0.06f
        }
        val worldY = groundH - sink
        val tint = (rTint - 0.5f) * 0.10f

        out.add(
            PropInstance(
                species = species,
                worldX = wx,
                worldY = worldY,
                worldZ = wz,
                sinYaw = sin(yaw.toDouble()).toFloat(),
                cosYaw = cos(yaw.toDouble()).toFloat(),
                scale = scale,
                tint = tint,
            ),
        )
    }
}
