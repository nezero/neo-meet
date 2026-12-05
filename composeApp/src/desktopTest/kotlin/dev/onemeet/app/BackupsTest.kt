package dev.onemeet.app

import dev.onemeet.core.model.Team
import dev.onemeet.core.model.TeamId
import dev.onemeet.data.MeetFile
import java.nio.file.Path
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.name
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class BackupStoreTest {
    private val dir: Path = createTempDirectory("onemeet-backups")
    private var now = LocalDateTime.of(2026, 12, 12, 9, 30, 0)
    private val store = BackupStore(dir.resolve("backups"), keep = 3) { now }
    private val meetPath = dir.resolve("meets/Winter Invite.onemeet")

    @AfterTest fun cleanUp() = dir.deleteRecursively()

    private fun tick() { now = now.plusMinutes(5) }

    @Test fun backsUpOnlyWhenTheMeetChanged() = MeetFile.create(meetPath, SampleMeet.create()).use { file ->
        val first = store.backupIfChanged(file)!!
        assertEquals("Winter Invite 2026-12-12 09.30.00 a1.onemeet", first.path.name)
        assertTrue(first.path.startsWith(store.root))
        tick()
        assertNull(store.backupIfChanged(file), "nothing changed")
        file.repository.saveTeam(Team(TeamId("x"), "X", "Ex"))
        val second = store.backupIfChanged(file)!!
        assertEquals(2, second.lastAction)
        assertEquals(listOf(second, first), store.list(meetPath))
        // A backup is a complete meet file.
        MeetFile.open(first.path).use { assertEquals(SampleMeet.create().teams.size, it.repository.teams().size) }
    }

    @Test fun keepsOnlyTheNewest() = MeetFile.create(meetPath, SampleMeet.create()).use { file ->
        repeat(5) { i ->
            file.repository.saveTeam(Team(TeamId("t$i"), "T$i", "Team $i"))
            tick()
            store.backupIfChanged(file)
        }
        assertEquals(listOf(6L, 5L, 4L), store.list(meetPath).map { it.lastAction })
    }

    @Test fun eachMeetHasItsOwnFolderEvenWithTheSameName() {
        val a = store.folderFor(dir.resolve("a/Meet.onemeet"))
        val b = store.folderFor(dir.resolve("b/Meet.onemeet"))
        assertNotEquals(a, b)
        assertTrue(a.name.startsWith("Meet-"))
        assertEquals(a, store.folderFor(dir.resolve("a/../a/Meet.onemeet")))
    }

    @Test fun unrelatedFilesInTheFolderAreIgnored() {
        val folder = store.folderFor(meetPath).also { it.toFile().mkdirs() }
        folder.resolve("notes.txt").writeText("x")
        folder.resolve("random.onemeet").writeText("x")
        assertEquals(emptyList(), store.list(meetPath))
    }

    @Test fun inMemoryMeetsAreNotBackedUp() = MeetFile.inMemory(SampleMeet.create()).use { assertNull(store.backupIfChanged(it)) }

    @Test fun defaultFolderPerPlatform() {
        val env = mapOf("LOCALAPPDATA" to "C:\\Users\\c\\AppData\\Local", "XDG_DATA_HOME" to "/data")
        assertEquals(Path.of("C:\\Users\\c\\AppData\\Local", "OneMeet", "Backups"), BackupStore.defaultRoot("Windows 11", env::get, "C:\\Users\\c"))
        assertEquals(Path.of("/Users/c/Library/Application Support/OneMeet/Backups"), BackupStore.defaultRoot("Mac OS X", { null }, "/Users/c"))
        assertEquals(Path.of("/data/OneMeet/backups"), BackupStore.defaultRoot("Linux", env::get, "/home/c"))
        assertEquals(Path.of("/home/c/.local/share/OneMeet/backups"), BackupStore.defaultRoot("Linux", { null }, "/home/c"))
    }

    @Test fun describesBackupsForPeople() {
        val b = Backup(Path.of("x"), LocalDateTime.of(2026, 12, 12, 9, 30, 5), 42, 1_234_567)
        assertEquals("Today at 09:30:05", b.whenTaken(LocalDate.of(2026, 12, 12)))
        assertEquals("Yesterday at 09:30:05", b.whenTaken(LocalDate.of(2026, 12, 13)))
        assertTrue(b.whenTaken(LocalDate.of(2026, 12, 20)).endsWith("12 Dec 2026 at 09:30:05"))
        assertEquals("after change 42 · 1.2 MB", b.toChoice(LocalDate.of(2026, 12, 12)).detail)
        assertEquals("512 bytes", formatSize(512))
        assertEquals("2 KB", formatSize(2_000))
    }
}

@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class ControllerBackupTest {
    private val dir: Path = createTempDirectory("onemeet-ctl-backups")
    private var now = LocalDateTime.of(2026, 12, 12, 9, 0)
    private val backups = BackupStore(dir.resolve("backups")) { now.also { now = now.plusSeconds(1) } }
    private val controller = MeetController(InMemoryRecentMeets(), backups = backups)
    private val meet = dir.resolve("Club Champs.onemeet")

    @AfterTest fun cleanUp() {
        controller.closeMeet()
        dir.deleteRecursively()
    }

    @Test fun saveAsBacksUpTheOldFileOnceMoreAndStartsBackingUpTheNewOne() {
        controller.createFromSample(meet)
        controller.editor!!.saveTeam(Team(TeamId("n"), "NM", "Neo Mariners"))
        val moved = dir.resolve("Club Champs final.onemeet")
        controller.saveAs(moved)
        assertEquals(2, backups.list(meet).size, "the change made before Save As is backed up under the old file")
        assertEquals(1, backups.list(moved).size, "the new file gets its own backups")
        assertEquals(backups.list(moved).first(), controller.lastBackup)
    }

    @Test fun backsUpOnOpenWhileWorkingAndOnClose() {
        controller.createFromSample(meet)
        assertEquals(1, backups.list(meet).size, "backed up when opened")
        assertNotNull(controller.lastBackup)

        controller.backupIfChanged()
        assertEquals(1, backups.list(meet).size, "no change, no new backup")

        controller.editor!!.saveTeam(Team(TeamId("n"), "NM", "Neo Mariners"))
        controller.backupIfChanged()
        assertEquals(2, backups.list(meet).size)

        controller.editor!!.saveTeam(Team(TeamId("m"), "MM", "More"))
        controller.closeMeet()
        assertEquals(3, backups.list(meet).size, "backed up when closed")

        controller.open(meet)
        assertEquals(3, backups.list(meet).size, "reopening an unchanged meet adds nothing")
    }

    @Test fun restoreMakesANewFileAndLeavesTheMeetAlone() {
        controller.createFromSample(meet)
        val beforeEdit = controller.backupsOfOpenMeet().single()
        controller.editor!!.saveTeam(Team(TeamId("n"), "NM", "Neo Mariners"))
        val restored = dir.resolve("restored.onemeet")
        controller.restoreBackup(beforeEdit, restored)
        assertNull(controller.error)
        assertEquals(restored, controller.file!!.path)
        assertTrue(controller.session!!.teams.none { it.code == "NM" }, "restored copy is from before the edit")
        MeetFile.open(meet).use { assertTrue(it.repository.teams().any { t -> t.code == "NM" }, "original untouched") }

        controller.restoreBackup(beforeEdit, restored)
        assertTrue(controller.error!!.contains("already exists"))
    }

    @Test fun aFailingBackupIsReportedOnceAndTheMeetKeepsWorking() {
        val blocked = dir.resolve("blocked").also { it.writeText("a file where the backup folder should be") }
        val c = MeetController(InMemoryRecentMeets(), backups = BackupStore(blocked))
        c.createFromSample(meet)
        assertTrue(c.error!!.startsWith("Automatic backup failed"))
        assertNotNull(c.session)
        c.dismissError()
        c.editor!!.saveTeam(Team(TeamId("n"), "NM", "Neo Mariners"))
        c.backupIfChanged()
        assertNull(c.error, "not reported again while it keeps failing")
        c.closeMeet()
    }

    @Test fun noBackupStoreMeansNoBackups() {
        val c = MeetController(InMemoryRecentMeets())
        c.createFromSample(dir.resolve("x.onemeet"))
        assertTrue(c.backupsOfOpenMeet().isEmpty())
        assertNull(c.backupFolder())
        c.closeMeet()
        assertTrue(!dir.resolve("backups").exists())
    }

    // --- Settings ---------------------------------------------------------------------------

    private fun withSettings(settings: BackupSettings, store: BackupSettingsStore = InMemoryBackupSettings(settings)) =
        MeetController(InMemoryRecentMeets(), backups = backups, settingsStore = store)

    @Test fun settingsAreLoadedSavedAndApplied() {
        val store = InMemoryBackupSettings(BackupSettings(keep = 5))
        val c = withSettings(BackupSettings(), store)
        assertEquals(5, c.backupSettings.keep)
        c.createFromSample(meet)
        repeat(4) { i ->
            c.editor!!.saveTeam(Team(TeamId("t$i"), "T$i", "Team $i"))
            c.backupIfChanged()
        }
        assertEquals(5, backups.list(meet).size)
        c.updateBackupSettings(BackupSettings(intervalMinutes = 2, keep = 2))
        assertEquals(BackupSettings(2, 2), store.load(), "kept for next time")
        assertEquals(2, backups.list(meet).size, "older backups pruned straight away")
        assertEquals(120_000L, c.backupSettings.intervalMillis)
        c.closeMeet()
    }

    @Test fun backupsAlsoGoToTheSecondFolder() {
        val usb = dir.resolve("usb").also { it.toFile().mkdirs() }
        val c = withSettings(BackupSettings(secondFolder = usb.toString()))
        c.createFromSample(meet)
        assertNull(c.error)
        val second = BackupStore(usb.resolve(BackupSettings.SECOND_FOLDER_NAME)).list(meet)
        assertEquals(1, second.size)
        assertEquals(second.single(), c.lastSecondBackup)
        assertEquals(2, c.backupsOfOpenMeet().size, "restore lists both folders")
        assertTrue(c.backupsOfOpenMeet().any { it.toChoice(secondRoot = c.secondBackupRoot).detail.endsWith("second backup folder") })
        c.closeMeet()
    }

    @Test fun aMissingSecondFolderIsNotCreatedIsReportedOnceAndCatchesUpLater() {
        val usb = dir.resolve("usb") // not plugged in
        val c = withSettings(BackupSettings(secondFolder = usb.toString()))
        c.createFromSample(meet)
        assertTrue(c.error!!.startsWith("Couldn't save a backup to the second backup folder"), c.error)
        assertTrue(!usb.exists(), "the missing folder isn't created on this computer")
        assertEquals(1, backups.list(meet).size, "backups on this computer still work")
        c.dismissError()
        c.editor!!.saveTeam(Team(TeamId("n"), "NM", "Neo Mariners"))
        c.backupIfChanged()
        assertNull(c.error, "not reported again while it keeps failing")

        usb.toFile().mkdirs() // plugged back in
        c.backupIfChanged()
        assertNull(c.error)
        assertEquals(1, BackupStore(usb.resolve(BackupSettings.SECOND_FOLDER_NAME)).list(meet).size, "caught up without another change")
        c.closeMeet()
    }

    @Test fun preferencesStoreKeepsSettings() {
        val node = java.util.prefs.Preferences.userRoot().node("dev/onemeet-test-${System.nanoTime()}")
        try {
            val store = PreferencesBackupSettings(node)
            assertEquals(BackupSettings(), store.load())
            store.save(BackupSettings(15, 30, "/media/usb"))
            assertEquals(BackupSettings(15, 30, "/media/usb"), PreferencesBackupSettings(node).load())
            store.save(BackupSettings())
            assertNull(store.load().secondFolder)
        } finally {
            node.removeNode()
        }
    }
}
