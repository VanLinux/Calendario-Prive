@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.vanlinux.prive.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.vanlinux.prive.data.*
import com.vanlinux.prive.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.*
import java.time.format.TextStyle

private enum class StatPicker { PERSON, PLACE, ACTIVITY }

@Composable
fun StatsPage(journal: Journal, session: JournalSession) {
    val filters = session.filters
    val stats by produceState<Statistics?>(initialValue = null, journal, filters) {
        value = null
        value = withContext(Dispatchers.Default) { statistics(journal, filters) }
    }
    var history by remember { mutableStateOf(false) }
    var showFilters by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf<StatPicker?>(null) }

    fun apply(updated: Filters) { session.filters = updated }
    fun showHistory(updated: Filters) { apply(updated); history = true }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageTitle("Estadísticas") }
        item {
            Panel(Modifier.fillMaxWidth()) {
                Choice("Periodo", filters.span, Span.entries, Span::label, Modifier.fillMaxWidth()) {
                    apply(filters.copy(span = it))
                }
                if (filters.span !in listOf(Span.ALL, Span.CUSTOM)) {
                    DateField("Fecha de referencia", filters.reference) { apply(filters.copy(reference = it)) }
                }
                if (filters.span == Span.CUSTOM) {
                    DateField("Desde", filters.from ?: filters.reference) { apply(filters.copy(from = it)) }
                    DateField("Hasta", filters.to ?: filters.reference) { apply(filters.copy(to = it)) }
                }
                val range = filters.dates(journal.options.mondayFirst)
                Text(when {
                    range == null -> "Todo el historial"
                    range.isEmpty() -> "La fecha final debe ser igual o posterior a la inicial."
                    range.start == range.endInclusive -> range.start.longLabel()
                    else -> "${range.start.shortLabel()} a ${range.endInclusive.shortLabel()}"
                }, style = MaterialTheme.typography.labelLarge)
                val summary = listOfNotNull(
                    filters.people.takeIf { it.isNotEmpty() }?.mapNotNull { journal.personById[it]?.alias }?.joinToString(),
                    filters.place?.let { journal.placeById[it]?.name ?: "Lugar sin registrar" },
                    filters.activity?.let { journal.activityById[it]?.name },
                    filters.protection?.let { "Preservativo ${it.label}" },
                    filters.rating?.let { if (it == 0) "Sin valoración" else "$it ★" },
                    filters.query.takeIf { it.isNotBlank() }?.let { "«$it»" }
                )
                if (summary.isNotEmpty()) Text(summary.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ showFilters = !showFilters }) { Text(if (showFilters) "Ocultar filtros" else "Filtros") }
                    TextButton({ apply(Filters()); showFilters = false }) { Text("Restablecer") }
                }
                if (showFilters) {
                    OutlinedButton({ picker = StatPicker.PERSON }, Modifier.fillMaxWidth()) {
                        Text(if (filters.people.isEmpty()) "Todas las personas" else "${filters.people.size} perfiles")
                    }
                    OutlinedButton({ picker = StatPicker.PLACE }, Modifier.fillMaxWidth()) {
                        Text(if (filters.place == null) "Todos los lugares" else
                            journal.placeById[filters.place]?.name ?: "Lugar sin registrar")
                    }
                    OutlinedButton({ picker = StatPicker.ACTIVITY }, Modifier.fillMaxWidth()) {
                        Text(journal.activityById[filters.activity]?.name ?: "Todas las actividades")
                    }
                    Choice("Preservativo", filters.protection, listOf<Protection?>(null) + Protection.entries,
                        { it?.label ?: "Todos" }, Modifier.fillMaxWidth()) { apply(filters.copy(protection = it)) }
                    Choice("Valoración", filters.rating, listOf<Int?>(null, 0, 1, 2, 3, 4, 5),
                        { if (it == null) "Todas" else if (it == 0) "Sin valorar" else "$it ★" }, Modifier.fillMaxWidth()) {
                        apply(filters.copy(rating = it))
                    }
                    OutlinedTextField(filters.query, { apply(filters.copy(query = it.take(200))) },
                        modifier = Modifier.fillMaxWidth(), label = { Text("Buscar en el historial") }, singleLine = true)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!history, { history = false }, label = { Text("Resumen") })
                FilterChip(history, { history = true }, label = { Text("Historial") })
            }
        }
        val data = stats
        if (data == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        else if (history) {
            if (data.entries.isEmpty()) item { EmptyState("Sin encuentros con esta selección.") }
            val grouped = data.entries.groupBy { it.encounter.date }
            for ((date, entries) in grouped) {
                item(key = "day-$date") { Text(LocalDate.parse(date).longLabel(), style = MaterialTheme.typography.titleMedium) }
                items(entries, key = { it.encounter.id }) { entry ->
                    Panel(Modifier.fillMaxWidth()) {
                        EntryRow(entry, journal, session, showPhoto = true) { session.entryId = entry.encounter.id }
                    }
                }
            }
        } else {
            item {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Metric("Encuentros", data.count.toString())
                    Metric("Personas distintas", data.people.toString())
                    Metric("Días con registros", data.dayCounts.size.toString())
                    Metric("Valoración media", data.rating?.let { it.decimal() + "/5" } ?: "Sin datos",
                        "${data.rated.size} valorados")
                }
            }
            item {
                Panel(Modifier.fillMaxWidth()) {
                    Text("Evolución temporal", style = MaterialTheme.typography.titleMedium)
                    Text("Encuentros y personas distintas por intervalo", style = MaterialTheme.typography.bodySmall)
                    Trend(data.buckets) { bucket ->
                        showHistory(filters.copy(span = Span.CUSTOM, from = bucket.start, to = bucket.end))
                    }
                    Text("Los intervalos en cero indican ausencia de registros.", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (filters.span == Span.YEAR) item {
                Panel(Modifier.fillMaxWidth()) {
                    Text("Días con registros en ${filters.reference.year}", style = MaterialTheme.typography.titleMedium)
                    Heatmap(filters.reference.year, data.dayCounts)
                    Text("Las celdas más intensas indican más encuentros registrados.", style = MaterialTheme.typography.bodySmall)
                }
            }
            item {
                val rows = data.byPerson.entries.sortedByDescending { it.value }.map { (id, count) ->
                    BarData(journal.personById[id]?.alias ?: "Perfil", count, fullLabel = count.toString()) {
                        showHistory(filters.copy(people = setOf(id)))
                    }
                }
                Bars("Encuentros por persona", rows,
                    "Un encuentro grupal aparece en cada perfil participante. Los perfiles desvinculados ya no cuentan como personas identificadas.")
            }
            item {
                val rows = data.byActivity.entries.sortedByDescending { it.value }.map { (id, count) ->
                    BarData(journal.activityById[id]?.name ?: "Actividad", count,
                        "${count} · ${data.activityRate(id)?.decimal() ?: "—"}%") {
                        showHistory(filters.copy(activity = id))
                    }
                }
                Bars("Actividades", rows, "Los porcentajes pueden sumar más de 100% cuando un encuentro incluye varias actividades.")
            }
            item { Bars("Lugares", data.byPlace.entries.sortedByDescending { it.value }.map { (id, count) ->
                BarData(journal.placeById[id]?.name ?: "Sin registrar", count) { showHistory(filters.copy(place = id ?: "")) }
            }) }
            item {
                val full = data.fullProtectionRate?.let { "${it.decimal(2)}% (${data.byProtection[Protection.YES]} de ${data.eligibleProtection})" }
                    ?: "Sin datos"
                Bars("Uso de preservativo", data.byProtection.entries.map { (state, count) ->
                    BarData(state.label, count) { showHistory(filters.copy(protection = state)) }
                }, "Uso completo entre estados conocidos aplicables · $full")
            }
            item {
                Bars("Valoraciones", data.byRating.entries.map { (rating, count) ->
                    BarData(if (rating == 0) "Sin valorar" else "$rating ★", count) { showHistory(filters.copy(rating = rating)) }
                })
            }
            item {
                Bars("Día de la semana", data.weekdays.entries.map { (day, count) ->
                    BarData(day.getDisplayName(TextStyle.FULL, MX).replaceFirstChar { it.titlecase(MX) }, count)
                })
            }
            item {
                Panel(Modifier.fillMaxWidth()) {
                    Text("Recurrencia", style = MaterialTheme.typography.titleMedium)
                    val days = data.recurrenceDays
                    val minutes = data.recurrenceMinutes
                    Text(if (days.isEmpty()) "Sin intervalos entre fechas."
                        else "${days.size} intervalos · media de ${days.average().decimal()} días · ${days.count { it == 0L }} de cero días")
                    Text(if (minutes.isEmpty()) "Sin intervalos entre encuentros con hora."
                        else "${minutes.size} intervalos entre registros con hora · media de ${(minutes.average() / 60).decimal()} h")
                }
            }
        }
    }

    when (picker) {
        StatPicker.PERSON -> SearchPicker("Personas", journal.people, { it.alias + if (it.archived) " (archivada)" else "" },
            checked = { it.id in filters.people }, multi = true, onDismiss = { picker = null },
            emptyAction = "Todas las personas" to { apply(filters.copy(people = emptySet())); picker = null }) {
            apply(filters.copy(people = if (it.id in filters.people) filters.people - it.id else filters.people + it.id))
        }
        StatPicker.PLACE -> SearchPicker("Lugares", listOf(Place(id = "", name = "Sin registrar")) + journal.places,
            Place::name, onDismiss = { picker = null }, emptyAction = "Todos los lugares" to {
                apply(filters.copy(place = null)); picker = null
            }) { apply(filters.copy(place = it.id)) }
        StatPicker.ACTIVITY -> SearchPicker("Actividades", journal.activities, ActivityType::name,
            onDismiss = { picker = null }, emptyAction = "Todas las actividades" to {
                apply(filters.copy(activity = null)); picker = null
            }) { apply(filters.copy(activity = it.id)) }
        null -> Unit
    }
}

@Composable
private fun Metric(title: String, value: String, caption: String? = null) {
    Panel(Modifier.widthIn(min = 138.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.headlineMedium)
        if (caption != null) Text(caption, style = MaterialTheme.typography.bodySmall)
    }
}

private data class BarData(val label: String, val value: Int, val fullLabel: String = value.toString(),
    val open: (() -> Unit)? = null)

@Composable
private fun Bars(title: String, rows: List<BarData>, caption: String? = null) {
    var limit by remember(title) { mutableIntStateOf(10) }
    val max = rows.maxOfOrNull { it.value } ?: 0
    Panel(Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (rows.isEmpty()) EmptyState("Sin datos en este periodo.")
        for (row in rows.take(limit)) {
            val modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            Column(modifier.then(if (row.open != null) Modifier.clickable(onClick = row.open) else Modifier)
                .heightIn(min = 48.dp).padding(vertical = 5.dp),
                verticalArrangement = Arrangement.Center) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(row.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(row.fullLabel, style = MaterialTheme.typography.labelLarge)
                }
                if (max > 0 && row.value > 0) Box(Modifier.padding(top = 3.dp)
                    .fillMaxWidth(row.value.toFloat() / max).height(5.dp)
                    .clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.primary))
            }
        }
        if (rows.size > limit) TextButton({ limit += 10 }) { Text("Mostrar más") }
        if (caption != null) Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Trend(buckets: List<Bucket>, open: (Bucket) -> Unit) {
    if (buckets.isEmpty()) {
        EmptyState("Sin intervalos con registros.")
        return
    }
    val max = buckets.maxOf { maxOf(it.encounters, it.people) }.coerceAtLeast(1)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        items(buckets) { bucket ->
            Column(Modifier.width(74.dp).clip(RoundedCornerShape(9.dp)).clickable { open(bucket) }
                .padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.height(64.dp), horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.Bottom) {
                    Box(Modifier.width(12.dp).height((60f * bucket.encounters / max).dp)
                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(3.dp)))
                    Box(Modifier.width(12.dp).height((60f * bucket.people / max).dp)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant, RoundedCornerShape(3.dp)))
                }
                Text("${bucket.encounters} · ${bucket.people}", style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.semantics { contentDescription =
                        "${bucket.encounters} encuentros, ${bucket.people} personas distintas" })
                Text("${bucket.start.dayOfMonth} ${bucket.start.month.getDisplayName(TextStyle.SHORT, MX)}",
                    style = MaterialTheme.typography.labelSmall)
                Text(bucket.start.year.toString(), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun Heatmap(year: Int, dates: Map<LocalDate, Int>) {
    val peak = dates.values.maxOrNull()?.coerceAtLeast(1) ?: 1
    for (month in Month.entries) {
        val ym = YearMonth.of(year, month)
        val active = dates.entries.filter { it.key.month == month }.sortedBy { it.key }
        val summary = active.joinToString { "${it.key.dayOfMonth}: ${it.value}" }
        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
            contentDescription = "${month.getDisplayName(TextStyle.FULL, MX)}. " +
                if (summary.isEmpty()) "Sin registros" else summary
        }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(month.getDisplayName(TextStyle.SHORT, MX).take(3), Modifier.width(32.dp),
                style = MaterialTheme.typography.labelSmall)
            for (i in 1..31) {
                val count = if (i <= ym.lengthOfMonth()) dates[ym.atDay(i)] ?: 0 else -1
                val color = when {
                    count < 0 -> MaterialTheme.colorScheme.surface
                    count == 0 -> MaterialTheme.colorScheme.surfaceVariant
                    else -> MaterialTheme.colorScheme.primary.copy(alpha = .33f + .67f * count / peak)
                }
                Box(Modifier.weight(1f).height(13.dp).clip(RoundedCornerShape(2.dp)).background(color))
            }
        }
    }
}
