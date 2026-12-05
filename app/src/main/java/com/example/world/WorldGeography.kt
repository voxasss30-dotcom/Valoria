package com.example.world

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Deterministic 1,074 km² (32,768 m x 32,768 m) structural terrain kernel for Valoria.
 * Produces one continuous landmass bounded by outer ocean, threaded with inland lakes,
 * river valleys, dirt trail corridors, terraced pads, steep cliffs, and mountain spines.
 * Strictly terrain only (no snow, trees, rocks, or props in Stage 1).
 */
object WorldGeography {

    /**
     * Mutable-ready structural terrain slots providing flat pads, sheltered basins,
     * high overlooks, and recessed canyon floors for future Stage 2+ placement.
     */
    val zoneSlots: List<TerrainZoneSlot> = listOf(
        TerrainZoneSlot(
            id = "slot_spawn_terrace",
            centerX = 0.0,
            centerZ = 0.0,
            flatRadiusM = 58f,
            blendRadiusM = 170f,
            targetElevationM = 14.5f,
            shape = ZoneShape.FLAT_TERRACE,
        ),
        TerrainZoneSlot(
            id = "slot_south_cove_terrace",
            centerX = 240.0,
            centerZ = 920.0,
            flatRadiusM = 48f,
            blendRadiusM = 150f,
            targetElevationM = 4.2f,
            shape = ZoneShape.FLAT_TERRACE,
        ),
        TerrainZoneSlot(
            id = "slot_central_crossroads",
            centerX = 180.0,
            centerZ = -1_450.0,
            flatRadiusM = 75f,
            blendRadiusM = 230f,
            targetElevationM = 22.0f,
            shape = ZoneShape.FLAT_TERRACE,
        ),
        TerrainZoneSlot(
            id = "slot_west_woodland_basin",
            centerX = -3_400.0,
            centerZ = -1_800.0,
            flatRadiusM = 220f,
            blendRadiusM = 560f,
            targetElevationM = 28.0f,
            shape = ZoneShape.BASIN_CLEARING,
        ),
        TerrainZoneSlot(
            id = "slot_southwest_lakeside",
            centerX = -2_100.0,
            centerZ = 1_100.0,
            flatRadiusM = 85f,
            blendRadiusM = 260f,
            targetElevationM = 7.5f,
            shape = ZoneShape.FLAT_TERRACE,
        ),
        TerrainZoneSlot(
            id = "slot_north_ridge_overlook",
            centerX = 1_350.0,
            centerZ = -3_900.0,
            flatRadiusM = 65f,
            blendRadiusM = 280f,
            targetElevationM = 96.0f,
            shape = ZoneShape.RIDGE_PLATEAU,
        ),
        TerrainZoneSlot(
            id = "slot_east_sunken_rift",
            centerX = 5_200.0,
            centerZ = -1_100.0,
            flatRadiusM = 150f,
            blendRadiusM = 440f,
            targetElevationM = -18.0f,
            shape = ZoneShape.SUNKEN_CRATER,
        ),
        TerrainZoneSlot(
            id = "slot_southeast_plateau",
            centerX = 4_100.0,
            centerZ = 2_600.0,
            flatRadiusM = 95f,
            blendRadiusM = 320f,
            targetElevationM = 54.0f,
            shape = ZoneShape.RIDGE_PLATEAU,
        ),
    )

    private data class TrailSegment(
        val ax: Double,
        val az: Double,
        val bx: Double,
        val bz: Double,
        val widthM: Float,
    )

    // Interconnected dirt-trail corridors linking major structural terraces and passes
    private val trailNetwork: List<TrailSegment> = listOf(
        TrailSegment(0.0, 0.0, 240.0, 920.0, 12f),
        TrailSegment(0.0, 0.0, 110.0, -720.0, 13f),
        TrailSegment(110.0, -720.0, 180.0, -1_450.0, 13f),
        TrailSegment(180.0, -1_450.0, -1_200.0, -1_620.0, 12f),
        TrailSegment(-1_200.0, -1_620.0, -3_400.0, -1_800.0, 11f),
        TrailSegment(0.0, 0.0, -1_050.0, 560.0, 11f),
        TrailSegment(-1_050.0, 560.0, -2_100.0, 1_100.0, 11f),
        TrailSegment(180.0, -1_450.0, 820.0, -2_700.0, 12f),
        TrailSegment(820.0, -2_700.0, 1_350.0, -3_900.0, 11f),
        TrailSegment(180.0, -1_450.0, 2_550.0, -1_320.0, 12f),
        TrailSegment(2_550.0, -1_320.0, 4_650.0, -1_140.0, 11f),
        TrailSegment(2_550.0, -1_320.0, 3_400.0, 820.0, 11f),
        TrailSegment(3_400.0, 820.0, 4_100.0, 2_600.0, 11f),
    )

    /**
     * Fast elevation-only query (zero object allocations) used by chunk meshers,
     * slope probes, and player ground-clamping.
     */
    fun sampleHeight(x: Double, z: Double): Float {
        // 1. Continental outer ocean envelope (single massive ~32.7 km landmass)
        val angle = atan2(z, x)
        val coastJitter = (cos(angle * 3.0) * 850.0 + sin(angle * 5.0 + 1.1) * 520.0)
        val radialDist = sqrt(x * x + z * z) + coastJitter +
            TerrainMath.fbm(x * 0.00018, z * 0.00018, octaves = 3, seed = 41L) * 1400f
        val coastMask = 1f - TerrainMath.smoothstep(
            (WorldConfig.WORLD_HALF_EXTENT_M - 1_750.0).toFloat(),
            (WorldConfig.WORLD_HALF_EXTENT_M + 450.0).toFloat(),
            radialDist.toFloat(),
        )
        if (coastMask <= 0.0001f) {
            return -14.0f
        }

        // 2. Broad rolling open-world terrain (wide valleys, hills, woodland ground)
        val macroBase = TerrainMath.fbm(x * 0.00014, z * 0.00014, octaves = 4, seed = 101L)
        val mediumHills = TerrainMath.fbm(x * 0.00075, z * 0.00075, octaves = 3, seed = 211L)
        val microFacet = TerrainMath.fbm(x * 0.0042, z * 0.0042, octaves = 2, seed = 307L)

        // Keep most of the continent walkable & rolling (8 to 52m), gently terraced
        var height = 16.0f + macroBase * 24.0f + mediumHills * 14.0f + microFacet * 2.1f
        height = TerrainMath.lerp(height, TerrainMath.softTerrace(height, 7.5f, 0.24f), 0.32f)

        // 3. Dramatic northern & far-eastern mountain ranges + sharp ridges (no snow)
        val northFactor = TerrainMath.smoothstep(-1_600f, -6_200f, z.toFloat())
        val eastRidgeFactor = TerrainMath.smoothstep(3_600f, 8_200f, x.toFloat()) *
            TerrainMath.smoothstep(1_800f, -3_800f, z.toFloat())
        val westWallFactor = TerrainMath.smoothstep(-5_800f, -9_800f, x.toFloat())
        val mountainMask = max(northFactor, max(eastRidgeFactor * 0.85f, westWallFactor * 0.72f))

        if (mountainMask > 0.001f) {
            val ridge = TerrainMath.ridgedFbm(x * 0.00042, z * 0.00042, octaves = 4, seed = 409L)
            val subRidge = TerrainMath.ridgedFbm(x * 0.00135, z * 0.00135, octaves = 2, seed = 503L)
            val peakBoost = (ridge * 240.0f + subRidge * 52.0f) * mountainMask * mountainMask
            height += peakBoost
        }

        // 4. Sculpted coastal bay inlet south of spawn (visible turquoise water horizon from spawn)
        val bayCenterX = 480.0 + sin(z * 0.0018) * 180.0
        val dxBay = (x - bayCenterX).toFloat()
        val dzBay = (z - 1_450.0).toFloat()
        val bayDist = sqrt(dxBay * dxBay * 0.65f + dzBay * dzBay * 0.32f)
        val bayCarve = 1f - TerrainMath.smoothstep(220f, 760f, bayDist)
        if (bayCarve > 0.001f && z > 620.0) {
            height -= bayCarve * 28.0f
        }

        // 5. Winding main river valley carving north-to-south into the bay
        val riverPathX = 280.0 + sin(z * 0.0014) * 260.0 + cos(z * 0.00055) * 140.0
        val riverDist = abs(x - riverPathX).toFloat()
        val riverNorthFade = TerrainMath.smoothstep(-3_600f, -2_100f, z.toFloat())
        val riverHalfWidth = 34f + TerrainMath.smoothstep(-1_200f, 1_300f, z.toFloat()) * 26f
        if (riverNorthFade > 0.001f && riverDist < riverHalfWidth + 140f) {
            val channelCut = 1f - TerrainMath.smoothstep(riverHalfWidth * 0.55f, riverHalfWidth + 120f, riverDist)
            val bedDepth = 1f - TerrainMath.smoothstep(riverHalfWidth * 0.35f, riverHalfWidth, riverDist)
            height = TerrainMath.lerp(height, 4.5f, channelCut * 0.72f * riverNorthFade)
            height -= bedDepth * 9.5f * riverNorthFade
        }

        // 6. Tranquil inland lake nestled in the southwest valley
        val lakeDx = (x + 2_550.0).toFloat()
        val lakeDz = (z - 1_280.0).toFloat()
        val lakeDist = sqrt(lakeDx * lakeDx * 0.78f + lakeDz * lakeDz * 1.05f)
        val lakeMask = 1f - TerrainMath.smoothstep(210f, 520f, lakeDist)
        if (lakeMask > 0.001f) {
            height = TerrainMath.lerp(height, -6.5f, lakeMask)
        }

        // 7. Apply structural zone slots (flat terraces, forest basin, ridge overlooks, sunken rift)
        for (i in zoneSlots.indices) {
            val slot = zoneSlots[i]
            val sdx = (x - slot.centerX).toFloat()
            val sdz = (z - slot.centerZ).toFloat()
            val d = sqrt(sdx * sdx + sdz * sdz)
            if (d < slot.blendRadiusM) {
                val blend = 1f - TerrainMath.smoothstep(slot.flatRadiusM, slot.blendRadiusM, d)
                height = when (slot.shape) {
                    ZoneShape.SUNKEN_CRATER -> {
                        val rim = TerrainMath.smoothstep(slot.flatRadiusM, (slot.flatRadiusM + slot.blendRadiusM) * 0.52f, d) *
                            (1f - TerrainMath.smoothstep((slot.flatRadiusM + slot.blendRadiusM) * 0.52f, slot.blendRadiusM, d))
                        TerrainMath.lerp(height, slot.targetElevationM, blend) + rim * 26.0f
                    }
                    ZoneShape.BASIN_CLEARING -> {
                        val gentleUndulation = microFacet * 1.4f
                        TerrainMath.lerp(height, slot.targetElevationM + gentleUndulation, blend * 0.92f)
                    }
                    else -> TerrainMath.lerp(height, slot.targetElevationM, blend)
                }
            }
        }

        // 8. Gently grade continuous dirt-trail corridors for smooth traversal
        val roadMask = sampleRoadWeight(x, z)
        if (roadMask > 0.02f) {
            val smoothed = TerrainMath.lerp(height, TerrainMath.softTerrace(height, 3.0f, 0.45f), 0.35f)
            height = TerrainMath.lerp(height, max(smoothed, 2.2f), roadMask * 0.55f)
        }

        // 9. Taper continent gently below sea level at outer ocean perimeter
        val oceanFloor = -14.0f
        return TerrainMath.lerp(oceanFloor, height, coastMask)
    }

    /** Returns [0..1] weight indicating proximity to a sculpted dirt-trail corridor. */
    fun sampleRoadWeight(x: Double, z: Double): Float {
        // Quick bounding check around central trail network (~[-4000..4800])
        if (x < -3_800.0 || x > 5_100.0 || z < -4_300.0 || z > 3_100.0) return 0f
        val meander = TerrainMath.signedNoise2D(x * 0.0032, z * 0.0032, seed = 719L) * 14f
        var best = 0f
        for (i in trailNetwork.indices) {
            val seg = trailNetwork[i]
            val d = TerrainMath.distanceToSegment(x, z, seg.ax, seg.az, seg.bx, seg.bz) + meander * 0.35f
            if (d < seg.widthM * 1.6f) {
                val w = 1f - TerrainMath.smoothstep(seg.widthM * 0.45f, seg.widthM * 1.45f, abs(d))
                if (w > best) best = w
            }
        }
        return best
    }

    /**
     * Full vertex/surface sample including slope, ambient occlusion, and stylized
     * low-poly palette color (without photo noise or snow).
     */
    fun sampleSurface(
        x: Double,
        z: Double,
        cellStepM: Float = 4.0f,
    ): WorldSample {
        val h = sampleHeight(x, z)
        val probe = max(cellStepM.toDouble(), 3.5)
        val hxP = sampleHeight(x + probe, z)
        val hxM = sampleHeight(x - probe, z)
        val hzP = sampleHeight(x, z + probe)
        val hzM = sampleHeight(x, z - probe)

        val dx = (hxP - hxM) / (2f * probe.toFloat())
        val dz = (hzP - hzM) / (2f * probe.toFloat())
        val slopeTan = sqrt(dx * dx + dz * dz)

        // Wide AO probe for soft shading at cliff bases, ravines, and concave hollows
        val wideProbe = max(probe * 2.8, 11.0)
        val avgNear = (hxP + hxM + hzP + hzM) * 0.25f
        val avgWide = (
            sampleHeight(x + wideProbe, z) +
                sampleHeight(x - wideProbe, z) +
                sampleHeight(x, z + wideProbe) +
                sampleHeight(x, z - wideProbe)
            ) * 0.25f

        val concavity = max(0f, (avgNear - h) * 0.09f) + max(0f, (avgWide - h) * 0.032f)
        val cliffShadow = TerrainMath.smoothstep(0.45f, 1.35f, slopeTan) * 0.16f
        val ao = (1.0f - concavity - cliffShadow).coerceIn(0.46f, 1.0f)

        val roadWeight = if (h > 1.2f && slopeTan < 0.72f) sampleRoadWeight(x, z) else 0f

        // Subtle deterministic low-poly tonal contrast per coordinate
        val tint = TerrainMath.signedNoise2D(x * 0.015, z * 0.015, seed = 911L) * 0.035f

        // Classify terrain kind & compute clean low-poly stylized RGB
        val kind: TerrainKind
        var r: Float
        var g: Float
        var b: Float

        val riftDx = (x - 5_200.0).toFloat()
        val riftDz = (z + 1_100.0).toFloat()
        val inCanyonZone = (riftDx * riftDx + riftDz * riftDz) < 520f * 520f

        when {
            h < -0.35f && !inCanyonZone -> {
                kind = TerrainKind.OCEAN
                // Warm sand seabed under water
                r = 0.78f
                g = 0.69f
                b = 0.50f
            }
            inCanyonZone && (h < 4.0f || slopeTan > 0.42f) -> {
                kind = TerrainKind.CANYON_SLATE
                val darkMix = TerrainMath.smoothstep(6f, -16f, h)
                r = TerrainMath.lerp(0.37f, 0.22f, darkMix) + tint * 0.5f
                g = TerrainMath.lerp(0.39f, 0.24f, darkMix) + tint * 0.5f
                b = TerrainMath.lerp(0.44f, 0.29f, darkMix) + tint * 0.5f
            }
            slopeTan > 0.56f -> {
                kind = TerrainKind.CLIFF_ROCK
                // High mountain ridges shift from warm terracotta-earth cliffs to cool slate-grey stone
                val alpineSlate = TerrainMath.smoothstep(45f, 155f, h)
                r = TerrainMath.lerp(0.55f, 0.56f, alpineSlate) + tint
                g = TerrainMath.lerp(0.41f, 0.59f, alpineSlate) + tint
                b = TerrainMath.lerp(0.33f, 0.63f, alpineSlate) + tint
            }
            h < 2.6f -> {
                kind = TerrainKind.SHORE_SAND
                val sandMix = TerrainMath.smoothstep(-0.35f, 2.5f, h)
                r = TerrainMath.lerp(0.89f, 0.62f, sandMix * 0.35f) + tint
                g = TerrainMath.lerp(0.81f, 0.74f, sandMix * 0.35f) + tint
                b = TerrainMath.lerp(0.61f, 0.44f, sandMix * 0.35f) + tint
            }
            roadWeight > 0.48f -> {
                kind = TerrainKind.DIRT_ROAD
                r = TerrainMath.lerp(0.54f, 0.74f, roadWeight) + tint
                g = TerrainMath.lerp(0.70f, 0.59f, roadWeight) + tint
                b = TerrainMath.lerp(0.36f, 0.41f, roadWeight) + tint
            }
            h > 26f || (x < -1_800.0 && z < 400.0) -> {
                kind = TerrainKind.WOODLAND_FLOOR
                val mossMix = TerrainMath.smoothstep(22f, 110f, h)
                r = TerrainMath.lerp(0.33f, 0.26f, mossMix) + tint
                g = TerrainMath.lerp(0.63f, 0.52f, mossMix) + tint
                b = TerrainMath.lerp(0.34f, 0.32f, mossMix) + tint
            }
            else -> {
                kind = TerrainKind.PLAINS_GRASS
                val meadowVar = TerrainMath.valueNoise2D(x * 0.0025, z * 0.0025, seed = 887L)
                r = TerrainMath.lerp(0.53f, 0.40f, meadowVar) + tint
                g = TerrainMath.lerp(0.78f, 0.68f, meadowVar) + tint
                b = TerrainMath.lerp(0.33f, 0.27f, meadowVar) + tint
            }
        }

        // Smooth cliff-to-grass transition at moderate slopes (0.36..0.56)
        if (slopeTan in 0.36f..0.56f && kind != TerrainKind.CANYON_SLATE && kind != TerrainKind.OCEAN) {
            val rockBlend = TerrainMath.smoothstep(0.36f, 0.56f, slopeTan)
            r = TerrainMath.lerp(r, 0.53f, rockBlend * 0.85f)
            g = TerrainMath.lerp(g, 0.42f, rockBlend * 0.85f)
            b = TerrainMath.lerp(b, 0.34f, rockBlend * 0.85f)
        }

        return WorldSample(
            height = h,
            roadWeight = roadWeight,
            slopeTan = slopeTan,
            ambientOcclusion = ao,
            kind = kind,
            r = r.coerceIn(0.05f, 0.98f),
            g = g.coerceIn(0.05f, 0.98f),
            b = b.coerceIn(0.05f, 0.98f),
        )
    }
}
