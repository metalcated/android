package dev.metalcated.mirador.features.calendar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.SearchField
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.util.Locale

// A day, a time and a time zone, each picked in a dialog of its own.

/** A day or a time on a row of the editor, tapped to pick another. */
@Composable
internal fun PickButton(text: String, label: String, isWrong: Boolean = false, onClick: () -> Unit) {
    val colors = MiradorTheme.colors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = colors.surfaceHover,
        contentColor = colors.textPrimary,
        modifier = Modifier.semantics { contentDescription = "$label, $text" },
    ) {
        Text(
            text,
            style = MiradorTextStyle.Subhead.style, color = if (isWrong) colors.accentRose else colors.textPrimary, maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun RowScope.DialogButton(title: String, onClick: () -> Unit) =
    TextButton(onClick) { Text(title, style = MiradorTextStyle.BodyMedium.style, color = MiradorTheme.colors.accent) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DayDialog(day: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val colors = MiradorTheme.colors
    val picker = rememberDatePickerState(initialSelectedDateMillis = day.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
    val look = DatePickerDefaults.colors(
        containerColor = colors.surfaceRaised,
        weekdayContentColor = colors.textTertiary,
        navigationContentColor = colors.textPrimary,
        yearContentColor = colors.textPrimary,
        currentYearContentColor = colors.accent,
        selectedYearContainerColor = colors.accent,
        selectedYearContentColor = colors.onAccent,
        dayContentColor = colors.textPrimary,
        selectedDayContainerColor = colors.accent,
        selectedDayContentColor = colors.onAccent,
        todayContentColor = colors.accent,
        todayDateBorderColor = colors.accent,
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        colors = look,
        dismissButton = { Row { DialogButton(stringResource(R.string.cancel), onDismiss) } },
        confirmButton = {
            Row {
                DialogButton(stringResource(R.string.ok)) {
                    picker.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                    onDismiss()
                }
            }
        },
    ) {
        DatePicker(picker, title = null, headline = null, showModeToggle = false, colors = look, modifier = Modifier.verticalScroll(rememberScrollState()))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeDialog(time: LocalTime, clock: CalendarClock, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val colors = MiradorTheme.colors
    val picker = rememberTimePickerState(time.hour, time.minute, clock.is24Hour)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceRaised,
        text = {
            Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
                TimePicker(
                    picker,
                    colors = TimePickerDefaults.colors(
                        clockDialColor = colors.surfaceHover,
                        clockDialSelectedContentColor = colors.onAccent,
                        clockDialUnselectedContentColor = colors.textPrimary,
                        selectorColor = colors.accent,
                        containerColor = colors.surfaceRaised,
                        periodSelectorBorderColor = colors.borderStrong,
                        periodSelectorSelectedContainerColor = colors.surfaceSelected,
                        periodSelectorSelectedContentColor = colors.accent,
                        periodSelectorUnselectedContentColor = colors.textSecondary,
                        timeSelectorSelectedContainerColor = colors.surfaceSelected,
                        timeSelectorSelectedContentColor = colors.accent,
                        timeSelectorUnselectedContainerColor = colors.surfaceHover,
                        timeSelectorUnselectedContentColor = colors.textPrimary,
                    ),
                )
            }
        },
        dismissButton = { Row { DialogButton(stringResource(R.string.cancel), onDismiss) } },
        confirmButton = {
            Row {
                DialogButton(stringResource(R.string.ok)) {
                    onPick(LocalTime.of(picker.hour, picker.minute))
                    onDismiss()
                }
            }
        },
    )
}

/** What a time zone is called: its city, and its name in the phone's language. */
internal fun zoneCity(id: String): String = id.substringAfterLast('/').replace('_', ' ')

private fun zoneName(id: String, locale: Locale): String = runCatching { ZoneId.of(id).getDisplayName(TextStyle.FULL, locale) }.getOrDefault(id)

private class Zone(val id: String, locale: Locale) {
    val city = zoneCity(id)
    val name = zoneName(id, locale)
    fun has(words: List<String>) = words.all { it in id.lowercase() || it in city.lowercase() || it in name.lowercase() }
}

/** The clock an event is on: this phone's first, then any found by its city or name; null for the local time wherever one is. */
@Composable
internal fun ZoneDialog(zone: String?, clock: CalendarClock, onPick: (String?) -> Unit, onDismiss: () -> Unit) {
    val colors = MiradorTheme.colors
    var query by remember { mutableStateOf("") }
    val here = remember { ZoneId.systemDefault().id }
    val zones = remember(clock.locale) {
        // "Etc/GMT+3" and old names such as "US/Eastern" are left out: every one has its city.
        ZoneId.getAvailableZoneIds().filter { it.substringBefore('/', "") in CONTINENTS }.sorted().map { Zone(it, clock.locale) }
    }
    val words = query.trim().lowercase().split(' ').filter { it.isNotEmpty() }
    val near = listOfNotNull(here, zone.takeIf { it != here }).map { Zone(it, clock.locale) }
    val shown = if (words.isEmpty()) near else zones.filter { it.has(words) }.take(60)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceRaised,
        title = { Text(stringResource(R.string.calendar_zone), style = MiradorTextStyle.Headline.style, color = colors.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SearchField(query, { query = it }, stringResource(R.string.calendar_zone_find), stringResource(R.string.search_clear))
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(shown, key = { it.id }) { ZoneRow(it.city, it.name, it.id == zone) { onPick(it.id); onDismiss() } }
                    if (words.isEmpty()) {
                        item(key = "anywhere") {
                            ZoneRow(stringResource(R.string.calendar_zone_floating), null, zone == null) { onPick(null); onDismiss() }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { Row { DialogButton(stringResource(R.string.cancel), onDismiss) } },
    )
}

private val CONTINENTS = setOf("Africa", "America", "Antarctica", "Asia", "Atlantic", "Australia", "Europe", "Indian", "Pacific")

@Composable
private fun ZoneRow(title: String, detail: String?, isPicked: Boolean, onClick: () -> Unit) {
    val colors = MiradorTheme.colors
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).rowHeight().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MiradorTextStyle.Body.style, color = colors.textPrimary)
            if (detail != null) Text(detail, style = MiradorTextStyle.Footnote.style, color = colors.textTertiary)
        }
        if (isPicked) Icon(MiradorIcon.Check, tint = colors.accent)
    }
}
