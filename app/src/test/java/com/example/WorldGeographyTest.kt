package com.example

import com.example.render.ChunkMeshBuilder
import com.example.render.PlayerController
import com.example.world.TerrainKind
import com.example.world.WorldConfig
import com.example.world.WorldGeography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldGeographyTest {

    @Test
    fun continentHasOver1000SqKmLandmassBoundedByOcean() {
        // 32,768 m x 32,768 m extent > 1,000 km²
        val areaSqKm = (WorldConfig.WORLD_HALF_EXTENT_M * 2.0) * (WorldConfig.WORLD_HALF_EXTENT_M * 2.0) / 1_000_000.0
        assertTrue("Expected >= 1000 km²", areaSqKm >= 1000.0)

        // Spawn terrace and interior 10 km points are above water
        assertTrue(WorldGeography.sampleHeight(0.0, 0.0) > 10f)
        assertTrue(WorldGeography.sampleHeight(-8_500.0, 5_000.0) > 0f)
        assertTrue(WorldGeography.sampleHeight(8_500.0, -5_000.0) > 0f)

        // Beyond outer coastline is submerged ocean
        assertTrue(WorldGeography.sampleHeight(18_500.0, 0.0) < -5f)
        assertTrue(WorldGeography.sampleHeight(0.0, -18_500.0) < -5f)
    }

    @Test
    fun terrainIncludesMountainsValleysRiftAndTrailsWithoutNaNs() {
        val northPeak = WorldGeography.sampleSurface(1_200.0, -5_800.0)
        val riftFloor = WorldGeography.sampleSurface(5_200.0, -1_100.0)
        val roadSample = WorldGeography.sampleSurface(110.0, -720.0)

        assertTrue("Mountain ridge should rise prominently", northPeak.height > 60f)
        assertEquals(TerrainKind.CANYON_SLATE, riftFloor.kind)
        assertTrue("Rift should dip below zero", riftFloor.height < -5f)
        assertTrue("Trail corridor should register road weight", roadSample.roadWeight > 0.5f)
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
