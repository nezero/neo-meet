package dev.onemeet.data

import dev.onemeet.core.model.Team
import dev.onemeet.core.model.TeamId
import dev.onemeet.core.time.SwimTime
import dev.onemeet.data.history.Change
import dev.onemeet.data.history.TeamRecord
import java.nio.file.Path
import java.sql.DriverManager
import kotlin.io.path.copyTo
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The change history ("binlog"): recording, point-in-time rebuild, restore and verification. */
@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class MeetHistoryTest {
    private val dir: Path = createTempDirectory("onemeet-history")
    private var now = 1_000L
    private val clock = { now }

    @AfterTest fun cleanUp() = dir.deleteRecursively()

    private fun meet() = MeetFile.inMemory(TestData.snapshot, clock)

    @Test fun creatingAMeetIsTheFirstAction() = meet().use { file ->
        val batch = file.repository.batches().single()
        assertEquals("Create meet", batch.description)
        assertEquals(1_000L, batch.at)
        assertEquals(MeetFile.SCHEMA_VERSION, batch.schemaVersion)
        val ops = file.repository.changes().map { it.change.op }
        assertEquals("meet.save", ops.first())
        val s = TestData.snapshot
        assertEquals(1 + s.teams.size + s.athletes.size + s.events.size + s.entries.size + s.results.size + s.sessions.size + s.records.size + s.standards.size, ops.size)
    }

    @Test fun eachTransactionIsOneDescribedActionAndReadsLeaveNoTrace() = meet().use { file ->
        val repo = file.repository
        now = 2_000
        repo.transaction("Rename and add") {
            repo.saveTeam(TestData.sharks.copy(name = "Bay Sharks SC"))
            repo.saveTeam(Team(TeamId("NM"), "NM", "Neo Mariners"))
        }
        now = 3_000
        repo.deleteEntry(TestData.relayBUndeclared.id) // outside a transaction: its own action
        repo.snapshot()
        repo.transaction("Read only") { repo.teams() }

        val batches = repo.batches()
        assertEquals(listOf("Create meet", "Rename and add", "Delete entry n5"), batches.map { it.description })
        assertEquals(listOf(1_000L, 2_000L, 3_000L), batches.map { it.at })
        assertEquals(2, batches[1].changeCount)
        assertEquals(listOf("team.save", "team.save"), repo.changesOfBatch(batches[1].id).map { it.change.op })
    }

    @Test fun failedActionsLeaveNoHistory() = meet().use { file ->
        val repo = file.repository
        val before = repo.batches()
        assertFailsWith<RecordInUseException> {
            repo.transaction("Doomed") {
                repo.saveTeam(Team(TeamId("NM"), "NM", "Neo Mariners"))
                repo.deleteTeam(TestData.sharks.id) // still has athletes
            }
        }
        assertEquals(before, repo.batches())
        assertTrue(repo.teams().none { it.code == "NM" })
    }

    @Test fun rebuildsTheMeetAtAnyEarlierPoint() = meet().use { file ->
        val repo = file.repository
        val afterCreate = repo.snapshot()
        now = 2_000
        repo.saveTeam(Team(TeamId("NM"), "NM", "Neo Mariners"))
        val afterTeam = repo.snapshot()
        now = 3_000
        repo.deleteEvent(TestData.medleyRelay.id) // cascades entries and results in the database
        repo.saveResult(TestData.avaResult.copy(time = SwimTime.parse("1:05.00")))

        val ids = repo.batches().map { it.id }
        assertSameMeet(afterCreate, file.snapshotAt(ids[0]))
        assertSameMeet(afterTeam, file.snapshotAt(ids[1]))
        assertSameMeet(repo.snapshot(), file.snapshotAt(ids.last()))
        assertEquals(ids[1], repo.lastBatchAtOrBefore(2_500))
        assertNull(repo.lastBatchAtOrBefore(999))
    }

    @Test fun rebuiltMeetKeepsTheHistoryUpToThatPoint() = meet().use { file ->
        now = 5_000
        file.repository.saveTeam(Team(TeamId("NM"), "NM", "Neo Mariners"))
        file.repository.saveTeam(Team(TeamId("XX"), "XX", "Later"))
        val second = file.repository.batches()[1]
        file.rebuildAt(second.id).use { rebuilt ->
            assertEquals(file.repository.batches().take(2), rebuilt.repository.batches())
            assertNull(rebuilt.verifyHistory())
        }
    }

    @Test fun restoreWritesAnOpenableFileAtThatPoint() = meet().use { file ->
        val first = file.repository.batches().single().id
        file.repository.deleteEntry(TestData.relayA.id)
        val target = dir.resolve("restored.onemeet")
        file.restoreTo(first, target)
        MeetFile.open(target).use { restored ->
            assertSameMeet(TestData.snapshot, restored.repository.snapshot())
            assertEquals(1, restored.repository.batches().size)
        }
        assertFailsWith<MeetFileException.AlreadyExists> { file.restoreTo(first, target) }
        Unit
    }

    @Test fun replayingEverythingReproducesTheFile() = meet().use { file ->
        val repo = file.repository
        repo.saveTeam(Team(TeamId("NM"), "NM", "Neo Mariners"))
        repo.deleteResult(TestData.miaDq.entry.id)
        repo.saveEntry(TestData.relayA.copy(seedTime = null))
        repo.deleteEntry(TestData.relayBUndeclared.id)
        repo.saveMeet(TestData.meet.copy(name = "Renamed"))
        assertNull(file.verifyHistory())
    }

    @Test fun verifyDetectsAFileChangedBehindTheHistorysBack() {
        val path = dir.resolve("tampered.onemeet")
        MeetFile.create(path, TestData.snapshot).use { }
        DriverManager.getConnection("jdbc:sqlite:$path").use { it.createStatement().execute("UPDATE team SET name = 'Edited outside' WHERE id = 'BS'") }
        MeetFile.open(path).use { assertEquals("Teams differ: 1 only in the file, 1 only in the history", it.verifyHistory()) }
    }

    @Test fun historyIsAppendOnly() {
        val path = dir.resolve("append.onemeet")
        MeetFile.create(path, TestData.snapshot).use { }
        DriverManager.getConnection("jdbc:sqlite:$path").use { c ->
            val e1 = runCatching { c.createStatement().execute("DELETE FROM change_log") }.exceptionOrNull()
            val e2 = runCatching { c.createStatement().execute("UPDATE change_batch SET description = 'x'") }.exceptionOrNull()
            assertTrue(e1!!.message!!.contains("append-only") && e2!!.message!!.contains("append-only"))
        }
    }

    @Test fun perRecordHistory() = meet().use { file ->
        file.repository.saveTeam(TestData.sharks.copy(name = "Renamed"))
        val ops = file.repository.changesFor(TestData.sharks.id.value).map { it.change }
        assertEquals(listOf("Bay Sharks", "Renamed"), ops.map { (it as Change.TeamSaved).team.name })
    }

    @Test fun changeJsonIsStableAndOpMatchesItsType() {
        val change = Change.TeamSaved(TeamRecord("BS", "BS", "Bay Sharks", "PC"))
        val json = Change.encode(change)
        assertEquals("""{"type":"team.save","team":{"id":"BS","code":"BS","name":"Bay Sharks","lsc":"PC","coach":null,"email":null,"phone":null,"lanes":[]}}""", json)
        assertEquals(change, Change.decode(json))
        // A team saved before schema 20 (no contact fields) still reads.
        assertEquals(change, Change.decode("""{"type":"team.save","team":{"id":"BS","code":"BS","name":"Bay Sharks","lsc":"PC"}}"""))
        // Every op name must equal the JSON type, for every record kind in a real meet.
        meet().use { file ->
            file.repository.changes().forEach { assertTrue(Change.encode(it.change).startsWith("""{"type":"${it.change.op}"""")) }
        }
    }

    @Test fun oldHistoryWithMissingOptionalFieldsAndUnknownFieldsStillDecodes() {
        val json = """{"type":"entry.save","entry":{"id":"e","eventId":"v","teamId":"t","athleteId":null,"relayLetter":"A","seedTime":null,"seedCourse":null,"exhibition":false,"futureField":1}}"""
        val entry = (Change.decode(json) as Change.EntrySaved).entry
        assertEquals(emptyList(), entry.legs)
    }

    @Test fun version1FileIsMigratedWithABaselineAndABackup() {
        val path = dir.resolve("old.onemeet")
        // A real version-1 file: the committed schema snapshot plus one meet and team.
        Path.of("src/commonMain/sqldelight/databases/1.db").copyTo(path)
        DriverManager.getConnection("jdbc:sqlite:$path").use { c ->
            val st = c.createStatement()
            st.execute("PRAGMA application_id = ${MeetFile.APPLICATION_ID}")
            st.execute("PRAGMA user_version = 1")
            st.execute("INSERT INTO meet (id, name, start_date, end_date, age_up_date, course, lane_count, first_lane) VALUES (1, 'Old Meet', '2026-01-10', '2026-01-10', '2026-01-10', 'SCM', 6, 1)")
            st.execute("INSERT INTO team (id, code, name, lsc) VALUES ('T', 'T', 'Old Team', NULL)")
        }
        MeetFile.open(path, clock).use { file ->
            assertTrue(dir.resolve("old.v1.onemeet").exists())
            val baseline = file.repository.batches().single()
            assertEquals(MeetFile.BASELINE_DESCRIPTION, baseline.description)
            assertEquals(listOf("meet.save", "team.save"), file.repository.changes().map { it.change.op })
            assertNull(file.verifyHistory())
        }
        MeetFile.open(path).use { assertEquals(1, it.repository.batches().size, "baseline is written only once") }
    }
}

@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class MigrationAtomicityTest {
    private val dir: Path = createTempDirectory("onemeet-migrate")

    @AfterTest fun cleanUp() = dir.deleteRecursively()

    @Test fun aFailedMigrationLeavesTheFileUntouched() {
        val path = dir.resolve("broken.onemeet")
        Path.of("src/commonMain/sqldelight/databases/1.db").copyTo(path)
        DriverManager.getConnection("jdbc:sqlite:$path").use { c ->
            val st = c.createStatement()
            st.execute("PRAGMA application_id = ${MeetFile.APPLICATION_ID}")
            st.execute("PRAGMA user_version = 1")
            // A table the migration is about to create makes it fail halfway.
            st.execute("CREATE TABLE change_log (x INTEGER)")
        }
        assertFailsWith<Exception> { MeetFile.open(path) }
        DriverManager.getConnection("jdbc:sqlite:$path").use { c ->
            val rs = c.createStatement().executeQuery("SELECT (SELECT count(*) FROM sqlite_master WHERE name = 'change_batch'), (SELECT user_version FROM pragma_user_version)")
            assertEquals(0, rs.getInt(1), "change_batch creation was rolled back")
            assertEquals(1, rs.getInt(2), "still version 1")
        }
    }
}

@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class MeetHistoryToolTest {
    private val dir: Path = createTempDirectory("onemeet-tool")
    private val path = dir.resolve("meet.onemeet")

    @AfterTest fun cleanUp() = dir.deleteRecursively()

    private fun tool(vararg args: String): Pair<Int, List<String>> {
        val lines = mutableListOf<String>()
        val code = dev.onemeet.data.tools.run(args.toList()) { lines += it }
        return code to lines
    }

    @Test fun logShowRecordVerifyAndRestore() {
        MeetFile.create(path, TestData.snapshot).use { file ->
            file.repository.transaction("Rename the Sharks") { file.repository.saveTeam(TestData.sharks.copy(name = "Renamed")) }
        }
        val bytes = java.nio.file.Files.readAllBytes(path)

        val (logCode, log) = tool("log", path.toString())
        assertEquals(0, logCode)
        assertEquals(2, log.size)
        assertTrue(log[0].startsWith("#1  ") && log[0].contains("Create meet"))
        assertTrue(log[1].contains("Rename the Sharks  (1 change)"))

        assertTrue(tool("show", path.toString(), "2").second.last().contains(""""name":"Renamed""""))
        assertEquals(2 * 2, tool("record", path.toString(), "BS").second.size)
        val (verifyCode, verify) = tool("verify", path.toString())
        assertEquals(0, verifyCode)
        assertTrue(verify.single().startsWith("OK: replaying 2 actions"), verify.toString())

        val restored = dir.resolve("restored.onemeet")
        assertEquals(0, tool("restore", path.toString(), "1", restored.toString()).first)
        MeetFile.open(restored).use { assertEquals("Bay Sharks", it.repository.teams().single { t -> t.id == TestData.sharks.id }.name) }

        assertTrue(bytes.contentEquals(java.nio.file.Files.readAllBytes(path)), "the tool never modifies the meet file")
        assertEquals(2, tool("bogus", path.toString()).first)
        assertEquals(2, tool().first)
    }
}
