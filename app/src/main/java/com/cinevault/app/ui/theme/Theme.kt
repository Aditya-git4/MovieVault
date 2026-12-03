package com.cinevault.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val AppleDarkColors = darkColorScheme(
    primary = AppleWhite,
    onPrimary = ObsidianBackground,
    primaryContainer = CinemaRoseContainer,
    onPrimaryContainer = TextPrimary,
    secondary = AppleBlue,
    onSecondary = AppleWhite,
    tertiary = CinemaRose,
    background = ObsidianBackground,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = TextSecondary,
    error = CinemaRose,
    onError = AppleWhite
)

@Composable
fun MovieVaultTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AppleDarkColors,
        typography = MovieVaultTypography,
        content = content
    )
}
