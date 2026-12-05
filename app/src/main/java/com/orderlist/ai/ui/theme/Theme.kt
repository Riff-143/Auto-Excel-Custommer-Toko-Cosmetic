package com.orderlist.ai.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.orderlist.ai.data.repo.ThemeMode

private val LightColors = lightColorScheme(
    primary = Green40,
    onPrimary = Color.White,
    primaryContainer = Green90,
    onPrimaryContainer = Green10,
    secondary = Green50,
    onSecondary = Color.White,
    secondaryContainer = Green95,
    onSecondaryContainer = Green20,
    tertiary = Blue40,
    onTertiary = Color.White,
    tertiaryContainer = Blue90,
    onTertiaryContainer = Sand10,
    error = Red40,
    onError = Color.White,
    errorContainer = Red90,
    onErrorContainer = Color(0xFF410E06),
    background = Sand99,
    onBackground = Sand10,
    surface = Color.White,
    onSurface = Sand10,
    surfaceVariant = Sand95,
    onSurfaceVariant = Sand30,
    surfaceContainer = Sand95,
    surfaceContainerHigh = Sand90,
    outline = Sand70,
    outlineVariant = Sand90,
)

private val DarkColors = darkColorScheme(
    primary = Green70,
    onPrimary = Green10,
    primaryContainer = Green30,
    onPrimaryContainer = Green90,
    secondary = Green60,
    onSecondary = Green10,
    secondaryContainer = Green20,
    onSecondaryContainer = Green90,
    tertiary = Color(0xFF9CC2E8),
    onTertiary = Sand10,
    tertiaryContainer = Color(0xFF1E3B57),
    onTertiaryContainer = Blue90,
    error = Red80,
    onError = Color(0xFF410E06),
    errorContainer = Color(0xFF712015),
    onErrorContainer = Red90,
    background = Color(0xFF0E1512),
    onBackground = Sand90,
    surface = Color(0xFF131D18),
    onSurface = Sand90,
    surfaceVariant = Color(0xFF1B2721),
    onSurfaceVariant = Sand80,
    surfaceContainer = Color(0xFF16211B),
    surfaceContainerHigh = Color(0xFF1E2B24),
    outline = Color(0xFF55635C),
    outlineVariant = Color(0xFF2A3831),
)

/** Badge colours that adapt to the current scheme. */
data class StatusColors(
    val valid: Color,
    val validContainer: Color,
    val newModel: Color,
    val newModelContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val danger: Color,
    val dangerContainer: Color,
    val info: Color,
    val infoContainer: Color,
)

@Composable
fun statusColors(dark: Boolean = isSystemInDarkTheme()): StatusColors = if (dark) {
    StatusColors(
        valid = Green70,
        validContainer = Green20,
        newModel = Color(0xFF9CC2E8),
        newModelContainer = Color(0xFF1B3A57),
        warning = Amber80,
        warningContainer = Amber10,
        danger = Red80,
        dangerContainer = Color(0xFF4A150E),
        info = Sand70,
        infoContainer = Sand30,
    )
} else {
    StatusColors(
        valid = Green40,
        validContainer = Green90,
        newModel = Blue40,
        newModelContainer = Blue90,
        warning = Color(0xFF8A6100),
        warningContainer = Amber95,
        danger = Red40,
        dangerContainer = Red90,
        info = Sand50,
        infoContainer = Sand95,
    )
}

@Composable
fun OrderListTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        dark -> DarkColors
        else -> LightColors
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = OrderListTypography,
        shapes = OrderListShapes,
        content = content,
    )
}
