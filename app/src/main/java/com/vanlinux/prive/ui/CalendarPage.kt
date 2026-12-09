@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.vanlinux.prive.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vanlinux.prive.data.*
import com.vanlinux.prive.domain.*
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle

@Composable
fun CalendarPage(journal: Journal, session: JournalSession, wide: Boolean) {
    var selectMonth by remember { mutableStateOf(false) }
    var selectPerson by remember { mutableStateOf(false) }
    var daySheet by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val month = session.calendarMonth
    val day = session.calendarDay
    val selection = session.calendarPerson
    val person = journal.personById[selection]
    val shown = remember(journal, person) {
        if (person == null) journal.entriesByDate
        else journal.entriesByPerson[person.id].orEmpty().groupBy { it.encounter.date }
    }
    val periods = remember(journal, person) {
        if (person?.tracking == true) journal.periods.filter { it.personId == person.id } else emptyList()
    }
    val tracked = person?.tracking == true && journal.options.menstrualLayers
    val prediction = remember(journal, periods, person, tracked, today) {
        if (tracked) cycleReport(periods, journal.tracking.find { it.personId == person?.id }, today).prediction else null
    }
    fun openDay(date: LocalDate) {
        session.calendarDay = date
        if (YearMonth.from(date) != month) session.calendarMonth = YearMonth.from(date)
        val onDate = shown[date.toString()].orEmpty()
        if (date <= today && date.year in MIN_YEAR..MAX_YEAR && onDate.isEmpty()) {
            daySheet = false
            session.startDraft(date, person?.id?.takeUnless { person.archived })
        } else if (!wide) daySheet = true
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextButton({ selectPerson = true }) { Text(person?.alias ?: "Todas las personas") }
            OutlinedButton({
                session.calendarMonth = YearMonth.from(today)
                session.calendarDay = today
            }) { Text("Hoy") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val monthName = month.month.getDisplayName(TextStyle.FULL, MX).replaceFirstChar { it.titlecase(MX) }
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { selectMonth = true }.padding(vertical = 6.dp)) {
                        Text(monthName, style = MaterialTheme.typography.headlineLarge)
                        Text(month.year.toString(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton({
                        if (month > YearMonth.of(MIN_YEAR, 1)) session.calendarMonth = month.minusMonths(1)
                    }, enabled = month > YearMonth.of(MIN_YEAR, 1)) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Mes anterior") }
                    IconButton({
                        if (month < YearMonth.of(MAX_YEAR, 12)) session.calendarMonth = month.plusMonths(1)
                    }, enabled = month < YearMonth.of(MAX_YEAR, 12)) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Mes siguiente") }
                }
                MonthGrid(
                    month, today, day, journal, shown, if (tracked) periods else emptyList(), prediction,
                    wide, ::openDay
                )
                if (journal.options.calendarLegend) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("● Encuentro", style = MaterialTheme.typography.labelMedium)
                        if (tracked) {
                            Text("▲ Menstruación", style = MaterialTheme.typography.labelMedium)
                            Text("▪ Otro sangrado", style = MaterialTheme.typography.labelMedium)
                            Text("◇ Ventana orientativa", style = MaterialTheme.typography.labelMedium)
                            Text("△ Próxima menstruación estimada", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                if (person?.tracking == true) {
                    FilterChip(tracked, {
                        session.options { it.copy(menstrualLayers = !it.menstrualLayers) }
                    }, label = { Text("Capas del ciclo") })
                }
            }
            if (wide) Panel(Modifier.widthIn(min = 218.dp, max = 310.dp).weight(.55f, fill = true)) {
                DayContent(day, today, shown[day.toString()].orEmpty(), journal, session, person) { daySheet = false }
            }
        }
        if (!wide) {
            val dayEntries = shown[day.toString()].orEmpty()
            if (YearMonth.from(day) == month) Panel(Modifier.fillMaxWidth()) {
                DayContent(day, today, dayEntries, journal, session, person, showRows = false) { daySheet = dayEntries.isNotEmpty() }
            }
        }
    }

    if (daySheet) {
        ModalBottomSheet(onDismissRequest = { daySheet = false }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DayContent(day, today, shown[day.toString()].orEmpty(), journal, session, person,
                    close = { daySheet = false })
            }
        }
    }
    if (selectPerson) {
        SearchPicker("Personas del calendario", journal.people,
            label = { it.alias + if (it.archived) " (archivada)" else "" },
            onDismiss = { selectPerson = false },
            emptyAction = "Todas las personas" to { session.calendarPerson = null; selectPerson = false }
        ) { session.calendarPerson = it.id }
    }
    if (selectMonth) MonthJump(month, { selectMonth = false }) {
        session.calendarMonth = it
        session.calendarDay = if (it == YearMonth.from(today)) today else it.atDay(1)
        selectMonth = false
    }
}

@Composable
private fun DayContent(
    date: LocalDate, today: LocalDate, entries: List<Entry>, journal: Journal, session: JournalSession,
    person: Person?, showRows: Boolean = true, close: () -> Unit
) {
    Text(date.longLabel(), style = MaterialTheme.typography.titleMedium)
    val selected = person?.id?.takeUnless { person.archived }
    if (entries.isEmpty()) EmptyState("Sin encuentros registrados.")
    else if (!showRows) {
        TextButton(close) { Text(if (entries.size == 1) "Ver 1 encuentro" else "Ver ${entries.size} encuentros") }
    } else for (entry in entries) {
        EntryRow(entry, journal, session, showPhoto = journal.options.calendarPhotos,
            showName = journal.options.calendarNames) {
            close()
            session.entryId = entry.encounter.id
        }
    }
    if (date <= today && date.year in MIN_YEAR..MAX_YEAR) {
        Button(onClick = {
            session.startDraft(date, selected)
            if (showRows) close()
        }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Nuevo encuentro") }
    } else Text("Fecha futura", color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun MonthGrid(
    month: YearMonth, today: LocalDate, selected: LocalDate, journal: Journal,
    entriesByDate: Map<String, List<Entry>>, periods: List<Period>, prediction: CyclePrediction?,
    wide: Boolean, tap: (LocalDate) -> Unit
) {
    val days = remember(month, journal.options.mondayFirst) { monthGrid(month, journal.options.mondayFirst) }
    val week = days.take(7)
    Panel(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            for (day in week) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(day.dayOfWeek.getDisplayName(TextStyle.SHORT, MX).take(3).replaceFirstChar { it.titlecase(MX) },
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        for (row in days.chunked(7)) Row(Modifier.fillMaxWidth()) {
            for (date in row) {
                val entries = entriesByDate[date.toString()].orEmpty()
                val colors = entries.flatMap { it.people }.mapNotNull { journal.personById[it]?.color }.distinct().take(3)
                val recorded = periods.any { it.kind == Bleeding.MENSTRUAL && bleedingOn(it, date) }
                val other = periods.any { it.kind == Bleeding.OTHER && bleedingOn(it, date) }
                val fertile = prediction?.fertileRange?.contains(date) == true
                val expected = prediction?.periodRange?.contains(date) == true
                val shape = RoundedCornerShape(12.dp)
                val active = YearMonth.from(date) == month
                val scheme = MaterialTheme.colorScheme
                val description = buildList {
                    add(date.longLabel())
                    if (date == today) add("hoy")
                    if (!active) add("otro mes")
                    if (entries.isNotEmpty()) add("${entries.size} encuentros")
                    if (recorded) add("menstruación registrada")
                    if (other) add("otro sangrado registrado")
                    if (fertile) add("ventana fértil orientativa")
                    if (expected) add("menstruación estimada")
                }.joinToString(", ")
                Column(Modifier.weight(1f).heightIn(min = if (wide) 62.dp else 48.dp)
                    .padding(1.dp).clip(shape)
                    .then(if (date == selected) Modifier.background(scheme.primaryContainer) else Modifier)
                    .then(if (date == today) Modifier.border(1.dp, scheme.primary, shape) else Modifier)
                    .semantics(mergeDescendants = true) { contentDescription = description }
                    .clickable { tap(date) }.padding(vertical = 3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.labelLarge,
                        color = when {
                            date == selected -> scheme.onPrimaryContainer
                            active -> scheme.onSurface
                            else -> scheme.onSurfaceVariant
                        })
                    if (entries.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            for (color in colors.ifEmpty { listOf(0) }) {
                                Box(Modifier.size(4.dp).clip(CircleShape).background(profileColor(color)))
                            }
                            if (entries.size > 1) Text(entries.size.toString(), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    val markers = (if (recorded) "▲" else "") + (if (other) "▪" else "") +
                        (if (fertile) "◇" else "") + (if (expected) "△" else "")
                    if (markers.isNotEmpty()) Text(markers, style = MaterialTheme.typography.labelSmall,
                        color = if (date == selected) scheme.onPrimaryContainer else scheme.primary)
                }
            }
        }
    }
}

@Composable
private fun MonthJump(current: YearMonth, onDismiss: () -> Unit, choose: (YearMonth) -> Unit) {
    var year by remember { mutableStateOf(current.year.toString()) }
    var month by remember { mutableStateOf(current.month) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Ir a un mes") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Choice("Mes", month, Month.entries, { it.getDisplayName(TextStyle.FULL, MX) }) { month = it }
            OutlinedTextField(year, { year = it.filter(Char::isDigit).take(4) }, label = { Text("Año") },
                singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number))
        }
    }, confirmButton = {
        val numeric = year.toIntOrNull()
        TextButton({ if (numeric != null) choose(YearMonth.of(numeric, month)) },
            enabled = numeric != null && numeric in MIN_YEAR..MAX_YEAR) { Text("Ir") }
    }, dismissButton = { TextButton(onDismiss) { Text("Cancelar") } })
}
