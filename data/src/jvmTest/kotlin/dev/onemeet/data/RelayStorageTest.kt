package dev.onemeet.data

import dev.onemeet.core.model.Swimmer
import dev.onemeet.data.TestData.ava
import dev.onemeet.data.TestData.ivy
import dev.onemeet.data.TestData.mia
import dev.onemeet.data.TestData.relayA
import dev.onemeet.data.TestData.snapshot
import dev.onemeet.data.TestData.zoe
import dev.onemeet.data.history.Change
import java.nio.file.Path
import java.sql.DriverManager
import kotlin.io.path.copyTo
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** Relay legs and alternates in the meet file. */
@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class RelayStorageTest {
    private val file = MeetFile.inMemory(snapshot)
    private val repo = file.repository
    private val dir: Path = createTempDirectory("onemeet-relays")

    @AfterTest fun cleanUp() {
        file.close()
        dir.deleteRecursively()
    }

    private fun relay() = repo.entries().single { it.id == relayA.id }.swimmer as Swimmer.Relay

    @Test fun legsAndAlternatesRoundTripInOrder() {
        assertEquals(relayA.swimmer, relay())
        val changed = relay().copy(legs = listOf(mia.id, zoe.id), alternates = listOf(ivy.id, ava.id))
        repo.saveEntry(relayA.copy(swimmer = changed))
        assertEquals(changed, relay())
        assertNull(file.verifyHistory())
    }

    @Test fun anAlternateCantBeDeletedWhileNamed() {
        assertFailsWith<RecordInUseException> { repo.deleteAthlete(mia.id) }
    }

    @Test fun oldHistoryWithoutAlternatesStillReads() {
        val json = """{"type":"entry.save","entry":{"id":"n","eventId":"e3","teamId":"BS","athleteId":null,"relayLetter":"C","legs":["a1"],"seedTime":null,"seedCourse":null,"exhibition":false}}"""
        val entry = (Change.decode(json) as Change.EntrySaved).entry.toDomain()
        assertEquals(Swimmer.Relay(TestData.sharks.id, 'C', listOf(ava.id)), entry.swimmer)
    }

    @Test fun version4FileIsMigrated() {
        val path = dir.resolve("v4.onemeet")
        Path.of("src/commonMain/sqldelight/databases/4.db").copyTo(path)
        DriverManager.getConnection("jdbc:sqlite:$path").use { c ->
            val st = c.createStatement()
            st.execute("PRAGMA application_id = ${MeetFile.APPLICATION_ID}")
            st.execute("PRAGMA user_version = 4")
            st.execute("INSERT INTO meet (id, name, start_date, end_date, age_up_date, course, lane_count, first_lane) VALUES (1, 'V4 Meet', '2026-01-10', '2026-01-10', '2026-01-10', 'SCM', 6, 1)")
        }
        MeetFile.open(path).use {
            assertEquals(true, dir.resolve("v4.v4.onemeet").toFile().exists(), "copy kept before upgrading")
            it.repository.saveAll(snapshot.copy(meet = it.repository.meet()!!))
            assertEquals(relayA.swimmer, it.repository.entries().single { e -> e.id == relayA.id }.swimmer)
        }
    }
}

/** Schema 6: entry limits per day, per session and for relays. */
@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class EntryLimitStorageTest {
    private val dir: Path = createTempDirectory("onemeet-limits")

    @AfterTest fun cleanUp() = dir.deleteRecursively()

    @Test fun limitsRoundTripAndOldHistoryReads() = MeetFile.inMemory(snapshot).use { file ->
        assertEquals(snapshot.meet, file.repository.meet())
        assertEquals(2, file.repository.sessions().first().maxIndividualEntries)
        val old = """{"type":"meet.save","meet":{"name":"M","startDate":"2026-01-10","endDate":"2026-01-10","ageUpDate":"2026-01-10","course":"SCY","laneCount":6,"firstLane":1,"excludedLanes":[],"maxIndividualEntries":null}}"""
        val meet = (Change.decode(old) as Change.MeetSaved).meet.toDomain()
        assertEquals(null, meet.maxIndividualEntriesPerDay)
        assertEquals(null, meet.maxRelaysPerAthlete)
        assertNull(file.verifyHistory())
    }

    @Test fun version5FileIsMigrated() {
        val path = dir.resolve("v5.onemeet")
        Path.of("src/commonMain/sqldelight/databases/5.db").copyTo(path)
        DriverManager.getConnection("jdbc:sqlite:$path").use { c ->
            val st = c.createStatement()
            st.execute("PRAGMA application_id = ${MeetFile.APPLICATION_ID}")
            st.execute("PRAGMA user_version = 5")
            st.execute("INSERT INTO meet (id, name, start_date, end_date, age_up_date, course, lane_count, first_lane, max_individual_entries) VALUES (1, 'V5 Meet', '2026-01-10', '2026-01-10', '2026-01-10', 'SCM', 6, 1, 4)")
        }
        MeetFile.open(path).use {
            val meet = it.repository.meet()!!
            assertEquals(4, meet.maxIndividualEntriesPerAthlete)
            assertEquals(null, meet.maxIndividualEntriesPerDay, "new limits start empty")
            it.repository.saveMeet(meet.copy(maxRelaysPerAthlete = 3))
            assertEquals(3, it.repository.meet()!!.maxRelaysPerAthlete)
        }
    }
}

/** Schema 7: the heat and lane each entry was seeded into. */
@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class SeedingStorageTest {
    private val dir: Path = createTempDirectory("onemeet-seeding")

    @AfterTest fun cleanUp() = dir.deleteRecursively()

    @Test fun heatAndLaneRoundTrip() = MeetFile.inMemory(snapshot).use { file ->
        assertEquals(1 to 4, file.repository.entries().single { it.id == TestData.leoBackNt.id }.let { it.heat to it.lane })
        file.repository.saveEntry(TestData.leoBackNt.seededAt(null, null))
        assertNull(file.repository.entries().single { it.id == TestData.leoBackNt.id }.heat)
        assertNull(file.verifyHistory())
    }

    @Test fun version6FileIsMigrated() {
        val path = dir.resolve("v6.onemeet")
        Path.of("src/commonMain/sqldelight/databases/6.db").copyTo(path)
        DriverManager.getConnection("jdbc:sqlite:$path").use { c ->
            val st = c.createStatement()
            st.execute("PRAGMA application_id = ${MeetFile.APPLICATION_ID}")
            st.execute("PRAGMA user_version = 6")
            st.execute("INSERT INTO meet (id, name, start_date, end_date, age_up_date, course, lane_count, first_lane) VALUES (1, 'V6 Meet', '2026-01-10', '2026-01-10', '2026-01-10', 'SCM', 6, 1)")
        }
        MeetFile.open(path).use {
            it.repository.saveAll(snapshot.copy(meet = it.repository.meet()!!))
            assertEquals(4, it.repository.entries().single { e -> e.id == TestData.leoBackNt.id }.lane)
        }
    }
}
