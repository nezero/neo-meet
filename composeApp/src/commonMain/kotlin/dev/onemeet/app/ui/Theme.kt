package dev.onemeet.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

private val PoolBlue = Color(0xFF0B6BCB)
private val LaneRope = Color(0xFFE5484D)

private val Light = lightColorScheme(primary = PoolBlue, secondary = Color(0xFF0E8A7E), tertiary = LaneRope)
private val Dark = darkColorScheme(primary = Color(0xFF7CB8F5), secondary = Color(0xFF5FD0C2), tertiary = Color(0xFFFF8A8E))

/** The colour theme chosen in Preferences, for every window and dialog. */
object ThemeSetting {
    var choice: dev.onemeet.app.ThemeChoice by androidx.compose.runtime.mutableStateOf(dev.onemeet.app.ThemeChoice.SYSTEM)
}

@Composable
fun OneMeetTheme(dark: Boolean = ThemeSetting.choice.isDark(isSystemInDarkTheme()), content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
