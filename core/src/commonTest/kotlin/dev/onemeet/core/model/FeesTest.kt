package dev.onemeet.core.model

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class FeesTest {
    private val aq = TeamId("AQ")
    private fun a(id: String) = Athlete(AthleteId(id), "A", id, Gender.FEMALE, LocalDate(2014, 1, 1), aq)
    private val e1 = EventId("e1")

    @Test fun invoiceLines() {
        val fees = Fees(perIndividualEntry = 650, perRelayEntry = 1200, perAthlete = 300, perTeam = 5000, currency = "€")
        val meet = MeetSnapshot(
            Meet("M", LocalDate(2026, 12, 12), course = Course.SCY, pool = PoolConfig(8), fees = fees),
            listOf(Team(aq, "AQ", "Aqua"), Team(TeamId("BS"), "BS", "Sharks")), listOf(a("1"), a("2"), a("3")), emptyList(),
            listOf(
                Entry(EntryId("x1"), e1, Swimmer.Individual(AthleteId("1"), aq)),
                Entry(EntryId("x2"), EventId("e2"), Swimmer.Individual(AthleteId("1"), aq)),
                Entry(EntryId("x3"), e1, Swimmer.Individual(AthleteId("2"), aq)),
                Entry(EntryId("r"), EventId("e3"), Swimmer.Relay(aq, 'A', listOf(AthleteId("1"), AthleteId("3")))),
            ),
        )
        val invoice = Invoices.forTeam(meet, aq)
        assertEquals(
            listOf(InvoiceLine("Individual entries", 3, 650), InvoiceLine("Relay entries", 1, 1200), InvoiceLine("Athlete surcharge", 3, 300), InvoiceLine("Team fee", 1, 5000)),
            invoice.lines,
        )
        assertEquals(3 * 650 + 1200 + 900 + 5000, invoice.total)
        assertEquals("€90.50", fees.format(invoice.total))
        assertEquals(emptyList(), Invoices.forTeam(meet, TeamId("BS")).lines, "no entries: nothing owed")
        assertEquals("$0.05", Fees().format(5))
        assertFailsWith<IllegalArgumentException> { Fees(perTeam = -1) }
    }
}
