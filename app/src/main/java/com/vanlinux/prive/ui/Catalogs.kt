@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.vanlinux.prive.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vanlinux.prive.data.*

data class CatalogItem(
    val id: String, val name: String, val description: String, val color: Int, val icon: String,
    val archived: Boolean, val createdAt: Long, val updatedAt: Long, val position: Int = 0
) {
    constructor(p: Place) : this(p.id, p.name, p.description, p.color, p.icon, p.archived, p.createdAt, p.updatedAt)
    constructor(a: ActivityType) : this(a.id, a.name, a.description, a.color, a.icon, a.archived, a.createdAt, a.updatedAt, a.position)

    fun place() = Place(id, cleanName(name), nameKey(name), description, color, icon, archived, createdAt, updatedAt)
    fun activity() = ActivityType(id, cleanName(name), nameKey(name), description, color, icon, position,
        archived, createdAt, updatedAt)
}

@Composable
fun CatalogEditor(item: CatalogItem?, isPlace: Boolean, session: JournalSession, close: () -> Unit, saved: (String) -> Unit) {
    val original = remember(item) {
        item ?: CatalogItem(newId(), "", "", 0, "●", false, System.currentTimeMillis(), System.currentTimeMillis())
    }
    var name by remember(original) { mutableStateOf(original.name) }
    var description by remember(original) { mutableStateOf(original.description) }
    var color by remember(original) { mutableIntStateOf(original.color) }
    var icon by remember(original) { mutableStateOf(original.icon) }
    var order by remember(original) { mutableStateOf(original.position.toString()) }
    var error by remember { mutableStateOf<String?>(null) }
    val type = if (isPlace) "lugar" else "actividad"
    val title = if (item == null) { if (isPlace) "Nuevo lugar" else "Nueva actividad" } else "Editar $type"
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it.take(MAX_NAME) }, label = { Text("Nombre") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(description, { description = it.take(MAX_NOTES) }, label = { Text("Descripción") },
                maxLines = 4, modifier = Modifier.fillMaxWidth())
            Text("Color", style = MaterialTheme.typography.labelLarge)
            ColorChoices(color) { color = it }
            Choice("Icono", icon, catalogIcons, { it }, Modifier.fillMaxWidth()) { icon = it }
            if (!isPlace) OutlinedTextField(order, { order = it.filter(Char::isDigit).take(5) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                label = { Text("Posición en el catálogo") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = {
        TextButton({
            val edited = original.copy(name = name, description = description, color = color, icon = icon,
                position = order.toIntOrNull() ?: 0, updatedAt = maxOf(original.updatedAt, System.currentTimeMillis()))
            session.work("Guardando $type…", {
                if (isPlace) session.repository.savePlace(edited.place())
                else session.repository.saveActivity(edited.activity())
            }, { saved(edited.id) }, { error = it })
        }, enabled = cleanName(name).isNotEmpty()) { Text("Guardar") }
    }, dismissButton = { TextButton(close) { Text("Cancelar") } })
}

@Composable
fun CatalogPage(isPlace: Boolean, journal: Journal, session: JournalSession, close: () -> Unit) {
    val items = if (isPlace) journal.places.map(::CatalogItem) else journal.activities.map(::CatalogItem)
    var selected by remember { mutableStateOf<CatalogItem?>(null) }
    var editor by remember { mutableStateOf(false) }
    var deletion by remember { mutableStateOf<CatalogItem?>(null) }
    var query by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        EditorHeading(if (isPlace) "Lugares" else "Actividades", close)
        OutlinedTextField(query, { query = it }, modifier = Modifier.fillMaxWidth(),
            label = { Text("Buscar") }, singleLine = true)
        Button({ selected = null; editor = true }) { Text(if (isPlace) "+ Nuevo lugar" else "+ Nueva actividad") }
        if (!isPlace && items.isEmpty()) {
            var suggestions by remember { mutableStateOf(false) }
            TextButton({ suggestions = true }) { Text("Elegir actividades sugeridas") }
            if (suggestions) {
                val names = listOf("Besos y caricias", "Sexo oral", "Sexo vaginal", "Sexo anal",
                    "Masturbación mutua", "Otra actividad")
                var chosen by remember { mutableStateOf(setOf<String>()) }
                AlertDialog(onDismissRequest = { suggestions = false }, title = { Text("Actividades sugeridas") },
                    text = {
                        Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                            for (name in names) Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable {
                                    chosen = if (name in chosen) chosen - name else chosen + name
                                }, verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(name in chosen, onCheckedChange = null)
                                Spacer(Modifier.width(8.dp))
                                Text(name)
                            }
                        }
                    }, confirmButton = {
                        TextButton(onClick = {
                            session.work("Guardando actividades…", {
                                for ((index, name) in names.withIndex()) {
                                    if (name in chosen) session.repository.saveActivity(ActivityType(name = name, position = index))
                                }
                            }, { suggestions = false })
                        }, enabled = chosen.isNotEmpty()) { Text("Agregar selección") }
                    }, dismissButton = { TextButton({ suggestions = false }) { Text("Cancelar") } })
            }
        }
        val shown = items.filter { it.name.contains(query, true) }
        if (shown.isEmpty()) EmptyState("Sin elementos en esta búsqueda.")
        for (item in shown) Panel(Modifier.fillMaxWidth()) {
            Text("${item.icon}  ${item.name}", color = profileColor(item.color), style = MaterialTheme.typography.titleMedium)
            if (item.description.isNotBlank()) Text(item.description)
            if (item.archived) Text("Archivado", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton({ selected = item; editor = true }) { Text("Editar") }
                TextButton({
                    val changed = item.copy(archived = !item.archived, updatedAt = maxOf(item.updatedAt, System.currentTimeMillis()))
                    session.work("Actualizando catálogo…", {
                        if (isPlace) session.repository.savePlace(changed.place())
                        else session.repository.saveActivity(changed.activity())
                    })
                }) { Text(if (item.archived) "Reactivar" else "Archivar") }
                val inUse = if (isPlace) journal.encounters.any { it.placeId == item.id }
                    else journal.assignments.any { it.activityId == item.id }
                if (!inUse) TextButton({ deletion = item }) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
    if (editor) CatalogEditor(selected, isPlace, session, close = { editor = false }) { editor = false }
    val target = deletion
    if (target != null) Confirm("¿Eliminar ${target.name}?", "El elemento dejará de aparecer en el catálogo.",
        "Eliminar", { deletion = null }) {
        session.work("Eliminando…", {
            if (isPlace) session.repository.deletePlace(target.id) else session.repository.deleteActivity(target.id)
        }, { deletion = null })
    }
}
