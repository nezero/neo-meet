package dev.onemeet.data

import dev.onemeet.core.model.MeetDiff
import dev.onemeet.core.model.Session
import dev.onemeet.core.model.SessionId
import dev.onemeet.data.TestData.afternoon
import dev.onemeet.data.TestData.back50
import dev.onemeet.data.TestData.free100
import dev.onemeet.data.TestData.medleyRelay
import dev.onemeet.data.TestData.morning
import dev.onemeet.data.TestData.snapshot
import dev.onemeet.data.history.StoredDiff
import java.nio.file.Path
import java.sql.DriverManager
import kotlin.io.path.copyTo
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Sessions in the meet file: `session` and `session_event`. */
@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class SessionStorageTest {
    private val file = MeetFile.inMemory(snapshot)
    private val repo = file.repository
    private val dir: Path = createTempDirectory("onemeet-sessions")

    @AfterTest fun cleanUp() {
        file.close()
        dir.deleteRecursively()
    }

    @Test fun sessionsRoundTripWithTheirEventOrder() {
        assertEquals(listOf(morning, afternoon), repo.sessions())
        val reordered = morning.withEventMoved(free100.id, -1).withEvents(listOf(medleyRelay.id))
        repo.saveSession(reordered)
        assertEquals(listOf(free100.id, back50.id, medleyRelay.id), repo.sessions().first().eventIds)
        assertNull(file.verifyHistory())
    }

    @Test fun anEventIsInOneSessionAtMost() {
        assertFails { repo.saveSession(afternoon.withEvents(listOf(free100.id))) }
        assertEquals(emptyList(), repo.sessions().single { it.id == afternoon.id }.eventIds, "rolled back")
        repo.transaction("Move event 1 to the afternoon") {
            repo.saveSession(morning.withoutEvents(listOf(free100.id)))
            repo.saveSession(afternoon.withEvents(listOf(free100.id)))
        }
        assertEquals(listOf(free100.id), repo.sessions().single { it.id == afternoon.id }.eventIds)
    }

    @Test fun sessionNumbersAreUniqueAndEventsMustExist() {
        assertFails { repo.saveSession(Session(SessionId("s3"), 1, morning.day)) }
        assertFails { repo.saveSession(afternoon.copy(eventIds = listOf(dev.onemeet.core.model.EventId("nope")))) }
    }

    @Test fun deletingAnEventTakesItOutOfItsSession() {
        repo.deleteEvent(back50.id)
        assertEquals(listOf(free100.id), repo.sessions().first().eventIds)
        assertNull(file.verifyHistory(), "replaying the delete does the same")
    }

    @Test fun deletingASessionLeavesItsEvents() {
        repo.deleteSession(morning.id)
        assertEquals(listOf(afternoon), repo.sessions())
        assertEquals(snapshot.events.size, repo.events().size)
        assertNull(file.verifyHistory())
    }

    @Test fun sessionsAreInTheHistoryAndInUndoDiffs() {
        repo.saveSession(afternoon.copy(name = "Finals"))
        val ops = repo.changesFor(afternoon.id.value).map { it.change.op }
        assertEquals(listOf("session.save", "session.save"), ops)
        val diff = MeetDiff.between(snapshot, repo.snapshot())
        assertEquals(1, diff.sessions.size)
        assertEquals(diff, StoredDiff.decode(StoredDiff.encode(diff)))
    }

    @Test fun version3FileIsMigrated() {
        val path = dir.resolve("v3.onemeet")
        Path.of("src/commonMain/sqldelight/databases/3.db").copyTo(path)
        DriverManager.getConnection("jdbc:sqlite:$path").use { c ->
            val st = c.createStatement()
            st.execute("PRAGMA application_id = ${MeetFile.APPLICATION_ID}")
            st.execute("PRAGMA user_version = 3")
            st.execute("INSERT INTO meet (id, name, start_date, end_date, age_up_date, course, lane_count, first_lane) VALUES (1, 'V3 Meet', '2026-01-10', '2026-01-10', '2026-01-10', 'SCM', 6, 1)")
        }
        MeetFile.open(path).use {
            assertTrue(dir.resolve("v3.v3.onemeet").toFile().exists(), "copy kept before upgrading")
            assertEquals(emptyList(), it.repository.sessions())
            it.repository.saveSession(Session(SessionId("s"), 1, kotlinx.datetime.LocalDate(2026, 1, 10)))
            assertEquals(1, it.repository.sessions().size)
        }
    }
}
