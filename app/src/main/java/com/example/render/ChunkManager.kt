package com.example.render

import android.opengl.GLES30
import com.example.render.ChunkMeshBuilder.BuiltChunkBuffers
import com.example.render.ChunkMeshBuilder.ChunkKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.floor

/**
 * Manages asynchronous 3-ring LOD terrain & water chunk streaming with reusable
 * off-thread buffer pools and throttled GPU VBO uploads to keep frame pacing flat.
 */
class ChunkManager {

    class GpuChunk(
        val key: ChunkKey,
        val terrainVbo: Int,
        val waterVbo: Int,
        val hasWater: Boolean,
        val originX: Double,
        val originZ: Double,
        val chunkSizeM: Float,
        val minY: Float,
        val maxY: Float,
        var lastUsedFrame: Long,
    )

    private class ReadyChunk(
        val key: ChunkKey,
        val buffers: BuiltChunkBuffers,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(2))
    private val bufferPool = ConcurrentLinkedQueue<BuiltChunkBuffers>()
    private val inFlightKeys = ConcurrentHashMap.newKeySet<ChunkKey>()
    private val readyQueue = ConcurrentLinkedQueue<ReadyChunk>()
    private val loadedChunks = HashMap<ChunkKey, GpuChunk>(512)
    private val desiredKeys = ArrayList<ChunkKey>(480)
    private val tempReusableIds = IntArray(2)

    var terrainEbo: Int = 0
        private set
    var waterEbo: Int = 0
        private set

    private var frameCounter: Long = 0L

    fun initSharedBuffers() {
        val ebos = IntArray(2)
        GLES30.glGenBuffers(2, ebos, 0)
        terrainEbo = ebos[0]
        waterEbo = ebos[1]

        val tIndices = ChunkMeshBuilder.createTerrainIndexBuffer()
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, terrainEbo)
        GLES30.glBufferData(
            GLES30.GL_ELEMENT_ARRAY_BUFFER,
            ChunkMeshBuilder.TERRAIN_INDEX_COUNT * 2,
            tIndices,
            GLES30.GL_STATIC_DRAW,
        )

        val wIndices = ChunkMeshBuilder.createWaterIndexBuffer()
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, waterEbo)
        GLES30.glBufferData(
            GLES30.GL_ELEMENT_ARRAY_BUFFER,
            ChunkMeshBuilder.WATER_INDEX_COUNT * 2,
            wIndices,
            GLES30.GL_STATIC_DRAW,
        )
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    /**
     * Updates active LOD rings around camera, dispatches background builds for missing
     * chunks, uploads up to [maxUploadsPerFrame] VBOs, and returns currently active chunks.
     */
    fun updateAndCollectVisible(
        camX: Double,
        camZ: Double,
        maxUploadsPerFrame: Int,
        outVisible: MutableList<GpuChunk>,
    ) {
        frameCounter++
        outVisible.clear()

        // 1. Drain completed background chunks onto GPU (throttled to avoid frame spikes)
        var uploads = 0
        while (uploads < maxUploadsPerFrame) {
            val ready = readyQueue.poll() ?: break
            if (!loadedChunks.containsKey(ready.key)) {
                val gpu = uploadToGpu(ready.key, ready.buffers)
                loadedChunks[ready.key] = gpu
                uploads++
            }
            bufferPool.offer(ready.buffers)
        }

        // 2. Compute non-overlapping aligned LOD 0 / LOD 1 / LOD 2 grid rings
        desiredKeys.clear()
        val c1x = floor(camX / 256.0).toInt()
        val c1z = floor(camZ / 256.0).toInt()
        val c2x = floor(camX / 1_024.0).toInt()
        val c2z = floor(camZ / 1_024.0).toInt()

        // Ring 0 (64 m chunks) covers the 3x3 LOD-1 neighborhood around player (~384 m radius)
        val lod0MinX = (c1x - 1) * 4
        val lod0MaxX = (c1x + 2) * 4 - 1
        val lod0MinZ = (c1z - 1) * 4
        val lod0MaxZ = (c1z + 2) * 4 - 1
        for (cz in lod0MinZ..lod0MaxZ) {
            for (cx in lod0MinX..lod0MaxX) {
                desiredKeys.add(ChunkKey(0, cx, cz))
            }
        }

        // Ring 1 (256 m chunks) covers the 3x3 LOD-2 neighborhood excluding Ring 0
        val lod1MinX = (c2x - 1) * 4
        val lod1MaxX = (c2x + 2) * 4 - 1
        val lod1MinZ = (c2z - 1) * 4
        val lod1MaxZ = (c2z + 2) * 4 - 1
        for (cz in lod1MinZ..lod1MaxZ) {
            for (cx in lod1MinX..lod1MaxX) {
                if (cx in (c1x - 1)..(c1x + 1) && cz in (c1z - 1)..(c1z + 1)) continue
                desiredKeys.add(ChunkKey(1, cx, cz))
            }
        }

        // Ring 2 (1,024 m chunks) covers outer ~6.5 km horizon excluding Ring 1
        val lod2Radius = 6
        for (cz in (c2z - lod2Radius)..(c2z + lod2Radius)) {
            for (cx in (c2x - lod2Radius)..(c2x + lod2Radius)) {
                if (cx in (c2x - 1)..(c2x + 1) && cz in (c2z - 1)..(c2z + 1)) continue
                desiredKeys.add(ChunkKey(2, cx, cz))
            }
        }

        // 3. Collect loaded chunks & schedule nearest missing chunks
        var scheduledThisFrame = 0
        for (i in desiredKeys.indices) {
            val key = desiredKeys[i]
            val existing = loadedChunks[key]
            if (existing != null) {
                existing.lastUsedFrame = frameCounter
                outVisible.add(existing)
            } else if (scheduledThisFrame < 12 && !inFlightKeys.contains(key)) {
                scheduleBuild(key)
                scheduledThisFrame++
            }
        }

        // 4. Evict stale chunks beyond cache capacity
        if (loadedChunks.size > 520) {
            val iter = loadedChunks.entries.iterator()
            while (iter.hasNext() && loadedChunks.size > 460) {
                val entry = iter.next()
                if (frameCounter - entry.value.lastUsedFrame > 180L) {
                    deleteGpuChunk(entry.value)
                    iter.remove()
                }
            }
        }
    }

    fun getReadyLod0Count(camX: Double, camZ: Double): Int {
        val c1x = floor(camX / 256.0).toInt()
        val c1z = floor(camZ / 256.0).toInt()
        var ready = 0
        for (cz in ((c1z - 1) * 4) until ((c1z + 2) * 4)) {
            for (cx in ((c1x - 1) * 4) until ((c1x + 2) * 4)) {
                if (loadedChunks.containsKey(ChunkKey(0, cx, cz))) ready++
            }
        }
        return ready
    }

    private fun scheduleBuild(key: ChunkKey) {
        if (!inFlightKeys.add(key)) return
        scope.launch {
            try {
                val buf = bufferPool.poll() ?: BuiltChunkBuffers()
                ChunkMeshBuilder.buildChunk(key, buf)
                readyQueue.offer(ReadyChunk(key, buf))
            } finally {
                inFlightKeys.remove(key)
            }
        }
    }

    private fun uploadToGpu(key: ChunkKey, buffers: BuiltChunkBuffers): GpuChunk {
        val vboCount = if (buffers.hasWater) 2 else 1
        GLES30.glGenBuffers(vboCount, tempReusableIds, 0)
        val tVbo = tempReusableIds[0]
        val wVbo = if (buffers.hasWater) tempReusableIds[1] else 0

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, tVbo)
        GLES30.glBufferData(
            GLES30.GL_ARRAY_BUFFER,
            ChunkMeshBuilder.TERRAIN_FLOAT_COUNT * 4,
            buffers.terrainBuffer,
            GLES30.GL_STATIC_DRAW,
        )

        if (buffers.hasWater) {
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, wVbo)
            GLES30.glBufferData(
                GLES30.GL_ARRAY_BUFFER,
                ChunkMeshBuilder.WATER_FLOAT_COUNT * 4,
                buffers.waterBuffer,
                GLES30.GL_STATIC_DRAW,
            )
        }
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)

        val sizeM = ChunkMeshBuilder.lodChunkSizeM(key.lod)
        return GpuChunk(
            key = key,
            terrainVbo = tVbo,
            waterVbo = wVbo,
            hasWater = buffers.hasWater,
            originX = key.cx * sizeM,
            originZ = key.cz * sizeM,
            chunkSizeM = sizeM.toFloat(),
            minY = buffers.minY,
            maxY = buffers.maxY,
            lastUsedFrame = frameCounter,
        )
    }

    private fun deleteGpuChunk(chunk: GpuChunk) {
        if (chunk.waterVbo != 0) {
            tempReusableIds[0] = chunk.terrainVbo
            tempReusableIds[1] = chunk.waterVbo
            GLES30.glDeleteBuffers(2, tempReusableIds, 0)
        } else {
            tempReusableIds[0] = chunk.terrainVbo
            GLES30.glDeleteBuffers(1, tempReusableIds, 0)
        }
    }

    fun releaseGl() {
        for (chunk in loadedChunks.values) {
            deleteGpuChunk(chunk)
        }
        loadedChunks.clear()
        if (terrainEbo != 0 || waterEbo != 0) {
            tempReusableIds[0] = terrainEbo
            tempReusableIds[1] = waterEbo
            GLES30.glDeleteBuffers(2, tempReusableIds, 0)
            terrainEbo = 0
            waterEbo = 0
        }
    }

    fun shutdown() {
        scope.cancel()
        readyQueue.clear()
        bufferPool.clear()
    }
}
