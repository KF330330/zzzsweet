package com.zzzsweet.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val NightBlue = Color(0xFF1A1B2E)
private val MoonYellow = Color(0xFFFFE9A0)
private val SoftPurple = Color(0xFF6C63FF)
private val SoftPurpleDark = Color(0xFF8B85FF)

private val LightColors = lightColorScheme(
    primary = SoftPurple,
    secondary = MoonYellow,
    surface = Color(0xFFFAFAFF),
    background = Color(0xFFFAFAFF),
)

private val DarkColors = darkColorScheme(
    primary = SoftPurpleDark,
    secondary = MoonYellow,
    surface = NightBlue,
    background = NightBlue,
)

/** 锁屏页固定使用的深色背景 */
val LockBackground = NightBlue

@Composable
fun ZzzSweetTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
