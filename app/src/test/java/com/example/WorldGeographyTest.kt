package com.example

import com.example.render.ChunkMeshBuilder
import com.example.render.PlayerController
import com.example.world.NaturePlacementEngine
import com.example.world.PropInstance
import com.example.world.PropSpecies
import com.example.world.TerrainKind
import com.example.world.WorldConfig
import com.example.world.WorldGeography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WorldGeographyTest {

    @Test
    fun continentHasOver1000SqKmLandmassBoundedByOcean() {
        val areaSqKm = (WorldConfig.WORLD_HALF_EXTENT_M * 2.0) * (WorldConfig.WORLD_HALF_EXTENT_M * 2.0) / 1_000_000.0
        assertTrue("Expected >= 1000 km²", areaSqKm >= 1000.0)

        assertTrue(WorldGeography.sampleHeight(0.0, 0.0) > 10f)
        assertTrue(WorldGeography.sampleHeight(-8_500.0, 5_000.0) > 0f)
        assertTrue(WorldGeography.sampleHeight(8_500.0, -5_000.0) > 0f)

        assertTrue(WorldGeography.sampleHeight(18_500.0, 0.0) < -5f)
        assertTrue(WorldGeography.sampleHeight(0.0, -18_500.0) < -5f)
    }

    @Test
    fun terrainIncludesMountainsValleysRiftAndTrailsWithoutNaNs() {
        val northPeak = WorldGeography.sampleSurface(1_200.0, -5_800.0)
        val riftFloor = WorldGeography.sampleSurface(5_200.0, -1_100.0)
        val roadSample = WorldGeography.sampleSurface(75.0, 310.0)

        assertTrue("Northern mountain spine should soar prominently", northPeak.height > 100f)
        assertEquals(TerrainKind.CANYON_SLATE, riftFloor.kind)
        assertTrue("Rift should dip below zero", riftFloor.height < -5f)
        assertTrue("Trail corridor should register road weight", roadSample.roadWeight > 0.45f)
        assertFalse(northPeak.ambientOcclusion.isNaN())
    }

    @Test
    fun chunkMeshBuilderProducesExactBufferLengthsWithoutNaNs() {
        val buffers = ChunkMeshBuilder.BuiltChunkBuffers()
        ChunkMeshBuilder.buildChunk(ChunkMeshBuilder.ChunkKey(0, 0, 0), buffers)

        assertEquals(ChunkMeshBuilder.TERRAIN_FLOAT_COUNT, buffers.terrainBuffer.limit())
        while (buffers.terrainBuffer.hasRemaining()) {
            assertFalse(buffers.terrainBuffer.get().isNaN())
        }
        assertTrue("Spawn chunk should emit dense grass carpet & natural props", buffers.props.size > 150)
    }

    @Test
    fun allNatureVmeshAssetsExistAndHaveBrightSoftAoAndGeometry() {
        val assetDir = listOf(
            File("src/main/assets/nature"),
            File("app/src/main/assets/nature"),
        ).firstOrNull { it.exists() } ?: error("Could not find assets/nature directory")

        for (species in PropSpecies.entries) {
            val file = File(assetDir, species.assetFile)
            assertTrue("Missing asset ${species.assetFile}", file.exists())
            val raw = file.readBytes()
            val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
            val magic = bb.getInt()
            assertEquals("Bad magic in ${species.assetFile}", 0x48534D56, magic) // "VMSH"
            val vertCount = bb.getInt()
            val indexCount = bb.getInt()
            assertTrue(vertCount > 10)
            assertTrue(indexCount >= 12 && indexCount % 3 == 0)

            var minAo = 1f
            var maxAo = 0f
            for (v in 0 until vertCount) {
                val x = bb.getFloat()
                val y = bb.getFloat()
                val z = bb.getFloat()
                val r = bb.getFloat()
                val g = bb.getFloat()
                val b = bb.getFloat()
                val ao = bb.getFloat()
                assertFalse(x.isNaN() || y.isNaN() || z.isNaN())
                assertTrue(r in 0f..1f && g in 0f..1f && b in 0f..1f)
                assertTrue("AO should stay lifted above muddy black in ${species.assetFile}: $ao", ao in 0.70f..1.01f)
                if (ao < minAo) minAo = ao
                if (ao > maxAo) maxAo = ao
            }
            assertTrue("Expected depth shading contrast in ${species.assetFile}", maxAo > minAo + 0.1f)
            for (i in 0 until indexCount) {
                val idx = bb.getShort().toInt() and 0xFFFF
                assertTrue("Index OOB in ${species.assetFile}", idx < vertCount)
            }
        }
    }

    @Test
    fun naturePlacementObeysEcologicalAndNoFloatingRulesAcrossBiomes() {
        val samples = ArrayList<PropInstance>(600)
        val seenSpecies = HashSet<PropSpecies>()
        var grassCarpetCount = 0

        // Sample diverse chunks: spawn meadow, south bay shore, west woodland, north mountain slopes, east canyon
        val testCoords = listOf(
            0 to 0, 1 to 1, 3 to 14, -50 to -28, 20 to -55, 81 to -17, -33 to 18,
        )
        for ((cx, cz) in testCoords) {
            for (dz in -1..1) {
                for (dx in -1..1) {
                    NaturePlacementEngine.generatePropsForChunk(0, cx + dx, cz + dz, 64.0, samples)
                    for (p in samples) {
                        seenSpecies.add(p.species)
                        if (p.species == PropSpecies.GRASS_CARPET) grassCarpetCount++

                        val surface = WorldGeography.sampleSurface(p.worldX, p.worldZ, 3.0f)

                        // Never underwater
                        assertTrue("Prop underwater at (${p.worldX}, ${p.worldZ}): h=${surface.height}", surface.height >= 0.08f)

                        // Never floating above terrain
                        assertTrue(
                            "Floating prop ${p.species} at y=${p.worldY} > ground=${surface.height}",
                            p.worldY <= surface.height - 0.05f,
                        )

                        // Trees never grow on bare cliffs, wet beach, or dirt roads
                        val isTree = p.species in setOf(
                            PropSpecies.PINE_TALL,
                            PropSpecies.PINE_SLIM,
                            PropSpecies.BROADLEAF_OAK,
                            PropSpecies.BROADLEAF_ROUND,
                            PropSpecies.TWISTED_ANCIENT,
                        )
                        if (isTree) {
                            assertTrue("Tree on low sand/water h=${surface.height}", surface.height >= 2.6f)
                            assertTrue("Tree on bare steep rock slope=${surface.slopeTan}", surface.slopeTan <= p.species.maxSlopeTan + 0.01f)
                            assertTrue("Tree blocking trail roadWeight=${surface.roadWeight}", surface.roadWeight <= 0.25f)
                        }
                    }
                }
            }
        }

        // Confirm dense short grass coverage & rich biome variety
        assertTrue("Expected dense short grass carpet instances (> 2000 across test zones)", grassCarpetCount > 2_000)
        assertTrue("Expected at least 12 distinct Nature species across world", seenSpecies.size >= 12)
        assertTrue(seenSpecies.contains(PropSpecies.GRASS_CARPET))
        assertTrue(seenSpecies.contains(PropSpecies.PINE_TALL))
        assertTrue(seenSpecies.contains(PropSpecies.BROADLEAF_OAK))
        assertTrue(seenSpecies.contains(PropSpecies.ROCK_MEDIUM_1))
    }

    @Test
    fun playerControllerClimbsGentleSlopesAndStaysBounded() {
        val controller = PlayerController()
        val startX = controller.worldX
        val startZ = controller.worldZ

        controller.setAnalogInput(0f, 1f)
        repeat(30) {
            controller.update(0.016f)
        }

        assertTrue(controller.worldX != startX || controller.worldZ != startZ)
        assertFalse(controller.worldY.isNaN())
    }
}
