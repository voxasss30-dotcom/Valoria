package com.example

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.audio.NatureAudioEngine
import com.example.render.PlayerController
import com.example.render.ValoriaGLSurfaceView
import com.example.ui.AnalogStickHud
import com.example.ui.ValoriaSplashOverlay
import com.example.ui.theme.ValoriaTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    private val playerController = PlayerController()
    private val audioEngine = NatureAudioEngine(playerController)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureFullscreenLandscape()

        setContent {
            ValoriaTheme {
                var minSplashElapsed by remember { mutableStateOf(false) }
                var chunksWarmed by remember { mutableStateOf(false) }

                LaunchedEffect(Unit) {
                    delay(1_450L)
                    minSplashElapsed = true
                    delay(2_050L)
                    chunksWarmed = true
                }

                val showSplash = !(minSplashElapsed && chunksWarmed)
                val splashAlpha by animateFloatAsState(
                    targetValue = if (showSplash) 1f else 0f,
                    animationSpec = tween(durationMillis = 520),
                    label = "splash_fade",
                )

                val glSurfaceView = remember {
                    ValoriaGLSurfaceView(
                        context = this@MainActivity,
                        playerController = playerController,
                        onFirstChunksWarmed = {
                            runOnUiThread { chunksWarmed = true }
                        },
                    )
                }

                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner, glSurfaceView) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> {
                                glSurfaceView.onResume()
                                audioEngine.start()
                            }
                            Lifecycle.Event.ON_PAUSE -> {
                                glSurfaceView.onPause()
                                audioEngine.pause()
                            }
                            Lifecycle.Event.ON_DESTROY -> {
                                audioEngine.release()
                                glSurfaceView.release()
                            }
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    AndroidView(
                        factory = { glSurfaceView },
                        modifier = Modifier.fillMaxSize(),
                    )

                    // Minimal HUD only: simple left-bottom analog stick
                    AnalogStickHud(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .windowInsetsPadding(WindowInsets.displayCutout)
                            .padding(start = 24.dp, bottom = 20.dp),
                        onMove = { x, y ->
                            playerController.setAnalogInput(x, y)
                        },
                    )

                    ValoriaSplashOverlay(visibleAlpha = splashAlpha)
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveSystemBars()
        }
    }

    private fun configureFullscreenLandscape() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val attrs = window.attributes
            attrs.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = attrs
        }
        applyImmersiveSystemBars()
    }

    private fun applyImmersiveSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}
