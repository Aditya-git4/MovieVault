package com.cinevault.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cinevault.app.ui.theme.AmbientOrbBlue
import com.cinevault.app.ui.theme.AmbientOrbRose
import com.cinevault.app.ui.theme.AppleBlue
import com.cinevault.app.ui.theme.AppleWhite
import com.cinevault.app.ui.theme.CinemaRose
import com.cinevault.app.ui.theme.GlassBorderBottom
import com.cinevault.app.ui.theme.GlassBorderTop
import com.cinevault.app.ui.theme.ObsidianBackground
import com.cinevault.app.ui.theme.TextPrimary
import com.cinevault.app.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Custom geometric MovieVault frosted glass emblem (matches adaptive launcher icon).
 */
@Composable
fun MovieVaultLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    shimmerProgress: Float = -1f
) {
    val cornerRadius = size * 0.28f
    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF1A2C54),
                        Color(0xFF0C1222),
                        ObsidianBackground
                    )
                )
            )
            .border(
                width = (size.value * 0.025f).coerceAtLeast(1f).dp,
                brush = Brush.verticalGradient(
                    colors = listOf(GlassBorderTop, GlassBorderBottom)
                ),
                shape = shape
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height

            // Subtle rose bottom-right inner glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(CinemaRose.copy(alpha = 0.35f), Color.Transparent),
                    center = Offset(w * 0.85f, h * 0.85f),
                    radius = w * 0.65f
                ),
                radius = w * 0.65f,
                center = Offset(w * 0.85f, h * 0.85f)
            )

            // Frosted top sheen
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.18f), Color.Transparent),
                    startY = 0f,
                    endY = h * 0.55f
                )
            )

            // Stylized MovieVault "M" pillars
            val mPath = Path().apply {
                moveTo(w * 0.24f, h * 0.74f)
                lineTo(w * 0.24f, h * 0.30f)
                lineTo(w * 0.50f, h * 0.50f)
                lineTo(w * 0.76f, h * 0.30f)
                lineTo(w * 0.76f, h * 0.74f)
            }
            drawPath(
                path = mPath,
                brush = Brush.linearGradient(
                    colors = listOf(AppleWhite, Color(0xFFD7E3FF)),
                    start = Offset(w * 0.2f, h * 0.2f),
                    end = Offset(w * 0.8f, h * 0.8f)
                ),
                style = Stroke(
                    width = w * 0.088f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )

            // Luminous sapphire-to-rose play prism inside vault
            val playPath = Path().apply {
                moveTo(w * 0.43f, h * 0.56f)
                lineTo(w * 0.62f, h * 0.66f)
                lineTo(w * 0.43f, h * 0.76f)
                close()
            }
            drawPath(
                path = playPath,
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFF38BDF8), AppleBlue, CinemaRose),
                    start = Offset(w * 0.43f, h * 0.56f),
                    end = Offset(w * 0.62f, h * 0.76f)
                )
            )

            // Optional animated diagonal specular sweep during launch
            if (shimmerProgress in -0.5f..1.5f) {
                val sx = w * shimmerProgress
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.42f),
                            Color.Transparent
                        ),
                        start = Offset(sx - w * 0.25f, 0f),
                        end = Offset(sx + w * 0.25f, h)
                    )
                )
            }
        }
    }
}

/**
 * Apple TV+ inspired cinematic app opening animation overlay.
 */
@Composable
fun MovieVaultLaunchOverlay(
    onFinished: () -> Unit
) {
    var visible by remember { mutableStateOf(true) }
    val logoScale = remember { Animatable(0.68f) }
    val logoAlpha = remember { Animatable(0f) }
    val glowScale = remember { Animatable(0.4f) }
    val textAlpha = remember { Animatable(0f) }
    val textOffsetY = remember { Animatable(24f) }
    val shimmer = remember { Animatable(-0.5f) }

    LaunchedEffect(Unit) {
        launch {
            logoAlpha.animateTo(1f, animationSpec = tween(420, easing = FastOutSlowInEasing))
        }
        launch {
            logoScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessLow
                )
            )
        }
        launch {
            glowScale.animateTo(1.15f, animationSpec = tween(900, easing = FastOutSlowInEasing))
        }
        delay(220)
        launch {
            textAlpha.animateTo(1f, animationSpec = tween(460, easing = FastOutSlowInEasing))
        }
        launch {
            textOffsetY.animateTo(0f, animationSpec = tween(460, easing = FastOutSlowInEasing))
        }
        delay(120)
        shimmer.animateTo(1.5f, animationSpec = tween(680, easing = FastOutSlowInEasing))
        delay(320)
        visible = false
        delay(360)
        onFinished()
    }

    AnimatedVisibility(
        visible = visible,
        exit = fadeOut(tween(340)) + scaleOut(targetScale = 1.08f, animationSpec = tween(340))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBackground),
            contentAlignment = Alignment.Center
        ) {
            // Expanding cinema aura glow
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = glowScale.value
                        scaleY = glowScale.value
                        alpha = logoAlpha.value
                    }
            ) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            AmbientOrbBlue.copy(alpha = 0.34f),
                            AmbientOrbRose.copy(alpha = 0.14f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = size.minDimension * 0.55f
                    ),
                    radius = size.minDimension * 0.55f,
                    center = center
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                MovieVaultLogoMark(
                    size = 104.dp,
                    shimmerProgress = shimmer.value,
                    modifier = Modifier.graphicsLayer {
                        scaleX = logoScale.value
                        scaleY = logoScale.value
                        alpha = logoAlpha.value
                    }
                )

                Spacer(modifier = Modifier.height(22.dp))

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.graphicsLayer {
                        alpha = textAlpha.value
                        translationY = textOffsetY.value
                    }
                ) {
                    Text(
                        text = "MovieVault",
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.8).sp
                        ),
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "CINEMA IN MOTION",
                        style = MaterialTheme.typography.labelSmall.copy(
                            letterSpacing = 3.2.sp
                        ),
                        color = TextSecondary
                    )
                }
            }
        }
    }
}
