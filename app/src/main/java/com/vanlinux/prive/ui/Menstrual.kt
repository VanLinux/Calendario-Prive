@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.vanlinux.prive.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vanlinux.prive.data.*
import com.vanlinux.prive.domain.*
import java.time.LocalDate

@Composable
fun CyclesPanel(person: Person, journal: Journal, session: JournalSession) {
    val periods = journal.periods.filter { it.personId == person.id }
    val settings = journal.tracking.find { it.personId == person.id } ?: MenstrualSettings(person.id)
    val today = LocalDate.now()
    val report = remember(periods, settings, today, person.tracking) {
        cycleReport(periods, settings.takeIf { person.tracking }, today)
    }
    var editor by remember { mutableStateOf<Period?>(null) }
    var configuring by remember { mutableStateOf(false) }
    var eraseAll by remember { mutableStateOf(false) }
    var erase by remember { mutableStateOf<Period?>(null) }
    Panel(Modifier.fillMaxWidth()) {
        Text("Seguimiento menstrual", style = MaterialTheme.typography.titleMedium)
        Text(CYCLE_NOTICE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!person.tracking) Text("Seguimiento pausado. Los registros previos siguen disponibles para eliminarse.")
        else {
            if (report.last == null) Text("Registra la fecha de inicio. En Ajustar estimaciones puedes activar la predicción e indicar la duración habitual del ciclo.")
            periods.filter { it.kind == Bleeding.MENSTRUAL }.maxByOrNull { it.start }?.let { latest ->
                TextButton({ editor = latest }) { Text("Corregir última menstruación") }
            }
            if (report.day != null) Text("Día desde el último inicio · ${report.day}")
            if (report.last != null) Text("Último inicio registrado · ${report.last.shortLabel()}")
            val cycle = report.cycle
            if (cycle != null) {
                Text("${cycle.count} intervalos · media ${cycle.mean.decimal()} días · mediana ${cycle.median.decimal()}")
                Text("Mínimo ${cycle.minimum} · máximo ${cycle.maximum} · dispersión ${cycle.spread} días",
                    style = MaterialTheme.typography.bodySmall)
                if (cycle.deviation != null) Text("Desviación estándar muestral · ${cycle.deviation.decimal()} días",
                    style = MaterialTheme.typography.bodySmall)
            }
            val bleeding = report.bleeding
            if (bleeding != null) Text("Menstruaciones con fin registrado · ${bleeding.mean.decimal()} días en promedio")
            if (settings.typicalPeriod != null) Text("Duración menstrual declarada · ${settings.typicalPeriod} días")
            Text(report.explanation, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val prediction = report.prediction
            if (prediction != null) {
                val range = prediction.periodRange
                Text("Próximo inicio estimado · ${prediction.next.shortLabel()}")
                if (range.start != range.endInclusive) Text("Rango observado · ${range.start.shortLabel()} a ${range.endInclusive.shortLabel()}")
                Text("Ovulación orientativa · ${prediction.ovulation.shortLabel()}")
                Text("Ventana orientativa · ${prediction.fertile.start.shortLabel()} a ${prediction.fertile.endInclusive.shortLabel()}")
                Text("Rango ampliado de la ventana · ${prediction.fertileRange.start.shortLabel()} a ${prediction.fertileRange.endInclusive.shortLabel()}",
                    style = MaterialTheme.typography.bodySmall)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ editor = Period(personId = person.id, start = today.toString()) }) { Text("Registrar menstruación") }
                TextButton({ configuring = true }) { Text("Ajustar estimaciones") }
            }
        }
        if (periods.isEmpty()) EmptyState("Sin historial menstrual.")
        for (period in periods) {
            HorizontalDivider()
            Text(period.kind.label, style = MaterialTheme.typography.labelLarge)
            Text(listOf(LocalDate.parse(period.start).shortLabel(),
                period.end?.let { LocalDate.parse(it).shortLabel() } ?: "Fin sin registrar").joinToString(" · "))
            if (period.notes.isNotBlank()) Text(period.notes)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (person.tracking) TextButton({ editor = period }) { Text("Editar fechas") }
                TextButton({ erase = period }) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
            }
        }
        if (periods.isNotEmpty() || settings in journal.tracking) {
            TextButton({ eraseAll = true }) { Text("Borrar datos menstruales", color = MaterialTheme.colorScheme.error) }
        }
    }
    val selected = editor
    if (selected != null) PeriodEditor(selected, session, { editor = null })
    if (configuring) TrackingEditor(settings, session, { configuring = false })
    val deleting = erase
    if (deleting != null) Confirm("¿Eliminar este registro?", "Las estimaciones se recalcularán con el historial restante.",
        "Eliminar", { erase = null }) {
        session.work("Eliminando…", { session.repository.deletePeriod(deleting.id) }, { erase = null })
    }
    if (eraseAll) Confirm("¿Borrar todo el historial menstrual?", "Se eliminarán los periodos y los ajustes del seguimiento de ${person.alias}. Las copias externas conservan sus datos.",
        "Borrar", { eraseAll = false }) {
        session.work("Eliminando datos menstruales…", { session.repository.clearCycles(person.id) }, { eraseAll = false })
    }
}

@Composable
private fun PeriodEditor(original: Period, session: JournalSession, close: () -> Unit) {
    var row by remember(original.id) { mutableStateOf(original) }
    var error by remember { mutableStateOf<String?>(null) }
    val today = LocalDate.now()
    AlertDialog(onDismissRequest = close, title = { Text("Registro de sangrado") }, text = {
        Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice("Tipo", row.kind, Bleeding.entries, Bleeding::label, Modifier.fillMaxWidth()) { row = row.copy(kind = it) }
            DateField("Inicio", LocalDate.parse(row.start), today) { row = row.copy(start = it.toString()) }
            val end = row.end
            if (end == null) OutlinedButton({ row = row.copy(end = row.start) }, Modifier.fillMaxWidth()) {
                Text("Agregar fecha final")
            } else {
                DateField("Fin", LocalDate.parse(end), today) { row = row.copy(end = it.toString()) }
                TextButton({ row = row.copy(end = null) }) { Text("Quitar fecha final") }
            }
            OutlinedTextField(row.notes, { row = row.copy(notes = it.take(MAX_NOTES)) },
                label = { Text("Observaciones") }, maxLines = 5, modifier = Modifier.fillMaxWidth())
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = {
        TextButton({
            val updated = row.copy(updatedAt = maxOf(row.updatedAt, System.currentTimeMillis()))
            session.work("Guardando…", { session.repository.savePeriod(updated) }, { close() }, { error = it })
        }) { Text("Guardar") }
    }, dismissButton = { TextButton(close) { Text("Cancelar") } })
}

@Composable
private fun TrackingEditor(original: MenstrualSettings, session: JournalSession, close: () -> Unit) {
    var row by remember(original.personId) { mutableStateOf(original) }
    var typical by remember { mutableStateOf(original.typicalCycle?.toString().orEmpty()) }
    var duration by remember { mutableStateOf(original.typicalPeriod?.toString().orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = close, title = { Text("Ajustes del ciclo") }, text = {
        Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Toggle("Mostrar estimaciones", row.predictions) { row = row.copy(predictions = it) }
            val numeric = KeyboardOptions(keyboardType = KeyboardType.Number)
            OutlinedTextField(typical, { typical = it.filter(Char::isDigit).take(2) },
                label = { Text("Duración típica del ciclo (días)") }, singleLine = true, keyboardOptions = numeric)
            OutlinedTextField(duration, { duration = it.filter(Char::isDigit).take(2) },
                label = { Text("Duración típica de la menstruación (días)") }, singleLine = true, keyboardOptions = numeric)
            Choice("Regularidad", row.regularity, Regularity.entries, Regularity::label, Modifier.fillMaxWidth()) {
                row = row.copy(regularity = it)
            }
            Toggle("Patrón alterado por anticoncepción hormonal", row.hormonal) { row = row.copy(hormonal = it) }
            OutlinedTextField(row.contraceptionNotes, { row = row.copy(contraceptionNotes = it.take(MAX_NOTES)) },
                label = { Text("Anticoncepción reportada") }, maxLines = 4)
            OutlinedTextField(row.notes, { row = row.copy(notes = it.take(MAX_NOTES)) },
                label = { Text("Observaciones") }, maxLines = 4)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = {
        TextButton({
            val changed = row.copy(typicalCycle = typical.toIntOrNull(), typicalPeriod = duration.toIntOrNull())
            session.work("Guardando…", { session.repository.saveTracking(changed) }, { close() }, { error = it })
        }) { Text("Guardar") }
    }, dismissButton = { TextButton(close) { Text("Cancelar") } })
}
