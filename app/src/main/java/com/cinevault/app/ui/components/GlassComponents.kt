package com.cinevault.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cinevault.app.ui.theme.AmbientOrbBlue
import com.cinevault.app.ui.theme.AmbientOrbIndigo
import com.cinevault.app.ui.theme.AmbientOrbRose
import com.cinevault.app.ui.theme.AppleWhite
import com.cinevault.app.ui.theme.GlassBorderBottom
import com.cinevault.app.ui.theme.GlassBorderTop
import com.cinevault.app.ui.theme.GlassDarkFill
import com.cinevault.app.ui.theme.GlassFillHigh
import com.cinevault.app.ui.theme.GlassFillLow
import com.cinevault.app.ui.theme.GlassFillMedium
import com.cinevault.app.ui.theme.ObsidianBackground
import com.cinevault.app.ui.theme.TextPrimary
import com.cinevault.app.ui.theme.TextSecondary

/**
 * Apple-style spring press animation modifier (subtle tactile bounce on touch).
 */
fun Modifier.springClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.95f,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "springPressScale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = onClick
        )
}

/**
 * Deep OLED obsidian canvas with softly drifting ambient cinema light orbs
 * so frosted glass surfaces catch luminous depth like visionOS / Apple TV+.
 */
@Composable
fun AmbientGlassBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "ambientMesh")
    val drift by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 14000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ambientDrift"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBackground)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Top-left sapphire glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        AmbientOrbBlue.copy(alpha = 0.24f),
                        Color.Transparent
                    ),
                    center = Offset(w * (0.18f + drift * 0.14f), h * (0.10f + drift * 0.05f)),
                    radius = w * 0.95f
                ),
                radius = w * 0.95f,
                center = Offset(w * (0.18f + drift * 0.14f), h * (0.10f + drift * 0.05f))
            )

            // Mid-right indigo glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        AmbientOrbIndigo.copy(alpha = 0.20f),
                        Color.Transparent
                    ),
                    center = Offset(w * (0.88f - drift * 0.12f), h * (0.42f + drift * 0.08f)),
                    radius = w * 0.85f
                ),
                radius = w * 0.85f,
                center = Offset(w * (0.88f - drift * 0.12f), h * (0.42f + drift * 0.08f))
            )

            // Bottom-left subtle cinema rose glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        AmbientOrbRose.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = Offset(w * (0.25f + drift * 0.10f), h * (0.88f - drift * 0.06f)),
                    radius = w * 0.9f
                ),
                radius = w * 0.9f,
                center = Offset(w * (0.25f + drift * 0.10f), h * (0.88f - drift * 0.06f))
            )
        }
        content()
    }
}

/**
 * Apple frosted glass container with layered specular gradient fill and luminous top-rim border.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    darkTint: Boolean = false,
    elevated: Boolean = false,
    borderWidth: Dp = 1.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val fillBrush = remember(darkTint, elevated) {
        when {
            darkTint -> Brush.verticalGradient(
                colors = listOf(
                    Color(0xB8141824),
                    GlassDarkFill
                )
            )
            elevated -> Brush.verticalGradient(
                colors = listOf(
                    GlassFillHigh,
                    GlassFillMedium
                )
            )
            else -> Brush.verticalGradient(
                colors = listOf(
                    GlassFillMedium,
                    GlassFillLow
                )
            )
        }
    }

    val borderBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                GlassBorderTop,
                GlassBorderBottom
            )
        )
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(fillBrush)
            .border(width = borderWidth, brush = borderBrush, shape = shape),
        content = content
    )
}

/**
 * Circular frosted glass icon button with spring press physics.
 */
@Composable
fun GlassIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    darkTint: Boolean = true,
    tint: Color = TextPrimary,
    enabled: Boolean = true
) {
    GlassSurface(
        modifier = modifier
            .size(size)
            .springClickable(enabled = enabled, pressedScale = 0.88f, onClick = onClick),
        shape = CircleShape,
        darkTint = darkTint
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else tint.copy(alpha = 0.4f),
            modifier = Modifier
                .size(iconSize)
                .align(Alignment.Center)
        )
    }
}

/**
 * High-contrast Apple TV+ primary button (crisp white fill, obsidian label, spring press).
 */
@Composable
fun ApplePrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
    content: @Composable RowScope.() -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (enabled) AppleWhite else AppleWhite.copy(alpha = 0.55f))
            .springClickable(enabled = enabled, pressedScale = 0.96f, onClick = onClick)
            .padding(contentPadding),
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(LocalContentColor provides ObsidianBackground) {
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }
    }
}

/**
 * Translucent Apple frosted glass secondary button with luminous rim and spring press.
 */
@Composable
fun AppleGlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    darkTint: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
    content: @Composable RowScope.() -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    GlassSurface(
        modifier = modifier.springClickable(enabled = enabled, pressedScale = 0.95f, onClick = onClick),
        shape = shape,
        darkTint = darkTint,
        elevated = !darkTint
    ) {
        CompositionLocalProvider(LocalContentColor provides TextPrimary) {
            Row(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(contentPadding),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }
    }
}

/**
 * Apple visionOS / TV+ selectable glass pill chip.
 */
@Composable
fun GlassFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) AppleWhite else GlassFillMedium,
        animationSpec = tween(220),
        label = "chipBg"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) ObsidianBackground else TextPrimary,
        animationSpec = tween(220),
        label = "chipText"
    )
    val borderBrush = remember(selected) {
        if (selected) {
            Brush.verticalGradient(listOf(AppleWhite, AppleWhite.copy(alpha = 0.7f)))
        } else {
            Brush.verticalGradient(listOf(GlassBorderTop, GlassBorderBottom))
        }
    }

    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .clip(shape)
            .background(bgColor)
            .border(1.dp, borderBrush, shape)
            .springClickable(pressedScale = 0.93f, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = textColor
        )
    }
}

/**
 * Smooth Apple-style animated shimmer placeholder box for live loading states.
 */
@Composable
fun ShimmerGlassBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(18.dp)
) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val progress by transition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerOffset"
    )

    val shimmerBrush = Brush.linearGradient(
        colors = listOf(
            Color(0x14FFFFFF),
            Color(0x2EFFFFFF),
            Color(0x14FFFFFF)
        ),
        start = Offset(progress * 500f, 0f),
        end = Offset((progress + 0.7f) * 500f, 500f)
    )

    Box(
        modifier = modifier
            .clip(shape)
            .background(shimmerBrush)
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(listOf(GlassBorderTop.copy(alpha = 0.25f), GlassBorderBottom)),
                shape = shape
            )
    )
}
