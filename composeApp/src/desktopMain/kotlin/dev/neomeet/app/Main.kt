package dev.neomeet.app

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import dev.neomeet.app.ui.NeoMeetTheme
import dev.neomeet.app.ui.OpenDialogs
import dev.neomeet.app.ui.RestoreBackupDialog
import dev.neomeet.app.ui.RecentMeet
import dev.neomeet.app.ui.WelcomeScreen
import dev.neomeet.data.MeetFile
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.name
import kotlinx.coroutines.delay

private val isMac = System.getProperty("os.name").lowercase().contains("mac")

/** Ctrl+key on Windows/Linux, Cmd+key on macOS. */
private fun shortcut(key: Key, shift: Boolean = false) = KeyShortcut(key, ctrl = !isMac, meta = isMac, shift = shift)

fun main(args: Array<String>) = application {
    val controller = remember {
        MeetController(PreferencesRecentMeets(), backups = BackupStore(BackupStore.defaultRoot())).apply {
            // A file passed on the command line (double-click on Windows/Linux) wins over the last meet.
            val fromArgs = args.firstOrNull { it.endsWith(".${MeetFile.EXTENSION}", ignoreCase = true) }
            if (fromArgs != null) open(Path.of(fromArgs)) else reopenLast()
            // Double-click on macOS arrives as an event instead of an argument.
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.APP_OPEN_FILE)) {
                Desktop.getDesktop().setOpenFileHandler { event -> event.files.firstOrNull()?.let { open(it.toPath()) } }
            }
        }
    }

    Window(
        onCloseRequest = {
            controller.closeMeet()
            exitApplication()
        },
        title = controller.title,
        state = rememberWindowState(width = 1280.dp, height = 800.dp),
    ) {
        fun openDialog() = chooseMeetFile(window, "Open Meet", save = false)?.let(controller::open)
        fun openUserGuide() = UserGuide.open()?.let(controller::reportError)
        fun newSampleDialog() =
            chooseMeetFile(window, "New Meet from Sample Data", save = true, suggestedName = "Sample Meet.neomeet")?.let(controller::createFromSample)
        fun newMeetDialog() =
            chooseMeetFile(window, "New Meet", save = true, suggestedName = "New Meet.neomeet")?.let { controller.createEmpty(it) }
        fun openBackupsFolder() {
            val folder = controller.backupFolder() ?: return
            try {
                folder.createDirectories()
                SystemOpener.openFolder(folder)
            } catch (e: Exception) {
                controller.reportError("Couldn't open the backups folder (${e.message}). It's at: $folder")
            }
        }

        var restoring by remember { mutableStateOf<List<Backup>?>(null) }

        // Back up every few minutes while the meet is changing (and on open/close, in the controller).
        LaunchedEffect(controller.file) {
            while (controller.file != null) {
                delay(MeetController.BACKUP_INTERVAL_MS)
                controller.backupIfChanged()
            }
        }

        val editor = controller.editor
        // Undo/redo shortcuts must not change the meet underneath an open dialog.
        val canEdit = editor != null && !OpenDialogs.any && controller.error == null && restoring == null

        MenuBar {
            Menu("File", mnemonic = 'F') {
                Item("New Meet…", shortcut = shortcut(Key.N), onClick = ::newMeetDialog)
                Item("New Meet from Sample Data…", onClick = ::newSampleDialog)
                Item("Open…", shortcut = shortcut(Key.O), onClick = ::openDialog)
                Menu("Open Recent", enabled = controller.recent.isNotEmpty()) {
                    controller.recent.forEach { path -> Item(path.name, onClick = { controller.open(path) }) }
                }
                Separator()
                Item("Save Copy As…", shortcut = shortcut(Key.S, shift = true), enabled = controller.file != null) {
                    val suggested = controller.file?.path?.name?.removeSuffix(".${MeetFile.EXTENSION}")?.let { "$it copy.${MeetFile.EXTENSION}" }
                    chooseMeetFile(window, "Save Copy As", save = true, suggestedName = suggested)?.let(controller::saveCopyAs)
                }
                Separator()
                Item("Restore from Backup…", enabled = controller.file != null) { restoring = controller.backupsOfOpenMeet() }
                Item("Open Backups Folder", enabled = controller.file != null, onClick = ::openBackupsFolder)
                Separator()
                Item("Close Meet", shortcut = shortcut(Key.W), enabled = controller.file != null, onClick = controller::closeMeet)
            }
            Menu("Edit", mnemonic = 'E') {
                val undo = editor?.undoDescription
                val redo = editor?.redoDescription
                Item(undo?.let { "Undo $it" } ?: "Undo", shortcut = shortcut(Key.Z), enabled = canEdit && undo != null) {
                    editor?.undo()?.let(controller::reportError)
                }
                Item(redo?.let { "Redo $it" } ?: "Redo", shortcut = redoShortcut(), enabled = canEdit && redo != null) {
                    editor?.redo()?.let(controller::reportError)
                }
            }
            Menu("Help", mnemonic = 'H') {
                Item("User Guide", shortcut = KeyShortcut(Key.F1), onClick = ::openUserGuide)
            }
        }

        if (editor == null) {
            WelcomeScreen(
                recent = controller.recent.map { RecentMeet(it.name, it.parent?.toString() ?: "") },
                onNew = ::newMeetDialog,
                onNewSample = ::newSampleDialog,
                onOpen = ::openDialog,
                onOpenRecent = { controller.open(controller.recent[it]) },
                onOpenGuide = ::openUserGuide,
            )
        } else {
            // A new editor (another meet) starts with fresh screen state.
            key(editor) { App(editor, startWithSetup = controller.isNewMeet, backupStatus = backupStatus(controller)) }
        }

        restoring?.let { backups ->
            NeoMeetTheme {
                RestoreBackupDialog(
                    choices = backups.map { it.toChoice() },
                    onRestore = { index ->
                        restoring = null
                        val backup = backups[index]
                        val stem = controller.file?.path?.name?.removeSuffix(".${MeetFile.EXTENSION}") ?: "Meet"
                        val suggested = "$stem restored ${backup.takenAt.toLocalDate()}.${MeetFile.EXTENSION}"
                        chooseMeetFile(window, "Save Restored Meet As", save = true, suggestedName = suggested)?.let { controller.restoreBackup(backup, it) }
                    },
                    onOpenFolder = ::openBackupsFolder,
                    onDismiss = { restoring = null },
                )
            }
        }

        controller.error?.let { message ->
            NeoMeetTheme {
                AlertDialog(
                    onDismissRequest = controller::dismissError,
                    confirmButton = { TextButton(onClick = controller::dismissError) { Text("OK") } },
                    title = { Text("Something went wrong") },
                    text = { Text(message) },
                )
            }
        }
    }
}

/** Windows uses Ctrl+Y for redo; macOS and Linux use Cmd/Ctrl+Shift+Z. */
private fun redoShortcut(): KeyShortcut =
    if (System.getProperty("os.name").lowercase().contains("win")) KeyShortcut(Key.Y, ctrl = true) else shortcut(Key.Z, shift = true)

private fun backupStatus(controller: MeetController): String? {
    if (controller.backups == null) return null
    val last = controller.lastBackup ?: return "None yet"
    return "${last.whenTaken()} (kept on this computer; File → Restore from Backup)"
}

/** Native open/save dialog. Returns `null` if cancelled. Save paths always get the `.neomeet` extension. */
private fun chooseMeetFile(parent: Frame, title: String, save: Boolean, suggestedName: String? = null): Path? {
    val dialog = FileDialog(parent, title, if (save) FileDialog.SAVE else FileDialog.LOAD)
    dialog.setFilenameFilter { _, name -> name.endsWith(".${MeetFile.EXTENSION}", ignoreCase = true) }
    dialog.file = suggestedName ?: if (save) null else "*.${MeetFile.EXTENSION}" // the filter is ignored on Windows
    dialog.isVisible = true
    val name = dialog.file ?: return null
    val path = Path.of(dialog.directory, name)
    return if (save) MeetController.withMeetExtension(path) else path
}
