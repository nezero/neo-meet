package dev.neomeet.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.neomeet.app.edit.FormResult
import dev.neomeet.app.edit.NextMeetForm
import dev.neomeet.core.model.Meet
import kotlinx.datetime.LocalDate

/**
 * File → New Meet from This One: the new meet's name and start date. [onCreate] gets them (and picks
 * the file); the dialog closes when it returns `null`, else shows its message.
 */
@Composable
fun NextMeetDialog(meet: Meet, onCreate: (String, LocalDate) -> String?, onClose: () -> Unit) {
    var form by remember { mutableStateOf(NextMeetForm.after(meet)) }
    var errors by remember { mutableStateOf(emptyMap<String, String>()) }
    var message by remember { mutableStateOf<String?>(null) }
    fun save() {
        when (val r = form.validate()) {
            is FormResult.Invalid -> { errors = r.errors; message = "Please correct the highlighted fields" }
            is FormResult.Valid -> { message = onCreate(r.value.first, r.value.second); if (message == null) onClose() }
        }
    }
    FormDialog("New meet from ${meet.name}", onClose, ::save, message, saveLabel = "Choose file…") {
        Hint("The new meet gets this meet's settings, events, sessions, records and time standards, with the dates moved. Teams, athletes, entries and results aren't copied.")
        FormField("Meet name", form.name, { form = form.copy(name = it) }, errors[NextMeetForm.NAME_FIELD], ::save)
        FormField("Start date", form.startDate, { form = form.copy(startDate = it) }, errors[NextMeetForm.START_FIELD], ::save, hint = "YYYY-MM-DD")
    }
}
