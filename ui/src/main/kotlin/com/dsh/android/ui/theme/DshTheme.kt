package com.dsh.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val LocalDshPalette = staticCompositionLocalOf { DshTokens.palette(DshSkin.DSHGO, false) }

fun Long.toComposeColor(): Color = Color(this.toULong() shl 32)

@Composable
fun DshTheme(skin: DshSkin, dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val palette = DshTokens.palette(skin, dark)
    val scheme = if (dark) {
        darkColorScheme(
            primary = palette.primary.toComposeColor(),
            onPrimary = palette.onPrimary.toComposeColor(),
            surface = palette.surface.toComposeColor(),
            onSurface = palette.onSurface.toComposeColor(),
            background = palette.background.toComposeColor(),
            error = palette.error.toComposeColor()
        )
    } else {
        lightColorScheme(
            primary = palette.primary.toComposeColor(),
            onPrimary = palette.onPrimary.toComposeColor(),
            surface = palette.surface.toComposeColor(),
            onSurface = palette.onSurface.toComposeColor(),
            background = palette.background.toComposeColor(),
            error = palette.error.toComposeColor()
        )
    }
    CompositionLocalProvider(LocalDshPalette provides palette) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
