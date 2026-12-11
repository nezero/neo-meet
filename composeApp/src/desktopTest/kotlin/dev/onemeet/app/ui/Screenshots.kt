package dev.onemeet.app.ui

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import dev.onemeet.app.App
import dev.onemeet.app.RepositoryStore
import dev.onemeet.app.SampleMeet
import dev.onemeet.app.edit.MeetEditor
import dev.onemeet.core.time.SwimTime
import dev.onemeet.data.MeetFile
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test

/**
 * Renders the app headless and writes PNGs, for checking the UI without a display and for the
 * user guide. Does nothing unless run with `-Pscreenshots=<dir>`:
 *
 * `./gradlew :composeApp:desktopTest --tests '*Screenshots*' -Pscreenshots=/some/dir`
 *
 * The user guide's app images (`userguide/content/images/app/`) are made this way; regenerate them
 * after changing a screen the guide shows (use an absolute path).
 */
@OptIn(ExperimentalTestApi::class)
class Screenshots {
    private val dir = System.getProperty("onemeet.screenshots")?.let(::File)

    @Test fun capture() {
        val out = dir ?: return
        out.mkdirs()
        runDesktopComposeUiTest(1280, 800) {
            MeetFile.inMemory(SampleMeet.create()).use { file ->
                setContent {
                    App(MeetEditor(RepositoryStore(file.repository)), backupStatus = "Today at 09:35:12 on this computer; Today at 09:35:13 in E:\\ (File → Restore from Backup)")
                }

                shot(out, "events-entries")
                onNodeWithTag("Add entry").performClick()
                onNodeWithTag("showAllAthletes").performClick()
                onNodeWithTag("Athlete").performTextInput("Adams, J")
                onNodeWithText("Adams, Jack").performClick()
                onNodeWithTag("Seed time").performTextInput("1:02.34")
                shot(out, "entry-dialog")
                onNodeWithText("Cancel").performClick()

                onNodeWithTag("delete Adams, Maya").performClick()
                onNodeWithTag("confirm").performClick()
                shot(out, "undo-prompt")
                onNodeWithText("Undo").performClick()

                onNodeWithText("Heat sheet").performClick()
                shot(out, "events-heat-sheet")

                onNodeWithTag("Add event").performClick()
                onNodeWithTag("Distance").performTextInput("200")
                onNodeWithTag("Stroke=IM").performClick()
                onNodeWithTag("Minimum age").performTextInput("11")
                onNodeWithTag("Maximum age").performTextInput("12")
                shot(out, "event-dialog")
                onNodeWithText("Cancel").performClick()

                onNodeWithTag("Add several events").performClick()
                onNodeWithTag("Age groups").performTextInput("8&U, 9-10, 11-12")
                onNodeWithTag("Swims").performTextInput("50 fly, 100 fly")
                onNodeWithTag("Add to session=Session 2").performClick()
                shot(out, "event-series-dialog")
                onNodeWithText("Cancel").performClick()

                onNodeWithTag("nav Sessions").performClick()
                shot(out, "sessions")
                onNodeWithTag("Add session").performClick()
                onNodeWithTag("Session name").performTextInput("Sunday Afternoon")
                onNodeWithTag("Day").performTextClearance()
                onNodeWithTag("Day").performTextInput("2026-12-13")
                onNodeWithTag("Warm-up starts").performTextInput("12:30")
                onNodeWithTag("Warm-up ends").performTextInput("13:45")
                onNodeWithTag("Session starts").performTextInput("2:00 pm")
                shot(out, "session-dialog")
                onNodeWithText("Cancel").performClick()
                onNodeWithTag("Add events").performClick()
                onNodeWithTag("showScheduled").performClick()
                onNodeWithTag("pick 13").performClick()
                onNodeWithTag("pick 14").performClick()
                shot(out, "add-events-dialog")
                onNodeWithText("Cancel").performClick()

                onNodeWithTag("nav Meet").performClick()
                shot(out, "meet")
                onNodeWithTag("Edit meet").performClick()
                shot(out, "meet-dialog")
                onNodeWithText("Cancel").performClick()

                onNodeWithTag("nav Athletes").performClick()
                onNodeWithTag("athlete Adams, Ava").performClick()
                shot(out, "athletes")
                onNodeWithTag("Add athlete").performClick()
                onNodeWithTag("First name").performTextInput("Ava")
                onNodeWithTag("save").performClick()
                shot(out, "athlete-dialog-errors")
                onNodeWithTag("Birth date").performTextInput("2014-06-15")
                onNodeWithTag("pick Birth date").performClick()
                shot(out, "date-picker")
                onAllNodesWithText("Cancel").onLast().performClick()
                onNodeWithText("Cancel").performClick()

                onNodeWithTag("nav Teams").performClick()
                shot(out, "teams")
            }
        }
    }

    @Test fun restoreDialog() {
        val out = dir ?: return
        out.mkdirs()
        runDesktopComposeUiTest(1280, 800) {
            setContent {
                OneMeetTheme {
                    RestoreBackupDialog(
                        listOf(
                            BackupChoice("Today at 10:15:03", "after change 214 · 172 KB"),
                            BackupChoice("Today at 10:10:01", "after change 197 · 168 KB"),
                            BackupChoice("Today at 09:05:12", "after change 152 · 160 KB"),
                            BackupChoice("Yesterday at 17:42:40", "after change 98 · 141 KB"),
                        ),
                        {}, {}, {},
                    )
                }
            }
            onNodeWithTag("backup 1").performClick()
            shot(out, "restore-dialog")
        }
    }

    @Test fun backupSettingsDialog() {
        val out = dir ?: return
        out.mkdirs()
        runDesktopComposeUiTest(1280, 800) {
            setContent {
                OneMeetTheme {
                    BackupSettingsDialog(
                        dev.onemeet.app.BackupSettings(secondFolder = "E:\\"),
                        "C:\\Users\\coach\\AppData\\Local\\OneMeet\\Backups",
                        { null }, {}, {},
                    )
                }
            }
            shot(out, "backup-settings")
        }
    }

    /** The first page of the sample meet's heat sheet PDF, for the printing page of the guide. */
    @Test fun heatSheetPage() {
        val out = dir ?: return
        out.mkdirs()
        val report = dev.onemeet.app.reports.Reports.build(
            dev.onemeet.app.MeetSession(SampleMeet.create()),
            dev.onemeet.app.reports.ReportRequest(dev.onemeet.app.reports.ReportKind.HEAT_SHEET),
        )
        dev.onemeet.app.PdfReport(org.apache.pdfbox.pdmodel.common.PDRectangle.LETTER).document(report).use { doc ->
            ImageIO.write(org.apache.pdfbox.rendering.PDFRenderer(doc).renderImageWithDPI(0, 100f), "png", File(out, "heat-sheet-page.png"))
        }
    }

    @Test fun relayDialog() {
        val out = dir ?: return
        out.mkdirs()
        runDesktopComposeUiTest(1280, 800) {
            val sample = SampleMeet.create()
            val relay = dev.onemeet.core.model.Event(
                dev.onemeet.core.model.EventId("R"), 1, dev.onemeet.core.model.EventGender.FEMALE, dev.onemeet.core.model.AgeGroup.range(11, 12),
                200, dev.onemeet.core.model.Stroke.MEDLEY, isRelay = true, round = dev.onemeet.core.model.Round.PRELIM,
            )
            val session = dev.onemeet.app.MeetSession(sample.copy(events = sample.events + relay))
            val girls = session.athletesOf(dev.onemeet.core.model.TeamId("AQ")).filter { session.fitsRelay(it, relay) }.sortedBy { it.sortName }.map { it.id }
            val entry = dev.onemeet.core.model.Entry(
                dev.onemeet.core.model.EntryId("RA"), relay.id,
                dev.onemeet.core.model.Swimmer.Relay(dev.onemeet.core.model.TeamId("AQ"), 'A', girls.take(4), girls.drop(4).take(1)),
                SwimTime.parse("2:28.40"),
            )
            MeetFile.inMemory(sample.copy(events = sample.events + relay, entries = sample.entries + entry)).use { file ->
                val editor = MeetEditor(RepositoryStore(file.repository))
                setContent { OneMeetTheme { EntryDialog(editor, relay, entry) {} } }
                shot(out, "relay-dialog")
            }
        }
    }

    /** The Run screen with event 1 seeded and part-way through heat 2. */
    @Test fun runScreen() {
        val out = dir ?: return
        out.mkdirs()
        runDesktopComposeUiTest(1280, 800) {
            MeetFile.inMemory(SampleMeet.create()).use { file ->
                val editor = MeetEditor(RepositoryStore(file.repository))
                val e1 = dev.onemeet.core.model.EventId("E1")
                editor.seedEvents(listOf(e1), dev.onemeet.core.seeding.SeedingMethod.Standard)
                val heats = editor.session.heats(e1)
                val times = listOf("1:41.22", "1:29.80", "1:31.05")
                heats[0].lanes.forEachIndexed { i, l -> editor.saveResult(l.entry.id, SwimTime.parse(times[i]), dev.onemeet.core.results.ResultStatus.OK) }
                val h2 = heats[1].lanes
                editor.saveResult(h2[0].entry.id, SwimTime.parse("1:24.61"), dev.onemeet.core.results.ResultStatus.OK)
                editor.saveResult(h2[1].entry.id, SwimTime.parse("1:22.40"), dev.onemeet.core.results.ResultStatus.DISQUALIFIED, "SW 5.2 Did not touch the wall at the turn or finish")
                editor.saveResult(h2[2].entry.id, SwimTime.parse("1:16.93"), dev.onemeet.core.results.ResultStatus.OK)
                setContent { App(editor) }
                onNodeWithTag("nav Run").performClick()
                onNodeWithTag("time ${editor.session.swimmerName(h2[3].entry.swimmer)}").performTextInput("12304")
                shot(out, "run")
                // The DQ reason list, open.
                onNodeWithTag("reasons ${editor.session.swimmerName(h2[1].entry.swimmer)}").performClick()
                shot(out, "dq-reasons")
            }
        }
    }

    @Test fun importDialog() {
        val out = dir ?: return
        out.mkdirs()
        runDesktopComposeUiTest(1280, 800) {
            val session = dev.onemeet.app.MeetSession(SampleMeet.create())
            val ev = { n: Int, g: dev.onemeet.core.model.EventGender, d: Int, s: dev.onemeet.core.model.Stroke ->
                dev.onemeet.core.io.ImportedEvent(n, g, dev.onemeet.core.model.AgeGroup.range(11, 12), d, s, false)
            }
            val swimmers = listOf("Novak" to "Nina", "Ortiz" to "Lena", "Park" to "Hana", "Quist" to "Ella").mapIndexed { i, (last, first) ->
                dev.onemeet.core.io.ImportedAthlete("$i", "NM", first, last, dev.onemeet.core.model.Gender.FEMALE, kotlinx.datetime.LocalDate(2014, 3, 1 + i))
            }
            val entries = swimmers.flatMap { a ->
                listOf(
                    dev.onemeet.core.io.ImportedEntry.Individual(ev(3, dev.onemeet.core.model.EventGender.FEMALE, 100, dev.onemeet.core.model.Stroke.FREESTYLE), a.key, SwimTime.parse("1:12.40"), null),
                    dev.onemeet.core.io.ImportedEntry.Individual(ev(9, dev.onemeet.core.model.EventGender.FEMALE, 50, dev.onemeet.core.model.Stroke.BACKSTROKE), a.key, SwimTime.parse("38.10"), null),
                )
            } + dev.onemeet.core.io.ImportedEntry.Individual(ev(31, dev.onemeet.core.model.EventGender.FEMALE, 100, dev.onemeet.core.model.Stroke.BUTTERFLY), "0", SwimTime.parse("1:21.00"), null)
            val file = dev.onemeet.core.io.EntryFile("Winter Invitational", listOf(dev.onemeet.core.io.ImportedTeam("NM", "Neo Mariners", "PC")), swimmers, entries)
            var n = 0
            val plan = dev.onemeet.app.edit.EntryImport.plan(session, file, "Neo Mariners entries.zip") { "p${++n}" }
            setContent { OneMeetTheme { ImportDialog(plan, {}, {}) } }
            shot(out, "import-dialog")
        }
    }

    @Test fun printPreview() {
        val out = dir ?: return
        out.mkdirs()
        runDesktopComposeUiTest(1280, 800) {
            val session = dev.onemeet.app.MeetSession(SampleMeet.create())
            val report = dev.onemeet.app.reports.Reports.build(session, dev.onemeet.app.reports.ReportRequest(dev.onemeet.app.reports.ReportKind.HEAT_SHEET, dev.onemeet.core.model.SessionId("S1")))
            val pages = dev.onemeet.app.PdfPreview(report, org.apache.pdfbox.pdmodel.common.PDRectangle.LETTER)
            setContent { OneMeetTheme { PrintPreviewDialog(report.title, pages, "Save as PDF…", {}, {}, {}) } }
            waitUntil(timeoutMillis = 10_000) { onAllNodes(androidx.compose.ui.test.hasContentDescription("Page 1")).fetchSemanticsNodes().isNotEmpty() }
            shot(out, "print-preview")
            pages.close()
        }
    }

    @Test fun eventImportDialog() {
        val out = dir ?: return
        out.mkdirs()
        runDesktopComposeUiTest(1280, 800) {
            val meet = dev.onemeet.core.model.Meet("Winter Invitational", kotlinx.datetime.LocalDate(2026, 12, 5), course = dev.onemeet.core.model.Course.SCM, pool = dev.onemeet.core.model.PoolConfig(8))
            val text = String(javaClass.getResourceAsStream("/schedules/generic_relays_named.sch")!!.readBytes(), Charsets.ISO_8859_1)
            var n = 0
            val plan = dev.onemeet.app.edit.EventImport.plan(dev.onemeet.app.MeetSession(dev.onemeet.core.model.MeetSnapshot(meet)), dev.onemeet.core.io.HytekSchedule.read(text), "generic.sch") { "e${++n}" }
            setContent { OneMeetTheme { EventImportDialog(plan, meet.course, {}, {}) } }
            shot(out, "event-import-dialog")
        }
    }

    /** First pages of a results report and a lane timer sheet, with event 1 seeded and swum. */
    @Test fun resultsAndLaneSheetPages() {
        val out = dir ?: return
        out.mkdirs()
        MeetFile.inMemory(SampleMeet.create()).use { file ->
            val editor = MeetEditor(RepositoryStore(file.repository))
            val e1 = dev.onemeet.core.model.EventId("E1")
            editor.seedEvents(editor.session.sessions.first().eventIds, dev.onemeet.core.seeding.SeedingMethod.Standard)
            val times = listOf("1:41.22", "1:29.80", "1:31.05", "1:24.61", "1:22.40", "1:16.93", "1:23.04", "1:26.70", "1:30.12")
            editor.session.heats(e1).flatMap { it.lanes }.forEachIndexed { i, l ->
                if (i == 4) editor.saveResult(l.entry.id, SwimTime.parse(times[i]), dev.onemeet.core.results.ResultStatus.DISQUALIFIED, "SW 5.2 Did not touch the wall at the turn or finish")
                else editor.saveResult(l.entry.id, SwimTime.parse(times[i]), dev.onemeet.core.results.ResultStatus.OK)
            }
            for ((name, kind) in listOf("results-page" to dev.onemeet.app.reports.ReportKind.RESULTS, "lane-sheet-page" to dev.onemeet.app.reports.ReportKind.LANE_TIMER_SHEETS)) {
                val report = dev.onemeet.app.reports.Reports.build(editor.session, dev.onemeet.app.reports.ReportRequest(kind, editor.session.sessions.first().id))
                dev.onemeet.app.PdfReport(org.apache.pdfbox.pdmodel.common.PDRectangle.LETTER).document(report).use { doc ->
                    ImageIO.write(org.apache.pdfbox.rendering.PDFRenderer(doc).renderImageWithDPI(0, 100f), "png", File(out, "$name.png"))
                }
            }
        }
    }

    /** The Scores screen after the first six events are swum. */
    @Test fun scoresScreen() {
        val out = dir ?: return
        out.mkdirs()
        runDesktopComposeUiTest(1280, 800) {
            MeetFile.inMemory(SampleMeet.create()).use { file ->
                val editor = MeetEditor(RepositoryStore(file.repository))
                val events = editor.session.events.take(6).map { it.id }
                editor.seedEvents(events, dev.onemeet.core.seeding.SeedingMethod.Standard)
                events.forEach { id ->
                    editor.session.entriesFor(id).forEach { e ->
                        val seed = editor.session.effectiveSeed(e) ?: SwimTime.of(1, 40)
                        val swum = SwimTime((seed.hundredths * (0.97 + (e.id.value.hashCode() and 7) / 100.0)).toInt())
                        editor.saveResult(e.id, swum, dev.onemeet.core.results.ResultStatus.OK)
                    }
                }
                setContent { App(editor) }
                onNodeWithTag("nav Scores").performClick()
                shot(out, "scores")
                onNodeWithTag("Show=Head to head").performClick()
                shot(out, "head-to-head")
                onNodeWithTag("Show=High-point swimmers").performClick()
                shot(out, "high-point")
            }
        }
    }

    @Test fun commandPalette() {
        val out = dir ?: return
        out.mkdirs()
        runDesktopComposeUiTest(1280, 800) {
            MeetFile.inMemory(SampleMeet.create()).use { file ->
                val navigator = Navigator()
                setContent { App(MeetEditor(RepositoryStore(file.repository)), navigator = navigator, windowCommands = listOf(Command("Print or save…", "File", "Ctrl+P") {})) }
                runOnIdle { navigator.paletteOpen = true }
                onNodeWithTag("paletteQuery").performTextInput("girls 11")
                shot(out, "command-palette")
            }
        }
    }

    /** The first page of the invoices, with fees set on the sample meet. */
    @Test fun invoicePage() {
        val out = dir ?: return
        out.mkdirs()
        val sample = SampleMeet.create()
        val fees = dev.onemeet.core.model.Fees(perIndividualEntry = 650, perRelayEntry = 1200, perAthlete = 300, perTeam = 5000)
        val session = dev.onemeet.app.MeetSession(sample.copy(meet = sample.meet.copy(fees = fees)))
        val report = dev.onemeet.app.reports.Reports.build(session, dev.onemeet.app.reports.ReportRequest(dev.onemeet.app.reports.ReportKind.INVOICES))
        dev.onemeet.app.PdfReport(org.apache.pdfbox.pdmodel.common.PDRectangle.LETTER).document(report).use { doc ->
            val image = org.apache.pdfbox.rendering.PDFRenderer(doc).renderImageWithDPI(0, 100f)
            ImageIO.write(image.getSubimage(0, 0, image.width, image.height / 3), "png", File(out, "invoice-page.png"))
        }
    }

    @Test fun historyDialog() {
        val out = dir ?: return
        out.mkdirs()
        runDesktopComposeUiTest(1280, 800) {
            MeetFile.inMemory(SampleMeet.create()).use { file ->
                file.repository.origin = "One Meet 1.0.0 on CLUB-LAPTOP"
                val editor = MeetEditor(RepositoryStore(file.repository))
                editor.saveTeam(dev.onemeet.core.model.Team(dev.onemeet.core.model.TeamId("nm"), "NM", "Neo Mariners"))
                editor.deleteAthlete(editor.session.athletes.first().id)
                editor.seedEvents(listOf(dev.onemeet.core.model.EventId("E1")), dev.onemeet.core.seeding.SeedingMethod.Standard)
                setContent { OneMeetTheme { dev.onemeet.app.HistoryDialog(file.repository, {}, {}) } }
                shot(out, "history-dialog")
            }
        }
    }

    /** The top of an award label sheet, with the first three events swum. */
    @Test fun labelsPage() {
        val out = dir ?: return
        out.mkdirs()
        MeetFile.inMemory(SampleMeet.create()).use { file ->
            val editor = MeetEditor(RepositoryStore(file.repository))
            val events = editor.session.events.take(3).map { it.id }
            editor.seedEvents(events, dev.onemeet.core.seeding.SeedingMethod.Standard)
            events.forEach { id ->
                editor.session.entriesFor(id).forEachIndexed { i, e -> editor.saveResult(e.id, SwimTime.of(1, 10 + i, 17 * i % 100), dev.onemeet.core.results.ResultStatus.OK) }
            }
            val report = dev.onemeet.app.reports.Reports.build(editor.session, dev.onemeet.app.reports.ReportRequest(dev.onemeet.app.reports.ReportKind.AWARD_LABELS, labelPlaces = 3))
            dev.onemeet.app.PdfReport(org.apache.pdfbox.pdmodel.common.PDRectangle.LETTER).document(report).use { doc ->
                val image = org.apache.pdfbox.rendering.PDFRenderer(doc).renderImageWithDPI(0, 100f)
                ImageIO.write(image.getSubimage(0, 0, image.width, image.height / 3), "png", File(out, "labels-page.png"))
            }
        }
    }

    @Test fun entryGridDialog() {
        val out = dir ?: return
        out.mkdirs()
        runDesktopComposeUiTest(1280, 800) {
            MeetFile.inMemory(SampleMeet.create()).use { file ->
                val editor = MeetEditor(RepositoryStore(file.repository))
                setContent { OneMeetTheme { EntryGridDialog(editor, {}) } }
                val athlete = editor.session.searchAthletes("").first()
                val open = editor.session.gridEvents(athlete).first { e -> editor.session.individualEntriesOf(athlete.id).none { it.eventId == e.id } }
                onNodeWithTag("grid seed ${open.number}").performTextInput("1:09.5")
                shot(out, "entry-grid")
            }
        }
    }

    @Test fun recordsDialog() {
        val out = dir ?: return
        out.mkdirs()
        runDesktopComposeUiTest(1280, 800) {
            MeetFile.inMemory(SampleMeet.create()).use { file ->
                val editor = MeetEditor(RepositoryStore(file.repository))
                val csv = listOf(
                    "set,gender,min_age,max_age,distance,stroke,relay,course,time,holder,team,date",
                    "Meet,F,,10,100,free,no,SCY,1:18.40,Emma Hughes,AQ,2023-12-09",
                    "Meet,M,,10,100,free,no,SCY,1:15.92,Leo Park,BS,2024-12-14",
                    "Meet,F,11,12,100,free,no,SCY,1:04.11,Ruby Ito,RT,2022-12-10",
                    "Pool,F,,10,100,free,no,SCY,1:16.05,Kate Lund,WV,2019-02-02",
                ).joinToString("\n")
                editor.importRecords(dev.onemeet.core.io.RecordsCsv.read(csv, editor::newRecordId).records, "records.csv")
                val e1 = dev.onemeet.core.model.EventId("E1")
                editor.seedEvents(listOf(e1), dev.onemeet.core.seeding.SeedingMethod.Standard)
                editor.saveResult(editor.session.heats(e1).last().lanes.first().entry.id, SwimTime.parse("1:17.62"), dev.onemeet.core.results.ResultStatus.OK)
                setContent { OneMeetTheme { RecordsDialog(editor, null) {} } }
                shot(out, "records-dialog")
            }
        }
    }

    @Test fun standardsDialog() {
        val out = dir ?: return
        out.mkdirs()
        runDesktopComposeUiTest(1280, 800) {
            MeetFile.inMemory(SampleMeet.create()).use { file ->
                val editor = MeetEditor(RepositoryStore(file.repository))
                val csv = listOf(
                    "set,gender,min_age,max_age,distance,stroke,relay,course,time",
                    "A,F,,10,100,free,no,SCY,1:15.89", "A,M,,10,100,free,no,SCY,1:14.59",
                    "BB,F,,10,100,free,no,SCY,1:21.49", "BB,M,,10,100,free,no,SCY,1:20.19",
                    "B,F,,10,100,free,no,SCY,1:27.09", "B,M,,10,100,free,no,SCY,1:25.79",
                ).joinToString("\n")
                editor.importStandards(dev.onemeet.core.io.StandardsCsv.read(csv, editor::newStandardId).standards, "standards.csv")
                setContent { OneMeetTheme { StandardsDialog(editor, null) {} } }
                shot(out, "standards-dialog")
            }
        }
    }

    @Test fun nextMeetDialog() {
        val out = dir ?: return
        out.mkdirs()
        runDesktopComposeUiTest(1280, 800) {
            setContent { OneMeetTheme { NextMeetDialog(SampleMeet.create().meet, onCreate = { _, _ -> null }, onClose = {}) } }
            shot(out, "next-meet-dialog")
        }
    }

    @Test fun printDialog() {
        val out = dir ?: return
        out.mkdirs()
        runDesktopComposeUiTest(1280, 800) {
            setContent { OneMeetTheme { PrintDialog(dev.onemeet.app.MeetSession(SampleMeet.create()), onPrint = {}, onSave = { _, _ -> }, onDismiss = {}, onPreview = { _, _ -> }) } }
            onNodeWithTag("Report=Results").performClick()
            shot(out, "print-dialog")
        }
    }

    /** File → Go Live…: the form, and the dialog once live (for the live results page of the guide). */
    @Test fun goLiveDialogs() {
        val out = dir ?: return
        out.mkdirs()
        runDesktopComposeUiTest(1280, 800) {
            setContent { OneMeetTheme { GoLiveDialog(dev.onemeet.app.live.LiveSettings(), null, { null }, { null }, {}, {}) } }
            shot(out, "go-live")
        }
        runDesktopComposeUiTest(1280, 800) {
            val live = dev.onemeet.app.live.LiveState(
                dev.onemeet.app.live.LiveSettings(), listOf("http://192.168.1.20:8080/"),
                dev.onemeet.app.live.PublishStatus.UpToDate(kotlinx.datetime.LocalDateTime(2026, 12, 12, 9, 41, 5)),
            )
            setContent { OneMeetTheme { GoLiveDialog(dev.onemeet.app.live.LiveSettings(), live, { null }, { null }, {}, {}, qrCode = { dev.onemeet.app.qrCodeOf(it) }) } }
            shot(out, "live-results-dialog")
        }
        runDesktopComposeUiTest(1280, 800) {
            val internet = dev.onemeet.app.live.LiveSettings(dev.onemeet.app.live.LiveDestination.INTERNET, server = "https://live.example.org")
            setContent { OneMeetTheme { GoLiveDialog(internet, null, { null }, { null }, {}, {}) } }
            shot(out, "go-live-internet")
        }
        runDesktopComposeUiTest(1280, 800) {
            val internet = dev.onemeet.app.live.LiveSettings(dev.onemeet.app.live.LiveDestination.INTERNET, server = "https://live.example.org")
            val sent = dev.onemeet.app.live.PublishStatus.UpToDate(kotlinx.datetime.LocalDateTime(2026, 12, 12, 9, 41, 5))
            val live = dev.onemeet.app.live.LiveState(
                internet, listOf("https://live.example.org/meets/K7WQ3P/"), sent,
                listOf("a.live.example.org" to sent, "b.live.example.org" to sent),
            )
            setContent { OneMeetTheme { GoLiveDialog(internet, live, { null }, { null }, {}, {}, qrCode = { dev.onemeet.app.qrCodeOf(it) }) } }
            shot(out, "live-internet-dialog")
        }
    }

    @Test fun welcome() {
        val out = dir ?: return
        out.mkdirs()
        runDesktopComposeUiTest(1280, 800) {
            val recent = listOf(RecentMeet("Winter Invitational.onemeet", "/home/coach/Meets"), RecentMeet("Club Champs 2026.onemeet", "/home/coach/Meets"))
            setContent { WelcomeScreen(recent, {}, {}, {}, {}, {}) }
            shot(out, "welcome")
        }
    }

    /** Captures the top-most layer. With an open dialog, the image is cropped to the dialog plus a margin. */
    private fun ComposeUiTest.shot(out: File, name: String) {
        waitForIdle()
        val roots = onAllNodes(isRoot())
        var image = roots[roots.fetchSemanticsNodes().size - 1].captureToImage().toAwtImage()
        onAllNodes(isDialog()).fetchSemanticsNodes().lastOrNull()?.let { dialog ->
            // The dialog node covers the whole window; its contents give the dialog's real size.
            fun descendants(n: SemanticsNode): List<SemanticsNode> = n.children.flatMap { listOf(it) + descendants(it) }
            val b = descendants(dialog).map { it.boundsInRoot }.reduce { a, c ->
                Rect(minOf(a.left, c.left), minOf(a.top, c.top), maxOf(a.right, c.right), maxOf(a.bottom, c.bottom))
            }
            val m = 48
            val x = (b.left.toInt() - m).coerceAtLeast(0)
            val y = (b.top.toInt() - m).coerceAtLeast(0)
            val w = (b.right.toInt() + m).coerceAtMost(image.width) - x
            val h = (b.bottom.toInt() + m).coerceAtMost(image.height) - y
            image = image.getSubimage(x, y, w, h)
        }
        ImageIO.write(image, "png", File(out, "$name.png"))
    }
}
