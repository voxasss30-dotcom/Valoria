package com.example.render

import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent

/**
 * Fullscreen OpenGL ES 3.0 surface supporting smooth multi-touch camera look
 * isolated from the left-bottom analog stick overlay.
 */
class ValoriaGLSurfaceView(
    context: Context,
    private val playerController: PlayerController,
    onFirstChunksWarmed: () -> Unit,
) : GLSurfaceView(context) {

    private val renderer: ValoriaRenderer
    private var lookPointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var lastLookX: Float = 0f
    private var lastLookY: Float = 0f

    // Tuned sensitivity in radians per density-independent pixel
    private val lookSensitivityRadPerPx: Float

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 24, 0)
        preserveEGLContextOnPause = true

        renderer = ValoriaRenderer(context.assets, playerController, onFirstChunksWarmed)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY

        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        lookSensitivityRadPerPx = 0.0036f / density
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val actionMasked = event.actionMasked
        when (actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (lookPointerId == MotionEvent.INVALID_POINTER_ID) {
                    val idx = event.actionIndex
                    lookPointerId = event.getPointerId(idx)
                    lastLookX = event.getX(idx)
                    lastLookY = event.getY(idx)
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (lookPointerId != MotionEvent.INVALID_POINTER_ID) {
                    val idx = event.findPointerIndex(lookPointerId)
                    if (idx >= 0) {
                        val x = event.getX(idx)
                        val y = event.getY(idx)
                        val dx = x - lastLookX
                        val dy = y - lastLookY
                        lastLookX = x
                        lastLookY = y

                        // Guard against single-frame hardware touch spikes
                        val clampedDx = dx.coerceIn(-180f, 180f)
                        val clampedDy = dy.coerceIn(-180f, 180f)

                        playerController.addLookDelta(
                            deltaYawRad = clampedDx * lookSensitivityRadPerPx,
                            deltaPitchRad = -clampedDy * lookSensitivityRadPerPx,
                        )
                    }
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val pointerId = event.getPointerId(event.actionIndex)
                if (pointerId == lookPointerId) {
                    lookPointerId = MotionEvent.INVALID_POINTER_ID
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                lookPointerId = MotionEvent.INVALID_POINTER_ID
            }
        }
        return true
    }

    fun release() {
        queueEvent {
            renderer.release()
        }
    }
}
