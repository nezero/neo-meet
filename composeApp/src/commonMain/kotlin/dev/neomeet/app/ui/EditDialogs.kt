package dev.neomeet.app.ui

import dev.neomeet.app.shown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import dev.neomeet.core.model.SeriesOrder
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.ui.unit.dp
import dev.neomeet.app.BackupSettings
import dev.neomeet.app.edit.AthleteForm
import dev.neomeet.app.edit.BackupSettingsForm
import dev.neomeet.app.edit.EntryForm
import dev.neomeet.app.edit.EventForm
import dev.neomeet.app.edit.EventSeriesForm
import dev.neomeet.app.edit.FormResult
import dev.neomeet.app.edit.GENERAL_FIELD
import dev.neomeet.app.edit.MeetEditor
import dev.neomeet.app.edit.MeetForm
import dev.neomeet.app.edit.SessionForm
import dev.neomeet.app.edit.TeamForm
import dev.neomeet.core.model.Athlete
import dev.neomeet.core.model.Course
import dev.neomeet.core.model.Entry
import dev.neomeet.core.model.Event
import dev.neomeet.core.model.EventGender
import dev.neomeet.core.model.Gender
import dev.neomeet.core.model.Round
import dev.neomeet.core.model.Session
import dev.neomeet.core.model.Stroke
import dev.neomeet.core.model.Team
import dev.neomeet.core.time.AgeCalculator
import dev.neomeet.core.time.SwimTime
import kotlinx.datetime.LocalDate

/** Field errors and the save message of one open dialog. */
private class FormState {
    var errors by mutableStateOf(emptyMap<String, String>())
    var message by mutableStateOf<String?>(null)

    /** Shows the form's problems, or saves the value and calls [onSaved] if the editor accepts it. */
    fun <T> submit(result: FormResult<T>, save: (T) -> String?, onSaved: (T) -> Unit) {
        when (result) {
            is FormResult.Invalid -> {
                errors = result.errors
                message = result.errors[GENERAL_FIELD] ?: "Please correct the highlighted fields"
            }
            is FormResult.Valid -> {
                errors = emptyMap()
                message = save(result.value)
                if (message == null) onSaved(result.value)
            }
        }
    }

    operator fun get(field: String): String? = errors[field]
}

// --- Meet --------------------------------------------------------------------------------------

@Composable
fun MeetDialog(editor: MeetEditor, onClose: () -> Unit) {
    val meet = editor.session.meet
    var form by remember { mutableStateOf(MeetForm.of(meet)) }
    val state = remember { FormState() }
    fun save() = state.submit(form.validate(), editor::saveMeet) { onClose() }

    FormDialog("Meet setup", onClose, ::save, state.message) {
        FormField("Meet name", form.name, { form = form.copy(name = it) }, state[MeetForm.NAME_FIELD], ::save)
        FieldRow { m ->
            DateField("Start date", form.startDate, { form = form.copy(startDate = it) }, state[MeetForm.START_FIELD], ::save, m)
            DateField("End date", form.endDate, { form = form.copy(endDate = it) }, state[MeetForm.END_FIELD], ::save, m, "Same as start")
        }
        ChoiceChips("Meet type", dev.neomeet.core.model.MeetType.entries, form.type, { it.label }, { form = form.withType(it) })
        if (form.type != dev.neomeet.core.model.MeetType.OTHER && form.type != meet.type) {
            Hint("Typical ${form.type.label.lowercase()} rules are filled in below (team scoring, entry limits). Check them against your meet's rules.")
        }
        if (form.masters) Hint("Relay age groups are for the four swimmers' ages added up (72-99, 100-119…); every relay swimmer must be at least ${dev.neomeet.core.model.Event.MASTERS_MIN_AGE}.")
        DateField(
            "Age-up date", form.ageUpDate, { form = form.copy(ageUpDate = it) }, state[MeetForm.AGE_UP_FIELD], ::save,
            hint = if (form.masters) "December 31" else "Same as start date",
        )
        ChoiceChips("Course", Course.entries, form.course, ::courseLabel, { form = form.copy(course = it) })
        if (form.course != meet.course && editor.session.entries.isNotEmpty()) {
            Hint("Existing seed times stay in the course they were swum in (${meet.course.name}) and are converted for seeding.")
        }
        FieldRow { m ->
            FormField("Lanes", form.laneCount, { form = form.copy(laneCount = it) }, state[MeetForm.LANES_FIELD], ::save, m)
        FormField("Lanes not used", form.excludedLanes, { form = form.copy(excludedLanes = it) }, state[MeetForm.EXCLUDED_FIELD], ::save, m, "e.g. 1, 8")
        }
        ChoiceChips("Lane numbering", listOf(1, 0), form.firstLane, { if (it == 1) "Starts at 1" else "Starts at 0" }, { form = form.copy(firstLane = it) })
        ChoiceChips("Team scoring", dev.neomeet.core.scoring.ScoringPreset.entries, form.scoring, { it.label }, { form = form.copy(scoring = it) })
        if (form.scoring.rules != null) {
            ChoiceChips("High-point relays", dev.neomeet.core.scoring.HighPointRelays.entries, form.highPointRelays, { it.label }, { form = form.copy(highPointRelays = it) })
            FormField("High-point age groups", form.highPointAgeGroups, { form = form.copy(highPointAgeGroups = it) }, state[MeetForm.HIGH_POINT_GROUPS_FIELD], ::save,
                hint = "Those of the events, or e.g. 8&U, 9-10, 11-12")
        }
        Text("Entry fees (leave empty for none). Used for team invoices.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FieldRow { m ->
            FormField("Per individual entry", form.feeIndividual, { form = form.copy(feeIndividual = it) }, state[MeetForm.FEE_INDIVIDUAL_FIELD], ::save, m, "0.00")
            FormField("Per relay", form.feeRelay, { form = form.copy(feeRelay = it) }, state[MeetForm.FEE_RELAY_FIELD], ::save, m, "0.00")
        }
        FieldRow { m ->
            FormField("Per athlete", form.feeAthlete, { form = form.copy(feeAthlete = it) }, state[MeetForm.FEE_ATHLETE_FIELD], ::save, m, "0.00")
            FormField("Per team", form.feeTeam, { form = form.copy(feeTeam = it) }, state[MeetForm.FEE_TEAM_FIELD], ::save, m, "0.00")
            FormField("Currency", form.currency, { form = form.copy(currency = it) }, null, ::save, m, "$")
        }
        FieldRow { m ->
            DateField("Entry deadline", form.entryDeadline, { form = form.copy(entryDeadline = it) }, state[MeetForm.DEADLINE_FIELD], ::save, m, "None")
            FormField("Late fee per entry", form.feeLate, { form = form.copy(feeLate = it) }, state[MeetForm.FEE_LATE_FIELD], ::save, m, "0.00")
        }
        Text("Entry limits per athlete (individual events in total, individual events per day, relays, and events in all: individual and relays). Leave empty for no limit.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FieldRow { m ->
            FormField("Individual events", form.maxIndividualEntries, { form = form.copy(maxIndividualEntries = it) }, state[MeetForm.MAX_ENTRIES_FIELD], ::save, m, "No limit")
            FormField("Per day", form.maxEntriesPerDay, { form = form.copy(maxEntriesPerDay = it) }, state[MeetForm.MAX_PER_DAY_FIELD], ::save, m, "No limit")
        }
        FieldRow { m ->
            FormField("Relays", form.maxRelays, { form = form.copy(maxRelays = it) }, state[MeetForm.MAX_RELAYS_FIELD], ::save, m, "No limit")
            FormField("Events in all", form.maxEvents, { form = form.copy(maxEvents = it) }, state[MeetForm.MAX_EVENTS_FIELD], ::save, m, "No limit")
        }
    }
}

fun courseLabel(course: Course): String = when (course) {
    Course.SCY -> "SCY (25 yd)"
    Course.SCM -> "SCM (25 m)"
    Course.LCM -> "LCM (50 m)"
}

// --- Team --------------------------------------------------------------------------------------

/** Adds a team when [team] is `null`, otherwise edits it. */
@Composable
fun TeamDialog(editor: MeetEditor, team: Team?, onClose: () -> Unit) {
    var form by remember { mutableStateOf(team?.let(TeamForm::of) ?: TeamForm()) }
    val state = remember { FormState() }
    fun save() = state.submit(form.validate(team?.id ?: editor.newTeamId(), editor.session.meet.pool), editor::saveTeam) { onClose() }

    FormDialog(if (team == null) "Add team" else "Edit team", onClose, ::save, state.message) {
        FieldRow { m ->
            FormField("Code", form.code, { form = form.copy(code = it) }, state[TeamForm.CODE_FIELD], ::save, m, "e.g. AQ")
            FormField("Region (LSC)", form.lsc, { form = form.copy(lsc = it) }, null, ::save, m, "Optional")
        }
        FormField("Team name", form.name, { form = form.copy(name = it) }, state[TeamForm.NAME_FIELD], ::save)
        FormField("Coach", form.coach, { form = form.copy(coach = it) }, null, ::save, hint = "Optional: who to contact about entries")
        FieldRow { m ->
            FormField("Email", form.email, { form = form.copy(email = it) }, state[TeamForm.EMAIL_FIELD], ::save, m, "Optional")
            FormField("Phone", form.phone, { form = form.copy(phone = it) }, null, ::save, m, "Optional")
        }
        FormField(
            "Dual meet lanes", form.lanes, { form = form.copy(lanes = it) }, state[TeamForm.LANES_FIELD], ::save,
            hint = "Dual meets: seed this team in its own lanes, e.g. 2, 4, 6. Empty: by time",
        )
    }
}

// --- Athlete -----------------------------------------------------------------------------------

/** Adds an athlete when [athlete] is `null`, otherwise edits them. */
@Composable
fun AthleteDialog(editor: MeetEditor, athlete: Athlete?, onClose: () -> Unit) {
    val session = editor.session
    var form by remember { mutableStateOf(athlete?.let(AthleteForm::of) ?: AthleteForm()) }
    val state = remember { FormState() }
    fun save() = state.submit(form.validate(athlete?.id ?: editor.newAthleteId(), session.meet), editor::saveAthlete) { onClose() }

    FormDialog(if (athlete == null) "Add athlete" else "Edit athlete", onClose, ::save, state.message) {
        FieldRow { m ->
            FormField("First name", form.firstName, { form = form.copy(firstName = it) }, state[AthleteForm.FIRST_FIELD], ::save, m)
            FormField("Last name", form.lastName, { form = form.copy(lastName = it) }, state[AthleteForm.LAST_FIELD], ::save, m)
        }
        FieldRow { m ->
            FormField("Preferred name", form.preferredName, { form = form.copy(preferredName = it) }, null, ::save, m, "Optional")
            FormField("Registration ID", form.registrationId, { form = form.copy(registrationId = it) }, null, ::save, m, "Optional")
        }
        ChoiceChips("Gender", Gender.entries, form.gender, { it.code.toString() }, { form = form.copy(gender = it) }, state[AthleteForm.GENDER_FIELD])
        DateField("Birth date", form.birthDate, { form = form.copy(birthDate = it) }, state[AthleteForm.BIRTH_FIELD], ::save)
        dev.neomeet.app.DateSetting.style.parse(form.birthDate)?.takeIf { it <= session.meet.ageUpDate }?.let {
            Hint("Age ${AgeCalculator.ageOn(it, session.meet.ageUpDate)} on the age-up date (${session.meet.ageUpDate.shown()})")
        }
        SearchPicker(
            "Team", session.teams.sortedBy { it.code }, session.teams.firstOrNull { it.id == form.teamId },
            { "${it.code} — ${it.name}" }, { form = form.copy(teamId = it.id) }, state[AthleteForm.TEAM_FIELD],
        )
    }
}

// --- Event -------------------------------------------------------------------------------------

/** Adds an event when [event] is `null`, otherwise edits it. [onSaved] gets the saved event. */
@Composable
fun EventDialog(editor: MeetEditor, event: Event?, onClose: () -> Unit, onSaved: (Event) -> Unit = {}) {
    val course = editor.session.meet.course
    val masters = editor.session.meet.masters
    var form by remember { mutableStateOf(event?.let(EventForm::of) ?: EventForm.next(editor.session.events)) }
    val state = remember { FormState() }
    val id = remember { event?.id ?: editor.newEventId() }
    fun save() = state.submit(form.validate(id, course), editor::saveEvent) { onSaved(it); onClose() }

    FormDialog(if (event == null) "Add event" else "Edit event ${event.number}", onClose, ::save, state.message) {
        FieldRow { m ->
            FormField("Event number", form.number, { form = form.copy(number = it) }, state[EventForm.NUMBER_FIELD], ::save, m)
            FormField("Distance", form.distance, { form = form.copy(distance = it) }, state[EventForm.DISTANCE_FIELD], ::save, m, course.unitLabel + "s")
        }
        ChoiceChips("Type", listOf(false, true), form.isRelay, { if (it) "Relay" else "Individual" }, { form = form.copy(isRelay = it) })
        ChoiceChips("Stroke", Stroke.entries, form.stroke, { it.label(form.isRelay) }, { form = form.copy(stroke = it) })
        ChoiceChips("Gender", EventGender.entries, form.gender, ::eventGenderLabel, { form = form.copy(gender = it) })
        FieldRow { m ->
            FormField("Minimum age", form.minAge, { form = form.copy(minAge = it) }, state[EventForm.MIN_AGE_FIELD], ::save, m, "None")
            FormField("Maximum age", form.maxAge, { form = form.copy(maxAge = it) }, state[EventForm.MAX_AGE_FIELD], ::save, m, "None")
        }
        ChoiceChips("Round", Round.entries, form.round, { it.label }, { form = form.copy(round = it) })
        if (form.round == Round.FINAL) {
            ChoiceChips("Finals", (1..Event.MAX_FINAL_HEATS).toList(), form.finalHeats, Event::finalsLabel, { form = form.copy(finalHeats = it) })
            ChoiceChips("Bonus heat", listOf(false, true), form.bonusHeat, { if (it) "Bonus heat for the next fastest" else "No bonus heat" }, { form = form.copy(bonusHeat = it) })
        }
        if (form.round == Round.TIMED_FINAL || form.round == Round.PRELIM) {
            ChoiceChips("Heat order", listOf(false, true), form.fastestHeatFirst, { if (it) "Fastest heat first" else "Slowest heat first" }, { form = form.copy(fastestHeatFirst = it) })
            ChoiceChips("Exhibition swims", listOf(false, true), form.exhibitionsInSlowHeats, { if (it) "In the slowest heats" else "Seeded by time" }, { form = form.copy(exhibitionsInSlowHeats = it) })
            ChoiceChips("Circle seeding", listOf(null, 0, 1, 2, 3, 4), form.circleHeats, ::circleHeatsLabel, { form = form.copy(circleHeats = it) })
            if (!form.isRelay) {
                FormField("Seed by age group", form.seedAgeGroups, { form = form.copy(seedAgeGroups = it) }, state[EventForm.AGE_GROUPS_FIELD], ::save,
                    hint = "Optional, e.g. 13-14, 15&O: each group gets its own heats")
            }
        }
        if (form.round == Round.TIMED_FINAL) {
            if (form.gender == EventGender.MIXED) {
                val separately = if (form.isRelay) "Women's, men's and mixed relays placed separately" else "Girls and boys placed separately"
                ChoiceChips("Mixed results", listOf(false, true), form.resultsByGender, { if (it) separately else "Placed together" }, { form = form.copy(resultsByGender = it) })
            }
            FormField("Results by age group", form.resultAgeGroups, { form = form.copy(resultAgeGroups = it) }, state[EventForm.RESULT_GROUPS_FIELD], ::save,
                hint = if (!form.isRelay) "Optional, e.g. 9-10, 11-12: each group is placed and scored on its own"
                else if (masters) "Optional, by summed age, e.g. 72-99, 100-119" else "Optional, e.g. 9-10, 11-12: a relay goes by its oldest swimmer")
        }
        FormField("Lanes not used", form.excludedLanes, { form = form.copy(excludedLanes = it) }, state[EventForm.LANES_FIELD], ::save, hint = "None, e.g. 1, 8")
        ChoiceChips("Lanes", listOf(false, true), form.alternateLanes, { if (it) "Every other lane" else "Every lane" }, { form = form.copy(alternateLanes = it) })
        ChoiceChips("Team points", listOf(1, 0, 2), form.pointsFactor, Event::pointsFactorLabel, { form = form.copy(pointsFactor = it) })
        ChoiceChips("Check-in", listOf(false, true), form.checkInRequired, { if (it) "Swimmers must check in to be seeded" else "No check-in" }, { form = form.copy(checkInRequired = it) })
        FormField("Qualifying time", form.qualifyingTime, { form = form.copy(qualifyingTime = it) }, state[EventForm.QUALIFYING_FIELD], ::save, hint = "None")
        if (!form.isRelay) {
            FormField("Slower than", form.cutoffTime, { form = form.copy(cutoffTime = it) }, state[EventForm.CUTOFF_FIELD], ::save,
                hint = "None. Entries at or under this time get a warning")
        }
        (form.validate(id, course) as? FormResult.Valid)?.let { valid ->
            Hint("Shown as: ${valid.value.title(course)}", Modifier.testTag("eventPreview"))
            valid.value.resultGroups.takeIf { it.isNotEmpty() }?.let { groups ->
                Hint("Combined event, placed in: ${groups.joinToString(", ") { it.label }}", Modifier.testTag("resultGroupsPreview"))
            }
        }
    }
}

private fun circleHeatsLabel(heats: Int?) = when (heats) {
    null -> "As chosen when seeding"
    0 -> "Never"
    1 -> "Fastest heat"
    else -> "Fastest $heats heats"
}

private fun eventGenderLabel(gender: EventGender) = when (gender) {
    EventGender.FEMALE -> "Girls / Women"
    EventGender.MALE -> "Boys / Men"
    EventGender.MIXED -> "Mixed"
}

// --- Entry -------------------------------------------------------------------------------------

/** Adds an entry to [event] when [entry] is `null`, otherwise edits it. */
@Composable
fun EntryDialog(editor: MeetEditor, event: Event, entry: Entry?, onClose: () -> Unit) {
    val session = editor.session
    val meetCourse = session.meet.course
    // A new entry after the deadline is late (untick it later to waive the late fee).
    var form by remember { mutableStateOf(entry?.let(EntryForm::of) ?: EntryForm(late = session.meet.isLate(dev.neomeet.app.edit.systemToday()))) }
    val state = remember { FormState() }
    val id = remember { entry?.id ?: editor.newEntryId() }
    fun save() = state.submit(form.validate(id, event, meetCourse) { session.athlete(it)?.teamId }, editor::saveEntry) { onClose() }

    val title = (if (entry == null) "Add entry" else "Edit entry") + " — Event ${event.number}"
    FormDialog(title, onClose, ::save, state.message) {
        Text(event.title(meetCourse), style = MaterialTheme.typography.bodyMedium)
        if (event.isRelay) {
            SearchPicker(
                "Team", session.teams.sortedBy { it.code }, session.teams.firstOrNull { it.id == form.teamId },
                { "${it.code} — ${it.name}" },
                { team ->
                    val letter = if (entry == null) session.nextRelayLetter(event.id, team.id).toString() else form.relayLetter
                    // Swimmers belong to a team: choosing another team starts the list again.
                    form = if (team.id == form.teamId) form else form.copy(teamId = team.id, relayLetter = letter, legs = emptyList(), alternates = emptyList())
                },
                state[EntryForm.TEAM_FIELD],
            )
            FormField("Relay letter", form.relayLetter, { form = form.copy(relayLetter = it) }, state[EntryForm.LETTER_FIELD], ::save)
            form.teamId?.let { teamId -> RelaySwimmers(session, event, entry?.id, teamId, form) { form = it } }
        } else {
            // Ineligible athletes are hidden unless asked for; one already chosen stays visible.
            var showAll by remember { mutableStateOf(false) }
            val chosen = form.athleteId?.let(session::athlete)
            val candidates = session.entryCandidates(event, showAll, entry?.id).let { list -> if (chosen == null || chosen in list) list else listOf(chosen) + list }
            SearchPicker(
                "Athlete", candidates, chosen,
                { session.nameOf(it) }, { form = form.copy(athleteId = it.id) }, state[EntryForm.ATHLETE_FIELD],
                itemDetail = { "${session.team(it.teamId)?.code ?: ""}  ${it.gender.code}  ${session.ageOf(it)}" },
                emptyText = if (showAll) "No matches. Athletes already in this event aren't listed."
                else "No matches. Athletes already in this event, or outside its age group or gender, aren't listed.",
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(showAll, { showAll = it }, Modifier.testTag("showAllAthletes"))
                Text("Show all athletes, including those outside this event's age group or gender")
            }
        }
        FormField("Seed time", form.seedTime, { form = form.copy(seedTime = it) }, state[EntryForm.SEED_FIELD], ::save, hint = "NT")
        ChoiceChips(
            "Seed time course", listOf(meetCourse) + Course.entries.filter { it != meetCourse }, form.seedCourse ?: meetCourse,
            { it.name }, { form = form.copy(seedCourse = it) },
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(form.exhibition, { form = form.copy(exhibition = it) })
            Text("Exhibition (swims, but isn't placed or scored)")
        }
        if (form.late || session.meet.entryDeadline != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(form.late, { form = form.copy(late = it) }, modifier = Modifier.testTag("lateEntry"))
                Text("Late entry (made after the ${session.meet.entryDeadline?.shown() ?: "entry"} deadline)")
            }
        }
        form.athleteId?.takeIf { !event.isRelay }?.let { athleteId ->
            val seed = SwimTime.parseSeed(form.seedTime).getOrNull()
            session.entryWarnings(athleteId, event.id, seed, form.seedCourse, ignoring = entry?.id).forEach {
                Text("Warning: $it", color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("entryWarning"))
            }
        }
    }
}

// --- Backup settings ---------------------------------------------------------------------------

/**
 * Edits the automatic backup settings. [localFolder] is where backups go on this computer (shown for
 * information). [onChooseFolder] asks for a second folder and returns its path, or `null` if cancelled.
 */
@Composable
fun PreferencesDialog(preferences: dev.neomeet.app.AppPreferences, onSave: (dev.neomeet.app.AppPreferences) -> Unit, onClose: () -> Unit) {
    var form by remember { mutableStateOf(preferences) }
    fun save() { onSave(form); onClose() }
    FormDialog("Preferences", onClose, ::save, null) {
        ChoiceChips("Names", dev.neomeet.core.model.NameFormat.entries, form.nameFormat, { it.label }, { form = form.copy(nameFormat = it) })
        Hint("How swimmers' names are shown on screen, heat sheets and results. Lists stay sorted by last name.")
        ChoiceChips("Dates", dev.neomeet.core.time.DateStyle.entries, form.dateStyle, { it.label }, { form = form.copy(dateStyle = it) })
        Hint("How dates are typed and shown. Dates written year first, like 2026-12-31, always work too.")
        ChoiceChips("Colours", dev.neomeet.app.ThemeChoice.entries, form.theme, { it.label }, { form = form.copy(theme = it) })
        Text("New meets", style = MaterialTheme.typography.titleSmall)
        ChoiceChips("Course", dev.neomeet.core.model.Course.entries, form.defaultCourse, { it.name }, { form = form.copy(defaultCourse = it) })
        ChoiceChips("Lanes", listOf(4, 5, 6, 8, 9, 10), form.defaultLanes, { it.toString() }, { form = form.copy(defaultLanes = it) })
        Hint("These apply to this computer, not to the meet file.")
    }
}

@Composable
fun BackupSettingsDialog(
    settings: BackupSettings,
    localFolder: String,
    onChooseFolder: () -> String?,
    onSave: (BackupSettings) -> Unit,
    onClose: () -> Unit,
) {
    var form by remember { mutableStateOf(BackupSettingsForm.of(settings)) }
    val state = remember { FormState() }
    fun save() = state.submit(form.validate(), { onSave(it); null }) { onClose() }

    FormDialog("Backup settings", onClose, ::save, state.message) {
        FieldRow { m ->
            FormField("Minutes between backups", form.interval, { form = form.copy(interval = it) }, state[BackupSettingsForm.INTERVAL_FIELD], ::save, m)
            FormField("Backups kept per meet", form.keep, { form = form.copy(keep = it) }, state[BackupSettingsForm.KEEP_FIELD], ::save, m)
        }
        Hint("A meet is backed up when it's opened and closed, and this often while it's changing. Older backups are deleted.")
        Text("Backups on this computer", style = MaterialTheme.typography.titleSmall)
        Text(localFolder, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("localBackupFolder"))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Second backup folder", style = MaterialTheme.typography.titleSmall)
            Text(
                form.secondFolder ?: "None",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("secondBackupFolder"),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onChooseFolder()?.let { form = form.copy(secondFolder = it) } }, Modifier.testTag("chooseSecondFolder")) {
                    Text(if (form.secondFolder == null) "Choose folder…" else "Change folder…")
                }
                if (form.secondFolder != null) {
                    TextButton(onClick = { form = form.copy(secondFolder = null) }, Modifier.testTag("removeSecondFolder")) { Text("Don't use a second folder") }
                }
            }
            Hint("For example a USB stick or a network drive, so a backup survives if this computer fails. Backups go into a \"${BackupSettings.SECOND_FOLDER_NAME}\" folder inside it.")
        }
    }
}

@Composable
internal fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// --- Relay swimmers ----------------------------------------------------------------------------

/** Leg names: the medley order for medley relays, else "Leg 1"… */
private fun legLabel(event: Event, index: Int): String =
    if (event.stroke == Stroke.MEDLEY) listOf("Backstroke", "Breaststroke", "Butterfly", "Freestyle")[index] else "Leg ${index + 1}"

/** Who swims each leg of a relay, in order, and the alternates. Changes go into [form]; Save stores them. */
@Composable
private fun RelaySwimmers(session: dev.neomeet.app.MeetSession, event: Event, editing: dev.neomeet.core.model.EntryId?, teamId: dev.neomeet.core.model.TeamId, form: EntryForm, onChange: (EntryForm) -> Unit) {
    val named = form.legs + form.alternates
    val candidates = session.relayCandidates(event, teamId, editing).filter { it.id !in named }
    fun name(id: dev.neomeet.core.model.AthleteId) = session.athlete(id)?.let(session::nameOf) ?: id.value

    Text("Swimmers", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, androidx.compose.foundation.shape.RoundedCornerShape(4.dp)).padding(vertical = 4.dp)) {
        (0 until dev.neomeet.core.model.Swimmer.Relay.LEGS).forEach { i ->
            val id = form.legs.getOrNull(i)
            Row(Modifier.fillMaxWidth().padding(start = 12.dp).height(40.dp).testTag("leg ${i + 1}"), verticalAlignment = Alignment.CenterVertically) {
                Text(legLabel(event, i), Modifier.width(110.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (id == null) {
                    Text("Not chosen yet", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    val n = name(id)
                    Text(n, Modifier.weight(1f))
                    IconButton({ onChange(form.withLegMoved(id, -1)) }, enabled = i > 0, modifier = Modifier.testTag("earlier $n")) {
                        Icon(androidx.compose.material.icons.Icons.Filled.KeyboardArrowUp, "Swim $n earlier")
                    }
                    IconButton({ onChange(form.withLegMoved(id, 1)) }, enabled = i < form.legs.lastIndex, modifier = Modifier.testTag("later $n")) {
                        Icon(androidx.compose.material.icons.Icons.Filled.KeyboardArrowDown, "Swim $n later")
                    }
                    TextButton({ onChange(form.withSwimmerSwitched(id)) }, enabled = form.alternates.size < dev.neomeet.core.model.Swimmer.Relay.MAX_ALTERNATES, modifier = Modifier.testTag("switch $n")) { Text("To alternates") }
                    IconButton({ onChange(form.withoutSwimmer(id)) }, modifier = Modifier.testTag("remove $n")) {
                        Icon(androidx.compose.material.icons.Icons.Filled.Close, "Take $n off the relay")
                    }
                }
            }
        }
        form.alternates.forEach { id ->
            val n = name(id)
            Row(Modifier.fillMaxWidth().padding(start = 12.dp).height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Alternate", Modifier.width(110.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(n, Modifier.weight(1f))
                TextButton({ onChange(form.withSwimmerSwitched(id)) }, enabled = form.legs.size < dev.neomeet.core.model.Swimmer.Relay.LEGS, modifier = Modifier.testTag("switch $n")) { Text("Swim a leg") }
                IconButton({ onChange(form.withoutSwimmer(id)) }, modifier = Modifier.testTag("remove $n")) {
                    Icon(androidx.compose.material.icons.Icons.Filled.Close, "Take $n off the relay")
                }
            }
        }
    }
    val full = form.legs.size == dev.neomeet.core.model.Swimmer.Relay.LEGS && form.alternates.size == dev.neomeet.core.model.Swimmer.Relay.MAX_ALTERNATES
    if (!full) {
        SearchPicker(
            "Add a swimmer", candidates, null, { session.nameOf(it) }, { onChange(form.withSwimmer(it.id)) },
            itemDetail = { "${it.gender.code}  ${session.ageOf(it)}" + if (session.fitsRelay(it, event)) "" else "  · outside this event" },
            emptyText = "No more swimmers on this team. Swimmers already on another relay in this event aren't listed.",
            noSelectionText = if (form.legs.size < dev.neomeet.core.model.Swimmer.Relay.LEGS) "Click a swimmer to give them the next leg" else "Click a swimmer to add them as an alternate",
        )
    }
    session.relayWarnings(event, dev.neomeet.core.model.Swimmer.Relay(teamId, 'A', form.legs, form.alternates), editing).forEach {
        Text("Warning: $it", color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("entryWarning"))
    }
}

// --- Several events ----------------------------------------------------------------------------

/** Adds many events at once: every combination of genders, age groups and swims. */
@Composable
fun EventSeriesDialog(editor: MeetEditor, onAdded: (List<Event>) -> Unit = {}, onClose: () -> Unit) {
    val session = editor.session
    val course = session.meet.course
    var form by remember { mutableStateOf(EventSeriesForm.next(session.events)) }
    var sessionChoice by remember { mutableStateOf<Session?>(null) }
    val state = remember { FormState() }
    fun save() = state.submit(form.validate(course, session.events, editor::newEventId), { editor.addEvents(it.created, sessionChoice?.id) }) {
        onAdded(it.created)
        onClose()
    }

    val program = remember(session.meet.type, course) { dev.neomeet.core.model.EventPrograms.of(session.meet.type, course) }

    FormDialog("Add several events", onClose, ::save, state.message, saveLabel = "Add events") {
        if (program.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Typical ${session.meet.type.label.lowercase()} program:", style = MaterialTheme.typography.bodyMedium)
                program.forEach { part ->
                    OutlinedButton(onClick = { form = form.withProgram(part) }, modifier = Modifier.testTag("program ${part.label}")) { Text(part.label) }
                }
            }
        }
        MultiChoiceChips("Genders", EventGender.entries, form.genders, ::eventGenderLabel, { form = form.copy(genders = it) }, state[EventSeriesForm.GENDERS_FIELD])
        FormField("Age groups", form.ageGroups, { form = form.copy(ageGroups = it) }, state[EventSeriesForm.AGES_FIELD], ::save, hint = "e.g. 8&U, 9-10, 11-12, 13&O")
        ChoiceChips("Type", listOf(false, true), form.isRelay, { if (it) "Relay" else "Individual" }, { form = form.copy(isRelay = it) })
        FormField(
            "Swims", form.swims, { form = form.copy(swims = it) }, state[EventSeriesForm.SWIMS_FIELD], ::save,
            hint = if (form.isRelay) "e.g. 200 free, 200 medley" else "e.g. 50 free, 100 back, 100 breast, 100 fly, 200 IM",
        )
        ChoiceChips("Round", Round.entries, form.round, { it.label }, { form = form.copy(round = it) })
        if (form.round == Round.TIMED_FINAL && !form.isRelay) {
            FormField("Results by age group", form.resultAgeGroups, { form = form.copy(resultAgeGroups = it) }, state[EventSeriesForm.RESULT_GROUPS_FIELD], ::save,
                hint = "Optional, e.g. 25-29, 30-34: combined events, each group placed on its own")
        }
        FieldRow { m ->
            FormField("First event number", form.firstNumber, { form = form.copy(firstNumber = it) }, state[EventSeriesForm.FIRST_NUMBER_FIELD], ::save, m)
            Column(m) { ChoiceChips("Numbering", SeriesOrder.entries, form.order, { it.label }, { form = form.copy(order = it) }) }
        }
        if (session.sessions.isNotEmpty()) {
            ChoiceChips("Add to session", listOf<Session?>(null) + session.sessions, sessionChoice, { it?.let { s -> "Session ${s.number}" } ?: "None" }, { sessionChoice = it })
        }
        // Preview of what Save will create.
        (form.validate(course, session.events) { dev.neomeet.core.model.EventId("preview") } as? FormResult.Valid)?.value?.let { out ->
            val first = out.created.first()
            val last = out.created.last()
            val text = if (out.created.size == 1) "Creates 1 event: #${first.number} ${eventLabel(first, course)}" else
                "Creates ${out.created.size} events, #${first.number} ${eventLabel(first, course)} to #${last.number} ${eventLabel(last, course)}"
            val skipped = if (out.skipped.isEmpty()) "" else " ${out.skipped.size} already in the meet are left out."
            Hint("$text.$skipped", Modifier.testTag("seriesPreview"))
        }
    }
}

// --- Seeding several events --------------------------------------------------------------------

/** Seeds the whole meet or one session in one go, leaving swum events (and, unless asked, seeded ones) alone. */
@Composable
fun SeedEventsDialog(editor: MeetEditor, onClose: () -> Unit) {
    val session = editor.session
    var only by remember { mutableStateOf<Session?>(null) }
    var circle by remember { mutableStateOf(false) }
    var reseed by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val inScope = (only?.let { session.schedule.eventsOf(it) } ?: session.events).filter { session.entriesFor(it.id).isNotEmpty() }
    val swum = inScope.filter { session.hasSwum(it.id) }
    val alreadySeeded = inScope.filter { it !in swum && session.isSeeded(it.id) }
    val toSeed = inScope.filter { it !in swum && (reseed || it !in alreadySeeded) }
    fun save() {
        if (toSeed.isEmpty()) {
            message = "There's nothing to seed"
            return
        }
        message = editor.seedEvents(toSeed.map { it.id }, if (circle) dev.neomeet.core.seeding.SeedingMethod.Circle(3) else dev.neomeet.core.seeding.SeedingMethod.Standard)
        if (message == null) onClose()
    }

    FormDialog("Seed events", onClose, ::save, message, saveLabel = "Seed") {
        if (session.sessions.isNotEmpty()) {
            ChoiceChips("Events", listOf<Session?>(null) + session.sessions, only, { it?.let { s -> "Session ${s.number}" } ?: "Whole meet" }, { only = it })
        }
        ChoiceChips("Seeding", listOf(false, true), circle, { if (it) "Circle seed fastest 3 heats" else "Standard" }, { circle = it })
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(reseed, { reseed = it }, Modifier.testTag("reseed"))
            Text("Also reseed events that are already seeded")
        }
        Hint(
            buildList {
                add("Seeds ${toSeed.size} event${if (toSeed.size == 1) "" else "s"}.")
                if (!reseed && alreadySeeded.isNotEmpty()) add("${alreadySeeded.size} already seeded stay as they are.")
                if (swum.isNotEmpty()) add("${swum.size} with results stay as they are.")
            }.joinToString(" "),
            Modifier.testTag("seedSummary"),
        )
    }
}

/** Removes results, seeding or entries from one event, a session or the whole meet. */
@Composable
fun PurgeDialog(editor: MeetEditor, event: Event?, onClose: () -> Unit) {
    val session = editor.session
    // Scopes: the selected event (if any), each session, the whole meet.
    val scopes = listOfNotNull<Pair<String, List<Event>>>(event?.let { "Event ${it.number}" to listOf(it) }) +
        session.sessions.map { "Session ${it.number}" to session.schedule.eventsOf(it) } + ("Whole meet" to session.events)
    var scope by remember { mutableStateOf(scopes.first().first) }
    var what by remember { mutableStateOf(dev.neomeet.app.edit.Purge.RESULTS) }
    var message by remember { mutableStateOf<String?>(null) }
    val events = scopes.firstOrNull { it.first == scope }?.second.orEmpty()
    val plan = dev.neomeet.app.edit.PurgePlan.of(session, events, what)
    fun save() {
        message = editor.purge(events.map { it.id }, what)
        if (message == null) onClose()
    }

    FormDialog("Purge", onClose, ::save, message, saveLabel = "Purge") {
        ChoiceChips("Events", scopes.map { it.first }, scope, { it }, { scope = it })
        ChoiceChips("Remove", dev.neomeet.app.edit.Purge.entries, what, { it.label }, { what = it })
        Hint(
            if (plan.isEmpty) "There's nothing to remove." else plan.summary(what) + " Official events are no longer official. Ctrl+Z undoes it.",
            Modifier.testTag("purgeSummary"),
        )
    }
}

// --- Session -----------------------------------------------------------------------------------

/** Adds a session when [session] is `null`, otherwise edits its details. [onSaved] gets the saved session. */
@Composable
fun SessionDialog(editor: MeetEditor, session: Session?, onClose: () -> Unit, onSaved: (Session) -> Unit = {}) {
    val meet = editor.session.meet
    var form by remember { mutableStateOf(session?.let(SessionForm::of) ?: SessionForm.next(editor.session.sessions, meet)) }
    val state = remember { FormState() }
    val id = remember { session?.id ?: editor.newSessionId() }
    fun save() = state.submit(form.validate(id, meet, session?.eventIds.orEmpty()), editor::saveSession) { onSaved(it); onClose() }

    FormDialog(if (session == null) "Add session" else "Edit session ${session.number}", onClose, ::save, state.message) {
        FieldRow { m ->
            FormField("Session number", form.number, { form = form.copy(number = it) }, state[SessionForm.NUMBER_FIELD], ::save, m)
            DateField("Day", form.day, { form = form.copy(day = it) }, state[SessionForm.DAY_FIELD], ::save, m)
        }
        FormField("Session name", form.name, { form = form.copy(name = it) }, null, ::save, hint = "Optional, e.g. Saturday Morning")
        FieldRow { m ->
            FormField("Warm-up starts", form.warmUpStart, { form = form.copy(warmUpStart = it) }, state[SessionForm.WARM_UP_START_FIELD], ::save, m, "e.g. 07:30")
            FormField("Warm-up ends", form.warmUpEnd, { form = form.copy(warmUpEnd = it) }, state[SessionForm.WARM_UP_END_FIELD], ::save, m, "e.g. 08:45")
            FormField("Session starts", form.startTime, { form = form.copy(startTime = it) }, state[SessionForm.START_FIELD], ::save, m, "e.g. 09:00")
        }
        FormField(
            "Individual events per athlete in this session", form.maxEntries, { form = form.copy(maxEntries = it) },
            state[SessionForm.MAX_ENTRIES_FIELD], ::save, hint = "No limit",
        )
        Hint(
            if (meet.startDate == meet.endDate) "The meet is on ${meet.startDate.shown()}. Times are optional; type 24-hour (17:45) or AM/PM (5:45 PM)."
            else "The meet runs from ${meet.startDate.shown()} to ${meet.endDate.shown()}. Times are optional; type 24-hour (17:45) or AM/PM (5:45 PM).",
        )
    }
}

/**
 * Picks events to add to the end of [target]. Lists unscheduled events; events in other sessions can be
 * shown too, and move here when added.
 */
@Composable
fun AddEventsDialog(editor: MeetEditor, target: Session, onClose: () -> Unit) {
    val session = editor.session
    val schedule = session.schedule
    var showScheduled by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(emptyList<dev.neomeet.core.model.EventId>()) }
    var message by remember { mutableStateOf<String?>(null) }
    val choices = session.events
        .filter { it.id !in target.eventIds && (showScheduled || schedule.sessionOf(it.id) == null) }
        .sortedWith(compareBy({ it.number }, { it.round }))
    fun save() {
        if (picked.isEmpty()) {
            message = "Tick the events to add"
            return
        }
        // Added in event-number order, after the session's current events.
        val ordered = session.events.sortedWith(compareBy({ it.number }, { it.round })).map { it.id }.filter { it in picked }
        message = editor.addEventsToSession(target.id, ordered)
        if (message == null) onClose()
    }

    FormDialog("Add events to session ${target.number}", onClose, ::save, message, saveLabel = if (picked.isEmpty()) "Add" else "Add ${picked.size}") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(showScheduled, { showScheduled = it }, Modifier.testTag("showScheduled"))
            Text("Also show events that are in another session (they move to this one)")
        }
        val shape = androidx.compose.foundation.shape.RoundedCornerShape(4.dp)
        androidx.compose.foundation.lazy.LazyColumn(
            Modifier.fillMaxWidth().height(320.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
        ) {
            items(choices.size, key = { choices[it].id.value }) { i ->
                val event = choices[i]
                val checked = event.id in picked
                val elsewhere = schedule.sessionOf(event.id)
                Row(
                    Modifier.fillMaxWidth().clickable { picked = if (checked) picked - event.id else picked + event.id }.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked, { picked = if (it) picked + event.id else picked - event.id }, Modifier.testTag("pick ${eventTag(event)}"))
                    Text("#${event.number}", Modifier.width(44.dp))
                    Text(eventLabel(event, session.meet.course), Modifier.weight(1f))
                    elsewhere?.let { Text("In session ${it.number}", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            if (choices.isEmpty()) {
                item {
                    Text(
                        if (showScheduled) "Every event is already in this session." else "Every event is already in a session.",
                        Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** An event's title, with its round unless it's a timed final. */
fun eventLabel(event: Event, course: Course): String =
    event.title(course) + if (event.round == Round.TIMED_FINAL) "" else " · ${event.round.label}"

/** Test tag part for an event: its number, plus the round when it isn't a timed final ("4 PRELIM"). */
fun eventTag(event: Event): String = if (event.round == Round.TIMED_FINAL) "${event.number}" else "${event.number} ${event.round.name}"
