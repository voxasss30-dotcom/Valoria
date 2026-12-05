package com.example

import com.example.render.ChunkMeshBuilder
import com.example.render.NatureMeshStore
import com.example.render.PlayerController
import com.example.world.GrassCarpetField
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
    fun terrainIncludesMountainsValleysRiftTrailsAndCleanSpawnGlade() {
        val spawn = WorldGeography.sampleSurface(0.0, 0.0)
        val northPeak = WorldGeography.sampleSurface(1_200.0, -5_800.0)
        val riftFloor = WorldGeography.sampleSurface(5_200.0, -1_100.0)
        val roadSample = WorldGeography.sampleSurface(75.0, 310.0)

        assertTrue("Spawn glade should be lush unbroken green meadow (roadWeight=${spawn.roadWeight})", spawn.roadWeight < 0.25f)
        assertEquals(TerrainKind.PLAINS_GRASS, spawn.kind)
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
        assertTrue("Spawn chunk should emit trees, bushes, wildflowers & rocks", buffers.props.size >= 15)
    }

    @Test
    fun allNatureVmeshAssetsAndTexturesExistAndMatchVms2Format() {
        val assetDir = listOf(
            File("src/main/assets/nature"),
            File("app/src/main/assets/nature"),
        ).firstOrNull { it.exists() } ?: error("Could not find assets/nature directory")

        for (layer in 0 until 12) {
            val texFile = File(assetDir, "tex/layer_%02d.png".format(layer))
            assertTrue("Missing Nature texture ${texFile.path}", texFile.exists() && texFile.length() > 128)
        }

        for (species in PropSpecies.entries) {
            val file = File(assetDir, species.assetFile)
            assertTrue("Missing asset ${species.assetFile}", file.exists())
            val raw = file.readBytes()
            val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
            val magic = bb.getInt()
            assertEquals("Bad magic in ${species.assetFile}", NatureMeshStore.VMS2_MAGIC, magic)
            val vertCount = bb.getInt()
            val indexCount = bb.getInt()
            assertTrue("Too few vertices in ${species.assetFile}: $vertCount", vertCount >= 6)
            assertTrue("Bad index count in ${species.assetFile}: $indexCount", indexCount >= 12 && indexCount % 3 == 0)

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
                val u = bb.getFloat()
                val vv = bb.getFloat()
                val texLayer = bb.getFloat()
                assertFalse(x.isNaN() || y.isNaN() || z.isNaN() || u.isNaN() || vv.isNaN())
                assertTrue(r in 0f..1f && g in 0f..1f && b in 0f..1f)
                assertTrue("AO out of range in ${species.assetFile}: $ao", ao in 0.65f..1.01f)
                assertTrue("Texture layer out of range in ${species.assetFile}: $texLayer", texLayer in -1.5f..11.5f)
                if (ao < minAo) minAo = ao
                if (ao > maxAo) maxAo = ao
            }
            assertTrue("Expected volumetric depth shading contrast in ${species.assetFile}", maxAo > minAo + 0.08f)
            for (i in 0 until indexCount) {
                val idx = bb.getShort().toInt() and 0xFFFF
                assertTrue("Index OOB in ${species.assetFile}", idx < vertCount)
            }
        }
    }

    @Test
    fun grassCarpetFieldCoversWalkableGrassDenselyAndRespectsWaterRoadsCliffs() {
        val field = GrassCarpetField()
        var spawnCount = 0
        field.forEachVisible(0.0, 0.0, 0f, -1f, 34f) { wx, wy, wz, sc, _, _, _ ->
            spawnCount++
            val g = WorldGeography.sampleGroundQuick(wx, wz)
            assertTrue("Grass placed on water/shore h=${g.height}", g.height >= 2.20f)
            assertTrue("Grass placed on steep cliff slope=${g.slopeTan}", g.slopeTan <= 0.52f)
            assertTrue("Grass placed on trail roadWeight=${g.roadWeight}", g.roadWeight <= 0.54f)
            assertTrue("Grass floating wy=$wy > ground=${g.height}", wy <= g.height && wy >= g.height - 0.16f)
            assertTrue("Unexpected grass scale $sc", sc in (PropSpecies.GRASS_CARPET.minScale * 0.40f)..PropSpecies.GRASS_CARPET.maxScale)
        }
        assertTrue("Expected lush zero-gap spawn glade grass (> 700), got $spawnCount", spawnCount > 700)

        var oceanCount = 0
        field.forEachVisible(18_500.0, 0.0, 0f, -1f, 30f) { _, _, _, _, _, _, _ ->
            oceanCount++
        }
        assertEquals("Expected zero grass in outer ocean", 0, oceanCount)
    }

    @Test
    fun naturePlacementObeysEcologicalAndNoFloatingRulesAcrossBiomes() {
        val samples = ArrayList<PropInstance>(600)
        val seenSpecies = HashSet<PropSpecies>()

        val testCoords = listOf(
            0 to 0, 1 to 1, 3 to 14, -50 to -28, 20 to -55, 81 to -17, -33 to 18, -40 to 20,
        )
        for ((cx, cz) in testCoords) {
            for (dz in -1..1) {
                for (dx in -1..1) {
                    NaturePlacementEngine.generatePropsForChunk(0, cx + dx, cz + dz, 64.0, samples)
                    for (p in samples) {
                        seenSpecies.add(p.species)
                        val surface = WorldGeography.sampleSurface(p.worldX, p.worldZ, 3.0f)

                        if (p.species == PropSpecies.LILY_PAD) {
                            assertTrue("Lily pad outside shallow water h=${surface.height}", surface.height in -2.2f..-0.02f)
                            assertTrue("Lily pad not on water level y=${p.worldY}", p.worldY in -0.02f..0.05f)
                            continue
                        }

                        assertTrue("Prop ${p.species} underwater at (${p.worldX}, ${p.worldZ}): h=${surface.height}", surface.height >= 0.05f)
                        assertTrue(
                            "Floating prop ${p.species} at y=${p.worldY} > ground=${surface.height}",
                            p.worldY <= surface.height - 0.005f,
                        )

                        val isTree = p.species in setOf(
                            PropSpecies.COMMON_TREE_1,
                            PropSpecies.COMMON_TREE_2,
                            PropSpecies.COMMON_TREE_3,
                            PropSpecies.PINE_TALL,
                            PropSpecies.PINE_SLIM,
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

        assertTrue("Expected at least 22 distinct Nature species across world, got ${seenSpecies.size}", seenSpecies.size >= 22)
        assertTrue(seenSpecies.contains(PropSpecies.COMMON_TREE_1))
        assertTrue(seenSpecies.contains(PropSpecies.PINE_TALL))
        assertTrue(seenSpecies.contains(PropSpecies.ROCK_PATH_WIDE))
        assertTrue(seenSpecies.contains(PropSpecies.CLOVER))
        assertTrue(seenSpecies.contains(PropSpecies.STONE_MONOLITH))
    }

    @Test
    fun playerControllerClimbsGentleSlopesAndTracksWalkPhysics() {
        val controller = PlayerController()
        val startX = controller.worldX
        val startZ = controller.worldZ

        controller.setAnalogInput(0f, 1f)
        repeat(30) {
            controller.update(0.016f)
        }

        assertTrue(controller.worldX != startX || controller.worldZ != startZ)
        assertTrue("Expected walk speed tracking > 0.3", controller.moveSpeedNorm > 0.3f)
        assertTrue("Expected walk cycle progression > 0", controller.walkCycleRad > 0f)
        assertFalse(controller.worldY.isNaN())
    }
}
