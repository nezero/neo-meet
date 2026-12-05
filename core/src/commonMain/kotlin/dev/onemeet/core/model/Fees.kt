package dev.onemeet.core.model

/** Entry fees, in cents (or the currency's smallest unit). All default to no charge. */
data class Fees(
    val perIndividualEntry: Int = 0,
    val perRelayEntry: Int = 0,
    /** Charged once for each athlete with at least one individual entry or relay place. */
    val perAthlete: Int = 0,
    /** Charged once for each team with at least one entry. */
    val perTeam: Int = 0,
    /** Shown before amounts, e.g. "$", "€", "£". */
    val currency: String = "$",
    /** Charged on top for each entry made after the entry deadline. */
    val perLateEntry: Int = 0,
) {
    init {
        require(listOf(perIndividualEntry, perRelayEntry, perAthlete, perTeam, perLateEntry).all { it >= 0 }) { "Fees can't be negative" }
    }

    val isFree: Boolean get() = perIndividualEntry == 0 && perRelayEntry == 0 && perAthlete == 0 && perTeam == 0 && perLateEntry == 0

    /** 1250 → "$12.50". */
    fun format(cents: Int): String = "$currency${cents / 100}.${(cents % 100).toString().padStart(2, '0')}"
}

/** One line of a team's invoice: what, how many, at what price. */
data class InvoiceLine(val description: String, val quantity: Int, val unitPrice: Int) {
    val amount: Int get() = quantity * unitPrice
}

/** What a team owes for its entries. */
data class Invoice(val teamId: TeamId, val lines: List<InvoiceLine>) {
    val total: Int get() = lines.sumOf { it.amount }
}

object Invoices {
    /**
     * A team's invoice under the meet's fees. Every entry counts, including scratches and exhibition
     * swims (fees are usually owed once entered). Lines with nothing to charge are left out.
     */
    fun forTeam(meet: MeetSnapshot, teamId: TeamId): Invoice {
        val fees = meet.meet.fees
        val entries = meet.entries.filter { it.teamId == teamId }
        val individual = entries.count { it.swimmer is Swimmer.Individual }
        val relays = entries.count { it.swimmer is Swimmer.Relay }
        val athletes = (entries.mapNotNull { (it.swimmer as? Swimmer.Individual)?.athleteId } +
            entries.flatMap { (it.swimmer as? Swimmer.Relay)?.swimmers.orEmpty() }).toSet().size
        val lines = listOf(
            InvoiceLine("Individual entries", individual, fees.perIndividualEntry),
            InvoiceLine("Relay entries", relays, fees.perRelayEntry),
            InvoiceLine("Athlete surcharge", athletes, fees.perAthlete),
            InvoiceLine("Team fee", if (entries.isEmpty()) 0 else 1, fees.perTeam),
            InvoiceLine("Late entries", entries.count { it.late }, fees.perLateEntry),
        ).filter { it.quantity > 0 && it.unitPrice > 0 }
        return Invoice(teamId, lines)
    }
}
