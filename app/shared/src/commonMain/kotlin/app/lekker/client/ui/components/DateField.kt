package app.lekker.client.ui.components

import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.lekker.client.domain.shortDate
import app.lekker.client.domain.today
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_calendar
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime

/** A form field that opens a calendar. Nothing after [latest] can be picked. */
@Composable
fun DateField(label: String, day: LocalDate, onPick: (LocalDate) -> Unit, modifier: Modifier = Modifier, latest: LocalDate? = null) {
    var open by remember { mutableStateOf(false) }
    val year = if (day.year == today().year) "" else " ${day.year}"
    TapField(label, shortDate(day) + year, Res.drawable.ic_calendar, { open = true }, modifier)
    if (open) DateDialog(day, onPick, { open = false }, latest)
}

// The calendar counts in UTC whatever the phone's time zone.
private fun LocalDate.toMillis() = atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateDialog(day: LocalDate, onPick: (LocalDate) -> Unit, onClose: () -> Unit, latest: LocalDate? = null) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = day.toMillis(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = latest == null || utcTimeMillis <= latest.toMillis()
        },
    )
    DatePickerDialog(
        onClose,
        confirmButton = {
            LinkButton("OK", {
                state.selectedDateMillis?.let { onPick(Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.UTC).date) }
                onClose()
            })
        },
        dismissButton = { LinkButton("Cancel", onClose) },
    ) {
        DatePicker(state)
    }
}
