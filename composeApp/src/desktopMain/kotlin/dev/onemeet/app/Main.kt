package dev.onemeet.app

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import dev.onemeet.app.ui.BackupSettingsDialog
import dev.onemeet.app.ui.ConfirmDialog
import dev.onemeet.app.ui.OneMeetTheme
import dev.onemeet.app.ui.OpenDialogs
import dev.onemeet.app.ui.PrintDialog
import dev.onemeet.app.ui.ImportDialog
import dev.onemeet.app.ui.AboutDialog
import dev.onemeet.app.ui.AboutInfo
import dev.onemeet.app.reports.Reports
import dev.onemeet.app.ui.RestoreBackupDialog
import dev.onemeet.app.ui.RecentMeet
import dev.onemeet.app.ui.WelcomeScreen
import dev.onemeet.data.MeetFile
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.nio.file.Path
import javax.swing.JFileChooser
import kotlin.io.path.absolute
import kotlin.io.path.createDirectories
import kotlin.io.path.name
import kotlinx.coroutines.delay

private val isMac = System.getProperty("os.name").lowercase().contains("mac")
private val isWindows = System.getProperty("os.name").lowercase().contains("win")

/** Ctrl+key on Windows/Linux, Cmd+key on macOS. */
private fun shortcut(key: Key, shift: Boolean = false) = KeyShortcut(key, ctrl = !isMac, meta = isMac, shift = shift)

fun main(args: Array<String>) {
    // Errors One Meet can't handle are written to a log for support; the next start says so.
    val crashLog = CrashLog(CrashLog.defaultFolder()).apply { install() }
    val lastCrash = crashLog.takeUnseen()
    app(args, crashLog, lastCrash)
}

private fun app(args: Array<String>, crashLog: CrashLog, lastCrash: String?) = application {
    val controller = remember {
        MeetController(PreferencesRecentMeets(), backups = BackupStore(BackupStore.defaultRoot()), settingsStore = PreferencesBackupSettings(), preferencesStore = OsAppPreferences()).apply {
            // A file passed on the command line (double-click on Windows/Linux) wins over the last meet.
            val fromArgs = args.firstOrNull { it.endsWith(".${MeetFile.EXTENSION}", ignoreCase = true) }
            if (fromArgs != null) open(Path.of(fromArgs)) else reopenLast()
            // Double-click on macOS arrives as an event instead of an argument.
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.APP_OPEN_FILE)) {
                Desktop.getDesktop().setOpenFileHandler { event -> event.files.firstOrNull()?.let { open(it.toPath()) } }
            }
        }
    }

    val theme = controller.preferences.theme
    SideEffect { dev.onemeet.app.ui.ThemeSetting.choice = theme }
    val dateStyle = controller.preferences.dateStyle
    SideEffect { DateSetting.style = dateStyle }

    // Back up every few minutes while the meet is changing (and on open/close, in the controller).
    val interval = controller.backupSettings.intervalMillis
    LaunchedEffect(controller.file, interval) {
        while (controller.file != null) {
            delay(interval)
            controller.backupIfChanged()
        }
    }

    // File → Go Live…: one meet published at a time, stopped when that meet is closed or replaced.
    val appScope = androidx.compose.runtime.rememberCoroutineScope()
    val live = remember { LiveControl(PreferencesLiveSettings(), appScope, registrations = PreferencesLiveRegistrations()) }
    LaunchedEffect(controller.editor) { live.follow(controller.editor) }

    // Every window shows the one open meet. Window 1 uses the controller's editor; the others get their
    // own, and all of them follow the meet file's changes, so they stay in sync.
    var windows by remember { mutableStateOf(listOf(1)) }
    var crashNotice by remember { mutableStateOf(lastCrash) }
    windows.forEach { number ->
        key(number) {
            MeetWindow(
                controller = controller,
                live = live,
                number = number,
                onNewWindow = { windows = windows + ((windows.maxOrNull() ?: 0) + 1) },
                crashNotice = crashNotice.takeIf { number == windows.first() }?.let { report -> CrashNotice(report, crashLog.file) { crashNotice = null } },
                onClose = {
                    if (windows.size == 1) {
                        live.stop()
                        controller.closeMeet()
                        exitApplication()
                    } else {
                        windows = windows - number
                    }
                },
            )
        }
    }
}

/**
 * One app window. [number] 1 is the first window; others were opened with Window → New Window.
 * Errors show in every window, so they're seen wherever the user is working; OK in one closes them all.
 */
@Composable
private fun MeetWindow(controller: MeetController, live: LiveControl, number: Int, onNewWindow: () -> Unit, onClose: () -> Unit, crashNotice: CrashNotice? = null) {
    Window(
        onCloseRequest = onClose,
        title = if (number == 1) controller.title else controller.title.replaceFirst(" — ", " ($number) — "),
        state = rememberWindowState(width = 1280.dp, height = 800.dp),
    ) {
        fun openDialog() = chooseMeetFile(window, "Open Meet", save = false, folder = controller.file?.path?.absolute()?.parent)?.let(controller::open)
        // Kept outside App so Save As (a new editor on the new file) doesn't jump back to Events.
        val navigator = remember { dev.onemeet.app.ui.Navigator() }
        // F1 and Help → User Guide open the page about the screen being shown (the start page without a meet).
        fun openUserGuide() = (if (controller.editor != null) UserGuide.openPage(navigator.screen.helpPage) else UserGuide.open())?.let(controller::reportError)
        fun openShortcuts() = UserGuide.open(UserGuide.indexPage()?.resolveSibling("keyboard-shortcuts.html"))?.let(controller::reportError)
        fun newSampleDialog() =
            chooseMeetFile(window, "New Meet from Sample Data", save = true, suggestedName = "Sample Meet.onemeet")?.let(controller::createFromSample)
        fun newMeetDialog() =
            chooseMeetFile(window, "New Meet", save = true, suggestedName = "New Meet.onemeet")?.let { controller.createEmpty(it) }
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
        val meetFolder = controller.file?.path?.absolute()?.parent
        var editingBackupSettings by remember { mutableStateOf(false) }
        var editingPreferences by remember { mutableStateOf(false) }
        var historyOf by remember { mutableStateOf<dev.onemeet.app.ui.HistoryRequest?>(null) }
        var printing by remember { mutableStateOf(false) }
        var printFirst by remember { mutableStateOf<dev.onemeet.app.reports.ReportRequest?>(null) }
        var printFormat by remember { mutableStateOf(dev.onemeet.app.reports.ReportFormat.PDF) }
        var previewing by remember { mutableStateOf<PrintPreview?>(null) }
        var showingAbout by remember { mutableStateOf(false) }
        var showingHistory by remember { mutableStateOf(false) }
        var startingNext by remember { mutableStateOf(false) }
        var goingLive by remember { mutableStateOf(false) }
        // On macOS the app menu's "About One Meet" item opens the same dialog.
        androidx.compose.runtime.DisposableEffect(Unit) {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.APP_ABOUT)) {
                Desktop.getDesktop().setAboutHandler { showingAbout = true }
            }
            onDispose {}
        }
        var importing by remember { mutableStateOf<dev.onemeet.app.edit.ImportPlan?>(null) }
        fun importDialog() {
            val current = controller.editor ?: return // the same meet in every window
            val path = chooseImportFile(window, meetFolder) ?: return
            try {
                val file = EntryFileLoader.load(path)
                importing = dev.onemeet.app.edit.EntryImport.plan(current.session, file, path.name) { dev.onemeet.app.edit.randomId() }
            } catch (e: Exception) {
                controller.reportError("Couldn't read ${path.name}: ${e.message ?: e::class.simpleName}")
            }
        }

        var importingEvents by remember { mutableStateOf<dev.onemeet.app.edit.EventImportPlan?>(null) }
        fun importEventsDialog() {
            val current = controller.editor ?: return
            val path = chooseFile(window, "Import Events", meetFolder, listOf("sch")) ?: return
            try {
                val text = String(java.nio.file.Files.readAllBytes(path), java.nio.charset.StandardCharsets.ISO_8859_1)
                val file = dev.onemeet.core.io.HytekSchedule.read(text)
                importingEvents = dev.onemeet.app.edit.EventImport.plan(current.session, file, path.name) { dev.onemeet.app.edit.randomId() }
            } catch (e: Exception) {
                controller.reportError("Couldn't read ${path.name}: ${e.message ?: e::class.simpleName}")
            }
        }

        val editor = if (number == 1) controller.editor else remember(controller.file) { controller.newEditor() }
        // Undo/redo shortcuts must not change the meet underneath an open dialog (in any window).
        val canEdit = editor != null && !OpenDialogs.any && controller.error == null && controller.alreadyOpen == null && restoring == null

        val mod = if (isMac) "⌘" else "Ctrl"
        val windowCommands = buildList {
            val ed = editor
            if (ed != null) {
                ed.undoDescription?.let { add(dev.onemeet.app.ui.Command("Undo $it", "Edit", "$mod+Z") { ed.undo()?.let(controller::reportError) }) }
                ed.redoDescription?.let { add(dev.onemeet.app.ui.Command("Redo $it", "Edit", if (isWindows) "Ctrl+Y" else "$mod+Shift+Z") { ed.redo()?.let(controller::reportError) }) }
            }
            add(dev.onemeet.app.ui.Command("Import entries…", "File", "$mod+I", "hy3 cl2 sdif team manager") { importDialog() })
            add(dev.onemeet.app.ui.Command("Import events…", "File", keywords = "sch hy-tek meet manager timing console event list schedule set up") { importEventsDialog() })
            add(dev.onemeet.app.ui.Command("Print or save…", "File", "$mod+P", "heat sheet psych results lane timer scores report pdf html web page csv spreadsheet export") { printFirst = null; printFormat = dev.onemeet.app.reports.ReportFormat.PDF; printing = true })
            if (controller.file != null) add(dev.onemeet.app.ui.Command(if (live.state == null) "Go live…" else "Live results…", "File", keywords = "publish web phones spectators parents online wifi results server") { goingLive = true })
            add(dev.onemeet.app.ui.Command("Save as…", "File", "$mod+Shift+S", "rename move") {
                chooseMeetFile(window, "Save As", save = true, suggestedName = controller.file?.path?.name, folder = meetFolder)?.let(controller::saveAs)
            })
            add(dev.onemeet.app.ui.Command("Open meet…", "File", "$mod+O") { openDialog() })
            add(dev.onemeet.app.ui.Command("New meet…", "File", "$mod+N") { newMeetDialog() })
            add(dev.onemeet.app.ui.Command("New window", "Window", "$mod+Shift+N") { onNewWindow() })
            add(dev.onemeet.app.ui.Command("Restore from backup…", "File", keywords = "backups") { restoring = controller.backupsOfOpenMeet() })
            add(dev.onemeet.app.ui.Command("Change history…", "File", keywords = "log audit undo restore earlier version who") { showingHistory = true })
            add(dev.onemeet.app.ui.Command("Backup settings…", "File", keywords = "backups usb folder") { editingBackupSettings = true })
            if (controller.file != null) add(dev.onemeet.app.ui.Command("New meet from this one…", "File", keywords = "template next year copy events clone") { startingNext = true })
            add(dev.onemeet.app.ui.Command("User guide", "Help", "F1", "help manual") { openUserGuide() })
            add(dev.onemeet.app.ui.Command("Keyboard shortcuts", "Help", keywords = "keys cheat sheet") { openShortcuts() })
            add(dev.onemeet.app.ui.Command("About One Meet", "Help", keywords = "version") { showingAbout = true })
        }

        MenuBar {
            Menu("File", mnemonic = 'F') {
                Item("New Meet…", shortcut = shortcut(Key.N), onClick = ::newMeetDialog)
                Item("New Meet from Sample Data…", onClick = ::newSampleDialog)
                Item("New Meet from This One…", enabled = controller.file != null) { startingNext = true }
                Item("Open…", shortcut = shortcut(Key.O), onClick = ::openDialog)
                Menu("Open Recent", enabled = controller.recent.isNotEmpty()) {
                    controller.recent.forEach { path -> Item(path.name, onClick = { controller.open(path) }) }
                }
                Separator()
                Item("Save As…", shortcut = shortcut(Key.S, shift = true), enabled = controller.file != null) {
                    chooseMeetFile(window, "Save As", save = true, suggestedName = controller.file?.path?.name, folder = meetFolder)?.let(controller::saveAs)
                }
                Item("Save Copy As…", enabled = controller.file != null) {
                    val suggested = controller.file?.path?.name?.removeSuffix(".${MeetFile.EXTENSION}")?.let { "$it copy.${MeetFile.EXTENSION}" }
                    chooseMeetFile(window, "Save Copy As", save = true, suggestedName = suggested, folder = meetFolder)?.let(controller::saveCopyAs)
                }
                Separator()
                Item("Import Entries…", shortcut = shortcut(Key.I), enabled = controller.file != null, onClick = ::importDialog)
                Item("Import Events…", enabled = controller.file != null, onClick = ::importEventsDialog)
                Item("Print or Save…", shortcut = shortcut(Key.P), enabled = controller.file != null) { printFirst = null; printFormat = dev.onemeet.app.reports.ReportFormat.PDF; printing = true }
                Item(if (live.state == null) "Go Live…" else "Live Results…", enabled = controller.file != null) { goingLive = true }
                Separator()
                Item("Change History…", enabled = controller.file != null) { showingHistory = true }
                Item("Restore from Backup…", enabled = controller.file != null) { restoring = controller.backupsOfOpenMeet() }
                Item("Open Backups Folder", enabled = controller.file != null, onClick = ::openBackupsFolder)
                Item("Backup Settings…", enabled = controller.backups != null) { editingBackupSettings = true }
                Item("Preferences…") { editingPreferences = true }
                Separator()
                Item("Close Meet", shortcut = shortcut(Key.W), enabled = controller.file != null, onClick = controller::closeMeet)
            }
            Menu("Edit", mnemonic = 'E') {
                Item("Command Palette…", shortcut = shortcut(Key.K), enabled = editor != null) { navigator.paletteOpen = true }
                Separator()
                val undo = editor?.undoDescription
                val redo = editor?.redoDescription
                Item(undo?.let { "Undo $it" } ?: "Undo", shortcut = shortcut(Key.Z), enabled = canEdit && undo != null) {
                    editor?.undo()?.let(controller::reportError)
                }
                Item(redo?.let { "Redo $it" } ?: "Redo", shortcut = redoShortcut(), enabled = canEdit && redo != null) {
                    editor?.redo()?.let(controller::reportError)
                }
            }
            Menu("Window", mnemonic = 'W') {
                Item("New Window", shortcut = shortcut(Key.N, shift = true), enabled = controller.file != null, onClick = onNewWindow)
                Item("Close Window", onClick = onClose)
            }
            Menu("Help", mnemonic = 'H') {
                Item("User Guide", shortcut = KeyShortcut(Key.F1), onClick = ::openUserGuide)
                Item("Keyboard Shortcuts", onClick = ::openShortcuts)
                Separator()
                Item("About One Meet", onClick = { showingAbout = true })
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
            // The name format is a preference of this computer; every window's editor follows it.
            val nameFormat = controller.preferences.nameFormat
            SideEffect { editor.nameFormat = nameFormat }
            // A new editor (another meet) starts with fresh screen state.
            key(editor) {
                App(
                    editor,
                    startWithSetup = number == 1 && controller.isNewMeet,
                    backupStatus = backupStatus(controller),
                    navigator = navigator,
                    windowCommands = windowCommands,
                    openHelp = { page -> UserGuide.openPage(page)?.let(controller::reportError) },
                    recordHistory = { historyOf = it },
                    print = { request -> printFirst = request; printFormat = dev.onemeet.app.reports.ReportFormat.PDF; printing = true },
                    liveStatus = live.state?.status,
                    onLive = { goingLive = true },
                    csvFiles = object : dev.onemeet.app.ui.CsvFiles {
                        override fun pickCsv(extensions: List<String>): Pair<String, String>? {
                            val dialog = FileDialog(window, "Import", FileDialog.LOAD)
                            meetFolder?.let { dialog.directory = it.toString() }
                            dialog.setFilenameFilter { _, name -> extensions.any { name.endsWith(".$it", ignoreCase = true) } }
                            dialog.file = extensions.joinToString(";") { "*.$it" }
                            dialog.isVisible = true
                            val name = dialog.file ?: return null
                            val path = Path.of(dialog.directory, name)
                            return runCatching { name to path.toFile().readText() }
                                .onFailure { controller.reportError("Couldn't read $name: ${it.message}") }.getOrNull()
                        }

                        override fun saveCsv(suggestedName: String, text: String): String? {
                            val path = chooseFile(window, "Export CSV", suggestedName, "csv", meetFolder) ?: return null
                            return runCatching { path.toFile().writeText(text) }.exceptionOrNull()?.let { "Couldn't save ${path.fileName}: ${it.message}" }
                                ?: "Saved ${path.fileName}."
                        }
                    },
                )
            }
        }

        restoring?.let { backups ->
            OneMeetTheme {
                RestoreBackupDialog(
                    choices = backups.map { it.toChoice(secondRoot = controller.secondBackupRoot) },
                    onRestore = { index ->
                        restoring = null
                        val backup = backups[index]
                        val stem = controller.file?.path?.name?.removeSuffix(".${MeetFile.EXTENSION}") ?: "Meet"
                        val suggested = "$stem restored ${backup.takenAt.toLocalDate()}.${MeetFile.EXTENSION}"
                        chooseMeetFile(window, "Save Restored Meet As", save = true, suggestedName = suggested, folder = meetFolder)?.let { controller.restoreBackup(backup, it) }
                    },
                    onOpenFolder = ::openBackupsFolder,
                    onDismiss = { restoring = null },
                )
            }
        }

        historyOf?.let { request ->
            controller.file?.let { file ->
                OneMeetTheme {
                    val changes = remember(request, file.repository.lastBatchId()) {
                        when (request) {
                            is dev.onemeet.app.ui.HistoryRequest.OfAthlete -> file.repository.changesForAthlete(request.id.value)
                            is dev.onemeet.app.ui.HistoryRequest.OfEntry -> file.repository.changesFor(request.id.value)
                        }
                    }
                    RecordHistoryDialog(file.repository, request.title, changes) { historyOf = null }
                }
            }
        }

        if (showingHistory) {
            controller.file?.let { file ->
                OneMeetTheme {
                    HistoryDialog(
                        file.repository,
                        onRestore = { batch ->
                            showingHistory = false
                            val stem = file.path?.name?.removeSuffix(".${MeetFile.EXTENSION}") ?: "Meet"
                            val stamp = historyTime(batch.at).replace(":", ".")
                            chooseMeetFile(window, "Save Copy As It Was", save = true, suggestedName = "$stem as of $stamp.${MeetFile.EXTENSION}", folder = meetFolder)
                                ?.let { controller.restoreFromHistory(batch.id, it) }
                        },
                        onClose = { showingHistory = false },
                    )
                }
            }
        }

        if (showingAbout) {
            OneMeetTheme { AboutDialog(aboutInfo(controller)) { showingAbout = false } }
        }

        importing?.let { plan ->
            OneMeetTheme {
                ImportDialog(
                    plan,
                    onImport = {
                        importing = null
                        editor?.importEntries(plan)?.let(controller::reportError)
                    },
                    onDismiss = { importing = null },
                )
            }
        }

        importingEvents?.let { plan ->
            OneMeetTheme {
                dev.onemeet.app.ui.EventImportDialog(
                    plan,
                    course = editor?.session?.meet?.course ?: dev.onemeet.core.model.Course.SCY,
                    onImport = {
                        importingEvents = null
                        editor?.importEvents(plan)?.let(controller::reportError)
                    },
                    onDismiss = { importingEvents = null },
                )
            }
        }

        fun printReport(request: dev.onemeet.app.reports.ReportRequest) {
            val ed = editor ?: return
            val report = Reports.build(ed.session, request)
            runCatching { PdfReport().print(report, "${report.meetName} ${report.title}") }
                .onFailure { controller.reportError("Couldn't print: ${it.message ?: it::class.simpleName}") }
        }
        fun saveReportAs(request: dev.onemeet.app.reports.ReportRequest, format: dev.onemeet.app.reports.ReportFormat) {
            val ed = editor ?: return
            val report = Reports.build(ed.session, request)
            val stem = controller.file?.path?.name?.removeSuffix(".${MeetFile.EXTENSION}") ?: "Meet"
            val ext = format.extension
            chooseFile(window, "Save as ${format.label}", "$stem ${report.title.replace(" · ", " ")}.$ext", ext, meetFolder)?.let { path ->
                runCatching { saveReport(report, format, path) }
                    .onSuccess { runCatching { SystemOpener.openFile(path) } } // showing it is a bonus
                    .onFailure { controller.reportError("Couldn't save the ${format.label}: ${it.message ?: it::class.simpleName}") }
            }
        }

        if (printing && editor != null) {
            OneMeetTheme {
                PrintDialog(
                    editor.session,
                    onPrint = { request -> printing = false; printReport(request) },
                    onSave = { request, format -> printing = false; saveReportAs(request, format) },
                    onDismiss = { printing = false },
                    initial = printFirst,
                    initialFormat = printFormat,
                    onPreview = { request, format ->
                        printing = false
                        runCatching { Reports.build(editor.session, request).let { r -> PrintPreview(request, format, r.title, PdfPreview(r)) } }
                            .onSuccess { previewing = it }
                            .onFailure { controller.reportError("Couldn't preview: ${it.message ?: it::class.simpleName}") }
                    },
                )
            }
        }

        previewing?.let { p ->
            androidx.compose.runtime.DisposableEffect(p) { onDispose { p.pages.close() } }
            OneMeetTheme {
                dev.onemeet.app.ui.PrintPreviewDialog(
                    p.title, p.pages, dev.onemeet.app.ui.saveLabel(p.format),
                    note = dev.onemeet.app.ui.previewNote(p.format),
                    onPrint = { previewing = null; printReport(p.request) },
                    onSave = { previewing = null; saveReportAs(p.request, p.format) },
                    // Back to Print or save with the same choices.
                    onBack = { previewing = null; printFirst = p.request; printFormat = p.format; printing = true },
                )
            }
        }

        if (startingNext) controller.editor?.session?.meet?.let { meet ->
            OneMeetTheme {
                dev.onemeet.app.ui.NextMeetDialog(meet, onCreate = { name, start ->
                    val path = chooseMeetFile(window, "New Meet from This One", save = true, suggestedName = "$name.${MeetFile.EXTENSION}", folder = meetFolder)
                    if (path != null) controller.createFromTemplate(path, name, start)
                    null
                }, onClose = { startingNext = false })
            }
        }

        if (goingLive && controller.editor != null) {
            OneMeetTheme {
                dev.onemeet.app.ui.GoLiveDialog(
                    settings = live.settings,
                    live = live.state,
                    onChooseFolder = { chooseFolder(window, "Choose a Folder for Live Results")?.toString() },
                    onStart = { settings -> controller.editor?.let { live.start(settings, it, meetKey = controller.file?.path?.absolute()?.toString() ?: "unsaved") } },
                    onStop = live::stop,
                    onNewAddress = live::newAddress,
                    onClose = { goingLive = false },
                    qrCode = ::qrCodeOf,
                )
            }
        }

        if (editingPreferences) {
            OneMeetTheme { dev.onemeet.app.ui.PreferencesDialog(controller.preferences, controller::updatePreferences) { editingPreferences = false } }
        }

        if (editingBackupSettings) {
            OneMeetTheme {
                BackupSettingsDialog(
                    settings = controller.backupSettings,
                    localFolder = controller.backups?.root?.toString() ?: "",
                    onChooseFolder = { chooseFolder(window, "Choose a Second Backup Folder")?.toString() },
                    onSave = controller::updateBackupSettings,
                    onClose = { editingBackupSettings = false },
                )
            }
        }

        crashNotice?.let { notice ->
            OneMeetTheme {
                val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                AlertDialog(
                    onDismissRequest = notice.onDismiss,
                    title = { Text("One Meet closed unexpectedly") },
                    text = {
                        Text(
                            "Sorry: last time, One Meet ran into an error it couldn't handle and closed. Your meet is safe: every change is saved as soon as it's made, and there are automatic backups.\n\n" +
                                "The details were written to ${notice.logFile}. If it happens again, please send them to whoever supports your One Meet installation (Copy details puts them on the clipboard).",
                        )
                    },
                    confirmButton = { TextButton(onClick = notice.onDismiss) { Text("OK") } },
                    dismissButton = {
                        TextButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(notice.report)); notice.onDismiss() }) { Text("Copy details") }
                    },
                )
            }
        }

        controller.alreadyOpen?.let { pending ->
            OneMeetTheme {
                ConfirmDialog(
                    "This meet is already open",
                    "\"${pending.path.name}\" is open in One Meet ${pending.holder.describe()}.\n\n" +
                        "If two copies of One Meet change the same meet, changes can be lost. Close it there first. " +
                        "Open it here anyway only if you're sure it's no longer open there.",
                    "Open anyway",
                    onConfirm = controller::openAnyway,
                    onDismiss = controller::cancelOpen,
                )
            }
        }

        controller.error?.let { message ->
            OneMeetTheme {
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

/** What Help → About shows: the version, and what support needs to know about this computer. */
internal fun aboutInfo(controller: MeetController): AboutInfo = AboutInfo(
    BuildInfo.VERSION,
    listOfNotNull(
        "Meet file format" to "${MeetFile.SCHEMA_VERSION}",
        "Java" to "${System.getProperty("java.version")} (${System.getProperty("java.vendor")})",
        "System" to "${System.getProperty("os.name")} ${System.getProperty("os.version")} (${System.getProperty("os.arch")})",
        controller.file?.path?.let { "Open meet" to it.toString() },
        controller.backups?.root?.let { "Backups" to it.toString() },
        "Crash log" to CrashLog.defaultFolder().resolve("crash.log").toString(),
    ),
)

/** The crash report from the last run, shown once in the first window. */
private class CrashNotice(val report: String, val logFile: Path, val onDismiss: () -> Unit)

/** Windows uses Ctrl+Y for redo; macOS and Linux use Cmd/Ctrl+Shift+Z. */
private fun redoShortcut(): KeyShortcut =
    if (System.getProperty("os.name").lowercase().contains("win")) KeyShortcut(Key.Y, ctrl = true) else shortcut(Key.Z, shift = true)

private fun backupStatus(controller: MeetController): String? {
    if (controller.backups == null) return null
    val here = controller.lastBackup?.let { "${it.whenTaken()} on this computer" } ?: "None yet on this computer"
    val second = controller.backupSettings.secondFolder?.let { folder ->
        "; ${controller.lastSecondBackup?.whenTaken() ?: "none yet"} in $folder"
    } ?: ""
    return "$here$second (File → Restore from Backup)"
}

/** Native folder picker. Returns `null` if cancelled. */
private fun chooseFolder(parent: Frame, title: String): Path? {
    if (isMac) {
        // The native macOS dialog picks folders when this property is set.
        System.setProperty("apple.awt.fileDialogForDirectories", "true")
        try {
            val dialog = FileDialog(parent, title, FileDialog.LOAD)
            dialog.isVisible = true
            val name = dialog.file ?: return null
            return Path.of(dialog.directory, name)
        } finally {
            System.setProperty("apple.awt.fileDialogForDirectories", "false")
        }
    }
    val chooser = JFileChooser().apply {
        dialogTitle = title
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        isAcceptAllFileFilterUsed = false
    }
    return if (chooser.showOpenDialog(parent) == JFileChooser.APPROVE_OPTION) chooser.selectedFile.toPath() else null
}

/** Native open dialog for entry files (.hy3, .cl2, .sd3, .zip, .csv). Returns `null` if cancelled. */
private fun chooseImportFile(parent: Frame, folder: Path?): Path? {
    val dialog = FileDialog(parent, "Import Entries", FileDialog.LOAD)
    folder?.let { dialog.directory = it.toString() }
    dialog.setFilenameFilter { _, name -> EntryFileLoader.extensions.any { name.endsWith(".$it", ignoreCase = true) } }
    dialog.file = EntryFileLoader.extensions.joinToString(";") { "*.$it" } // the filter is ignored on Windows
    dialog.isVisible = true
    val name = dialog.file ?: return null
    return Path.of(dialog.directory, name)
}

/** Native open dialog for files with one of [extensions]. Returns `null` if cancelled. */
private fun chooseFile(parent: Frame, title: String, folder: Path?, extensions: List<String>): Path? {
    val dialog = FileDialog(parent, title, FileDialog.LOAD)
    folder?.let { dialog.directory = it.toString() }
    dialog.setFilenameFilter { _, name -> extensions.any { name.endsWith(".$it", ignoreCase = true) } }
    dialog.file = extensions.joinToString(";") { "*.$it" } // the filter is ignored on Windows
    dialog.isVisible = true
    val name = dialog.file ?: return null
    return Path.of(dialog.directory, name)
}

/** Writes [report] to [path] as [format]: PDF, a web page, or CSV (UTF-8 with a BOM, so Excel reads accents). */
internal fun saveReport(report: dev.onemeet.app.reports.Report, format: dev.onemeet.app.reports.ReportFormat, path: Path) {
    when (format) {
        dev.onemeet.app.reports.ReportFormat.PDF -> PdfReport().save(report, path)
        dev.onemeet.app.reports.ReportFormat.HTML -> java.nio.file.Files.writeString(path, dev.onemeet.app.reports.ReportHtml.write(report))
        dev.onemeet.app.reports.ReportFormat.CSV -> java.nio.file.Files.writeString(path, "\uFEFF" + dev.onemeet.app.reports.ReportCsv.write(report))
    }
}

/** Native save dialog for any file type; adds [extension] if it's missing. Returns `null` if cancelled. */
private fun chooseFile(parent: Frame, title: String, suggestedName: String, extension: String, folder: Path?): Path? {
    val dialog = FileDialog(parent, title, FileDialog.SAVE)
    folder?.let { dialog.directory = it.toString() }
    dialog.file = suggestedName
    dialog.isVisible = true
    val name = dialog.file ?: return null
    val path = Path.of(dialog.directory, name)
    return if (name.endsWith(".$extension", ignoreCase = true)) path else path.resolveSibling("$name.$extension")
}

/**
 * Native open/save dialog, starting in [folder] (the open meet's folder) if given. Returns `null` if
 * cancelled. Save paths always get the `.onemeet` extension.
 */
private fun chooseMeetFile(parent: Frame, title: String, save: Boolean, suggestedName: String? = null, folder: Path? = null): Path? {
    val dialog = FileDialog(parent, title, if (save) FileDialog.SAVE else FileDialog.LOAD)
    folder?.let { dialog.directory = it.toString() }
    dialog.setFilenameFilter { _, name -> name.endsWith(".${MeetFile.EXTENSION}", ignoreCase = true) }
    dialog.file = suggestedName ?: if (save) null else "*.${MeetFile.EXTENSION}" // the filter is ignored on Windows
    dialog.isVisible = true
    val name = dialog.file ?: return null
    val path = Path.of(dialog.directory, name)
    return if (save) MeetController.withMeetExtension(path) else path
}

/** A report being previewed: what was asked for, and its pages. */
private class PrintPreview(
    val request: dev.onemeet.app.reports.ReportRequest,
    val format: dev.onemeet.app.reports.ReportFormat,
    val title: String,
    val pages: PdfPreview,
)
