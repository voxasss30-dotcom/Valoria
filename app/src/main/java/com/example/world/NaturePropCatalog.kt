package com.example.world

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * All 19 stylized low-poly Nature kit species extracted from Nature.zip.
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
) {
    PINE_TALL("pine_tall.vmesh", 1.85f, 0.92f, 1.38f, 0.44f, 0.14f, false, true),
    PINE_SLIM("pine_slim.vmesh", 1.55f, 0.90f, 1.35f, 0.44f, 0.16f, false, true),
    BROADLEAF_OAK("broadleaf_oak.vmesh", 1.80f, 0.88f, 1.28f, 0.38f, 0.13f, false, true),
    BROADLEAF_ROUND("broadleaf_round.vmesh", 1.65f, 0.88f, 1.25f, 0.38f, 0.12f, false, true),
    TWISTED_ANCIENT("twisted_ancient.vmesh", 2.30f, 0.72f, 1.02f, 0.34f, 0.08f, false, true),
    DEAD_TREE("dead_tree.vmesh", 1.35f, 0.75f, 1.15f, 0.56f, 0.04f, false, true),
    BUSH_COMMON("bush_common.vmesh", 0.82f, 0.85f, 1.35f, 0.46f, 0.08f, false, false),
    BUSH_FLOWERS("bush_flowers.vmesh", 0.82f, 0.82f, 1.26f, 0.44f, 0.08f, false, false),
    GRASS_CARPET("grass_carpet.vmesh", 0.36f, 0.88f, 1.18f, 0.44f, 0.09f, true, false),
    GRASS_SHORT("grass_short.vmesh", 0.32f, 0.28f, 0.44f, 0.46f, 0.10f, true, false),
    GRASS_TALL("grass_tall.vmesh", 0.38f, 0.36f, 0.56f, 0.46f, 0.14f, true, false),
    FERN("fern.vmesh", 0.52f, 0.44f, 0.72f, 0.46f, 0.12f, true, false),
    FLOWER_PATCH("flower_patch.vmesh", 0.32f, 0.28f, 0.42f, 0.40f, 0.10f, true, false),
    FLOWER_BLUE("flower_blue.vmesh", 0.32f, 0.26f, 0.40f, 0.40f, 0.10f, true, false),
    MUSHROOM("mushroom.vmesh", 0.24f, 0.75f, 1.22f, 0.36f, 0.0f, false, false),
    ROCK_MEDIUM_1("rock_medium_1.vmesh", 1.45f, 0.68f, 1.44f, 0.88f, 0.0f, false, true),
    ROCK_MEDIUM_2("rock_medium_2.vmesh", 1.35f, 0.65f, 1.40f, 0.88f, 0.0f, false, true),
    ROCK_MEDIUM_3("rock_medium_3.vmesh", 1.45f, 0.78f, 1.68f, 0.94f, 0.0f, false, true),
    PEBBLE_CLUSTER("pebble_cluster.vmesh", 0.50f, 1.35f, 2.35f, 0.65f, 0.0f, false, false),
    CLOUD_CLUSTER("cloud_cluster.vmesh", 2.0f, 1.0f, 1.0f, 99f, 0.0f, false, false),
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
 * Deterministic ecological placement engine adhering strictly to open-world rules:
 * - No trees or bushes underwater or on bare steep cliffs/roads.
 * - No floating rocks or tree roots (grounds & sinks base proportional to local slope).
 * - Dense short-grass carpet across grassy ground, keeping roads, beaches & rocky cliffs clean.
 */
object NaturePlacementEngine {

    fun generatePropsForChunk(
        lod: Int,
        cx: Int,
        cz: Int,
        chunkSizeM: Double,
        out: MutableList<PropInstance>,
    ) {
        out.clear()
        if (lod > 1) return // LOD 2 (1 km mountain horizon) stays clean faceted terrain

        val originX = cx * chunkSizeM
        val originZ = cz * chunkSizeM

        if (lod == 0) {
            // 1. Primary macro layer: trees, bushes, boulders (8x8 jittered cells = ~8m spacing)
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

            // 2. Dense short grass carpet layer covering grassy terrain (22x22 jittered ~2.9m cells)
            val grassCells = 22
            val grassStep = chunkSizeM / grassCells
            for (iz in 0 until grassCells) {
                for (ix in 0 until grassCells) {
                    val gx = cx.toLong() * grassCells + ix
                    val gz = cz.toLong() * grassCells + iz
                    val jx = (TerrainMath.hash2D(gx, gz, 4601L) - 0.5f) * 0.72f
                    val jz = (TerrainMath.hash2D(gx, gz, 4701L) - 0.5f) * 0.72f
                    val wx = originX + (ix + 0.5 + jx) * grassStep
                    val wz = originZ + (iz + 0.5 + jz) * grassStep
                    tryEmitGrassCarpet(wx, wz, gx, gz, out)
                }
            }

            // 3. Secondary small-detail accents: wildflowers, ferns, pebbles, mushrooms, rock tufts (11x11)
            val microCells = 11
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
            // LOD 1 (256m chunk): emit far trees & boulders so distant forests & hills feel full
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

    private fun tryEmitGrassCarpet(
        wx: Double,
        wz: Double,
        gx: Long,
        gz: Long,
        out: MutableList<PropInstance>,
    ) {
        val q = WorldGeography.sampleGroundQuick(wx, wz)
        // Skip water, wet beaches, high alpine granite, canyon slate, dirt trails, and bare steep rock
        if (q.height < 2.25f || q.height > 142f || q.slopeTan > 0.43f || q.roadWeight > 0.34f || q.inCanyonZone) {
            return
        }
        val r0 = TerrainMath.hash2D(gx, gz, 8401L)
        // 88% dense carpet coverage with subtle natural bare patches near rock/forest breaks
        if (r0 > 0.88f) return

        val rScale = TerrainMath.hash2D(gx, gz, 8413L)
        val rYaw = TerrainMath.hash2D(gx, gz, 8427L)
        val rTint = TerrainMath.hash2D(gx, gz, 8439L)
        emitProp(PropSpecies.GRASS_CARPET, wx, wz, q.height, q.slopeTan, rScale, rYaw, rTint, out)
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

        // Never place props underwater
        if (h < 0.15f) return

        // Keep immediate player spawn clear of tall trunks/boulders
        val distToSpawnSq = (wx - WorldConfig.SPAWN_X) * (wx - WorldConfig.SPAWN_X) +
            (wz - WorldConfig.SPAWN_Z) * (wz - WorldConfig.SPAWN_Z)
        val inSpawnClearing = distToSpawnSq < 11.5 * 11.5

        val r0 = TerrainMath.hash2D(gx, gz, 7001L)
        val rScale = TerrainMath.hash2D(gx, gz, 7013L)
        val rYaw = TerrainMath.hash2D(gx, gz, 7027L)
        val rTint = TerrainMath.hash2D(gx, gz, 7039L)
        val woodland = WorldGeography.sampleWoodlandMask(wx, wz)

        // Never block dirt trails with trees, bushes, or large rocks
        if (sample.roadWeight > 0.24f) return

        // 1. Shoreline rocks (above water level only)
        if (h < 2.6f) {
            if (slope <= 0.72f && r0 < 0.18f && !inSpawnClearing) {
                val sp = if (rTint > 0.5f) PropSpecies.ROCK_MEDIUM_2 else PropSpecies.ROCK_MEDIUM_1
                emitProp(sp, wx, wz, h, slope, rScale, rYaw, rTint, out)
            }
            return
        }

        // 2. Steep cliff ledges, alpine stone, & canyon rims: boulders & rare dead trees only
        if (slope > 0.44f || sample.kind == TerrainKind.CLIFF_ROCK || sample.kind == TerrainKind.CANYON_SLATE) {
            if (slope <= 0.90f && r0 < 0.17f && !inSpawnClearing) {
                val sp = if (sample.kind == TerrainKind.CANYON_SLATE && r0 < 0.03f && slope <= 0.56f) {
                    PropSpecies.DEAD_TREE
                } else {
                    PropSpecies.ROCK_MEDIUM_3
                }
                emitProp(sp, wx, wz, h, slope, rScale, rYaw, rTint, out)
            }
            return
        }

        // 3. High mountain ridges (> 155m stay crisp bare alpine rock with scattered boulders)
        if (h > 155f) {
            if (r0 < 0.14f) {
                emitProp(PropSpecies.ROCK_MEDIUM_3, wx, wz, h, slope, rScale, rYaw, rTint, out)
            }
            return
        }

        // 4. Forested slopes & groves vs sunny open meadows
        val treeDensity = when {
            h > 78f -> 0.38f * (1f - TerrainMath.smoothstep(125f, 155f, h))
            woodland > 0.56f -> 0.56f
            woodland > 0.42f -> 0.28f
            else -> 0.09f
        }

        if (!inSpawnClearing && r0 < treeDensity && slope <= 0.42f) {
            val species = selectTreeSpecies(h, woodland, rTint, slope)
            if (slope <= species.maxSlopeTan) {
                emitProp(species, wx, wz, h, slope, rScale, rYaw, rTint, out)
            }
            return
        }

        // 5. Bushes & natural meadow/forest boulders
        val bushChance = treeDensity + if (woodland > 0.45f) 0.18f else 0.12f
        if (!inSpawnClearing && r0 < bushChance && slope <= 0.45f) {
            val sp = if (woodland < 0.52f && rTint > 0.55f) PropSpecies.BUSH_FLOWERS else PropSpecies.BUSH_COMMON
            emitProp(sp, wx, wz, h, slope, rScale, rYaw, rTint, out)
            return
        }

        val rockChance = bushChance + 0.068f
        if (!inSpawnClearing && r0 < rockChance) {
            val sp = when {
                h > 55f -> PropSpecies.ROCK_MEDIUM_3
                rTint > 0.5f -> PropSpecies.ROCK_MEDIUM_1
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

        // Never place small ground details underwater or on sheer rock cliffs
        if (h < 0.08f || slope > 0.48f) return

        val r0 = TerrainMath.hash2D(gx, gz, 8001L)
        val rScale = TerrainMath.hash2D(gx, gz, 8013L)
        val rYaw = TerrainMath.hash2D(gx, gz, 8027L)
        val rTint = TerrainMath.hash2D(gx, gz, 8039L)

        // Shoreline & trail-edge pebbles + short coastal grass sprigs
        if (h < 2.2f || (sample.roadWeight in 0.16f..0.44f)) {
            if (r0 < 0.30f) {
                emitProp(PropSpecies.PEBBLE_CLUSTER, wx, wz, h, slope, rScale, rYaw, rTint, out)
            } else if (h > 1.35f && r0 < 0.46f && sample.roadWeight < 0.25f) {
                emitProp(PropSpecies.GRASS_SHORT, wx, wz, h, slope, rScale, rYaw, rTint, out)
            }
            return
        }

        if (sample.roadWeight > 0.40f || sample.kind == TerrainKind.CLIFF_ROCK || sample.kind == TerrainKind.CANYON_SLATE) {
            return
        }

        val woodland = WorldGeography.sampleWoodlandMask(wx, wz)

        if (woodland > 0.56f || h > 30f) {
            // Forest undergrowth: ferns, mushrooms, pebbles, and accent grass tufts
            when {
                r0 < 0.28f -> emitProp(PropSpecies.FERN, wx, wz, h, slope, rScale, rYaw, rTint, out)
                r0 < 0.38f -> emitProp(PropSpecies.GRASS_TALL, wx, wz, h, slope, rScale, rYaw, rTint, out)
                r0 < 0.47f && slope <= 0.35f -> emitProp(PropSpecies.MUSHROOM, wx, wz, h, slope, rScale, rYaw, rTint, out)
                r0 < 0.55f -> emitProp(PropSpecies.PEBBLE_CLUSTER, wx, wz, h, slope, rScale, rYaw, rTint, out)
            }
        } else {
            // Sunlit meadows: wildflower patches, pebble clusters, & gentle accent sprigs
            when {
                r0 < 0.22f && slope <= 0.38f -> {
                    val fl = if (rTint > 0.45f) PropSpecies.FLOWER_PATCH else PropSpecies.FLOWER_BLUE
                    emitProp(fl, wx, wz, h, slope, rScale, rYaw, rTint, out)
                }
                r0 < 0.30f -> emitProp(PropSpecies.PEBBLE_CLUSTER, wx, wz, h, slope, rScale, rYaw, rTint, out)
                r0 < 0.38f -> emitProp(PropSpecies.GRASS_SHORT, wx, wz, h, slope, rScale, rYaw, rTint, out)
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
        if (h < 3.0f || h > 152f || slope > 0.42f || sample.roadWeight > 0.25f) return

        val r0 = TerrainMath.hash2D(gx, gz, 9001L)
        val rScale = TerrainMath.hash2D(gx, gz, 9013L)
        val rYaw = TerrainMath.hash2D(gx, gz, 9027L)
        val rTint = TerrainMath.hash2D(gx, gz, 9039L)
        val woodland = WorldGeography.sampleWoodlandMask(wx, wz)

        val density = if (woodland > 0.54f) 0.52f else 0.14f
        if (r0 < density) {
            val sp = selectTreeSpecies(h, woodland, rTint, slope)
            if (sp.drawFarLod && slope <= sp.maxSlopeTan) {
                emitProp(sp, wx, wz, h, slope, rScale, rYaw, rTint, out)
            }
        } else if (r0 < density + 0.06f) {
            emitProp(PropSpecies.ROCK_MEDIUM_3, wx, wz, h, slope, rScale, rYaw, rTint, out)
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
                    rTint < 0.14f && slope <= 0.32f -> PropSpecies.TWISTED_ANCIENT
                    rTint < 0.46f -> PropSpecies.PINE_TALL
                    rTint < 0.74f -> PropSpecies.BROADLEAF_OAK
                    else -> PropSpecies.BROADLEAF_ROUND
                }
            }
            else -> {
                when {
                    rTint < 0.48f -> PropSpecies.BROADLEAF_ROUND
                    rTint < 0.82f -> PropSpecies.BROADLEAF_OAK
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
        // Sink base slightly proportional to radius * slope so no edge ever floats.
        // GRASS_CARPET already extends -0.32m below origin, so sink keeps short blades visible.
        val sink = if (species == PropSpecies.GRASS_CARPET) {
            0.07f
        } else {
            species.baseRadiusM * scale * slopeTan * 0.72f + 0.08f
        }
        val worldY = groundH - sink
        val tint = (rTint - 0.5f) * 0.12f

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
