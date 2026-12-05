package com.example.render

import android.content.res.AssetManager
import android.opengl.GLES30
import com.example.world.PropSpecies
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer

/**
 * Loads compact .vmesh binary low-poly assets from assets/nature/ into GPU VBO/EBOs
 * and manages per-species dynamic instance buffers for single-call instanced rendering.
 */
class NatureMeshStore {

    companion object {
        const val INSTANCE_FLOATS = 8 // relX, worldY, relZ, scale, sinYaw, cosYaw, tint, windAmp

        fun maxInstancesFor(species: PropSpecies): Int = when (species) {
            PropSpecies.GRASS_CARPET -> 3_000
            PropSpecies.CLOUD_CLUSTER -> 32
            else -> 1_200
        }
    }

    class GpuSpeciesMesh(
        val species: PropSpecies,
        val vbo: Int,
        val ebo: Int,
        val instanceVbo: Int,
        val indexCount: Int,
        val maxInstances: Int,
        val instanceBuffer: FloatBuffer = ByteBuffer
            .allocateDirect(maxInstances * INSTANCE_FLOATS * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer(),
        var activeInstanceCount: Int = 0,
    )

    private val meshes = HashMap<PropSpecies, GpuSpeciesMesh>(PropSpecies.entries.size)

    fun loadAll(assets: AssetManager) {
        val ids = IntArray(3)
        for (species in PropSpecies.entries) {
            val raw = assets.open("nature/${species.assetFile}").use { it.readBytes() }
            val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)

            // Header: "VMSH" + vertCount + indexCount
            bb.getInt() // magic
            val vertCount = bb.getInt()
            val indexCount = bb.getInt()

            val vertBytes = vertCount * 7 * 4
            val vertBuf = ByteBuffer.allocateDirect(vertBytes).order(ByteOrder.nativeOrder())
            for (i in 0 until vertCount * 7) {
                vertBuf.putFloat(bb.getFloat())
            }
            vertBuf.flip()

            val idxBuf = ByteBuffer.allocateDirect(indexCount * 2).order(ByteOrder.nativeOrder())
            for (i in 0 until indexCount) {
                idxBuf.putShort(bb.getShort())
            }
            idxBuf.flip()

            val maxInst = maxInstancesFor(species)

            GLES30.glGenBuffers(3, ids, 0)
            val vbo = ids[0]
            val ebo = ids[1]
            val instVbo = ids[2]

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertBytes, vertBuf, GLES30.GL_STATIC_DRAW)

            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ebo)
            GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indexCount * 2, idxBuf, GLES30.GL_STATIC_DRAW)

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instVbo)
            GLES30.glBufferData(
                GLES30.GL_ARRAY_BUFFER,
                maxInst * INSTANCE_FLOATS * 4,
                null,
                GLES30.GL_DYNAMIC_DRAW,
            )

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)

            meshes[species] = GpuSpeciesMesh(
                species = species,
                vbo = vbo,
                ebo = ebo,
                instanceVbo = instVbo,
                indexCount = indexCount,
                maxInstances = maxInst,
            )
        }
    }

    fun getMesh(species: PropSpecies): GpuSpeciesMesh? = meshes[species]

    fun clearFrameInstances() {
        for (mesh in meshes.values) {
            mesh.instanceBuffer.clear()
            mesh.activeInstanceCount = 0
        }
    }

    fun appendInstance(
        species: PropSpecies,
        relX: Float,
        relY: Float,
        relZ: Float,
        scale: Float,
        sinYaw: Float,
        cosYaw: Float,
        tint: Float,
    ) {
        val mesh = meshes[species] ?: return
        if (mesh.activeInstanceCount >= mesh.maxInstances) return
        val buf = mesh.instanceBuffer
        buf.put(relX)
        buf.put(relY)
        buf.put(relZ)
        buf.put(scale)
        buf.put(sinYaw)
        buf.put(cosYaw)
        buf.put(tint)
        buf.put(species.windAmp)
        mesh.activeInstanceCount++
    }

    fun allMeshes(): Collection<GpuSpeciesMesh> = meshes.values

    fun release() {
        val ids = IntArray(3)
        for (m in meshes.values) {
            ids[0] = m.vbo
            ids[1] = m.ebo
            ids[2] = m.instanceVbo
            GLES30.glDeleteBuffers(3, ids, 0)
        }
        meshes.clear()
    }
}
