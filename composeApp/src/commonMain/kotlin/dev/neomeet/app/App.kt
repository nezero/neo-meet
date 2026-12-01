package dev.neomeet.app

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.vector.ImageVector
import dev.neomeet.app.edit.MeetEditor
import dev.neomeet.app.ui.AthletesScreen
import dev.neomeet.app.ui.EventsScreen
import dev.neomeet.app.ui.MeetScreen
import dev.neomeet.app.ui.NeoMeetTheme
import dev.neomeet.app.ui.TeamsScreen

enum class Screen(val label: String, val icon: ImageVector) {
    MEET("Meet", Icons.Filled.Home),
    EVENTS("Events", Icons.AutoMirrored.Filled.List),
    ATHLETES("Athletes", Icons.Filled.Person),
    TEAMS("Teams", Icons.Filled.Face),
}

/** The main window for an open meet. [startWithSetup] opens meet setup first, for a meet that was just created. */
@Composable
fun App(editor: MeetEditor, startWithSetup: Boolean = false) {
    NeoMeetTheme {
        Surface(Modifier.fillMaxSize()) {
            var screen by remember { mutableStateOf(if (startWithSetup) Screen.MEET else Screen.EVENTS) }
            var editingMeet by remember { mutableStateOf(startWithSetup) }
            Row(Modifier.fillMaxSize()) {
                NavigationRail {
                    Screen.entries.forEach { s ->
                        NavigationRailItem(
                            selected = s == screen,
                            onClick = { screen = s },
                            icon = { Icon(s.icon, contentDescription = s.label) },
                            label = { Text(s.label) },
                            modifier = Modifier.testTag("nav ${s.label}"),
                        )
                    }
                }
                VerticalDivider()
                when (screen) {
                    Screen.MEET -> MeetScreen(editor, editingMeet) { editingMeet = it }
                    Screen.EVENTS -> EventsScreen(editor)
                    Screen.ATHLETES -> AthletesScreen(editor)
                    Screen.TEAMS -> TeamsScreen(editor)
                }
            }
        }
    }
}
