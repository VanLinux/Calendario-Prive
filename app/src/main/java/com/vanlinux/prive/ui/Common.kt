@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.vanlinux.prive.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vanlinux.prive.R
import com.vanlinux.prive.data.*
import com.vanlinux.prive.security.PhotoInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

val MX = Locale.forLanguageTag("es-MX")
private val longDate = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM 'de' uuuu", MX)
private val shortDate = DateTimeFormatter.ofPattern("d MMM uuuu", MX)
fun LocalDate.longLabel(): String = format(longDate).replaceFirstChar { it.titlecase(MX) }
fun LocalDate.shortLabel(): String = format(shortDate)
fun Double.decimal(digits: Int = 1): String = String.format(MX, "%.${digits}f", this)
fun Long.localTimestamp(): String = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault())
    .format(DateTimeFormatter.ofPattern("d MMM uuuu · HH:mm", MX))

data class ExternalActions(
    val lock: () -> Unit,
    val reauthenticate: (() -> Unit) -> Unit,
    val beginning: () -> Unit,
    val ending: () -> Unit
)

@Composable
fun LockScreen(deviceSecure: Boolean, opening: Boolean, message: String?, unlock: () -> Unit, configure: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.safeDrawingPadding().fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 32.dp, vertical = 64.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(shape = RoundedCornerShape(29.dp), color = androidx.compose.ui.graphics.Color(0xff211e2c)) {
                Image(painterResource(R.drawable.prive_mark), null, Modifier.size(96.dp))
            }
            Spacer(Modifier.height(24.dp))
            Text("privé.", style = MaterialTheme.typography.displayLarge)
            Spacer(Modifier.height(8.dp))
            Text("Tu diario personal", style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(32.dp))
            if (opening) CircularProgressIndicator(Modifier.size(26.dp))
            else if (deviceSecure) Button(unlock, Modifier.heightIn(min = 52.dp)) { Text("Desbloquear") }
            else {
                Text("Configura un PIN, patrón o contraseña en Android para acceder.",
                    textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 340.dp))
                Spacer(Modifier.height(12.dp))
                Button(configure) { Text("Abrir ajustes de seguridad") }
            }
            if (message != null) {
                Spacer(Modifier.height(18.dp))
                Text(message, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 360.dp))
            }
        }
    }
}

@Composable
fun PageTitle(title: String, subtitle: String? = null, action: @Composable (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.headlineLarge)
            if (subtitle != null) Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        action?.invoke()
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier, shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .64f))) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
fun EmptyState(message: String) {
    Text(message, Modifier.fillMaxWidth().padding(vertical = 12.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun AddButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ExtendedFloatingActionButton(text = { Text(label) }, icon = { Icon(Icons.Filled.Add, null) },
        onClick = onClick, modifier = modifier, elevation = FloatingActionButtonDefaults.elevation(0.dp))
}

@Composable
fun Confirm(
    title: String, message: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit
) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(message) },
        confirmButton = { TextButton(onConfirm) { Text(action, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } })
}

@Composable
fun <T> Choice(
    label: String,
    value: T,
    values: List<T>,
    title: (T) -> String,
    modifier: Modifier = Modifier,
    select: (T) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("$label · ${title(value)}", Modifier.weight(1f))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (option in values) {
                DropdownMenuItem(text = { Text(title(option)) }, onClick = { select(option); open = false })
            }
        }
    }
}

@Composable
fun DateField(label: String, date: LocalDate, max: LocalDate? = null, select: (LocalDate) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Icon(Icons.Filled.DateRange, null)
        Spacer(Modifier.width(10.dp))
        Text("$label · ${date.shortLabel()}", Modifier.weight(1f))
    }
    if (open) {
        val selectable = remember(max) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    max == null || utcDate(utcTimeMillis) <= max
                override fun isSelectableYear(year: Int): Boolean = max == null || year <= max.year
            }
        }
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            yearRange = MIN_YEAR..MAX_YEAR, selectableDates = selectable
        )
        DatePickerDialog(onDismissRequest = { open = false }, confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { select(utcDate(it)) }
                open = false
            }, enabled = state.selectedDateMillis != null) { Text("Elegir") }
        }, dismissButton = { TextButton({ open = false }) { Text("Cancelar") } }) {
            DatePicker(state, modifier = Modifier.verticalScroll(rememberScrollState()))
        }
    }
}

private fun utcDate(millis: Long) = Instant.ofEpochMilli(millis).atOffset(ZoneOffset.UTC).toLocalDate()

@Composable
fun <T> SearchPicker(
    title: String,
    items: List<T>,
    label: (T) -> String,
    checked: (T) -> Boolean = { false },
    multi: Boolean = false,
    onDismiss: () -> Unit,
    emptyAction: Pair<String, () -> Unit>? = null,
    add: Pair<String, () -> Unit>? = null,
    toggle: (T) -> Unit
) {
    var search by remember { mutableStateOf("") }
    val filtered = items.filter { label(it).contains(search.trim(), ignoreCase = true) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(search, { search = it }, label = { Text("Buscar") }, singleLine = true,
                modifier = Modifier.fillMaxWidth())
            Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                if (filtered.isEmpty()) EmptyState("Sin coincidencias.")
                for (item in filtered) {
                    val choice = if (multi) Modifier.toggleable(
                        value = checked(item), role = Role.Checkbox, onValueChange = { toggle(item) }
                    ) else Modifier.clickable(role = Role.Button) { toggle(item); onDismiss() }
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).then(choice),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (multi) Checkbox(checked(item), onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
                        Text(label(item), Modifier.weight(1f))
                    }
                }
            }
            if (emptyAction != null) TextButton(emptyAction.second) { Text(emptyAction.first) }
            if (add != null) TextButton(add.second) { Text(add.first) }
        }
    }, confirmButton = { TextButton(onDismiss) { Text(if (multi) "Listo" else "Cerrar") } })
}

@Composable
fun ColorChoices(value: Int, select: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        paletteNames.forEachIndexed { index, name ->
            Box(Modifier.size(48.dp).semantics {
                contentDescription = if (index == value) "$name, seleccionado" else name
            }.selectable(index == value, role = Role.RadioButton) { select(index) }, contentAlignment = Alignment.Center) {
                val tone = profileColor(index)
                Box(Modifier.size(33.dp).clip(CircleShape).background(tone))
                if (value == index) Box(Modifier.size(41.dp).border(2.dp,
                    MaterialTheme.colorScheme.onSurface, CircleShape))
            }
        }
    }
}

@Composable
fun Avatar(
    person: Person,
    asset: PhotoAsset?,
    session: JournalSession,
    modifier: Modifier = Modifier,
    size: Int = 44,
    pending: PhotoInput? = null
) {
    val bitmap by produceState<Bitmap?>(null, session, asset?.id, pending) {
        value = withContext(Dispatchers.IO) {
            try {
                val clear = pending?.bytes ?: asset?.let { session.repository.photo(it.id) }
                if (clear == null) null else try {
                    val sample = if (size <= 56) 4 else 1
                    BitmapFactory.decodeByteArray(clear, 0, clear.size,
                        BitmapFactory.Options().apply { inSampleSize = sample })
                } finally {
                    if (pending == null) clear.fill(0)
                }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }
        }
    }
    val tone = profileColor(person.color)
    Box(modifier.size(size.dp).clip(CircleShape).background(tone.copy(alpha = .16f)),
        contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image != null) {
            Image(image.asImageBitmap(), "Foto de ${person.alias}", Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop)
        } else {
            val initials = person.alias.split(" ").take(2).joinToString("") { it.take(1).uppercase(MX) }
            Text(initials, color = tone, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun EntryRow(
    entry: Entry, journal: Journal, session: JournalSession, modifier: Modifier = Modifier,
    showPhoto: Boolean = false, showName: Boolean = true, onClick: () -> Unit
) {
    val e = entry.encounter
    val people = entry.people.mapNotNull(journal.personById::get)
    val label = when {
        e.anonymous -> "Encuentro anonimizado"
        !showName -> "Encuentro"
        else -> people.joinToString { it.alias }
    }
    Row(modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(14.dp))
        .clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (showPhoto && people.isNotEmpty()) {
            Avatar(people.first(), journal.photoByPerson[people.first().id], session)
        } else Box(Modifier.size(9.dp).clip(CircleShape).background(profileColor(people.firstOrNull()?.color ?: 0)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            Text(entry.activities.mapNotNull(journal.activityById::get).joinToString { it.name },
                style = MaterialTheme.typography.bodyMedium)
            Text(listOfNotNull(journal.placeById[e.placeId]?.name, "Preservativo ${e.protection.label}").joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End) {
            if (e.time != null) Text(e.time, style = MaterialTheme.typography.bodySmall)
            if (e.rating != null) Text("★ ${e.rating}", color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { contentDescription = "${e.rating} de 5 estrellas" })
        }
    }
}

@Composable
fun Section(label: String, body: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium)
        body()
    }
}
