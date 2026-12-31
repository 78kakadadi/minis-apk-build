package com.dsh.android.ui.theme

object DshTokens {
    fun palette(skin: DshSkin, dark: Boolean): DshPalette {
        val colors = if (dark) GeneratedTokens.darkColors.getValue(skin.id) else GeneratedTokens.lightColors.getValue(skin.id)
        return DshPalette(
            background = color(colors, "pageBgStart"),
            surface = color(colors, "surface"),
            onSurface = color(colors, "onSurface"),
            onSurfaceVariant = color(colors, "onSurfaceVariant"),
            primary = color(colors, "primary"),
            onPrimary = color(colors, "onPrimary"),
            primaryContainer = color(colors, "primaryContainer"),
            onPrimaryContainer = color(colors, "onPrimaryContainer"),
            outline = color(colors, "outline"),
            outlineVariant = color(colors, "outlineVariant"),
            error = color(colors, "error", "error"),
            errorContainer = color(colors, "errorContainer", "errorContainer")
        )
    }

    fun radius(skin: DshSkin, key: String): Int {
        val map = GeneratedTokens.shape.getValue(skin.id)
        return map[key] ?: 12
    }

    fun usesLegacyLayout(skin: DshSkin): Boolean = skin.legacy08

    private fun color(colors: Map<String, Long>, key: String, fallback: String? = null): Long {
        colors[key]?.let { return it }
        if (fallback != null) {
            colors[fallback]?.let { return it }
        }
        return 0xFF000000L
    }
}
