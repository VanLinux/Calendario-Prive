@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.vanlinux.prive.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vanlinux.prive.data.*
import com.vanlinux.prive.domain.Statistics
import com.vanlinux.prive.security.PhotoInput
import com.vanlinux.prive.security.Photos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

private enum class PeopleOrder(val title: String) { NAME("Nombre"), RECENT("Último encuentro"), COUNT("Frecuencia") }

@Composable
fun PeoplePage(journal: Journal, session: JournalSession, external: ExternalActions, stats: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    var order by remember { mutableStateOf(PeopleOrder.NAME) }
    var archived by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf(false) }
    val person = journal.personById[session.profileId]
    if (person != null) {
        BackHandler { session.profileId = null }
        PersonDetails(person, journal, session, external, stats)
        return
    }
    val visible = remember(journal, query, archived, order) {
        val filtered = journal.people.filter {
            (archived || !it.archived) && (it.alias.contains(query.trim(), true) || it.fullName.contains(query.trim(), true))
        }
        when (order) {
            PeopleOrder.NAME -> filtered.sortedBy(Person::nameKey)
            PeopleOrder.RECENT -> filtered.sortedByDescending { journal.entriesByPerson[it.id]?.firstOrNull()?.encounter?.date }
            PeopleOrder.COUNT -> filtered.sortedByDescending { journal.entriesByPerson[it.id]?.size ?: 0 }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            PageTitle("Personas", action = {
                FilledTonalIconButton({ editor = true }) { Icon(Icons.Filled.Add, "Nueva persona") }
            })
        }
        item {
            OutlinedTextField(query, { query = it }, label = { Text("Buscar por alias o nombre") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("Orden", order, PeopleOrder.entries, PeopleOrder::title, Modifier.weight(1f)) { order = it }
                FilterChip(archived, { archived = !archived }, label = { Text("Archivadas") })
            }
        }
        if (visible.isEmpty()) item { EmptyState("Agrega un perfil con un alias para reutilizarlo en tus encuentros.") }
        items(visible, key = Person::id) { item ->
            Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface, onClick = { session.profileId = item.id }) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Avatar(item, journal.photoByPerson[item.id], session)
                    Column(Modifier.weight(1f)) {
                        Text(item.alias, style = MaterialTheme.typography.titleMedium)
                        val count = journal.entriesByPerson[item.id].orEmpty().size
                        Text(listOfNotNull(if (count == 1) "1 encuentro" else "$count encuentros",
                            "Archivada".takeIf { item.archived }).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
    if (editor) PersonEditor(null, journal, session, external, close = { editor = false }) { id ->
        session.profileId = id
        editor = false
    }
}

@Composable
fun PersonEditor(
    person: Person?, journal: Journal, session: JournalSession, external: ExternalActions,
    close: () -> Unit, saved: (String) -> Unit
) {
    val original = remember(person?.id) { person ?: Person(alias = "") }
    var alias by remember(original) { mutableStateOf(original.alias) }
    var fullName by remember(original) { mutableStateOf(original.fullName) }
    var phone by remember(original) { mutableStateOf(original.phone) }
    var notes by remember(original) { mutableStateOf(original.notes) }
    var color by remember(original) { mutableIntStateOf(original.color) }
    var tracking by remember(original) { mutableStateOf(original.tracking) }
    var pending by remember { mutableStateOf<PhotoInput?>(null) }
    var remove by remember { mutableStateOf(false) }
    var askDuplicate by remember { mutableStateOf(false) }
    var erasePhoto by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val currentPhoto by rememberUpdatedState(pending)
    DisposableEffect(Unit) { onDispose { currentPhoto?.bytes?.fill(0) } }
    val resolver = LocalContext.current.contentResolver
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        external.ending()
        if (uri != null) session.work("Preparando foto…", {
            withContext(Dispatchers.IO) { Photos.import(resolver, uri) }
        }, { imported ->
            pending?.bytes?.fill(0)
            pending = imported
            remove = false
        }, { error = it })
    }

    fun persist() {
        val aliasVisible = cleanName(alias)
        val row = original.copy(alias = aliasVisible, nameKey = nameKey(aliasVisible),
            fullName = fullName.trim(), phone = phone.trim(), notes = notes, color = color,
            tracking = tracking, updatedAt = maxOf(original.updatedAt, System.currentTimeMillis()))
        session.work("Guardando perfil…", { session.repository.savePerson(row, pending, remove) },
            { saved(row.id) }, { error = it })
    }

    AlertDialog(onDismissRequest = close, title = { Text(if (person == null) "Nueva persona" else "Editar perfil") }, text = {
        Column(Modifier.heightIn(max = 465.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val asset = if (remove) null else journal.photoByPerson[original.id]
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Avatar(original.copy(alias = alias.ifBlank { "·" }, color = color), asset, session,
                    size = 60, pending = pending)
                Column {
                    TextButton({
                        external.beginning()
                        launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) { Text(if (asset == null && pending == null) "Elegir foto" else "Reemplazar foto") }
                    if (asset != null || pending != null) TextButton({ erasePhoto = true }) { Text("Quitar foto") }
                }
            }
            OutlinedTextField(alias, { alias = it.take(MAX_NAME); error = null }, label = { Text("Alias o nombre visible") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(fullName, { fullName = it.take(200) }, label = { Text("Nombre completo") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(phone, { phone = it.take(100) }, label = { Text("Teléfono") },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(notes, { notes = it.take(MAX_NOTES) }, label = { Text("Descripción o notas") }, maxLines = 5,
                modifier = Modifier.fillMaxWidth())
            Text("Color del perfil", style = MaterialTheme.typography.labelLarge)
            ColorChoices(color) { color = it }
            Toggle("Seguimiento menstrual", tracking) { tracking = it }
            if (tracking) Text("Actívalo con el consentimiento de la persona.", style = MaterialTheme.typography.bodySmall)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = {
        TextButton({
            if (journal.people.any { it.id != original.id && it.nameKey == nameKey(alias) }) askDuplicate = true
            else persist()
        }, enabled = cleanName(alias).isNotBlank()) { Text("Guardar") }
    }, dismissButton = { TextButton(close) { Text("Cancelar") } })

    if (askDuplicate) AlertDialog(onDismissRequest = { askDuplicate = false }, title = { Text("Ya existe un perfil con este nombre") },
        text = { Text("Si corresponde a otra persona, puedes guardar ambos perfiles.") },
        confirmButton = { TextButton({ askDuplicate = false; persist() }) { Text("Guardar de todos modos") } },
        dismissButton = { TextButton({ askDuplicate = false }) { Text("Revisar") } })

    if (erasePhoto) Confirm("¿Quitar la foto?", "El cambio se aplicará al guardar el perfil. Las copias anteriores conservan la foto.",
        "Quitar", { erasePhoto = false }) {
        pending?.bytes?.fill(0)
        pending = null
        remove = true
        erasePhoto = false
    }
}

@Composable
private fun PersonDetails(person: Person, journal: Journal, session: JournalSession, external: ExternalActions, openStats: (String) -> Unit) {
    var editor by remember { mutableStateOf(false) }
    var erase by remember { mutableStateOf(false) }
    var archive by remember { mutableStateOf(false) }
    val history = journal.entriesByPerson[person.id].orEmpty()
    val stats = remember(history, journal.options.mondayFirst) { Statistics(history, null, journal.options.mondayFirst) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { EditorHeading("Perfil", close = { session.profileId = null }) }
        item {
            Panel(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Avatar(person, journal.photoByPerson[person.id], session, size = 84)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(person.alias, style = MaterialTheme.typography.headlineMedium)
                        if (person.fullName.isNotBlank()) Text(person.fullName)
                        if (person.phone.isNotBlank()) Text(person.phone)
                        if (person.archived) Text("Perfil archivado", style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (person.notes.isNotBlank()) Text(person.notes)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!person.archived) Button({ session.startDraft(LocalDate.now(), person.id) }) { Text("Nuevo encuentro") }
                    OutlinedButton({ editor = true }) { Text("Editar perfil") }
                    TextButton({ openStats(person.id) }) { Text("Ver estadísticas") }
                }
            }
        }
        item {
            Panel(Modifier.fillMaxWidth()) {
                Text("Historial de la persona", style = MaterialTheme.typography.titleMedium)
                Text("${history.size} encuentros · ${stats.rating?.let { it.decimal() + "/5" } ?: "Sin valoración"}")
                if (history.isNotEmpty()) {
                    Text("Primer encuentro · ${history.last().encounter.day().shortLabel()}")
                    Text("Último encuentro · ${history.first().encounter.day().shortLabel()}")
                    Text("Actividades · " + stats.byActivity.entries.joinToString {
                        "${journal.activityById[it.key]?.name ?: "Actividad"} (${it.value})"
                    })
                    Text("Lugares · " + stats.byPlace.entries.joinToString {
                        "${journal.placeById[it.key]?.name ?: "Sin registrar"} (${it.value})"
                    })
                    Text("Preservativo · " + stats.byProtection.filterValues { it > 0 }.entries
                        .joinToString { "${it.key.label} (${it.value})" })
                }
            }
        }
        if (person.tracking || journal.periods.any { it.personId == person.id } ||
            journal.tracking.any { it.personId == person.id }
        ) item { CyclesPanel(person, journal, session) }
        if (history.isNotEmpty()) items(history, key = { it.encounter.id }) { entry ->
            Panel(Modifier.fillMaxWidth()) {
                Text(entry.encounter.day().longLabel(), style = MaterialTheme.typography.labelLarge)
                EntryRow(entry, journal, session, onClick = { session.entryId = entry.encounter.id })
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton({ archive = true }) { Text(if (person.archived) "Reactivar perfil" else "Archivar perfil") }
                TextButton({ erase = true }) { Text("Eliminar perfil", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
    if (editor) PersonEditor(person, journal, session, external, close = { editor = false }) { editor = false }
    if (archive) Confirm(
        if (person.archived) "¿Reactivar el perfil?" else "¿Archivar el perfil?",
        if (person.archived) "Volverá a aparecer en los menús de alta." else "El perfil se oculta en nuevas altas y el historial queda disponible.",
        if (person.archived) "Reactivar" else "Archivar", { archive = false }
    ) {
        session.work("Actualizando perfil…", { session.repository.archivePerson(person.id, !person.archived) }, { archive = false })
    }
    if (erase) AlertDialog(onDismissRequest = { erase = false }, title = { Text("¿Eliminar el perfil?") }, text = {
        Text("Se borrarán la foto, contacto, notas y ciclos de ${person.alias}. Puedes conservar sus encuentros como anónimos o eliminar los registros donde fue la única persona. Sus vínculos con encuentros grupales se quitarán y el registro grupal se conservará. Los respaldos externos conservan sus datos.")
    }, confirmButton = {
        Column {
            TextButton({ session.work("Eliminando perfil…", { session.repository.erasePerson(person.id, false) },
                { session.profileId = null; erase = false }) }) { Text("Desvincular y conservar") }
            TextButton({ session.work("Eliminando perfil…", { session.repository.erasePerson(person.id, true) },
                { session.profileId = null; erase = false }) }) { Text("Eliminar encuentros exclusivos", color = MaterialTheme.colorScheme.error) }
        }
    }, dismissButton = { TextButton({ erase = false }) { Text("Cancelar") } })
}

@Composable
fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
        checked, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = onChange
    ), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onCheckedChange = null, modifier = Modifier.padding(start = 8.dp))
    }
}
