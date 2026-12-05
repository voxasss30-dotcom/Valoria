package com.example.world

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Deterministic 1,074 km² (32,768 m x 32,768 m) terrain kernel for Valoria.
 * Produces one continuous natural landmass bounded by outer ocean, featuring
 * meandering trails, rolling meadows, forested basins, steep white-gray/terracotta
 * cliff escarpments, alpine-scale rock ridges (no snow), inland lakes, and rivers.
 */
object WorldGeography {

    val zoneSlots: List<TerrainZoneSlot> = listOf(
        TerrainZoneSlot(
            id = "slot_spawn_glade",
            centerX = 0.0,
            centerZ = 0.0,
            flatRadiusM = 24f,
            blendRadiusM = 120f,
            targetElevationM = 14.0f,
            shape = ZoneShape.FLAT_TERRACE,
        ),
        TerrainZoneSlot(
            id = "slot_south_cove_shore",
            centerX = 240.0,
            centerZ = 920.0,
            flatRadiusM = 34f,
            blendRadiusM = 140f,
            targetElevationM = 3.8f,
            shape = ZoneShape.FLAT_TERRACE,
        ),
        TerrainZoneSlot(
            id = "slot_central_crossroads",
            centerX = 180.0,
            centerZ = -1_450.0,
            flatRadiusM = 48f,
            blendRadiusM = 200f,
            targetElevationM = 22.0f,
            shape = ZoneShape.FLAT_TERRACE,
        ),
        TerrainZoneSlot(
            id = "slot_west_woodland_basin",
            centerX = -3_400.0,
            centerZ = -1_800.0,
            flatRadiusM = 180f,
            blendRadiusM = 540f,
            targetElevationM = 28.0f,
            shape = ZoneShape.BASIN_CLEARING,
        ),
        TerrainZoneSlot(
            id = "slot_southwest_lakeside",
            centerX = -2_100.0,
            centerZ = 1_100.0,
            flatRadiusM = 55f,
            blendRadiusM = 240f,
            targetElevationM = 7.2f,
            shape = ZoneShape.FLAT_TERRACE,
        ),
        TerrainZoneSlot(
            id = "slot_north_ridge_overlook",
            centerX = 1_350.0,
            centerZ = -3_900.0,
            flatRadiusM = 46f,
            blendRadiusM = 260f,
            targetElevationM = 96.0f,
            shape = ZoneShape.RIDGE_PLATEAU,
        ),
        TerrainZoneSlot(
            id = "slot_east_sunken_rift",
            centerX = 5_200.0,
            centerZ = -1_100.0,
            flatRadiusM = 135f,
            blendRadiusM = 420f,
            targetElevationM = -18.0f,
            shape = ZoneShape.SUNKEN_CRATER,
        ),
        TerrainZoneSlot(
            id = "slot_southeast_plateau",
            centerX = 4_100.0,
            centerZ = 2_600.0,
            flatRadiusM = 70f,
            blendRadiusM = 300f,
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

    // Multi-waypoint winding trail corridors curving naturally around ridges & riverbanks
    private val trailNetwork: List<TrailSegment> = listOf(
        TrailSegment(0.0, 0.0, 75.0, 310.0, 6.2f),
        TrailSegment(75.0, 310.0, 185.0, 620.0, 6.5f),
        TrailSegment(185.0, 620.0, 240.0, 920.0, 6.5f),
        TrailSegment(0.0, 0.0, -35.0, -340.0, 6.5f),
        TrailSegment(-35.0, -340.0, 85.0, -760.0, 6.8f),
        TrailSegment(85.0, -760.0, 40.0, -1_120.0, 6.8f),
        TrailSegment(40.0, -1_120.0, 180.0, -1_450.0, 7.2f),
        TrailSegment(180.0, -1_450.0, -520.0, -1_520.0, 6.5f),
        TrailSegment(-520.0, -1_520.0, -1_320.0, -1_690.0, 6.5f),
        TrailSegment(-1_320.0, -1_690.0, -2_350.0, -1_610.0, 6.5f),
        TrailSegment(-2_350.0, -1_610.0, -3_400.0, -1_800.0, 6.5f),
        TrailSegment(0.0, 0.0, -490.0, 210.0, 6.0f),
        TrailSegment(-490.0, 210.0, -1_120.0, 640.0, 6.2f),
        TrailSegment(-1_120.0, 640.0, -2_100.0, 1_100.0, 6.5f),
        TrailSegment(180.0, -1_450.0, 640.0, -2_150.0, 6.5f),
        TrailSegment(640.0, -2_150.0, 960.0, -3_080.0, 6.2f),
        TrailSegment(960.0, -3_080.0, 1_350.0, -3_900.0, 6.0f),
        TrailSegment(180.0, -1_450.0, 1_420.0, -1_380.0, 6.5f),
        TrailSegment(1_420.0, -1_380.0, 2_750.0, -1_220.0, 6.5f),
        TrailSegment(2_750.0, -1_220.0, 4_650.0, -1_140.0, 6.2f),
        TrailSegment(2_750.0, -1_220.0, 3_420.0, 820.0, 6.2f),
        TrailSegment(3_420.0, 820.0, 4_100.0, 2_600.0, 6.2f),
    )

    fun sampleHeight(x: Double, z: Double): Float {
        // 1. Continuous landmass coastal envelope (~32.7 km diameter)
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

        // 2. Multi-scale organic rolling hills, grassy knolls, and natural valley slopes
        val warpX = TerrainMath.fbm(x * 0.00045, z * 0.00045, octaves = 2, seed = 67L) * 195.0
        val warpZ = TerrainMath.fbm(x * 0.00045 + 17.3, z * 0.00045 - 9.1, octaves = 2, seed = 79L) * 195.0
        val wx = x + warpX
        val wz = z + warpZ

        val macroBase = TerrainMath.fbm(wx * 0.00016, wz * 0.00016, octaves = 4, seed = 101L)
        val mediumHills = TerrainMath.fbm(wx * 0.00090, wz * 0.00090, octaves = 3, seed = 211L)
        val localKnolls = TerrainMath.fbm(x * 0.0038, z * 0.0038, octaves = 2, seed = 307L)
        val facetDetail = TerrainMath.fbm(x * 0.015, z * 0.015, octaves = 2, seed = 353L)

        var height = 16.5f + macroBase * 28.0f + mediumHills * 19.0f + localKnolls * 5.2f + facetDetail * 1.45f
        // Layered natural RPG hill terraces (keeps crisp readable contour steps without pancakes)
        height = TerrainMath.lerp(height, TerrainMath.softTerrace(height, 9.5f, 0.34f), 0.28f)

        // 3. Towering framed RPG mountain ranges & stepped alpine foothills (strictly no snow)
        val northRange = TerrainMath.smoothstep(-900f, -4_800f, z.toFloat())
        val farNorthPeaks = TerrainMath.smoothstep(-3_200f, -8_500f, z.toFloat())
        val eastEscarpment = TerrainMath.smoothstep(2_400f, 7_200f, x.toFloat()) *
            TerrainMath.smoothstep(2_600f, -3_200f, z.toFloat())
        val westAlpineWall = TerrainMath.smoothstep(-4_200f, -9_200f, x.toFloat())
        val southHeadlands = TerrainMath.smoothstep(2_100f, 6_400f, z.toFloat()) *
            TerrainMath.smoothstep(1_300f, 3_200f, abs(x).toFloat())

        val mountainMask = max(
            max(northRange, farNorthPeaks * 1.15f),
            max(eastEscarpment * 0.92f, max(westAlpineWall * 0.84f, southHeadlands * 0.56f)),
        )

        if (mountainMask > 0.001f) {
            val ridge = TerrainMath.ridgedFbm(wx * 0.00042, wz * 0.00042, octaves = 4, seed = 409L)
            val spineCrest = TerrainMath.ridgedFbm(wx * 0.00095 + 11.2, wz * 0.00095 - 5.4, octaves = 3, seed = 463L)
            val cragDetail = TerrainMath.ridgedFbm(x * 0.0021, z * 0.0021, octaves = 2, seed = 503L)
            val rawPeak = (ridge * 310.0f + spineCrest * 115.0f + cragDetail * 36.0f) * mountainMask * mountainMask
            // Stepped rock shoulder shelf before soaring spire peaks
            val terracedPeak = TerrainMath.lerp(rawPeak, TerrainMath.softTerrace(rawPeak, 42.0f, 0.36f), 0.24f)
            height += terracedPeak
        }

        // 4. Sculpted coastal bay inlet south of spawn (beaches, coves, rocky outcrops)
        val bayCenterX = 480.0 + sin(z * 0.0018) * 180.0
        val dxBay = (x - bayCenterX).toFloat()
        val dzBay = (z - 1_450.0).toFloat()
        val bayDist = sqrt(dxBay * dxBay * 0.65f + dzBay * dzBay * 0.32f)
        val bayCarve = 1f - TerrainMath.smoothstep(220f, 760f, bayDist)
        if (bayCarve > 0.001f && z > 620.0) {
            height -= bayCarve * 28.0f
        }

        // 5. Winding natural river cutting south into the bay with sculpted banks
        val riverPathX = 280.0 + sin(z * 0.0014) * 260.0 + cos(z * 0.00055) * 140.0
        val riverDist = abs(x - riverPathX).toFloat()
        val riverNorthFade = TerrainMath.smoothstep(-3_600f, -2_100f, z.toFloat())
        val riverHalfWidth = 34f + TerrainMath.smoothstep(-1_200f, 1_300f, z.toFloat()) * 26f
        if (riverNorthFade > 0.001f && riverDist < riverHalfWidth + 145f) {
            val channelCut = 1f - TerrainMath.smoothstep(riverHalfWidth * 0.55f, riverHalfWidth + 125f, riverDist)
            val bedDepth = 1f - TerrainMath.smoothstep(riverHalfWidth * 0.35f, riverHalfWidth, riverDist)
            height = TerrainMath.lerp(height, 4.5f, channelCut * 0.72f * riverNorthFade)
            height -= bedDepth * 9.5f * riverNorthFade
        }

        // 6. Tranquil inland lake in the southwest valley
        val lakeDx = (x + 2_550.0).toFloat()
        val lakeDz = (z - 1_280.0).toFloat()
        val lakeDist = sqrt(lakeDx * lakeDx * 0.78f + lakeDz * lakeDz * 1.05f)
        val lakeMask = 1f - TerrainMath.smoothstep(210f, 520f, lakeDist)
        if (lakeMask > 0.001f) {
            height = TerrainMath.lerp(height, -6.5f, lakeMask)
        }

        // 7. Gentle natural zone shaping (keeps organic undulation rather than rigid flat discs)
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
                        TerrainMath.lerp(height, slot.targetElevationM + localKnolls * 2.2f, blend * 0.82f)
                    }
                    else -> {
                        TerrainMath.lerp(height, slot.targetElevationM + localKnolls * 1.4f, blend * 0.78f)
                    }
                }
            }
        }

        // 8. Softly grade meandering dirt-trail paths into existing terrain elevation
        val roadMask = sampleRoadWeight(x, z)
        if (roadMask > 0.02f) {
            val smoothed = TerrainMath.lerp(height, TerrainMath.softTerrace(height, 2.8f, 0.45f), 0.28f)
            height = TerrainMath.lerp(height, max(smoothed, 2.0f), roadMask * 0.48f)
        }

        val oceanFloor = -14.0f
        return TerrainMath.lerp(oceanFloor, height, coastMask)
    }

    /** Returns [0..1] weight indicating proximity to a natural meandering dirt trail. */
    fun sampleRoadWeight(x: Double, z: Double): Float {
        if (x < -3_800.0 || x > 5_100.0 || z < -4_300.0 || z > 3_100.0) return 0f
        val meander = TerrainMath.fbm(x * 0.0042, z * 0.0042, octaves = 2, seed = 719L) * 26f
        val edgeBreakup = TerrainMath.signedNoise2D(x * 0.032, z * 0.032, seed = 743L) * 1.8f
        var best = 0f
        for (i in trailNetwork.indices) {
            val seg = trailNetwork[i]
            val d = TerrainMath.distanceToSegment(x, z, seg.ax, seg.az, seg.bx, seg.bz) + meander * 0.65f + edgeBreakup
            if (d < seg.widthM * 1.8f) {
                val w = 1f - TerrainMath.smoothstep(seg.widthM * 0.35f, seg.widthM * 1.35f, abs(d))
                if (w > best) best = w
            }
        }
        return best
    }

    /** Natural forest density factor in [0..1] creating groves and open sunny clearings. */
    fun sampleWoodlandMask(x: Double, z: Double): Float {
        val grove = TerrainMath.fbm(x * 0.0022, z * 0.0022, octaves = 3, seed = 1201L) * 0.5f + 0.5f
        val clearing = TerrainMath.fbm(x * 0.0085, z * 0.0085, octaves = 2, seed = 1307L) * 0.5f + 0.5f
        return (grove * 0.72f + clearing * 0.28f).coerceIn(0f, 1f)
    }

    data class QuickGroundSample(
        val height: Float,
        val slopeTan: Float,
        val roadWeight: Float,
        val inCanyonZone: Boolean,
    )

    /** Lightweight height + slope + road check (3 height samples) for dense grass carpet emission. */
    fun sampleGroundQuick(x: Double, z: Double): QuickGroundSample {
        val h = sampleHeight(x, z)
        val probe = 2.4
        val dx = (sampleHeight(x + probe, z) - h) / probe.toFloat()
        val dz = (sampleHeight(x, z + probe) - h) / probe.toFloat()
        val slopeTan = sqrt(dx * dx + dz * dz)
        val roadWeight = if (h > 1.2f && slopeTan < 0.60f) sampleRoadWeight(x, z) else 0f
        val riftDx = (x - 5_200.0).toFloat()
        val riftDz = (z + 1_100.0).toFloat()
        val inCanyon = (riftDx * riftDx + riftDz * riftDz) < 520f * 520f
        return QuickGroundSample(h, slopeTan, roadWeight, inCanyon)
    }

    /**
     * Full vertex/surface sample with slope, soft concave ambient occlusion, and
     * clean bright-soft low-poly palette (no photo noise, no snow).
     */
    fun sampleSurface(
        x: Double,
        z: Double,
        cellStepM: Float = 4.0f,
    ): WorldSample {
        val h = sampleHeight(x, z)
        val probe = max(cellStepM.toDouble(), 3.2)
        val hxP = sampleHeight(x + probe, z)
        val hxM = sampleHeight(x - probe, z)
        val hzP = sampleHeight(x, z + probe)
        val hzM = sampleHeight(x, z - probe)

        val dx = (hxP - hxM) / (2f * probe.toFloat())
        val dz = (hzP - hzM) / (2f * probe.toFloat())
        val slopeTan = sqrt(dx * dx + dz * dz)

        // Soft multi-scale ambient occlusion for readable cliff bases, riverbeds, and valleys
        val wideProbe = max(probe * 3.0, 12.0)
        val avgNear = (hxP + hxM + hzP + hzM) * 0.25f
        val avgWide = (
            sampleHeight(x + wideProbe, z) +
                sampleHeight(x - wideProbe, z) +
                sampleHeight(x, z + wideProbe) +
                sampleHeight(x, z - wideProbe)
            ) * 0.25f

        val concavity = max(0f, (avgNear - h) * 0.085f) + max(0f, (avgWide - h) * 0.032f)
        val cliffShadow = TerrainMath.smoothstep(0.45f, 1.35f, slopeTan) * 0.14f
        val ao = (1.0f - concavity - cliffShadow).coerceIn(0.66f, 1.0f)

        val roadWeight = if (h > 1.2f && slopeTan < 0.65f) sampleRoadWeight(x, z) else 0f
        val tint = TerrainMath.signedNoise2D(x * 0.018, z * 0.018, seed = 911L) * 0.030f

        val kind: TerrainKind
        var r: Float
        var g: Float
        var b: Float

        val riftDx = (x - 5_200.0).toFloat()
        val riftDz = (z + 1_100.0).toFloat()
        val inCanyonZone = (riftDx * riftDx + riftDz * riftDz) < 520f * 520f
        val woodland = sampleWoodlandMask(x, z)

        when {
            h < -0.30f && !inCanyonZone -> {
                kind = TerrainKind.OCEAN
                r = 0.86f
                g = 0.78f
                b = 0.58f
            }
            inCanyonZone && (h < 4.5f || slopeTan > 0.42f) -> {
                kind = TerrainKind.CANYON_SLATE
                val darkMix = TerrainMath.smoothstep(6f, -16f, h)
                r = TerrainMath.lerp(0.56f, 0.38f, darkMix) + tint * 0.5f
                g = TerrainMath.lerp(0.58f, 0.40f, darkMix) + tint * 0.5f
                b = TerrainMath.lerp(0.63f, 0.46f, darkMix) + tint * 0.5f
            }
            slopeTan > 0.52f || h > 155f -> {
                kind = TerrainKind.CLIFF_ROCK
                // Bright-soft white-gray alpine granite & warm sunlit lower escarpments (no snow)
                val highStone = TerrainMath.smoothstep(32f, 145f, h)
                r = TerrainMath.lerp(0.64f, 0.79f, highStone) + tint
                g = TerrainMath.lerp(0.54f, 0.81f, highStone) + tint
                b = TerrainMath.lerp(0.45f, 0.84f, highStone) + tint
            }
            h < 2.6f -> {
                kind = TerrainKind.SHORE_SAND
                val sandMix = TerrainMath.smoothstep(-0.25f, 2.55f, h)
                r = TerrainMath.lerp(0.93f, 0.68f, sandMix * 0.42f) + tint
                g = TerrainMath.lerp(0.86f, 0.80f, sandMix * 0.42f) + tint
                b = TerrainMath.lerp(0.66f, 0.46f, sandMix * 0.42f) + tint
            }
            roadWeight > 0.52f -> {
                kind = TerrainKind.DIRT_ROAD
                r = TerrainMath.lerp(0.56f, 0.79f, roadWeight) + tint
                g = TerrainMath.lerp(0.75f, 0.66f, roadWeight) + tint
                b = TerrainMath.lerp(0.36f, 0.46f, roadWeight) + tint
            }
            h > 32f || woodland > 0.58f -> {
                kind = TerrainKind.WOODLAND_FLOOR
                val mossMix = TerrainMath.smoothstep(24f, 115f, h)
                r = TerrainMath.lerp(0.44f, 0.39f, mossMix) + tint
                g = TerrainMath.lerp(0.74f, 0.67f, mossMix) + tint
                b = TerrainMath.lerp(0.34f, 0.34f, mossMix) + tint
            }
            else -> {
                kind = TerrainKind.PLAINS_GRASS
                val meadowVar = TerrainMath.valueNoise2D(x * 0.003, z * 0.003, seed = 887L)
                r = TerrainMath.lerp(0.58f, 0.48f, meadowVar) + tint
                g = TerrainMath.lerp(0.83f, 0.75f, meadowVar) + tint
                b = TerrainMath.lerp(0.35f, 0.31f, meadowVar) + tint
            }
        }

        // Smooth grass-to-cliff transition on moderate hillside slopes
        if (slopeTan in 0.34f..0.52f && kind != TerrainKind.CANYON_SLATE && kind != TerrainKind.OCEAN) {
            val rockBlend = TerrainMath.smoothstep(0.34f, 0.52f, slopeTan)
            val highStone = TerrainMath.smoothstep(32f, 145f, h)
            val rockR = TerrainMath.lerp(0.64f, 0.78f, highStone)
            val rockG = TerrainMath.lerp(0.54f, 0.80f, highStone)
            val rockB = TerrainMath.lerp(0.45f, 0.83f, highStone)
            r = TerrainMath.lerp(r, rockR, rockBlend * 0.82f)
            g = TerrainMath.lerp(g, rockG, rockBlend * 0.82f)
            b = TerrainMath.lerp(b, rockB, rockBlend * 0.82f)
        }

        return WorldSample(
            height = h,
            roadWeight = roadWeight,
            slopeTan = slopeTan,
            ambientOcclusion = ao,
            kind = kind,
            r = r.coerceIn(0.08f, 0.98f),
            g = g.coerceIn(0.08f, 0.98f),
            b = b.coerceIn(0.08f, 0.98f),
        )
    }
}
