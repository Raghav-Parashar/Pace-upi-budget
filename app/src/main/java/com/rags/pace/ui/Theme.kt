package com.rags.pace.ui

import android.app.Activity
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * One selectable look. The layout follows iOS conventions (large titles, inset grouped
 * lists, a tab bar); a look only changes colour. All looks are original palettes.
 */
data class Look(
    val id: String,
    val name: String,
    val dark: Boolean,
    val bg: Color,
    val card: Color,
    val label: Color,
    val secondary: Color,
    val separator: Color,
    val track: Color,
    val tint: Color,
    val onTint: Color,
    val accent: Color,
    val heroA: Color,
    val heroB: Color,
    val onHero: Color,
    /** Glass looks float translucent panels over a coloured backdrop. */
    val glass: Boolean = false,
    /** Opaque colour for sheets, dialogs and the widget, where a see-through panel would be unreadable. */
    val sheet: Color = card,
    /** Soft colour fields painted behind everything in a glass look. */
    val blobs: List<Color> = emptyList(),
    /** Draws faint concentric rings in the backdrop. */
    val rings: Boolean = false,
)

private val GlassPanel = Color(0x1FFFFFFF)
private val GlassLine = Color(0x24FFFFFF)
private val GlassTrack = Color(0x29FFFFFF)
private val GlassSecondary = Color(0xA6FFFFFF)

val Looks: List<Look> = listOf(
    Look(
        id = "classic", name = "Classic", dark = false,
        bg = Color(0xFFF2F2F7), card = Color(0xFFFFFFFF), label = Color(0xFF000000),
        secondary = Color(0xFF8A8A8E), separator = Color(0xFFE0E0E5), track = Color(0xFFE5E5EA),
        tint = Color(0xFF007AFF), onTint = Color.White, accent = Color(0xFF5856D6),
        heroA = Color(0xFF0A84FF), heroB = Color(0xFF5E5CE6), onHero = Color.White,
    ),
    Look(
        id = "midnight", name = "Midnight", dark = true,
        bg = Color(0xFF000000), card = Color(0xFF1C1C1E), label = Color(0xFFFFFFFF),
        secondary = Color(0xFF98989F), separator = Color(0xFF38383A), track = Color(0xFF2C2C2E),
        tint = Color(0xFF0A84FF), onTint = Color.White, accent = Color(0xFFBF5AF2),
        heroA = Color(0xFF2B3A67), heroB = Color(0xFF12172B), onHero = Color.White,
    ),
    Look(
        id = "money", name = "Money", dark = true,
        bg = Color(0xFF07140E), card = Color(0xFF0F2219), label = Color(0xFFF1F8F3),
        secondary = Color(0xFF8FB09C), separator = Color(0xFF1D3A2B), track = Color(0xFF1A3326),
        tint = Color(0xFF2FD27A), onTint = Color(0xFF04130B), accent = Color(0xFFE7C15A),
        heroA = Color(0xFF0F8A4F), heroB = Color(0xFF05361F), onHero = Color.White,
    ),
    Look(
        id = "crimson", name = "Crimson", dark = true,
        bg = Color(0xFF0A0F24), card = Color(0xFF141B3A), label = Color(0xFFF4F6FF),
        secondary = Color(0xFF9AA3C7), separator = Color(0xFF242C55), track = Color(0xFF1E2650),
        tint = Color(0xFFE5233A), onTint = Color.White, accent = Color(0xFF3D7BFF),
        heroA = Color(0xFFD01F35), heroB = Color(0xFF1B2E8A), onHero = Color.White,
    ),
    Look(
        id = "garnet", name = "Garnet", dark = true,
        bg = Color(0xFF0B1437), card = Color(0xFF13205A), label = Color(0xFFF5F7FF),
        secondary = Color(0xFFA3AEDB), separator = Color(0xFF22317A), track = Color(0xFF1C2A6B),
        tint = Color(0xFFF2C230), onTint = Color(0xFF1A1300), accent = Color(0xFFD0245F),
        heroA = Color(0xFF1653BF), heroB = Color(0xFF9E1246), onHero = Color.White,
    ),
    Look(
        id = "glass", name = "Glass", dark = true,
        bg = Color(0xFF0B1030), card = GlassPanel, label = Color.White,
        secondary = GlassSecondary, separator = GlassLine, track = GlassTrack,
        tint = Color(0xFF8DBBFF), onTint = Color(0xFF06122B), accent = Color(0xFFFF8AD8),
        heroA = Color(0x738DBBFF), heroB = Color(0x73B58CFF), onHero = Color.White,
        glass = true, sheet = Color(0xFF1A2046),
        blobs = listOf(Color(0xFF3D6BFF), Color(0xFFB14DFF), Color(0xFFFF5FA8), Color(0xFF19C6C0)),
    ),
    Look(
        id = "crimson-glass", name = "Crimson Glass", dark = true,
        bg = Color(0xFF0A0B1E), card = GlassPanel, label = Color.White,
        secondary = GlassSecondary, separator = GlassLine, track = GlassTrack,
        tint = Color(0xFFFF5A6A), onTint = Color.White, accent = Color(0xFF6C98FF),
        heroA = Color(0x8CE5233A), heroB = Color(0x8C2B4BD6), onHero = Color.White,
        glass = true, sheet = Color(0xFF191C3A),
        blobs = listOf(Color(0xFFE5233A), Color(0xFF2B4BD6), Color(0xFFFF6A3D), Color(0xFF6A3DFF)),
        rings = true,
    ),
    Look(
        id = "emerald-glass", name = "Emerald Glass", dark = true,
        bg = Color(0xFF04130D), card = GlassPanel, label = Color.White,
        secondary = GlassSecondary, separator = GlassLine, track = GlassTrack,
        tint = Color(0xFF4BE39A), onTint = Color(0xFF03140B), accent = Color(0xFFF2D06B),
        heroA = Color(0x7318B46A), heroB = Color(0x730A6B8A), onHero = Color.White,
        glass = true, sheet = Color(0xFF0F2A1E),
        blobs = listOf(Color(0xFF0FA968), Color(0xFF0A6B8A), Color(0xFFE7C15A), Color(0xFF14D6A0)),
    ),
)

fun lookOf(id: String?): Look = Looks.firstOrNull { it.id == id } ?: Looks.first()

val LocalLook = staticCompositionLocalOf { Looks.first() }

val Good = Color(0xFF34C759)
val Warn = Color(0xFFFF9F0A)

private fun scheme(l: Look): ColorScheme {
    // Material surfaces (sheets, dialogs, chips) must be opaque, so they use the sheet colour.
    val soft = lerp(l.sheet, l.tint, 0.18f)
    val softAccent = lerp(l.sheet, l.accent, 0.22f)
    val bad = if (l.dark) Color(0xFFFF453A) else Color(0xFFFF3B30)
    val softBad = lerp(l.sheet, bad, 0.20f)
    val base = if (l.dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = l.tint, onPrimary = l.onTint,
        primaryContainer = soft, onPrimaryContainer = l.label,
        secondary = l.accent, onSecondary = Color.White,
        secondaryContainer = soft, onSecondaryContainer = l.label,
        tertiary = l.accent, onTertiary = Color.White,
        tertiaryContainer = softAccent, onTertiaryContainer = l.label,
        background = l.bg, onBackground = l.label,
        surface = l.bg, onSurface = l.label,
        surfaceVariant = l.track, onSurfaceVariant = l.secondary,
        surfaceTint = l.tint,
        outline = l.secondary, outlineVariant = l.separator,
        error = bad, onError = Color.White,
        errorContainer = softBad, onErrorContainer = l.label,
        surfaceContainerLowest = l.sheet, surfaceContainerLow = l.sheet,
        surfaceContainer = l.sheet, surfaceContainerHigh = l.sheet,
        surfaceContainerHighest = lerp(l.sheet, l.label, 0.10f),
    )
}

@Composable
fun PaceTheme(look: Look, content: @Composable () -> Unit) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        // Status and navigation bar icons must contrast with the look, not with the system setting.
        SideEffect {
            (view.context as? Activity)?.window?.let { window ->
                val bars = WindowCompat.getInsetsController(window, view)
                bars.isAppearanceLightStatusBars = !look.dark
                bars.isAppearanceLightNavigationBars = !look.dark
            }
        }
    }
    MaterialTheme(colorScheme = scheme(look)) {
        CompositionLocalProvider(LocalLook provides look, content = content)
    }
}
