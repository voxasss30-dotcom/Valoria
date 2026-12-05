package com.example.render

import android.content.res.AssetManager
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.world.GrassCarpetField
import com.example.world.PropSpecies
import com.example.world.TerrainMath
import com.example.world.WorldGeography
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * OpenGL ES 3.0 renderer for Valoria.
 * Renders a 1024x1024 texel-snapped directional shadow map, sunlit sky + drifting low-poly clouds,
 * floating-origin LOD terrain, GPU-instanced Nature kit vegetation/rocks, dense full-ground
 * interactive grass carpet, fluttering meadow butterflies, and translucent water.
 */
class ValoriaRenderer(
    private val assets: AssetManager,
    private val playerController: PlayerController,
    private val onFirstChunksWarmed: () -> Unit,
) : GLSurfaceView.Renderer {

    companion object {
        private const val SHADOW_MAP_SIZE = 1024
        private const val SHADOW_HALF_EXTENT_M = 68f
        private const val SHADOW_AHEAD_M = 26.0
        private const val SHADOW_OPACITY = 0.58f
    }

    private var shadowTerrainProgram = 0
    private var shadowPropProgram = 0
    private var terrainProgram = 0
    private var propProgram = 0
    private var waterProgram = 0
    private var skyProgram = 0
    private var skyVbo = 0
    private var horizonOceanVbo = 0

    // Shadow map FBO + texture
    private var shadowFbo = 0
    private var shadowTex = 0
    private var hasShadowMap = false
    private var viewWidth = 1280
    private var viewHeight = 720

    // Shadow pass uniform locations
    private var stViewProjLoc = 0
    private var stChunkOffsetLoc = 0
    private var spViewProjLoc = 0
    private var spTimeLoc = 0
    private var spNatureTexLoc = 0

    // Terrain uniform locations
    private var tViewProjLoc = 0
    private var tShadowViewProjLoc = 0
    private var tChunkOffsetLoc = 0
    private var tSunDirLoc = 0
    private var tFogColorLoc = 0
    private var tFogStartLoc = 0
    private var tFogEndLoc = 0
    private var tShadowOpacityLoc = 0
    private var tHasShadowMapLoc = 0
    private var tShadowMapLoc = 0

    // Instanced Nature prop uniform locations
    private var pViewProjLoc = 0
    private var pShadowViewProjLoc = 0
    private var pTimeLoc = 0
    private var pPropFadeStartLoc = 0
    private var pPropFadeEndLoc = 0
    private var pPlayerPhysicsLoc = 0
    private var pSunDirLoc = 0
    private var pFogColorLoc = 0
    private var pFogStartLoc = 0
    private var pFogEndLoc = 0
    private var pShadowOpacityLoc = 0
    private var pHasShadowMapLoc = 0
    private var pShadowMapLoc = 0
    private var pNatureTexLoc = 0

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
    private val grassCarpetField = GrassCarpetField()
    private val visibleChunks = ArrayList<ChunkManager.GpuChunk>(240)
    private val culledChunks = ArrayList<ChunkManager.GpuChunk>(160)

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val viewProjMatrix = FloatArray(16)
    private val invViewProjMatrix = FloatArray(16)

    private val lightRotView = FloatArray(16)
    private val shadowViewMatrix = FloatArray(16)
    private val shadowProjMatrix = FloatArray(16)
    private val shadowViewProjMatrix = FloatArray(16)

    // Slightly warmer golden-angle sunlight so trees & ridges cast crisp, grounded shadows
    private val sunDir = floatArrayOf(0.62f, 0.56f, -0.55f)
    private val fogColor = floatArrayOf(0.68f, 0.88f, 0.96f)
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

        Matrix.setLookAtM(
            lightRotView,
            0,
            sunDir[0],
            sunDir[1],
            sunDir[2],
            0f,
            0f,
            0f,
            0f,
            1f,
            0f,
        )

        shadowTerrainProgram = Shaders.compileProgram(Shaders.SHADOW_TERRAIN_VERT, Shaders.SHADOW_FRAG)
        shadowPropProgram = Shaders.compileProgram(Shaders.SHADOW_PROP_VERT, Shaders.SHADOW_PROP_FRAG)
        terrainProgram = Shaders.compileProgram(Shaders.TERRAIN_VERT, Shaders.TERRAIN_FRAG)
        propProgram = Shaders.compileProgram(Shaders.PROP_VERT, Shaders.PROP_FRAG)
        waterProgram = Shaders.compileProgram(Shaders.WATER_VERT, Shaders.WATER_FRAG)
        skyProgram = Shaders.compileProgram(Shaders.SKY_VERT, Shaders.SKY_FRAG)

        stViewProjLoc = GLES30.glGetUniformLocation(shadowTerrainProgram, "uShadowViewProj")
        stChunkOffsetLoc = GLES30.glGetUniformLocation(shadowTerrainProgram, "uChunkOffset")
        spViewProjLoc = GLES30.glGetUniformLocation(shadowPropProgram, "uShadowViewProj")
        spTimeLoc = GLES30.glGetUniformLocation(shadowPropProgram, "uTime")
        spNatureTexLoc = GLES30.glGetUniformLocation(shadowPropProgram, "uNatureTex")

        tViewProjLoc = GLES30.glGetUniformLocation(terrainProgram, "uViewProj")
        tShadowViewProjLoc = GLES30.glGetUniformLocation(terrainProgram, "uShadowViewProj")
        tChunkOffsetLoc = GLES30.glGetUniformLocation(terrainProgram, "uChunkOffset")
        tSunDirLoc = GLES30.glGetUniformLocation(terrainProgram, "uSunDir")
        tFogColorLoc = GLES30.glGetUniformLocation(terrainProgram, "uFogColor")
        tFogStartLoc = GLES30.glGetUniformLocation(terrainProgram, "uFogStart")
        tFogEndLoc = GLES30.glGetUniformLocation(terrainProgram, "uFogEnd")
        tShadowOpacityLoc = GLES30.glGetUniformLocation(terrainProgram, "uShadowOpacity")
        tHasShadowMapLoc = GLES30.glGetUniformLocation(terrainProgram, "uHasShadowMap")
        tShadowMapLoc = GLES30.glGetUniformLocation(terrainProgram, "uShadowMap")

        pViewProjLoc = GLES30.glGetUniformLocation(propProgram, "uViewProj")
        pShadowViewProjLoc = GLES30.glGetUniformLocation(propProgram, "uShadowViewProj")
        pTimeLoc = GLES30.glGetUniformLocation(propProgram, "uTime")
        pPropFadeStartLoc = GLES30.glGetUniformLocation(propProgram, "uPropFadeStart")
        pPropFadeEndLoc = GLES30.glGetUniformLocation(propProgram, "uPropFadeEnd")
        pPlayerPhysicsLoc = GLES30.glGetUniformLocation(propProgram, "uPlayerPhysics")
        pSunDirLoc = GLES30.glGetUniformLocation(propProgram, "uSunDir")
        pFogColorLoc = GLES30.glGetUniformLocation(propProgram, "uFogColor")
        pFogStartLoc = GLES30.glGetUniformLocation(propProgram, "uFogStart")
        pFogEndLoc = GLES30.glGetUniformLocation(propProgram, "uFogEnd")
        pShadowOpacityLoc = GLES30.glGetUniformLocation(propProgram, "uShadowOpacity")
        pHasShadowMapLoc = GLES30.glGetUniformLocation(propProgram, "uHasShadowMap")
        pShadowMapLoc = GLES30.glGetUniformLocation(propProgram, "uShadowMap")
        pNatureTexLoc = GLES30.glGetUniformLocation(propProgram, "uNatureTex")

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
        initShadowMap()
        initSkyQuad()
        initHorizonOcean()

        val now = System.nanoTime()
        lastFrameNanos = now
        startTimeNanos = now
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewWidth = width.coerceAtLeast(1)
        viewHeight = height.coerceAtLeast(1)
        GLES30.glViewport(0, 0, viewWidth, viewHeight)
        val aspect = viewWidth.toFloat() / viewHeight.toFloat()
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

        updateShadowMatrix(camX, camY, camZ, hFwdX, hFwdZ)

        // Collect & upload GPU-instanced Nature props once so shadow pass + main pass share buffers
        collectVisibleProps(camX, camY, camZ, hFwdX, hFwdZ, elapsedSec)
        uploadFrameInstanceBuffers()

        // 0. Directional Shadow Depth Pass (1024x1024 texel-snapped ortho)
        drawShadowPass(camX, camY, camZ, elapsedSec)

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        // Bind shadow texture once on texture unit 2 for terrain + props
        if (hasShadowMap) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowTex)
        }

        // 1. Sky Dome
        drawSky()

        // 2. Low-Poly Terrain Chunks (receiving directional shadows)
        drawTerrainChunks(camX, camY, camZ)

        // 3. GPU-Instanced Nature Kit Props, Full-Ground Grass Carpet, Butterflies & Clouds
        drawNatureProps(elapsedSec)

        // 4. Outer Sea Horizon + Chunk Water Surfaces
        drawWater(camX, camY, camZ, elapsedSec)
    }

    private fun updateShadowMatrix(
        camX: Double,
        camY: Double,
        camZ: Double,
        hFwdX: Float,
        hFwdZ: Float,
    ) {
        if (!hasShadowMap) return

        // Light-space orthonormal axes (row 0 = right, row 1 = up, row 2 = back toward sun)
        val rx = lightRotView[0].toDouble()
        val ry = lightRotView[4].toDouble()
        val rz = lightRotView[8].toDouble()
        val ux = lightRotView[1].toDouble()
        val uy = lightRotView[5].toDouble()
        val uz = lightRotView[9].toDouble()
        val bx = lightRotView[2].toDouble()
        val by = lightRotView[6].toDouble()
        val bz = lightRotView[10].toDouble()

        val anchorWorldX = camX + hFwdX * SHADOW_AHEAD_M
        val anchorWorldY = camY
        val anchorWorldZ = camZ + hFwdZ * SHADOW_AHEAD_M

        val texelWorld = (SHADOW_HALF_EXTENT_M * 2.0) / SHADOW_MAP_SIZE.toDouble()
        val anchorLx = rx * anchorWorldX + ry * anchorWorldY + rz * anchorWorldZ
        val anchorLy = ux * anchorWorldX + uy * anchorWorldY + uz * anchorWorldZ
        val anchorLz = bx * anchorWorldX + by * anchorWorldY + bz * anchorWorldZ

        val snapLx = floor(anchorLx / texelWorld) * texelWorld
        val snapLy = floor(anchorLy / texelWorld) * texelWorld

        val camLx = rx * camX + ry * camY + rz * camZ
        val camLy = ux * camX + uy * camY + uz * camZ
        val camLz = bx * camX + by * camY + bz * camZ

        val relLx = (snapLx - camLx).toFloat()
        val relLy = (snapLy - camLy).toFloat()
        val relLz = (anchorLz - camLz).toFloat()

        // Transform snapped light-space center back to camera-relative world coordinates
        val targetX = (rx * relLx + ux * relLy + bx * relLz).toFloat()
        val targetY = (ry * relLx + uy * relLy + by * relLz).toFloat()
        val targetZ = (rz * relLx + uz * relLy + bz * relLz).toFloat()

        val lightDist = 180f
        Matrix.setLookAtM(
            shadowViewMatrix,
            0,
            targetX + sunDir[0] * lightDist,
            targetY + sunDir[1] * lightDist,
            targetZ + sunDir[2] * lightDist,
            targetX,
            targetY,
            targetZ,
            0f,
            1f,
            0f,
        )
        Matrix.orthoM(
            shadowProjMatrix,
            0,
            -SHADOW_HALF_EXTENT_M,
            SHADOW_HALF_EXTENT_M,
            -SHADOW_HALF_EXTENT_M,
            SHADOW_HALF_EXTENT_M,
            10f,
            380f,
        )
        Matrix.multiplyMM(shadowViewProjMatrix, 0, shadowProjMatrix, 0, shadowViewMatrix, 0)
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

        // 1. Dense zero-gap full-ground short grass carpet via toroidal cache
        grassCarpetField.forEachVisible(camX, camZ, hFwdX, hFwdZ, 44f) { wx, wy, wz, sc, sy, cy, tn ->
            natureMeshStore.appendInstance(
                species = PropSpecies.GRASS_CARPET,
                relX = (wx - camX).toFloat(),
                relY = (wy - camY).toFloat(),
                relZ = (wz - camZ).toFloat(),
                scale = sc,
                sinYaw = sy,
                cosYaw = cy,
                tint = tn,
            )
        }

        // 2. Trees, bushes, wildflowers, ferns, rocks from active terrain chunks
        val maxMicroDistSq = 135f * 135f
        val maxNearPropDistSq = 320f * 320f
        val maxFarTreeDistSq = 1_240f * 1_240f

        for (i in visibleChunks.indices) {
            val chunk = visibleChunks[i]
            val props = chunk.props
            if (props.isEmpty()) continue

            // Quick chunk reject if far behind camera (still keep ~72m shadow-caster margin)
            val half = chunk.chunkSizeM * 0.5f
            val cdx = (chunk.originX + half - camX).toFloat()
            val cdz = (chunk.originZ + half - camZ).toFloat()
            val cDistSq = cdx * cdx + cdz * cdz
            val cRadius = chunk.chunkSizeM * 0.8f
            if (cDistSq > (cRadius + 75f) * (cRadius + 75f) && (cdx * hFwdX + cdz * hFwdZ) < -(cRadius + 30f)) {
                continue
            }

            for (pIdx in props.indices) {
                val p = props[pIdx]
                val rx = (p.worldX - camX).toFloat()
                val rz = (p.worldZ - camZ).toFloat()
                val distSq = rx * rx + rz * rz

                val maxDist = when {
                    !p.species.drawFarLod && p.species.baseRadiusM < 0.65f -> maxMicroDistSq
                    !p.species.drawFarLod -> maxNearPropDistSq
                    else -> maxFarTreeDistSq
                }
                if (distSq > maxDist) continue

                // Allow shadow-casting trees/boulders slightly behind camera so their shadows still land ahead
                if (p.species.castsShadow && distSq < 88f * 88f) {
                    if (distSq > 900f && (rx * hFwdX + rz * hFwdZ) < -28f) continue
                } else if (distSq > 196f) {
                    if ((rx * hFwdX + rz * hFwdZ) < -10f) continue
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

        // 3. Peaceful fluttering meadow butterflies (20m world grid around player)
        val bStep = 20.0
        val baseBx = floor(camX / bStep).toLong()
        val baseBz = floor(camZ / bStep).toLong()
        for (dz in -2..2) {
            for (dx in -2..2) {
                val gx = baseBx + dx
                val gz = baseBz + dz
                val rExists = TerrainMath.hash2D(gx, gz, 9401L)
                if (rExists > 0.56f) continue

                val wx0 = (gx + 0.25 + TerrainMath.hash2D(gx, gz, 9413L) * 0.5) * bStep
                val wz0 = (gz + 0.25 + TerrainMath.hash2D(gx, gz, 9421L) * 0.5) * bStep
                val g = WorldGeography.sampleGroundQuick(wx0, wz0)
                if (g.height < 2.8f || g.height > 110f || g.slopeTan > 0.42f || g.inCanyonZone) continue

                val rPhase = TerrainMath.hash2D(gx, gz, 9433L)
                val rSpeed = TerrainMath.hash2D(gx, gz, 9449L)
                val rTint = TerrainMath.hash2D(gx, gz, 9461L)
                val speed = 0.65f + rSpeed * 0.45f
                val phase = elapsedSec * speed + rPhase * 6.283f

                val offX = cos(phase.toDouble()) * 3.1 + sin(phase * 0.68) * 1.4
                val offZ = sin(phase * 1.12) * 2.9
                val dOffX = -sin(phase.toDouble()) * 3.1 * speed + cos(phase * 0.68) * 1.4 * 0.68 * speed
                val dOffZ = cos(phase * 1.12) * 2.9 * 1.12 * speed
                val heading = atan2(dOffX, -dOffZ).toFloat()

                val wx = wx0 + offX
                val wz = wz0 + offZ
                val wy = WorldGeography.sampleHeight(wx, wz) + 0.92f + sin(phase * 2.4f) * 0.42f
                val sc = 0.92f + rTint * 0.40f

                natureMeshStore.appendInstance(
                    species = PropSpecies.BUTTERFLY,
                    relX = (wx - camX).toFloat(),
                    relY = (wy - camY).toFloat(),
                    relZ = (wz - camZ).toFloat(),
                    scale = sc,
                    sinYaw = sin(heading.toDouble()).toFloat(),
                    cosYaw = cos(heading.toDouble()).toFloat(),
                    tint = (rTint - 0.5f) * 0.45f,
                )
            }
        }

        // 4. Gliding valley songbirds circling serenely above meadows & lakes
        for (b in 0 until 20) {
            val anchorX = (TerrainMath.hash2D(b.toLong(), 11L, 9511L) - 0.5f) * 320f
            val anchorZ = (TerrainMath.hash2D(b.toLong(), 13L, 9521L) - 0.5f) * 320f
            val orbitR = 26f + TerrainMath.hash2D(b.toLong(), 17L, 9533L) * 42f
            val angSpeed = 0.22f + TerrainMath.hash2D(b.toLong(), 19L, 9547L) * 0.16f
            val phase = elapsedSec * angSpeed + TerrainMath.hash2D(b.toLong(), 23L, 9551L) * 6.283f
            val dir = if (b % 2 == 0) 1f else -1f

            val wx = camX + anchorX + cos(phase.toDouble()) * orbitR
            val wz = camZ + anchorZ + sin((phase * dir).toDouble()) * orbitR
            val vx = -sin(phase.toDouble()) * orbitR * angSpeed
            val vz = cos((phase * dir).toDouble()) * orbitR * angSpeed * dir
            val heading = atan2(vx, -vz).toFloat()

            val altY = (68f + TerrainMath.hash2D(b.toLong(), 29L, 9587L) * 52f + sin(phase * 1.5f) * 3.5f - camY).toFloat()
            val sc = 1.45f + TerrainMath.hash2D(b.toLong(), 31L, 9599L) * 0.65f

            natureMeshStore.appendInstance(
                species = PropSpecies.SKY_BIRD,
                relX = (wx - camX).toFloat(),
                relY = altY,
                relZ = (wz - camZ).toFloat(),
                scale = sc,
                sinYaw = sin(heading.toDouble()).toFloat(),
                cosYaw = cos(heading.toDouble()).toFloat(),
                tint = 0f,
            )
        }

        // 5. Stylized drifting low-poly clouds inside the sunlit sky horizon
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

    private fun uploadFrameInstanceBuffers() {
        val instStride = NatureMeshStore.INSTANCE_FLOATS * 4
        for (mesh in natureMeshStore.allMeshes()) {
            val count = mesh.activeInstanceCount
            if (count <= 0) continue
            mesh.instanceBuffer.flip()
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, mesh.instanceVbo)
            GLES30.glBufferSubData(
                GLES30.GL_ARRAY_BUFFER,
                0,
                count * instStride,
                mesh.instanceBuffer,
            )
        }
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    private fun drawShadowPass(
        camX: Double,
        camY: Double,
        camZ: Double,
        elapsedSec: Float,
    ) {
        if (!hasShadowMap) return

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFbo)
        GLES30.glViewport(0, 0, SHADOW_MAP_SIZE, SHADOW_MAP_SIZE)
        GLES30.glColorMask(false, false, false, false)
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glEnable(GLES30.GL_POLYGON_OFFSET_FILL)
        GLES30.glPolygonOffset(2.5f, 4.0f)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)

        // 1. Near LOD0 terrain ridges & cliffs into shadow map
        GLES30.glUseProgram(shadowTerrainProgram)
        GLES30.glUniformMatrix4fv(stViewProjLoc, 1, false, shadowViewProjMatrix, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, chunkManager.terrainEbo)
        GLES30.glEnableVertexAttribArray(0)

        val tStride = ChunkMeshBuilder.TERRAIN_FLOATS_PER_VERT * 4
        val relCamY = (-camY).toFloat()
        for (i in visibleChunks.indices) {
            val chunk = visibleChunks[i]
            if (chunk.key.lod != 0) continue
            val half = chunk.chunkSizeM * 0.5f
            val dx = (chunk.originX + half - camX).toFloat()
            val dz = (chunk.originZ + half - camZ).toFloat()
            if (dx * dx + dz * dz > 135f * 135f) continue

            val offX = (chunk.originX - camX).toFloat()
            val offZ = (chunk.originZ - camZ).toFloat()
            GLES30.glUniform3f(stChunkOffsetLoc, offX, relCamY, offZ)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, chunk.terrainVbo)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, tStride, 0)
            GLES30.glDrawElements(
                GLES30.GL_TRIANGLES,
                ChunkMeshBuilder.TERRAIN_INDEX_COUNT,
                GLES30.GL_UNSIGNED_SHORT,
                0,
            )
        }
        GLES30.glDisableVertexAttribArray(0)

        // 2. Shadow-casting trees, bushes, boulders (with real alpha-cutout leaf cards)
        GLES30.glUseProgram(shadowPropProgram)
        GLES30.glUniformMatrix4fv(spViewProjLoc, 1, false, shadowViewProjMatrix, 0)
        GLES30.glUniform1f(spTimeLoc, elapsedSec)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D_ARRAY, natureMeshStore.textureArrayId)
        GLES30.glUniform1i(spNatureTexLoc, 1)

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glEnableVertexAttribArray(4)
        GLES30.glEnableVertexAttribArray(5)
        GLES30.glEnableVertexAttribArray(6)

        val vertStride = NatureMeshStore.VERT_FLOATS * 4
        val instStride = NatureMeshStore.INSTANCE_FLOATS * 4
        for (mesh in natureMeshStore.allMeshes()) {
            val count = mesh.activeInstanceCount
            if (count <= 0 || !mesh.species.castsShadow) continue

            if (mesh.species.doubleSided) {
                GLES30.glDisable(GLES30.GL_CULL_FACE)
            } else {
                GLES30.glEnable(GLES30.GL_CULL_FACE)
            }

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, mesh.instanceVbo)
            GLES30.glVertexAttribPointer(3, 4, GLES30.GL_FLOAT, false, instStride, 0)
            GLES30.glVertexAttribPointer(4, 4, GLES30.GL_FLOAT, false, instStride, 16)
            GLES30.glVertexAttribDivisor(3, 1)
            GLES30.glVertexAttribDivisor(4, 1)

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, mesh.vbo)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, vertStride, 0)
            GLES30.glVertexAttribPointer(5, 2, GLES30.GL_FLOAT, false, vertStride, 28)
            GLES30.glVertexAttribPointer(6, 1, GLES30.GL_FLOAT, false, vertStride, 36)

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
        GLES30.glDisableVertexAttribArray(3)
        GLES30.glDisableVertexAttribArray(4)
        GLES30.glDisableVertexAttribArray(5)
        GLES30.glDisableVertexAttribArray(6)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)

        GLES30.glDisable(GLES30.GL_POLYGON_OFFSET_FILL)
        GLES30.glColorMask(true, true, true, true)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, viewWidth, viewHeight)
    }

    private fun drawNatureProps(elapsedSec: Float) {
        GLES30.glUseProgram(propProgram)
        GLES30.glUniformMatrix4fv(pViewProjLoc, 1, false, viewProjMatrix, 0)
        GLES30.glUniformMatrix4fv(pShadowViewProjLoc, 1, false, shadowViewProjMatrix, 0)
        GLES30.glUniform1f(pTimeLoc, elapsedSec)
        GLES30.glUniform4f(
            pPlayerPhysicsLoc,
            playerController.moveDirX,
            playerController.moveDirZ,
            playerController.walkCycleRad,
            playerController.moveSpeedNorm,
        )
        GLES30.glUniform3fv(pSunDirLoc, 1, sunDir, 0)
        GLES30.glUniform3fv(pFogColorLoc, 1, fogColor, 0)
        GLES30.glUniform1f(pFogStartLoc, fogStart)
        GLES30.glUniform1f(pFogEndLoc, fogEnd)
        GLES30.glUniform1f(pShadowOpacityLoc, SHADOW_OPACITY)
        GLES30.glUniform1i(pHasShadowMapLoc, if (hasShadowMap) 1 else 0)
        GLES30.glUniform1i(pShadowMapLoc, 2)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D_ARRAY, natureMeshStore.textureArrayId)
        GLES30.glUniform1i(pNatureTexLoc, 1)

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glEnableVertexAttribArray(4)
        GLES30.glEnableVertexAttribArray(5)
        GLES30.glEnableVertexAttribArray(6)

        val vertStride = NatureMeshStore.VERT_FLOATS * 4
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
                mesh.species == PropSpecies.SKY_BIRD -> {
                    fadeStart = 185f
                    fadeEnd = 260f
                }
                mesh.species == PropSpecies.GRASS_CARPET -> {
                    fadeStart = 30f
                    fadeEnd = 44f
                }
                mesh.species == PropSpecies.BUTTERFLY -> {
                    fadeStart = 30f
                    fadeEnd = 45f
                }
                mesh.species == PropSpecies.REED_CLUSTER ||
                mesh.species == PropSpecies.PLANT_TROPICAL ||
                mesh.species == PropSpecies.FALLEN_LOG ||
                mesh.species == PropSpecies.TREE_STUMP -> {
                    fadeStart = 180f
                    fadeEnd = 240f
                }
                !mesh.species.drawFarLod && mesh.species.baseRadiusM < 0.70f -> {
                    fadeStart = 98f
                    fadeEnd = 135f
                }
                !mesh.species.drawFarLod -> {
                    fadeStart = 250f
                    fadeEnd = 320f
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

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, mesh.instanceVbo)
            GLES30.glVertexAttribPointer(3, 4, GLES30.GL_FLOAT, false, instStride, 0)
            GLES30.glVertexAttribPointer(4, 4, GLES30.GL_FLOAT, false, instStride, 16)
            GLES30.glVertexAttribDivisor(3, 1)
            GLES30.glVertexAttribDivisor(4, 1)

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, mesh.vbo)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, vertStride, 0)
            GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, vertStride, 12)
            GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, vertStride, 24)
            GLES30.glVertexAttribPointer(5, 2, GLES30.GL_FLOAT, false, vertStride, 28)
            GLES30.glVertexAttribPointer(6, 1, GLES30.GL_FLOAT, false, vertStride, 36)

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
        GLES30.glDisableVertexAttribArray(5)
        GLES30.glDisableVertexAttribArray(6)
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
        GLES30.glUniformMatrix4fv(tShadowViewProjLoc, 1, false, shadowViewProjMatrix, 0)
        GLES30.glUniform3fv(tSunDirLoc, 1, sunDir, 0)
        GLES30.glUniform3fv(tFogColorLoc, 1, fogColor, 0)
        GLES30.glUniform1f(tFogStartLoc, fogStart)
        GLES30.glUniform1f(tFogEndLoc, fogEnd)
        GLES30.glUniform1f(tShadowOpacityLoc, SHADOW_OPACITY)
        GLES30.glUniform1i(tHasShadowMapLoc, if (hasShadowMap) 1 else 0)
        GLES30.glUniform1i(tShadowMapLoc, 2)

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

    private fun initShadowMap() {
        val texIds = IntArray(1)
        GLES30.glGenTextures(1, texIds, 0)
        shadowTex = texIds[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowTex)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D,
            0,
            GLES30.GL_DEPTH_COMPONENT24,
            SHADOW_MAP_SIZE,
            SHADOW_MAP_SIZE,
            0,
            GLES30.GL_DEPTH_COMPONENT,
            GLES30.GL_UNSIGNED_INT,
            null,
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_COMPARE_MODE, GLES30.GL_COMPARE_REF_TO_TEXTURE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_COMPARE_FUNC, GLES30.GL_LEQUAL)

        val fboIds = IntArray(1)
        GLES30.glGenFramebuffers(1, fboIds, 0)
        shadowFbo = fboIds[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFbo)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER,
            GLES30.GL_DEPTH_ATTACHMENT,
            GLES30.GL_TEXTURE_2D,
            shadowTex,
            0,
        )
        GLES30.glDrawBuffers(1, intArrayOf(GLES30.GL_NONE), 0)
        GLES30.glReadBuffer(GLES30.GL_NONE)

        hasShadowMap = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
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
        val bufIds = intArrayOf(skyVbo, horizonOceanVbo)
        GLES30.glDeleteBuffers(2, bufIds, 0)
        if (shadowFbo != 0) {
            GLES30.glDeleteFramebuffers(1, intArrayOf(shadowFbo), 0)
            shadowFbo = 0
        }
        if (shadowTex != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(shadowTex), 0)
            shadowTex = 0
        }
    }
}
