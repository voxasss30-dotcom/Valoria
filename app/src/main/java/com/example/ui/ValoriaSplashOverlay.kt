package com.example.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.ValoriaAzure
import com.example.ui.theme.ValoriaCreamText
import com.example.ui.theme.ValoriaDeepTeal
import com.example.ui.theme.ValoriaMeadowGreen
import com.example.ui.theme.ValoriaSkyTop
import com.example.ui.theme.ValoriaSunGold
import com.example.ui.theme.ValoriaTurquoise

/**
 * Fullscreen landscape splash overlay shown while initial low-poly terrain chunks
 * warm up on the GPU, then fades smoothly into live first-person exploration.
 */
@Composable
fun ValoriaSplashOverlay(
    visibleAlpha: Float,
    modifier: Modifier = Modifier,
) {
    if (visibleAlpha <= 0.005f) return

    val crestReveal = remember { Animatable(0.88f) }
    LaunchedEffect(Unit) {
        crestReveal.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 750, easing = FastOutSlowInEasing),
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .alpha(visibleAlpha)
            .testTag("valoria_splash_overlay")
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        ValoriaDeepTeal,
                        ValoriaAzure,
                        ValoriaSkyTop.copy(alpha = 0.88f),
                    ),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // Crisp low-poly mountain & valley emblem drawn cleanly via Canvas
            Canvas(
                modifier = Modifier.size((116 * crestReveal.value).dp),
            ) {
                val w = size.width
                val h = size.height

                // Sunlit left peak facet
                val leftPeakLight = Path().apply {
                    moveTo(w * 0.50f, h * 0.14f)
                    lineTo(w * 0.20f, h * 0.68f)
                    lineTo(w * 0.50f, h * 0.56f)
                    close()
                }
                drawPath(leftPeakLight, color = ValoriaSunGold)

                // Shaded right peak facet
                val rightPeakDark = Path().apply {
                    moveTo(w * 0.50f, h * 0.14f)
                    lineTo(w * 0.50f, h * 0.56f)
                    lineTo(w * 0.80f, h * 0.68f)
                    close()
                }
                drawPath(rightPeakDark, color = Color(0xFFC89B4E))

                // Left green foothill facet
                val leftHill = Path().apply {
                    moveTo(w * 0.10f, h * 0.72f)
                    lineTo(w * 0.38f, h * 0.44f)
                    lineTo(w * 0.50f, h * 0.72f)
                    close()
                }
                drawPath(leftHill, color = ValoriaMeadowGreen)

                // Right valley terrace facet
                val rightHill = Path().apply {
                    moveTo(w * 0.50f, h * 0.72f)
                    lineTo(w * 0.64f, h * 0.48f)
                    lineTo(w * 0.90f, h * 0.72f)
                    close()
                }
                drawPath(rightHill, color = Color(0xFF539E46))

                // Turquoise bay base facet
                val bayBase = Path().apply {
                    moveTo(w * 0.10f, h * 0.72f)
                    lineTo(w * 0.90f, h * 0.72f)
                    lineTo(w * 0.50f, h * 0.88f)
                    close()
                }
                drawPath(bayBase, color = ValoriaTurquoise)
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = stringResource(R.string.app_name).uppercase(),
                style = MaterialTheme.typography.displayLarge,
                color = ValoriaCreamText,
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = stringResource(R.string.splash_subtitle),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 13.sp,
                    letterSpacing = 2.4.sp,
                ),
                color = ValoriaCreamText.copy(alpha = 0.78f),
            )
        }
    }
}
