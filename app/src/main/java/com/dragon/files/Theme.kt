package com.dragon.files

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.core.tween

/** Accent colours offered for the "black with any colour" themes. */
val AccentChoices: Map<String, Color> = linkedMapOf(
    "ORANGE" to Color(0xFFFF7A00),
    "RED" to Color(0xFFFF3B30),
    "BLUE" to Color(0xFF2F7BFF),
    "GREEN" to Color(0xFF30D158),
    "PURPLE" to Color(0xFFBF5AF2),
    "CYAN" to Color(0xFF32D6F0),
    "PINK" to Color(0xFFFF2D92),
    "GOLD" to Color(0xFFFFD60A),
)

/** Themes: pure-black AMOLED base, with a few colour pairings. */
enum class ThemeKind(val label: String) {
    NAVY("Navy & Violet"),
    BLACK_WHITE("Black & White"),
    ORANGE_BLACK("Orange & Black"),
    BLACK_ACCENT("Black + Accent"),
}

data class DragonColors(val bg: Color, val surface: Color, val accent: Color, val text: Color, val muted: Color)

fun colorsFor(kind: ThemeKind, accentName: String): DragonColors {
    val accent = AccentChoices[accentName] ?: Color(0xFF7C6CFF)
    return when (kind) {
        ThemeKind.NAVY -> DragonColors(Color(0xFF121A36), Color(0xFF1B2446), accent, Color.White, Color(0xFF9AA3C7))
        ThemeKind.BLACK_WHITE -> DragonColors(Color.Black, Color(0xFF0D0D0D), Color.White, Color.White, Color(0xFF9A9A9A))
        ThemeKind.ORANGE_BLACK -> DragonColors(Color.Black, Color(0xFF0C0C0C), Color(0xFFFF7A00), Color.White, Color(0xFF8C8C8C))
        ThemeKind.BLACK_ACCENT -> DragonColors(Color.Black, Color(0xFF0B0B0B), accent, Color.White, Color(0xFF8C8C8C))
    }
}

val LocalDragon = staticCompositionLocalOf { colorsFor(ThemeKind.ORANGE_BLACK, "ORANGE") }

/** Animation duration that respects the user's on/off switch. */
fun motionMs(ms: Int): Int = if (Prefs.animations) ms else 0

@Composable
fun DragonTheme(content: @Composable () -> Unit) {
    val kind = runCatching { ThemeKind.valueOf(Prefs.themeName) }.getOrDefault(ThemeKind.ORANGE_BLACK)
    val c = colorsFor(kind, Prefs.accentName)
    val scheme = darkColorScheme(
        primary = c.accent, onPrimary = Color.Black,
        background = c.bg, surface = c.surface, onSurface = c.text,
        onBackground = c.text, secondary = c.accent, onSecondary = Color.Black,
        surfaceVariant = c.surface, onSurfaceVariant = c.muted,
    )
    androidx.compose.runtime.CompositionLocalProvider(LocalDragon provides c) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
