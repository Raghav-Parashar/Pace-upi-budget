package com.rags.pace.ui

import android.app.Activity
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.WindowCompat
import com.rags.pace.R
import com.rags.pace.core.rupees

/**
 * One colour palette. A ground, an ink and one accent do nearly all the work; the
 * accent's two triad partners exist for the Bento layout and for charts.
 */
data class Look(
    val id: String,
    val name: String,
    val scheme: String,
    val dark: Boolean,
    val bg: Color,
    val card: Color,
    val track: Color,
    val idle: Color,
    val label: Color,
    val secondary: Color,
    val soft: Color,
    val tint: Color,
    val onTint: Color,
    /** The accent darkened enough to be read as text on the ground (light palettes). */
    val tintText: Color,
    /** Going over budget. Amber or rose, never an alarm red. */
    val warn: Color,
    val onWarn: Color,
    val accent: Color,
    val onAccent: Color,
    val third: Color,
    val onThird: Color,
) {
    val separator: Color get() = track
    val sheet: Color get() = card
}

fun lookOf(id: String?): Look = Looks.firstOrNull { it.id == id } ?: Looks.first()

val LocalLook = staticCompositionLocalOf { Looks.first() }

/** The layout of the Today screen. Any layout works with any palette. */
enum class TodayStyle(val label: String, val blurb: String) {
    TANK("Tank", "A tank of colour that drains as you spend"),
    BENTO("Bento", "Bold colour blocks, one per fact"),
    RECEIPT("Receipt", "Your day printed as a receipt"),
    GRID("Grid", "The month as a calendar of squares"),
    SIGNAL("Signal", "One big number and a quiet ribbon");

    companion object {
        fun of(name: String?): TodayStyle = entries.firstOrNull { it.name == name } ?: TANK
    }
}

@OptIn(ExperimentalTextApi::class)
private fun variable(resource: Int, vararg weights: Int): FontFamily = FontFamily(
    weights.map { w ->
        Font(resource, weight = FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    }
)

/** Numbers and titles on most screens. */
val Grotesk: FontFamily = variable(R.font.spacegrotesk, 500, 600, 700)

/** The loud display face used by the Tank and Bento layouts. */
val Bricolage: FontFamily = variable(R.font.bricolage, 500, 700, 800)

/** The receipt printer. */
val Mono: FontFamily = variable(R.font.jetbrainsmono, 400, 500, 700)

val Good = Color(0xFF34C759)
val Warn = Color(0xFFFF9F0A)

private fun scheme(l: Look): ColorScheme {
    val soft = lerp(l.card, l.tint, 0.18f)
    val softWarn = lerp(l.card, l.warn, 0.22f)
    val base = if (l.dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = if (l.dark) l.tint else l.tintText, onPrimary = if (l.dark) l.onTint else Color.White,
        primaryContainer = soft, onPrimaryContainer = l.label,
        secondary = l.accent, onSecondary = l.onAccent,
        secondaryContainer = soft, onSecondaryContainer = l.label,
        tertiary = l.third, onTertiary = l.onThird,
        tertiaryContainer = soft, onTertiaryContainer = l.label,
        background = l.bg, onBackground = l.label,
        surface = l.bg, onSurface = l.label,
        surfaceVariant = l.track, onSurfaceVariant = l.secondary,
        surfaceTint = l.tint,
        outline = l.secondary, outlineVariant = l.track,
        error = l.warn, onError = l.onWarn,
        errorContainer = softWarn, onErrorContainer = l.label,
        surfaceContainerLowest = l.card, surfaceContainerLow = l.card,
        surfaceContainer = l.card, surfaceContainerHigh = l.card,
        surfaceContainerHighest = l.track,
    )
}

@Composable
fun PaceTheme(look: Look, content: @Composable () -> Unit) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        // Status and navigation bar icons must contrast with the palette, not with the system setting.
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

// ---------------------------------------------------------------- touch and motion

/** The handful of haptics the app uses. Scrolling and typing stay silent. */
object Haptics {
    /** Keypad key. */
    fun tick(view: View) = view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)

    /** Tab, chip, switch. */
    fun click(view: View) = view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)

    /** A spend was saved. */
    fun confirm(view: View) = view.performHapticFeedback(
        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
    )

    /** The amount just went over. Fired once, when the line is crossed. */
    fun warn(view: View) = view.performHapticFeedback(
        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
    )

    /** Delete. */
    fun heavy(view: View) = view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
}

/** Every control presses in to 96% and springs back, with a soft click. */
fun Modifier.pressable(haptic: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 700f),
        label = "press",
    )
    val view = LocalView.current
    this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = source, indication = null) {
            if (haptic) Haptics.click(view)
            onClick()
        }
}

/** Money rolls to its new value instead of jumping. */
@Composable
fun rolling(paise: Long): String {
    val whole by animateIntAsState(targetValue = (paise / 100).toInt(), animationSpec = tween(400), label = "roll")
    return rupees(whole * 100L)
}

/** 0 to 1 once, when a screen appears: bars and meters grow in from zero. */
@Composable
fun growIn(): Float {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val value by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(500, easing = FastOutSlowInEasing),
        label = "grow",
    )
    return value
}
