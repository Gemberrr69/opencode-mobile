package dev.blazelight.p4oc.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import dev.blazelight.p4oc.ui.theme.opencode.OpenCodeTheme
import dev.blazelight.p4oc.ui.theme.opencode.ThemeLoader
import dev.blazelight.p4oc.ui.theme.opencode.toMaterial3ColorScheme

/**
 * CompositionLocal for accessing the current OpenCode theme.
 * Use `LocalOpenCodeTheme.current` to access theme colors in composables.
 */
val LocalOpenCodeTheme = staticCompositionLocalOf<OpenCodeTheme> {
    error("No OpenCodeTheme provided - wrap content in PocketCodeTheme")
}

/**
 * App shapes - soft, rounded corners in the style of modern mobile chat apps.
 * The name is kept for compatibility with existing call sites.
 */
val TuiShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

/** Chat-specific shapes: message bubbles, the composer card and round buttons. */
object ChatShapes {
    /** User message bubble. */
    val bubble = RoundedCornerShape(20.dp)

    /** Composer card around the prompt field. */
    val composer = RoundedCornerShape(26.dp)

    /** Small cards: tool calls, reasoning, code blocks. */
    val card = RoundedCornerShape(12.dp)

    /** Round icon buttons and badges. */
    val pill = RoundedCornerShape(percent = 50)
}

@Composable
fun PocketCodeTheme(
    themeName: String = "warm",
    darkTheme: Boolean = isSystemInDarkTheme(),
    oledBlack: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current

    val loadedTheme = remember(context, themeName, darkTheme) {
        ThemeLoader.loadBundledThemeCached(context, themeName, darkTheme)
    }
    // OLED/AMOLED: on dark themes, push every background surface to pure black so
    // unlit pixels draw zero power. Foreground/accent tokens stay untouched.
    val openCodeTheme = remember(loadedTheme, oledBlack) {
        if (oledBlack && loadedTheme.isDark) {
            loadedTheme.copy(
                background = Color.Black,
                backgroundPanel = Color.Black,
                backgroundElement = Color.Black,
            )
        } else {
            loadedTheme
        }
    }

    val colorScheme = remember(openCodeTheme) {
        openCodeTheme.toMaterial3ColorScheme()
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity ?: return@SideEffect
            val window = activity.window
            // Set navigation bar and status bar colors to match app background
            @Suppress("DEPRECATION")
            window.navigationBarColor = colorScheme.background.toArgb()
            @Suppress("DEPRECATION")
            window.statusBarColor = colorScheme.background.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !openCodeTheme.isDark
                isAppearanceLightNavigationBars = !openCodeTheme.isDark
            }
        }
    }

    CompositionLocalProvider(
        LocalOpenCodeTheme provides openCodeTheme,
        LocalTuiSpacing provides TuiDefaults
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            shapes = TuiShapes,
            typography = Typography,
            content = content
        )
    }
}
