package com.filmr.tv.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class FilmrColors(
    val Background: Color = Color(0xFF090B10),
    val BackgroundCard: Color = Color(0xFF121620),
    val BackgroundElevated: Color = Color(0xFF1A202E),
    val Surface: Color = Color(0xFF161B26),
    val SurfaceVariant: Color = Color(0xFF1F2636),
    val FocusBackground: Color = Color(0xFF222B3E),
    val FocusRing: Color = Color(0xFF00E5FF),
    val Primary: Color = Color(0xFF00E5FF),
    val Secondary: Color = Color(0xFF38BDF8),
    val SecondaryVariant: Color = Color(0xFF0284C7),
    val OnSecondary: Color = Color(0xFF041017),
    val TextPrimary: Color = Color(0xFFF8FAFC),
    val TextSecondary: Color = Color(0xFF94A3B8),
    val TextTertiary: Color = Color(0xFF64748B),
    val Border: Color = Color(0xFF283246),
    val Success: Color = Color(0xFF10B981),
    val Error: Color = Color(0xFFEF4444)
)

@Immutable
data class FilmrSpacing(
    val none: Dp = 0.dp,
    val hairline: Dp = 1.dp,
    val xxs: Dp = 2.dp,
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp,
    val xxxl: Dp = 48.dp
)

@Immutable
data class FilmrRadii(
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 22.dp
)

val LocalFilmrColors = staticCompositionLocalOf { FilmrColors() }
val LocalFilmrSpacing = staticCompositionLocalOf { FilmrSpacing() }
val LocalFilmrRadii = staticCompositionLocalOf { FilmrRadii() }

object FilmrTheme {
    val colors: FilmrColors
        @Composable get() = LocalFilmrColors.current
    val spacing: FilmrSpacing
        @Composable get() = LocalFilmrSpacing.current
    val radii: FilmrRadii
        @Composable get() = LocalFilmrRadii.current

    @Composable
    fun focusBorder(width: Dp = 2.dp): BorderStroke = BorderStroke(width, colors.FocusRing)
}

@Composable
fun FilmrTheme(content: @Composable () -> Unit) {
    val colors = FilmrColors()
    val materialScheme = darkColorScheme(
        primary = colors.Primary,
        secondary = colors.Secondary,
        background = colors.Background,
        surface = colors.Surface,
        surfaceVariant = colors.SurfaceVariant,
        onPrimary = colors.OnSecondary,
        onBackground = colors.TextPrimary,
        onSurface = colors.TextPrimary,
        error = colors.Error
    )

    CompositionLocalProvider(
        LocalFilmrColors provides colors,
        LocalFilmrSpacing provides FilmrSpacing(),
        LocalFilmrRadii provides FilmrRadii()
    ) {
        MaterialTheme(
            colorScheme = materialScheme,
            content = content
        )
    }
}
