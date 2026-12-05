package com.example.render

import android.content.res.AssetManager
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.world.PropSpecies
import com.example.world.TerrainMath
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * OpenGL ES 3.0 renderer for Valoria.
 * Renders sunlit sky + drifting low-poly clouds, floating-origin LOD terrain,
 * GPU-instanced Nature kit vegetation/rocks with baked AO, and translucent water.
 */
class ValoriaRenderer(
    private val assets: AssetManager,
    private val playerController: PlayerController,
    private val onFirstChunksWarmed: () -> Unit,
) : GLSurfaceView.Renderer {

    private var terrainProgram = 0
    private var propProgram = 0
    private var waterProgram = 0
    private var skyProgram = 0
    private var skyVbo = 0
    private var horizonOceanVbo = 0

    // Terrain uniform locations
    private var tViewProjLoc = 0
    private var tChunkOffsetLoc = 0
    private var tSunDirLoc = 0
    private var tFogColorLoc = 0
    private var tFogStartLoc = 0
    private var tFogEndLoc = 0

    // Instanced Nature prop uniform locations
    private var pViewProjLoc = 0
    private var pTimeLoc = 0
    private var pPropFadeStartLoc = 0
    private var pPropFadeEndLoc = 0
    private var pSunDirLoc = 0
    private var pFogColorLoc = 0
    private var pFogStartLoc = 0
    private var pFogEndLoc = 0

    // Water uniform locations
    private var wViewProjLoc = 0
    private var wChunkOffsetLoc = 0
    private var wTimeLoc = 0
    private var wSunDirLoc = 0
    private var wFogColorLoc = 0
    private var wFogStartLoc = 0
    private var wFogEndLoc = 0

    // Sky uniform locations
    private var sInvViewProjLoc = 0
    private var sSunDirLoc = 0
    private var sFogColorLoc = 0

    private val chunkManager = ChunkManager()
    private val natureMeshStore = NatureMeshStore()
    private val visibleChunks = ArrayList<ChunkManager.GpuChunk>(240)
    private val culledChunks = ArrayList<ChunkManager.GpuChunk>(160)

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val viewProjMatrix = FloatArray(16)
    private val invViewProjMatrix = FloatArray(16)

    private val sunDir = floatArrayOf(0.56f, 0.72f, -0.41f)
    private val fogColor = floatArrayOf(0.76f, 0.91f, 0.97f)
    private val fogStart = 1_150f
    private val fogEnd = 4_550f

    private var lastFrameNanos = 0L
    private var startTimeNanos = 0L
    private var warmupNotified = false

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(fogColor[0], fogColor[1], fogColor[2], 1.0f)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)

        val sLen = sqrt(sunDir[0] * sunDir[0] + sunDir[1] * sunDir[1] + sunDir[2] * sunDir[2])
        sunDir[0] /= sLen
        sunDir[1] /= sLen
        sunDir[2] /= sLen

        terrainProgram = Shaders.compileProgram(Shaders.TERRAIN_VERT, Shaders.TERRAIN_FRAG)
        propProgram = Shaders.compileProgram(Shaders.PROP_VERT, Shaders.PROP_FRAG)
        waterProgram = Shaders.compileProgram(Shaders.WATER_VERT, Shaders.WATER_FRAG)
        skyProgram = Shaders.compileProgram(Shaders.SKY_VERT, Shaders.SKY_FRAG)

        tViewProjLoc = GLES30.glGetUniformLocation(terrainProgram, "uViewProj")
        tChunkOffsetLoc = GLES30.glGetUniformLocation(terrainProgram, "uChunkOffset")
        tSunDirLoc = GLES30.glGetUniformLocation(terrainProgram, "uSunDir")
        tFogColorLoc = GLES30.glGetUniformLocation(terrainProgram, "uFogColor")
        tFogStartLoc = GLES30.glGetUniformLocation(terrainProgram, "uFogStart")
        tFogEndLoc = GLES30.glGetUniformLocation(terrainProgram, "uFogEnd")

        pViewProjLoc = GLES30.glGetUniformLocation(propProgram, "uViewProj")
        pTimeLoc = GLES30.glGetUniformLocation(propProgram, "uTime")
        pPropFadeStartLoc = GLES30.glGetUniformLocation(propProgram, "uPropFadeStart")
        pPropFadeEndLoc = GLES30.glGetUniformLocation(propProgram, "uPropFadeEnd")
        pSunDirLoc = GLES30.glGetUniformLocation(propProgram, "uSunDir")
        pFogColorLoc = GLES30.glGetUniformLocation(propProgram, "uFogColor")
        pFogStartLoc = GLES30.glGetUniformLocation(propProgram, "uFogStart")
        pFogEndLoc = GLES30.glGetUniformLocation(propProgram, "uFogEnd")

        wViewProjLoc = GLES30.glGetUniformLocation(waterProgram, "uViewProj")
        wChunkOffsetLoc = GLES30.glGetUniformLocation(waterProgram, "uChunkOffset")
        wTimeLoc = GLES30.glGetUniformLocation(waterProgram, "uTime")
        wSunDirLoc = GLES30.glGetUniformLocation(waterProgram, "uSunDir")
        wFogColorLoc = GLES30.glGetUniformLocation(waterProgram, "uFogColor")
        wFogStartLoc = GLES30.glGetUniformLocation(waterProgram, "uFogStart")
        wFogEndLoc = GLES30.glGetUniformLocation(waterProgram, "uFogEnd")

        sInvViewProjLoc = GLES30.glGetUniformLocation(skyProgram, "uInvViewProj")
        sSunDirLoc = GLES30.glGetUniformLocation(skyProgram, "uSunDir")
        sFogColorLoc = GLES30.glGetUniformLocation(skyProgram, "uFogColor")

        chunkManager.initSharedBuffers()
        natureMeshStore.loadAll(assets)
        initSkyQuad()
        initHorizonOcean()

        val now = System.nanoTime()
        lastFrameNanos = now
        startTimeNanos = now
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES30.glViewport(0, 0, width, height)
        val aspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projMatrix, 0, 62f, aspect, 0.35f, 6_200f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastFrameNanos) * 1e-9f).coerceIn(0.001f, 0.05f)
        lastFrameNanos = now
        val elapsedSec = ((now - startTimeNanos) * 1e-9f) % 628.3185f

        playerController.update(dt)

        val camX = playerController.worldX
        val camY = playerController.worldY
        val camZ = playerController.worldZ
        val yaw = playerController.yawRad
        val pitch = playerController.pitchRad

        val cosP = cos(pitch.toDouble()).toFloat()
        val sinP = sin(pitch.toDouble()).toFloat()
        val sinY = sin(yaw.toDouble()).toFloat()
        val cosY = cos(yaw.toDouble()).toFloat()

        val fwdX = sinY * cosP
        val fwdY = sinP
        val fwdZ = -cosY * cosP

        Matrix.setLookAtM(
            viewMatrix,
            0,
            0f,
            0f,
            0f,
            fwdX,
            fwdY,
            fwdZ,
            0f,
            1f,
            0f,
        )
        Matrix.multiplyMM(viewProjMatrix, 0, projMatrix, 0, viewMatrix, 0)
        Matrix.invertM(invViewProjMatrix, 0, viewProjMatrix, 0)

        val uploadBudget = if (!warmupNotified) 12 else 2
        chunkManager.updateAndCollectVisible(camX, camZ, uploadBudget, visibleChunks)

        if (!warmupNotified && chunkManager.getReadyLod0Count(camX, camZ) >= 28) {
            warmupNotified = true
            onFirstChunksWarmed()
        }

        // Frustum-cone cull chunks horizontally behind camera
        culledChunks.clear()
        val horizLen = sqrt(fwdX * fwdX + fwdZ * fwdZ).coerceAtLeast(0.001f)
        val hFwdX = fwdX / horizLen
        val hFwdZ = fwdZ / horizLen
        for (i in visibleChunks.indices) {
            val c = visibleChunks[i]
            val half = c.chunkSizeM * 0.5f
            val dx = (c.originX + half - camX).toFloat()
            val dz = (c.originZ + half - camZ).toFloat()
            val distSq = dx * dx + dz * dz
            val radius = c.chunkSizeM * 0.78f
            if (distSq < radius * radius * 2.2f) {
                culledChunks.add(c)
                continue
            }
            val forwardDot = dx * hFwdX + dz * hFwdZ
            if (forwardDot > -radius) {
                culledChunks.add(c)
            }
        }

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        // 1. Sky Dome
        drawSky()

        // 2. Low-Poly Terrain Chunks
        drawTerrainChunks(camX, camY, camZ)

        // 3. Batch & Render GPU-Instanced Nature Kit Props + Low-Poly Sky Clouds
        collectVisibleProps(camX, camY, camZ, hFwdX, hFwdZ, elapsedSec)
        drawNatureProps(elapsedSec)

        // 4. Outer Sea Horizon + Chunk Water Surfaces
        drawWater(camX, camY, camZ, elapsedSec)
    }

    private fun collectVisibleProps(
        camX: Double,
        camY: Double,
        camZ: Double,
        hFwdX: Float,
        hFwdZ: Float,
        elapsedSec: Float,
    ) {
        natureMeshStore.clearFrameInstances()

        val maxGrassCarpetDistSq = 94f * 94f
        val maxMicroDistSq = 152f * 152f
        val maxNearPropDistSq = 335f * 335f
        val maxFarTreeDistSq = 1_240f * 1_240f

        for (i in culledChunks.indices) {
            val chunk = culledChunks[i]
            val props = chunk.props
            if (props.isEmpty()) continue

            for (pIdx in props.indices) {
                val p = props[pIdx]
                val rx = (p.worldX - camX).toFloat()
                val rz = (p.worldZ - camZ).toFloat()
                val distSq = rx * rx + rz * rz

                val maxDist = when {
                    p.species == PropSpecies.GRASS_CARPET -> maxGrassCarpetDistSq
                    !p.species.drawFarLod && p.species.baseRadiusM < 0.65f -> maxMicroDistSq
                    !p.species.drawFarLod -> maxNearPropDistSq
                    else -> maxFarTreeDistSq
                }
                if (distSq > maxDist) continue

                // Tight horizontal cone culling beyond 14m
                if (distSq > 196f) {
                    val dot = rx * hFwdX + rz * hFwdZ
                    if (dot < -10f) continue
                }

                val ry = (p.worldY - camY).toFloat()
                natureMeshStore.appendInstance(
                    species = p.species,
                    relX = rx,
                    relY = ry,
                    relZ = rz,
                    scale = p.scale,
                    sinYaw = p.sinYaw,
                    cosYaw = p.cosYaw,
                    tint = p.tint,
                )
            }
        }

        // Add 18 stylized drifting low-poly clouds inside the sunlit sky horizon
        for (c in 0 until 18) {
            val hx = (TerrainMath.hash2D(c.toLong(), 1L, 9901L) - 0.5f) * 4_200f
            val hz = (TerrainMath.hash2D(c.toLong(), 2L, 9907L) - 0.5f) * 4_200f
            val driftX = ((hx + elapsedSec * 6.5f + 2_100f) % 4_200f) - 2_100f
            val altY = (370f + TerrainMath.hash2D(c.toLong(), 3L, 9923L) * 140f - camY).toFloat()
            val sc = 26f + TerrainMath.hash2D(c.toLong(), 4L, 9931L) * 24f
            val yaw = TerrainMath.hash2D(c.toLong(), 5L, 9941L) * 6.283f

            natureMeshStore.appendInstance(
                species = PropSpecies.CLOUD_CLUSTER,
                relX = driftX,
                relY = altY,
                relZ = hz,
                scale = sc,
                sinYaw = sin(yaw.toDouble()).toFloat(),
                cosYaw = cos(yaw.toDouble()).toFloat(),
                tint = 0f,
            )
        }
    }

    private fun drawNatureProps(elapsedSec: Float) {
        GLES30.glUseProgram(propProgram)
        GLES30.glUniformMatrix4fv(pViewProjLoc, 1, false, viewProjMatrix, 0)
        GLES30.glUniform1f(pTimeLoc, elapsedSec)
        GLES30.glUniform3fv(pSunDirLoc, 1, sunDir, 0)
        GLES30.glUniform3fv(pFogColorLoc, 1, fogColor, 0)
        GLES30.glUniform1f(pFogStartLoc, fogStart)
        GLES30.glUniform1f(pFogEndLoc, fogEnd)

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glEnableVertexAttribArray(4)

        val vertStride = 7 * 4
        val instStride = NatureMeshStore.INSTANCE_FLOATS * 4

        for (mesh in natureMeshStore.allMeshes()) {
            val count = mesh.activeInstanceCount
            if (count <= 0) continue

            val fadeStart: Float
            val fadeEnd: Float
            when {
                mesh.species == PropSpecies.CLOUD_CLUSTER -> {
                    fadeStart = 9_999f
                    fadeEnd = 10_500f
                }
                mesh.species == PropSpecies.GRASS_CARPET -> {
                    fadeStart = 66f
                    fadeEnd = 94f
                }
                !mesh.species.drawFarLod && mesh.species.baseRadiusM < 0.65f -> {
                    fadeStart = 115f
                    fadeEnd = 152f
                }
                !mesh.species.drawFarLod -> {
                    fadeStart = 265f
                    fadeEnd = 335f
                }
                else -> {
                    fadeStart = 980f
                    fadeEnd = 1_240f
                }
            }
            GLES30.glUniform1f(pPropFadeStartLoc, fadeStart)
            GLES30.glUniform1f(pPropFadeEndLoc, fadeEnd)

            if (mesh.species.doubleSided) {
                GLES30.glDisable(GLES30.GL_CULL_FACE)
            } else {
                GLES30.glEnable(GLES30.GL_CULL_FACE)
            }

            mesh.instanceBuffer.flip()
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, mesh.instanceVbo)
            GLES30.glBufferSubData(
                GLES30.GL_ARRAY_BUFFER,
                0,
                count * instStride,
                mesh.instanceBuffer,
            )
            GLES30.glVertexAttribPointer(3, 4, GLES30.GL_FLOAT, false, instStride, 0)
            GLES30.glVertexAttribPointer(4, 4, GLES30.GL_FLOAT, false, instStride, 16)
            GLES30.glVertexAttribDivisor(3, 1)
            GLES30.glVertexAttribDivisor(4, 1)

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, mesh.vbo)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, vertStride, 0)
            GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, vertStride, 12)
            GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, vertStride, 24)

            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, mesh.ebo)
            GLES30.glDrawElementsInstanced(
                GLES30.GL_TRIANGLES,
                mesh.indexCount,
                GLES30.GL_UNSIGNED_SHORT,
                0,
                count,
            )
        }

        GLES30.glVertexAttribDivisor(3, 0)
        GLES30.glVertexAttribDivisor(4, 0)
        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glDisableVertexAttribArray(3)
        GLES30.glDisableVertexAttribArray(4)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
    }

    private fun drawSky() {
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDepthMask(false)
        GLES30.glUseProgram(skyProgram)
        GLES30.glUniformMatrix4fv(sInvViewProjLoc, 1, false, invViewProjMatrix, 0)
        GLES30.glUniform3fv(sSunDirLoc, 1, sunDir, 0)
        GLES30.glUniform3fv(sFogColorLoc, 1, fogColor, 0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, skyVbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisableVertexAttribArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)

        GLES30.glDepthMask(true)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
    }

    private fun drawTerrainChunks(camX: Double, camY: Double, camZ: Double) {
        GLES30.glUseProgram(terrainProgram)
        GLES30.glUniformMatrix4fv(tViewProjLoc, 1, false, viewProjMatrix, 0)
        GLES30.glUniform3fv(tSunDirLoc, 1, sunDir, 0)
        GLES30.glUniform3fv(tFogColorLoc, 1, fogColor, 0)
        GLES30.glUniform1f(tFogStartLoc, fogStart)
        GLES30.glUniform1f(tFogEndLoc, fogEnd)

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, chunkManager.terrainEbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glEnableVertexAttribArray(2)

        val stride = ChunkMeshBuilder.TERRAIN_FLOATS_PER_VERT * 4
        val relCamY = (-camY).toFloat()

        for (i in culledChunks.indices) {
            val chunk = culledChunks[i]
            val offX = (chunk.originX - camX).toFloat()
            val offZ = (chunk.originZ - camZ).toFloat()

            GLES30.glUniform3f(tChunkOffsetLoc, offX, relCamY, offZ)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, chunk.terrainVbo)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
            GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 12)
            GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, stride, 24)
            GLES30.glDrawElements(
                GLES30.GL_TRIANGLES,
                ChunkMeshBuilder.TERRAIN_INDEX_COUNT,
                GLES30.GL_UNSIGNED_SHORT,
                0,
            )
        }

        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    private fun drawWater(camX: Double, camY: Double, camZ: Double, elapsedSec: Float) {
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(false)

        GLES30.glUseProgram(waterProgram)
        GLES30.glUniformMatrix4fv(wViewProjLoc, 1, false, viewProjMatrix, 0)
        GLES30.glUniform1f(wTimeLoc, elapsedSec)
        GLES30.glUniform3fv(wSunDirLoc, 1, sunDir, 0)
        GLES30.glUniform3fv(wFogColorLoc, 1, fogColor, 0)
        GLES30.glUniform1f(wFogStartLoc, fogStart)
        GLES30.glUniform1f(wFogEndLoc, fogEnd)

        val relCamY = (-camY).toFloat()

        GLES30.glUniform3f(wChunkOffsetLoc, 0f, relCamY - 0.14f, 0f)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, horizonOceanVbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 16, 0)
        GLES30.glVertexAttribPointer(1, 1, GLES30.GL_FLOAT, false, 16, 12)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, chunkManager.waterEbo)
        val stride = ChunkMeshBuilder.WATER_FLOATS_PER_VERT * 4

        for (i in culledChunks.indices) {
            val chunk = culledChunks[i]
            if (!chunk.hasWater) continue

            val offX = (chunk.originX - camX).toFloat()
            val offZ = (chunk.originZ - camZ).toFloat()

            GLES30.glUniform3f(wChunkOffsetLoc, offX, relCamY, offZ)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, chunk.waterVbo)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
            GLES30.glVertexAttribPointer(1, 1, GLES30.GL_FLOAT, false, stride, 12)
            GLES30.glDrawElements(
                GLES30.GL_TRIANGLES,
                ChunkMeshBuilder.WATER_INDEX_COUNT,
                GLES30.GL_UNSIGNED_SHORT,
                0,
            )
        }

        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)

        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun initSkyQuad() {
        val quad = floatArrayOf(
            -1f, -1f,
            1f, -1f,
            -1f, 1f,
            1f, 1f,
        )
        val buf = toDirectFloatBuffer(quad)
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        skyVbo = ids[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, skyVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quad.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    private fun initHorizonOcean() {
        val r = 6_000f
        val verts = floatArrayOf(
            -r, 0f, -r, 12f,
            -r, 0f, r, 12f,
            r, 0f, -r, 12f,
            r, 0f, r, 12f,
        )
        val buf = toDirectFloatBuffer(verts)
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        horizonOceanVbo = ids[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, horizonOceanVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    private fun toDirectFloatBuffer(data: FloatArray): FloatBuffer {
        return ByteBuffer
            .allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(data)
                position(0)
            }
    }

    fun release() {
        chunkManager.releaseGl()
        chunkManager.shutdown()
        natureMeshStore.release()
        val ids = intArrayOf(skyVbo, horizonOceanVbo)
        GLES30.glDeleteBuffers(2, ids, 0)
    }
}
