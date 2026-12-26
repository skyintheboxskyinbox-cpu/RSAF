/*
 * SPDX-FileCopyrightText: 2026 Andrew Gunnerson
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * SabDrive design tokens (GPT UI pack, 26 Dec 2026) mapped onto Material3 so
 * both the SabDrive screens and the RSAF settings screens share one theme.
 * Inter font: SIL OFL 1.1, licence in assets/Inter-LICENSE.txt. Devanagari
 * glyphs fall back to the system font automatically.
 */

package com.chiller3.rsaf.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.chiller3.rsaf.R

/** Exact SabDrive tokens from design_tokens.json, plus derived glass values. */
data class SabPalette(
    val dark: Boolean,
    val bg: Color,
    val text: Color,
    val sub: Color,
    val accent: Color,
    val accent2: Color,
    val glass: Color,
    val glassStrong: Color,
    val rim: Color,
    val track: Color,
    val green: Color,
    val amber: Color,
    val red: Color,
    val blue: Color,
    val pink: Color,
    val orange: Color,
) {
    val gradient: Brush
        get() = Brush.horizontalGradient(listOf(Color(0xFF6D5DF6), accent, accent2))
    val gradientSoft: Brush
        get() = Brush.horizontalGradient(
            listOf(Color(0xFF5B8DEF), Color(0xFF8B6FF0), Color(0xFFDD76F4)),
        )
    val headingGradient: Brush
        get() = Brush.horizontalGradient(
            listOf(Color(0xFF6EA8FF), Color(0xFF9D7BFF), Color(0xFFF07BD8)),
        )
}

val SabDark = SabPalette(
    dark = true,
    bg = Color(0xFF090E20),
    text = Color(0xFFF6F8FF),
    sub = Color(0xFFB9C2DE),
    accent = Color(0xFFA487FF),
    accent2 = Color(0xFFDD76F4),
    glass = Color(0xD4192542),
    glassStrong = Color(0xE61B2A4D),
    rim = Color(0x33FFFFFF),
    track = Color(0xFF2A3763),
    green = Color(0xFF3ED598),
    amber = Color(0xFFFFB84D),
    red = Color(0xFFFF7A9C),
    blue = Color(0xFF5EB1FF),
    pink = Color(0xFFFF7EB6),
    orange = Color(0xFFFFB84D),
)

val SabLight = SabPalette(
    dark = false,
    bg = Color(0xFFF3F5FF),
    text = Color(0xFF101A36),
    sub = Color(0xFF59657F),
    accent = Color(0xFF6656DF),
    accent2 = Color(0xFFA46DED),
    glass = Color(0xD6FFFFFF),
    glassStrong = Color(0xF2FFFFFF),
    rim = Color(0x40FFFFFF),
    track = Color(0xFFDCE2F5),
    green = Color(0xFF159B6B),
    amber = Color(0xFFC77700),
    red = Color(0xFFD93A63),
    blue = Color(0xFF2E7FE8),
    pink = Color(0xFFE0528F),
    orange = Color(0xFFE08A00),
)

val LocalSabPalette = staticCompositionLocalOf { SabDark }

val SabFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_extrabold, FontWeight.ExtraBold),
)

private fun sabTypography(): Typography {
    val base = Typography()
    fun s(style: TextStyle) = style.copy(fontFamily = SabFontFamily)
    return Typography(
        displayLarge = s(base.displayLarge),
        displayMedium = s(base.displayMedium),
        displaySmall = s(base.displaySmall),
        headlineLarge = s(base.headlineLarge),
        headlineMedium = s(base.headlineMedium),
        headlineSmall = s(base.headlineSmall),
        titleLarge = s(base.titleLarge),
        titleMedium = s(base.titleMedium),
        titleSmall = s(base.titleSmall),
        bodyLarge = s(base.bodyLarge),
        bodyMedium = s(base.bodyMedium),
        bodySmall = s(base.bodySmall),
        labelLarge = s(base.labelLarge),
        labelMedium = s(base.labelMedium),
        labelSmall = s(base.labelSmall),
    )
}

/**
 * @param darkThemeOverride null = follow system (RSAF screens), true/false =
 * SabDrive in-app toggle / debug screenshot hook.
 */
@Composable
fun AppTheme(darkThemeOverride: Boolean? = null, content: @Composable () -> Unit) {
    val darkTheme = darkThemeOverride ?: isSystemInDarkTheme()
    val palette = if (darkTheme) SabDark else SabLight

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            primaryContainer = Color(0xFF2A3763),
            onPrimaryContainer = palette.text,
            secondary = palette.accent2,
            onSecondary = Color.White,
            background = palette.bg,
            onBackground = palette.text,
            surface = Color(0xFF131E3D),
            onSurface = palette.text,
            surfaceVariant = Color(0xFF1B2A4D),
            onSurfaceVariant = palette.sub,
            outline = palette.rim,
            error = palette.red,
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFE4E0FF),
            onPrimaryContainer = palette.text,
            secondary = palette.accent2,
            onSecondary = Color.White,
            background = palette.bg,
            onBackground = palette.text,
            surface = Color.White,
            onSurface = palette.text,
            surfaceVariant = Color(0xFFE9EDFF),
            onSurfaceVariant = palette.sub,
            outline = Color(0xFFC9D2EE),
            error = palette.red,
        )
    }

    CompositionLocalProvider(LocalSabPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = sabTypography(),
            content = content,
        )
    }
}
