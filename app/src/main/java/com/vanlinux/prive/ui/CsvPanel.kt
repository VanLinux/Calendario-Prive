package com.vanlinux.prive.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.vanlinux.prive.data.Journal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.Writer
import java.time.LocalDate

@Composable
internal fun CsvPanel(journal: Journal, session: JournalSession, external: ExternalActions) {
    val resolver = LocalContext.current.contentResolver
    var pending by remember { mutableStateOf<Boolean?>(null) }
    Panel(Modifier.fillMaxWidth()) {
        Text("Exportar a CSV", style = MaterialTheme.typography.titleMedium)
        Text("Para restaurar el diario completo usa Crear respaldo (.prive).")
        for (cycles in listOf(false, true)) {
            key(cycles) {
                val name = if (cycles) "Ciclos" else "Encuentros"
                val picker = rememberLauncherForActivityResult(CreateDocument("text/csv")) { uri ->
                    external.ending()
                    if (uri != null) session.work("Exportando…", {
                        withContext(Dispatchers.IO) {
                            checkNotNull(resolver.openOutputStream(uri, "wt")).bufferedWriter(Charsets.UTF_8).use {
                                writeCsv(it, journal, cycles)
                            }
                        }
                    }, { session.notice = "CSV guardado." })
                }
                OutlinedButton({ pending = cycles }, enabled = if (cycles) journal.periods.isNotEmpty() else journal.entries.isNotEmpty()) {
                    Text("$name (.csv)")
                }
                if (pending == cycles) AlertDialog(onDismissRequest = { pending = null },
                    title = { Text("Exportar $name sin cifrado") },
                    text = { Text("El archivo incluye alias y fechas de todo el historial. Cualquiera con acceso al archivo podrá leerlo. Se omiten fotos, contactos y notas.") },
                    dismissButton = { TextButton({ pending = null }) { Text("Cancelar") } },
                    confirmButton = { TextButton({
                        pending = null
                        external.reauthenticate {
                            external.beginning()
                            try {
                                picker.launch("$name-${LocalDate.now()}.csv")
                            } catch (_: android.content.ActivityNotFoundException) {
                                external.ending()
                                session.notice = "No se encontró un selector de archivos."
                            }
                        }
                    }) { Text("Exportar") } })
            }
        }
    }
}

private fun writeCsv(out: Writer, journal: Journal, cycles: Boolean) {
    out.write("\uFEFF")
    fun row(vararg values: Any?) {
        out.write(values.joinToString(",") {
            val raw = it?.toString().orEmpty()
            val safe = if (raw.trimStart().firstOrNull()?.let { c -> c in "=+-@" } == true) "'" + raw else raw
            "\"" + safe.replace("\"", "\"\"") + "\""
        } + "\r\n")
    }
    if (cycles) {
        row("Alias", "Tipo", "Inicio", "Fin")
        for (p in journal.periods.sortedBy { it.start })
            row(journal.personById[p.personId]?.alias, p.kind.label, p.start, p.end)
    } else {
        row("Fecha", "Hora", "Personas", "Lugar", "Actividades", "Preservativo global", "Estrellas")
        for (entry in journal.entries.sortedBy { it.encounter.date }) {
            val e = entry.encounter
            row(e.date, e.time, entry.people.joinToString(" | ") { journal.personById[it]?.alias.orEmpty() },
                e.placeId?.let { journal.placeById[it]?.name },
                entry.activities.joinToString(" | ") { journal.activityById[it]?.name.orEmpty() },
                e.protection.label, e.rating)
        }
    }
}
