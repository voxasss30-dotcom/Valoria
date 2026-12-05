package com.example.render

import com.example.world.NaturePlacementEngine
import com.example.world.PropInstance
import com.example.world.TerrainMath
import com.example.world.WorldGeography
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import kotlin.math.min

/**
 * Builds low-poly terrain and water chunk vertex buffers using a shared grid topology
 * with vertical edge skirts to hide LOD T-junctions across LOD 0 / LOD 1 / LOD 2.
 */
object ChunkMeshBuilder {

    const val GRID_CELLS = 16
    const val VERTEX_COLS = GRID_CELLS + 1 // 17

    // Main 17x17 surface (289 verts) + 4 edge skirts (4 * 17 = 68 verts) = 357 vertices
    const val TERRAIN_VERT_COUNT = VERTEX_COLS * VERTEX_COLS + 4 * VERTEX_COLS
    const val TERRAIN_FLOATS_PER_VERT = 7 // x, y, z, r, g, b, ao
    const val TERRAIN_FLOAT_COUNT = TERRAIN_VERT_COUNT * TERRAIN_FLOATS_PER_VERT

    // Water uses 17x17 grid only (x, y, z, depth)
    const val WATER_VERT_COUNT = VERTEX_COLS * VERTEX_COLS
    const val WATER_FLOATS_PER_VERT = 4
    const val WATER_FLOAT_COUNT = WATER_VERT_COUNT * WATER_FLOATS_PER_VERT

    // Main 16x16 quads (512 tris) + 4 skirts * 16 quads (128 tris) = 640 tris = 1920 indices
    const val TERRAIN_INDEX_COUNT = (GRID_CELLS * GRID_CELLS * 6) + (4 * GRID_CELLS * 6)
    const val WATER_INDEX_COUNT = GRID_CELLS * GRID_CELLS * 6

    data class ChunkKey(val lod: Int, val cx: Int, val cz: Int)

    class BuiltChunkBuffers(
        val terrainBuffer: FloatBuffer = ByteBuffer
            .allocateDirect(TERRAIN_FLOAT_COUNT * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer(),
        val waterBuffer: FloatBuffer = ByteBuffer
            .allocateDirect(WATER_FLOAT_COUNT * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer(),
        val props: ArrayList<PropInstance> = ArrayList(560),
        var hasWater: Boolean = false,
        var minY: Float = 0f,
        var maxY: Float = 0f,
    )

    fun lodChunkSizeM(lod: Int): Double = when (lod) {
        0 -> 64.0
        1 -> 256.0
        else -> 1_024.0
    }

    /**
     * Generates shared ShortBuffer indices for all terrain chunks (with alternating low-poly
     * diagonals and 4 edge skirts).
     */
    fun createTerrainIndexBuffer(): ShortBuffer {
        val buf = ByteBuffer
            .allocateDirect(TERRAIN_INDEX_COUNT * 2)
            .order(ByteOrder.nativeOrder())
            .asShortBuffer()

        // 1. Main 16x16 grid with alternating triangle diagonals for isotropic low-poly facets
        for (iz in 0 until GRID_CELLS) {
            for (ix in 0 until GRID_CELLS) {
                val v00 = (iz * VERTEX_COLS + ix).toShort()
                val v10 = (iz * VERTEX_COLS + ix + 1).toShort()
                val v01 = ((iz + 1) * VERTEX_COLS + ix).toShort()
                val v11 = ((iz + 1) * VERTEX_COLS + ix + 1).toShort()

                if (((ix + iz) and 1) == 0) {
                    buf.put(v00); buf.put(v01); buf.put(v11)
                    buf.put(v00); buf.put(v11); buf.put(v10)
                } else {
                    buf.put(v00); buf.put(v01); buf.put(v10)
                    buf.put(v10); buf.put(v01); buf.put(v11)
                }
            }
        }

        // 2. Vertical edge skirts along North, South, West, East borders
        val skirtBase = VERTEX_COLS * VERTEX_COLS
        // North skirt (iz = 0, ix = 0..16)
        for (ix in 0 until GRID_CELLS) {
            val t0 = ix.toShort()
            val t1 = (ix + 1).toShort()
            val b0 = (skirtBase + ix).toShort()
            val b1 = (skirtBase + ix + 1).toShort()
            buf.put(t0); buf.put(t1); buf.put(b1)
            buf.put(t0); buf.put(b1); buf.put(b0)
        }
        // South skirt (iz = GRID_CELLS)
        val southBase = skirtBase + VERTEX_COLS
        for (ix in 0 until GRID_CELLS) {
            val t0 = (GRID_CELLS * VERTEX_COLS + ix).toShort()
            val t1 = (GRID_CELLS * VERTEX_COLS + ix + 1).toShort()
            val b0 = (southBase + ix).toShort()
            val b1 = (southBase + ix + 1).toShort()
            buf.put(t0); buf.put(b0); buf.put(b1)
            buf.put(t0); buf.put(b1); buf.put(t1)
        }
        // West skirt (ix = 0, iz = 0..16)
        val westBase = skirtBase + 2 * VERTEX_COLS
        for (iz in 0 until GRID_CELLS) {
            val t0 = (iz * VERTEX_COLS).toShort()
            val t1 = ((iz + 1) * VERTEX_COLS).toShort()
            val b0 = (westBase + iz).toShort()
            val b1 = (westBase + iz + 1).toShort()
            buf.put(t0); buf.put(b0); buf.put(b1)
            buf.put(t0); buf.put(b1); buf.put(t1)
        }
        // East skirt (ix = GRID_CELLS, iz = 0..16)
        val eastBase = skirtBase + 3 * VERTEX_COLS
        for (iz in 0 until GRID_CELLS) {
            val t0 = (iz * VERTEX_COLS + GRID_CELLS).toShort()
            val t1 = ((iz + 1) * VERTEX_COLS + GRID_CELLS).toShort()
            val b0 = (eastBase + iz).toShort()
            val b1 = (eastBase + iz + 1).toShort()
            buf.put(t0); buf.put(t1); buf.put(b1)
            buf.put(t0); buf.put(b1); buf.put(b0)
        }

        buf.flip()
        return buf
    }

    /** Shared ShortBuffer indices for water surfaces inside submerged chunks. */
    fun createWaterIndexBuffer(): ShortBuffer {
        val buf = ByteBuffer
            .allocateDirect(WATER_INDEX_COUNT * 2)
            .order(ByteOrder.nativeOrder())
            .asShortBuffer()
        for (iz in 0 until GRID_CELLS) {
            for (ix in 0 until GRID_CELLS) {
                val v00 = (iz * VERTEX_COLS + ix).toShort()
                val v10 = (iz * VERTEX_COLS + ix + 1).toShort()
                val v01 = ((iz + 1) * VERTEX_COLS + ix).toShort()
                val v11 = ((iz + 1) * VERTEX_COLS + ix + 1).toShort()
                buf.put(v00); buf.put(v01); buf.put(v11)
                buf.put(v00); buf.put(v11); buf.put(v10)
            }
        }
        buf.flip()
        return buf
    }

    fun buildChunk(key: ChunkKey, out: BuiltChunkBuffers) {
        val chunkSizeM = lodChunkSizeM(key.lod)
        val cellStepM = (chunkSizeM / GRID_CELLS).toFloat()
        val originX = key.cx * chunkSizeM
        val originZ = key.cz * chunkSizeM

        val tBuf = out.terrainBuffer
        val wBuf = out.waterBuffer
        tBuf.clear()
        wBuf.clear()

        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        var anySubmerged = false

        val skirtDrop = when (key.lod) {
            0 -> 8.0f
            1 -> 22.0f
            else -> 55.0f
        }

        // Temporary arrays on stack/reused per build to copy border vertices into skirts cleanly
        val borderHeights = FloatArray(VERTEX_COLS * VERTEX_COLS)
        val borderColors = FloatArray(VERTEX_COLS * VERTEX_COLS * 3)
        val borderAo = FloatArray(VERTEX_COLS * VERTEX_COLS)
        val borderX = FloatArray(VERTEX_COLS * VERTEX_COLS)
        val borderZ = FloatArray(VERTEX_COLS * VERTEX_COLS)

        for (iz in 0..GRID_CELLS) {
            for (ix in 0..GRID_CELLS) {
                val idx = iz * VERTEX_COLS + ix
                val gx = key.cx.toLong() * GRID_CELLS + ix
                val gz = key.cz.toLong() * GRID_CELLS + iz

                // Deterministic horizontal jitter on interior vertices for organic low-poly facets;
                // keep outer chunk boundary locked to exact grid lines for clean LOD alignment.
                val onBorder = ix == 0 || ix == GRID_CELLS || iz == 0 || iz == GRID_CELLS
                val jitterX = if (onBorder) 0f else (TerrainMath.hash2D(gx, gz, 19L) - 0.5f) * cellStepM * 0.42f
                val jitterZ = if (onBorder) 0f else (TerrainMath.hash2D(gx, gz, 37L) - 0.5f) * cellStepM * 0.42f

                val localX = ix * cellStepM + jitterX
                val localZ = iz * cellStepM + jitterZ
                val wx = originX + localX
                val wz = originZ + localZ

                val sample = WorldGeography.sampleSurface(wx, wz, cellStepM)
                val h = sample.height
                if (h < minY) minY = h
                if (h > maxY) maxY = h

                val waterDepth = -h
                if (h < 0.65f) {
                    anySubmerged = true
                }

                tBuf.put(localX)
                tBuf.put(h)
                tBuf.put(localZ)
                tBuf.put(sample.r)
                tBuf.put(sample.g)
                tBuf.put(sample.b)
                tBuf.put(sample.ambientOcclusion)

                wBuf.put(localX)
                wBuf.put(0.0f)
                wBuf.put(localZ)
                wBuf.put(waterDepth)

                borderX[idx] = localX
                borderZ[idx] = localZ
                borderHeights[idx] = h
                borderColors[idx * 3] = sample.r
                borderColors[idx * 3 + 1] = sample.g
                borderColors[idx * 3 + 2] = sample.b
                borderAo[idx] = sample.ambientOcclusion
            }
        }

        // Emit 4 edge skirts
        fun emitSkirtVertex(gridIdx: Int) {
            tBuf.put(borderX[gridIdx])
            tBuf.put(borderHeights[gridIdx] - skirtDrop)
            tBuf.put(borderZ[gridIdx])
            tBuf.put(borderColors[gridIdx * 3] * 0.85f)
            tBuf.put(borderColors[gridIdx * 3 + 1] * 0.85f)
            tBuf.put(borderColors[gridIdx * 3 + 2] * 0.85f)
            tBuf.put(min(borderAo[gridIdx], 0.72f))
        }

        // North (iz = 0)
        for (ix in 0..GRID_CELLS) emitSkirtVertex(ix)
        // South (iz = GRID_CELLS)
        for (ix in 0..GRID_CELLS) emitSkirtVertex(GRID_CELLS * VERTEX_COLS + ix)
        // West (ix = 0)
        for (iz in 0..GRID_CELLS) emitSkirtVertex(iz * VERTEX_COLS)
        // East (ix = GRID_CELLS)
        for (iz in 0..GRID_CELLS) emitSkirtVertex(iz * VERTEX_COLS + GRID_CELLS)

        tBuf.flip()
        wBuf.flip()
        out.hasWater = anySubmerged
        out.minY = minY
        out.maxY = maxY

        NaturePlacementEngine.generatePropsForChunk(key.lod, key.cx, key.cz, chunkSizeM, out.props)
    }
}
