@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.vanlinux.prive.ui

import android.app.TimePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.vanlinux.prive.data.*
import java.time.LocalDate
import java.time.LocalTime

private enum class EntryPick { PEOPLE, PLACE, ACTIVITY }
private val stars = listOf("Muy malo", "Malo", "Regular", "Muy bueno", "Excelente")

@Composable
fun EntryEditor(journal: Journal, session: JournalSession, external: ExternalActions) {
    val entry = session.draft ?: return
    val record = entry.encounter
    val new = record.id !in journal.entryById
    var picker by remember { mutableStateOf<EntryPick?>(null) }
    var add by remember { mutableStateOf<EntryPick?>(null) }
    var confirmClose by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<ProtectionDetail?>(null) }
    val context = LocalContext.current
    val initial = journal.entryById[record.id]

    fun update(change: (Entry) -> Entry) {
        session.draft = session.draft?.let(change)
    }
    fun edit(transform: (Encounter) -> Encounter) = update { it.copy(encounter = transform(it.encounter)) }
    fun selectPerson(id: String) = update { item ->
        val selected = if (id in item.people) item.people - id else item.people + id
        item.copy(people = selected, details = item.details.filter { it.personId == null || it.personId in selected })
    }
    fun selectActivity(id: String) = update { item ->
        val selected = if (id in item.activities) item.activities - id else item.activities + id
        item.copy(activities = selected,
            details = item.details.filter { it.activityId == null || it.activityId in selected })
    }
    fun back() {
        if (!new && entry == initial) session.draft = null else confirmClose = true
    }

    BackHandler { back() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        EditorHeading(if (new) "Nuevo encuentro" else "Editar encuentro", ::back)
        if (session.duplicateDraft) Text("Copia de un encuentro. Revisa la fecha, la valoración y el preservativo antes de guardar.")
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth >= 660.dp
            val timeFields: @Composable () -> Unit = {
                DateField("Fecha", record.day(), LocalDate.now()) { value -> edit { it.copy(date = value.toString()) } }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        val time = record.time?.let(LocalTime::parse) ?: LocalTime.now()
                        TimePickerDialog(context, { _, hour, minute ->
                            edit { it.copy(time = LocalTime.of(hour, minute).toString()) }
                        }, time.hour, time.minute, true).show()
                    }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text(if (record.time == null) "Hora · Sin registrar" else "Hora · ${record.time}")
                    }
                    if (record.time != null) TextButton({ edit { it.copy(time = null, zone = null) } }) { Text("Quitar") }
                }
            }
            val related: @Composable () -> Unit = {
                Section("Personas") {
                    PickButton(entry.people.mapNotNull(journal.personById::get)
                        .joinToString { it.alias }.ifEmpty {
                            if (record.anonymous) "Encuentro anonimizado" else "Seleccionar personas"
                        }) { picker = EntryPick.PEOPLE }
                }
                Section("Lugar") {
                    PickButton(journal.placeById[record.placeId]?.name ?: "Sin registrar") { picker = EntryPick.PLACE }
                }
                Section("Actividades") {
                    PickButton(entry.activities.mapNotNull(journal.activityById::get).joinToString { it.name }
                        .ifEmpty { "Seleccionar actividades" }) { picker = EntryPick.ACTIVITY }
                }
            }
            val assessments: @Composable () -> Unit = {
                Choice("Preservativo", record.protection, Protection.entries, Protection::label, Modifier.fillMaxWidth()) { status ->
                    edit { it.copy(protection = status) }
                }
                if (entry.people.size > 1 || entry.activities.size > 1 || entry.details.isNotEmpty()) {
                    Section("Detalle de preservativo") {
                        for (row in entry.details) {
                            val target = listOfNotNull(journal.personById[row.personId]?.alias,
                                journal.activityById[row.activityId]?.name).joinToString(" · ")
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton({ detail = row }, Modifier.weight(1f)) { Text("$target · ${row.status.label}") }
                                TextButton({ update { item -> item.copy(details = item.details.filterNot { it.id == row.id }) } }) {
                                    Text("Quitar")
                                }
                            }
                        }
                        TextButton({ detail = ProtectionDetail(encounterId = record.id) }) { Text("+ Agregar detalle") }
                    }
                }
                Section("Valoración") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        stars.forEachIndexed { index, label ->
                            IconButton(onClick = { edit { it.copy(rating = index + 1) } },
                                modifier = Modifier.semantics { contentDescription = "${index + 1} estrellas, $label" }) {
                                Text(if ((record.rating ?: 0) > index) "★" else "☆",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(record.rating?.let { stars[it - 1] } ?: "Sin valorar", Modifier.weight(1f))
                        if (record.rating != null) TextButton({ edit { it.copy(rating = null) } }) { Text("Quitar valoración") }
                    }
                }
                OutlinedTextField(record.notes, { text -> edit { it.copy(notes = text.take(MAX_NOTES)) } },
                    label = { Text("Observaciones") }, minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth())
            }
            if (wide) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Panel(Modifier.weight(1f)) { timeFields(); related() }
                    Panel(Modifier.weight(1f)) { assessments() }
                }
            } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Panel(Modifier.fillMaxWidth()) { timeFields(); related() }
                Panel(Modifier.fillMaxWidth()) { assessments() }
            }
        }
        Button(onClick = { session.storeDraft { } }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text("Guardar encuentro")
        }
        Spacer(Modifier.height(12.dp))
    }

    when (picker) {
        EntryPick.PEOPLE -> SearchPicker("Personas",
            journal.people.filter { !it.archived || it.id in entry.people }, Person::alias,
            checked = { it.id in entry.people }, multi = true, onDismiss = { picker = null },
            add = "+ Nueva persona" to { picker = null; add = EntryPick.PEOPLE }) { selectPerson(it.id) }
        EntryPick.PLACE -> SearchPicker("Lugar",
            journal.places.filter { !it.archived || it.id == record.placeId }, Place::name,
            onDismiss = { picker = null }, emptyAction = "Sin registrar" to {
                edit { it.copy(placeId = null) }; picker = null
            }, add = "+ Nuevo lugar" to { picker = null; add = EntryPick.PLACE }) { place ->
            edit { it.copy(placeId = place.id) }
        }
        EntryPick.ACTIVITY -> SearchPicker("Actividades",
            journal.activities.filter { !it.archived || it.id in entry.activities }, ActivityType::name,
            checked = { it.id in entry.activities }, multi = true, onDismiss = { picker = null },
            add = "+ Nueva actividad" to { picker = null; add = EntryPick.ACTIVITY }) { selectActivity(it.id) }
        null -> Unit
    }
    when (add) {
        EntryPick.PEOPLE -> PersonEditor(null, journal, session, external, close = { add = null }) { id ->
            selectPerson(id)
            add = null
        }
        EntryPick.PLACE, EntryPick.ACTIVITY -> CatalogEditor(
            item = null, isPlace = add == EntryPick.PLACE, session = session, close = { add = null }
        ) { id ->
            if (add == EntryPick.PLACE) edit { it.copy(placeId = id) } else selectActivity(id)
            add = null
        }
        null -> Unit
    }
    val pending = detail
    if (pending != null) ProtectionEditor(pending, entry, journal, close = { detail = null }) { updated ->
        update { item -> item.copy(details = item.details.filterNot { it.id == updated.id } + updated) }
        detail = null
    }
    if (confirmClose) Confirm("¿Descartar el borrador?", "Se perderán los cambios del formulario.",
        "Descartar", { confirmClose = false }) { session.draft = null }
}

@Composable
fun EditorHeading(title: String, close: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Regresar") }
        Text(title, style = MaterialTheme.typography.headlineMedium)
    }
}

@Composable
private fun PickButton(label: String, onClick: () -> Unit) {
    OutlinedButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(label, Modifier.weight(1f))
    }
}

@Composable
private fun ProtectionEditor(
    original: ProtectionDetail, entry: Entry, journal: Journal,
    close: () -> Unit, save: (ProtectionDetail) -> Unit
) {
    var row by remember(original) { mutableStateOf(original) }
    AlertDialog(onDismissRequest = close, title = { Text("Detalle de preservativo") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice("Persona", row.personId, listOf<String?>(null) + entry.people,
                { journal.personById[it]?.alias ?: "Cualquier participante" }, Modifier.fillMaxWidth()) {
                row = row.copy(personId = it)
            }
            Choice("Actividad", row.activityId, listOf<String?>(null) + entry.activities,
                { journal.activityById[it]?.name ?: "Cualquier actividad" }, Modifier.fillMaxWidth()) {
                row = row.copy(activityId = it)
            }
            Choice("Preservativo", row.status, Protection.entries, Protection::label, Modifier.fillMaxWidth()) {
                row = row.copy(status = it)
            }
        }
    }, confirmButton = {
        TextButton({ save(row) }, enabled = row.personId != null || row.activityId != null) { Text("Guardar detalle") }
    }, dismissButton = { TextButton(close) { Text("Cancelar") } })
}

@Composable
fun EntryDetails(entry: Entry, journal: Journal, session: JournalSession, close: () -> Unit) {
    var delete by remember { mutableStateOf(false) }
    val e = entry.encounter
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        EditorHeading("Encuentro", close)
        Panel(Modifier.fillMaxWidth()) {
            Text(e.day().longLabel(), style = MaterialTheme.typography.headlineMedium)
            if (e.time != null) Text("${e.time} · ${e.zone}")
            for (person in entry.people.mapNotNull(journal.personById::get)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Avatar(person, journal.photoByPerson[person.id], session)
                    Text(person.alias)
                }
            }
            if (e.anonymous) Text("Perfil desvinculado")
            Text("Lugar · ${journal.placeById[e.placeId]?.name ?: "Sin registrar"}")
            Text("Actividades · ${entry.activities.mapNotNull(journal.activityById::get).joinToString { it.name }}")
            Text("Preservativo · ${e.protection.label}")
            Text("Valoración · ${e.rating?.let { "$it/5" } ?: "Sin valorar"}")
            if (e.notes.isNotBlank()) Text(e.notes)
        }
        if (entry.details.isNotEmpty()) Panel(Modifier.fillMaxWidth()) {
            Text("Detalle de preservativo", style = MaterialTheme.typography.titleMedium)
            for (detail in entry.details) {
                Text(listOfNotNull(journal.personById[detail.personId]?.alias,
                    journal.activityById[detail.activityId]?.name, detail.status.label).joinToString(" · "))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Button({
                session.duplicateDraft = false
                session.draft = entry
            }) { Text("Editar") }
            OutlinedButton({ session.duplicate(entry) }) { Text("Duplicar como borrador") }
            TextButton({ delete = true }) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
        }
    }
    if (delete) Confirm("¿Eliminar el encuentro?", "Se actualizarán el historial y las estadísticas.",
        "Eliminar", { delete = false }) {
        delete = false
        session.work("Eliminando…", { session.repository.deleteEncounter(e.id) }, {
            close()
            session.notice = "Encuentro eliminado."
        })
    }
}
