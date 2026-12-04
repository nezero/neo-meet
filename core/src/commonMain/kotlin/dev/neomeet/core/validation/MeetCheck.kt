package dev.neomeet.core.validation

import dev.neomeet.core.model.Athlete
import dev.neomeet.core.model.AthleteId
import dev.neomeet.core.model.Event
import dev.neomeet.core.model.MeetSnapshot
import dev.neomeet.core.model.Swimmer
import dev.neomeet.core.time.AgeCalculator

/** Something worth looking at in a meet, found by [MeetCheck]. */
sealed interface MeetProblem {
    val message: String

    /** [message], with dates written by [date] (the app's date style). */
    fun describe(date: (kotlinx.datetime.LocalDate) -> String): String = message

    /** Two athletes that look like the same person (same name; [sameBirthDate] makes it very likely). */
    data class PossibleDuplicate(val first: Athlete, val second: Athlete, val sameBirthDate: Boolean) : MeetProblem {
        override val message = describe { it.toString() }

        override fun describe(date: (kotlinx.datetime.LocalDate) -> String) = "${first.lastName}, ${first.firstName} appears twice" +
            if (sameBirthDate) " (same birth date)" else " (born ${date(first.birthDate)} and ${date(second.birthDate)})"
    }

    data class LaneClash(val event: Event, val heat: Int, val lane: Int, val count: Int) : MeetProblem {
        override val message = "Event ${event.number}: $count swimmers in heat $heat lane $lane"
    }

    data class LaneNotInPool(val event: Event, val heat: Int, val lane: Int) : MeetProblem {
        override val message = "Event ${event.number}: heat $heat uses lane $lane, which the pool no longer uses. Reseed or move the swimmer."
    }

    data class NotEligible(val event: Event, val athlete: Athlete, val reason: String) : MeetProblem {
        override val message = "Event ${event.number}: ${athlete.lastName}, ${athlete.firstName} $reason"
    }

    data class MixedRelay(val event: Event, val relay: String, val problem: String) : MeetProblem {
        override val message = "Event ${event.number}: $relay: $problem"
    }

    data class RelayAge(val event: Event, val relay: String, val problem: String) : MeetProblem {
        override val message = "Event ${event.number}: $relay: $problem"
    }

    data class OverEntryLimit(val athlete: Athlete, val count: Int, val limit: Int) : MeetProblem {
        override val message = "${athlete.lastName}, ${athlete.firstName} has $count individual events (the limit is $limit)"
    }

    data class OverTotalLimit(val athlete: Athlete, val count: Int, val limit: Int) : MeetProblem {
        override val message = "${athlete.lastName}, ${athlete.firstName} swims $count events, individual and relay (the limit is $limit)"
    }

    data class NoEntries(val event: Event) : MeetProblem {
        override val message = "Event ${event.number} has no entries"
    }

    data class NotInSession(val event: Event) : MeetProblem {
        override val message = "Event ${event.number} isn't in a session"
    }

    data class SessionOutsideMeet(val sessionTitle: String, val day: kotlinx.datetime.LocalDate) : MeetProblem {
        override val message = describe { it.toString() }

        override fun describe(date: (kotlinx.datetime.LocalDate) -> String) = "$sessionTitle is on ${date(day)}, outside the meet dates"
    }
}

/** Looks through a whole meet for mistakes and loose ends. Pure: it only reads the snapshot. */
object MeetCheck {
    fun check(meet: MeetSnapshot): List<MeetProblem> = buildList {
        // Possible duplicates: same first and last name (ignoring case and spaces).
        meet.athletes.groupBy { "${it.lastName.trim().lowercase()}|${it.firstName.trim().lowercase()}" }.values
            .filter { it.size > 1 }
            .forEach { same -> same.zipWithNext().forEach { (a, b) -> add(MeetProblem.PossibleDuplicate(a, b, a.birthDate == b.birthDate)) } }

        val lanes = meet.meet.pool.usableLanes.toSet()
        val eventsById = meet.events.associateBy { it.id }
        meet.entries.filter { it.isSeeded }.groupBy { Triple(it.eventId, it.heat!!, it.lane!!) }.forEach { (key, entries) ->
            val event = eventsById[key.first] ?: return@forEach
            if (entries.size > 1) add(MeetProblem.LaneClash(event, key.second, key.third, entries.size))
            if (key.third !in lanes) add(MeetProblem.LaneNotInPool(event, key.second, key.third))
        }

        val athletes = meet.athletes.associateBy { it.id }
        meet.entries.forEach { entry ->
            val event = eventsById[entry.eventId] ?: return@forEach
            val ids: List<AthleteId> = when (val s = entry.swimmer) {
                is Swimmer.Individual -> listOf(s.athleteId)
                is Swimmer.Relay -> s.legs
            }
            ids.mapNotNull(athletes::get).forEach { a ->
                val age = AgeCalculator.ageOn(a.birthDate, meet.meet.ageUpDate)
                when {
                    !event.gender.accepts(a.gender) -> add(MeetProblem.NotEligible(event, a, "doesn't match the event's gender"))
                    !event.ageFits(age, meet.meet.masters) ->
                        add(MeetProblem.NotEligible(event, a, if (meet.meet.masters && event.isRelay) "is $age, under the Masters minimum of ${Event.MASTERS_MIN_AGE}" else "is $age, outside ${event.ageGroup.label}"))
                }
            }
        }

        meet.entries.forEach { entry ->
            val event = eventsById[entry.eventId] ?: return@forEach
            val relay = entry.swimmer as? Swimmer.Relay ?: return@forEach
            val genders = relay.legs.mapNotNull { athletes[it]?.gender }
            val name = "${meet.teams.firstOrNull { it.id == relay.teamId }?.code ?: relay.teamId.value} '${relay.letter}'"
            event.mixedRelayProblem(genders)?.let { add(MeetProblem.MixedRelay(event, name, it)) }
            if (meet.meet.masters) {
                val ages = relay.legs.mapNotNull { athletes[it] }.map { AgeCalculator.ageOn(it.birthDate, meet.meet.ageUpDate) }
                event.summedAgeProblem(ages)?.let { add(MeetProblem.RelayAge(event, name, it.replaceFirstChar { c -> c.uppercase() })) }
            }
        }

        meet.meet.maxIndividualEntriesPerAthlete?.let { limit ->
            meet.entries.mapNotNull { (it.swimmer as? Swimmer.Individual)?.athleteId }.groupingBy { it }.eachCount()
                .filter { it.value > limit }
                .forEach { (id, count) -> athletes[id]?.let { add(MeetProblem.OverEntryLimit(it, count, limit)) } }
        }

        meet.meet.maxEventsPerAthlete?.let { limit ->
            val swims = meet.entries.flatMap { e ->
                val event = eventsById[e.eventId] ?: return@flatMap emptyList()
                when (val s = e.swimmer) {
                    is Swimmer.Individual -> listOf(s.athleteId to event)
                    is Swimmer.Relay -> s.legs.map { it to event }
                }
            }.groupBy({ it.first }, { it.second })
            swims.forEach { (id, events) ->
                val count = Limits.eventsInAll(events)
                if (count > limit) athletes[id]?.let { add(MeetProblem.OverTotalLimit(it, count, limit)) }
            }
        }

        val entered = meet.entries.map { it.eventId }.toSet()
        meet.events.sortedBy { it.number }.filter { it.id !in entered }.forEach { add(MeetProblem.NoEntries(it)) }
        if (meet.sessions.isNotEmpty()) {
            val scheduled = meet.sessions.flatMap { it.eventIds }.toSet()
            meet.events.sortedBy { it.number }.filter { it.id !in scheduled }.forEach { add(MeetProblem.NotInSession(it)) }
        }
        meet.sessions.filter { it.day < meet.meet.startDate || it.day > meet.meet.endDate }
            .forEach { add(MeetProblem.SessionOutsideMeet(it.title, it.day)) }
    }
}
