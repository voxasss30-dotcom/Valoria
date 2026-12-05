package com.example.render

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLES30
import com.example.world.PropSpecies
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Loads VMS2 binary low-poly Nature assets (10 floats/vert: xyz, rgb, ao, uv, texLayer)
 * plus the 12-layer 256x256 GL_TEXTURE_2D_ARRAY texture atlas from assets/nature/tex/.
 */
class NatureMeshStore {

    companion object {
        const val VMS2_MAGIC = 0x32485356 // "VSH2"
        const val VERT_FLOATS = 10 // x, y, z, r, g, b, ao, u, v, texLayer
        const val INSTANCE_FLOATS = 8 // relX, worldY, relZ, scale, sinYaw, cosYaw, tint, windAmp
        private const val TEX_LAYERS = 12
        private const val TEX_SIZE = 256

        fun maxInstancesFor(species: PropSpecies): Int = when (species) {
            PropSpecies.GRASS_CARPET -> 4_096
            PropSpecies.BUTTERFLY -> 48
            PropSpecies.SKY_BIRD -> 36
            PropSpecies.CLOUD_CLUSTER -> 32
            PropSpecies.CLOVER,
            PropSpecies.GRASS_WISPY,
            PropSpecies.GRASS_SHORT,
            PropSpecies.GRASS_TALL,
            PropSpecies.FERN,
            PropSpecies.FLOWER_PATCH,
            PropSpecies.FLOWER_COLORFUL,
            PropSpecies.PEBBLE_ROUND,
            PropSpecies.PEBBLE_SQUARE -> 1_400
            PropSpecies.ROCK_PATH_WIDE,
            PropSpecies.ROCK_PATH_SMALL,
            PropSpecies.PLANT_TROPICAL,
            PropSpecies.MUSHROOM,
            PropSpecies.MUSHROOM_SHELF,
            PropSpecies.REED_CLUSTER,
            PropSpecies.LILY_PAD,
            PropSpecies.FALLEN_LOG,
            PropSpecies.TREE_STUMP,
            PropSpecies.PALM_TREE,
            PropSpecies.TWISTED_ANCIENT,
            PropSpecies.DEAD_TREE,
            PropSpecies.STONE_MONOLITH -> 800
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

    var textureArrayId: Int = 0
        private set

    fun loadAll(assets: AssetManager) {
        loadTextureArray(assets)

        val ids = IntArray(3)
        for (species in PropSpecies.entries) {
            val raw = assets.open("nature/${species.assetFile}").use { it.readBytes() }
            val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)

            val magic = bb.getInt()
            check(magic == VMS2_MAGIC) { "Unexpected .vmesh magic ${magic.toString(16)} in ${species.assetFile}" }
            val vertCount = bb.getInt()
            val indexCount = bb.getInt()

            val vertBytes = vertCount * VERT_FLOATS * 4
            val vertBuf = ByteBuffer.allocateDirect(vertBytes).order(ByteOrder.nativeOrder())
            for (i in 0 until vertCount * VERT_FLOATS) {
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

    private fun loadTextureArray(assets: AssetManager) {
        val texIds = IntArray(1)
        GLES30.glGenTextures(1, texIds, 0)
        textureArrayId = texIds[0]

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D_ARRAY, textureArrayId)
        GLES30.glTexImage3D(
            GLES30.GL_TEXTURE_2D_ARRAY,
            0,
            GLES30.GL_RGBA8,
            TEX_SIZE,
            TEX_SIZE,
            TEX_LAYERS,
            0,
            GLES30.GL_RGBA,
            GLES30.GL_UNSIGNED_BYTE,
            null,
        )

        val opts = BitmapFactory.Options().apply {
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val pixelBuf = ByteBuffer.allocateDirect(TEX_SIZE * TEX_SIZE * 4)

        for (layer in 0 until TEX_LAYERS) {
            val path = "nature/tex/layer_%02d.png".format(layer)
            val decoded = assets.open(path).use { BitmapFactory.decodeStream(it, null, opts) }
                ?: error("Failed to decode $path")
            val bmp = if (decoded.width == TEX_SIZE && decoded.height == TEX_SIZE) {
                decoded
            } else {
                Bitmap.createScaledBitmap(decoded, TEX_SIZE, TEX_SIZE, true).also { decoded.recycle() }
            }

            pixelBuf.clear()
            bmp.copyPixelsToBuffer(pixelBuf)
            pixelBuf.flip()
            bmp.recycle()

            GLES30.glTexSubImage3D(
                GLES30.GL_TEXTURE_2D_ARRAY,
                0,
                0,
                0,
                layer,
                TEX_SIZE,
                TEX_SIZE,
                1,
                GLES30.GL_RGBA,
                GLES30.GL_UNSIGNED_BYTE,
                pixelBuf,
            )
        }

        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D_ARRAY)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D_ARRAY, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D_ARRAY, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D_ARRAY, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D_ARRAY, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D_ARRAY, 0)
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
        if (textureArrayId != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(textureArrayId), 0)
            textureArrayId = 0
        }
    }
}
