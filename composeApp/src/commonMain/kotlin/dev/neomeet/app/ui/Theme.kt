package dev.neomeet.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val PoolBlue = Color(0xFF0B6BCB)
private val LaneRope = Color(0xFFE5484D)

private val Light = lightColorScheme(primary = PoolBlue, secondary = Color(0xFF0E8A7E), tertiary = LaneRope)
private val Dark = darkColorScheme(primary = Color(0xFF7CB8F5), secondary = Color(0xFF5FD0C2), tertiary = Color(0xFFFF8A8E))

@Composable
fun NeoMeetTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
