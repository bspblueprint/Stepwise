package com.stepwise.app.ui.theme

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

private val LightColors = lightColorScheme(
    primary = Color(0xFF1B6E4F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFA6F2CD),
    onPrimaryContainer = Color(0xFF002115),
    secondary = Color(0xFF3D6375),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFC1E8FD),
    onSecondaryContainer = Color(0xFF001F2A),
    tertiary = Color(0xFFB8541F),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDBCB),
    onTertiaryContainer = Color(0xFF360F00),
    background = Color(0xFFFBFDF9),
    surface = Color(0xFFFBFDF9),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8AD5B1),
    onPrimary = Color(0xFF003826),
    primaryContainer = Color(0xFF005139),
    onPrimaryContainer = Color(0xFFA6F2CD),
    secondary = Color(0xFFA5CCE0),
    onSecondary = Color(0xFF053545),
    secondaryContainer = Color(0xFF244B5C),
    onSecondaryContainer = Color(0xFFC1E8FD),
    tertiary = Color(0xFFFFB691),
    onTertiary = Color(0xFF581E00),
    tertiaryContainer = Color(0xFF7C2E00),
    onTertiaryContainer = Color(0xFFFFDBCB),
    background = Color(0xFF191C1A),
    surface = Color(0xFF191C1A),
)

@Composable
fun StepWiseTheme(
    themeMode: String = "system",
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val scheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
