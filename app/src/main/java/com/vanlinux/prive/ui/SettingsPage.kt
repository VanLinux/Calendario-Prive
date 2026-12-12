@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.vanlinux.prive.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vanlinux.prive.data.*
import com.vanlinux.prive.domain.CYCLE_NOTICE
import com.vanlinux.prive.security.DevicePolicy
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@Composable
fun SettingsPage(journal: Journal, session: JournalSession, policy: DevicePolicy, external: ExternalActions) {
    var catalog by remember { mutableStateOf<Boolean?>(null) }
    var captureWarning by remember { mutableStateOf(false) }
    var wipe by remember { mutableStateOf(false) }
    val options = journal.options
    val type = catalog
    if (type != null) {
        BackHandler { catalog = null }
        CatalogPage(type, journal, session) { catalog = null }
        return
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        external.ending()
        if (!allowed) session.notice = "Autoriza las notificaciones en Android para recibir avisos."
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PageTitle("Ajustes")
        Panel(Modifier.fillMaxWidth()) {
            Text("Apariencia", style = MaterialTheme.typography.titleMedium)
            Choice("Tema", options.appearance, Appearance.entries, Appearance::label, Modifier.fillMaxWidth()) { new ->
                session.options { it.copy(appearance = new) }
            }
            Text("Color de acento", style = MaterialTheme.typography.labelLarge)
            ColorChoices(options.accent) { new -> session.options { it.copy(accent = new) } }
        }
        Panel(Modifier.fillMaxWidth()) {
            Text("Calendario", style = MaterialTheme.typography.titleMedium)
            Choice("Inicio de semana", options.mondayFirst, listOf(true, false),
                { if (it) "Lunes" else "Domingo" }, Modifier.fillMaxWidth()) { monday ->
                session.options { it.copy(mondayFirst = monday) }
            }
            Toggle("Mostrar nombres en el resumen del día", options.calendarNames) { enabled ->
                session.options { it.copy(calendarNames = enabled) }
            }
            Toggle("Mostrar fotos en el resumen del día", options.calendarPhotos) { enabled ->
                session.options { it.copy(calendarPhotos = enabled) }
            }
            Toggle("Mostrar leyenda", options.calendarLegend) { enabled ->
                session.options { it.copy(calendarLegend = enabled) }
            }
            Toggle("Mostrar capas menstruales por perfil", options.menstrualLayers) { enabled ->
                session.options { it.copy(menstrualLayers = enabled) }
            }
        }
        Panel(Modifier.fillMaxWidth()) {
            Text("Catálogos", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ catalog = true }) { Text("Lugares") }
                OutlinedButton({ catalog = false }) { Text("Actividades") }
            }
        }
        Panel(Modifier.fillMaxWidth()) {
            Text("Seguridad", style = MaterialTheme.typography.titleMedium)
            if (Build.VERSION.SDK_INT >= 30) Toggle("Usar sólo la credencial del dispositivo", policy.credentialOnly) { credential ->
                external.reauthenticate { session.updatePolicy { it.copy(credentialOnly = credential) } }
            }
            Choice("Bloqueo al salir", policy.graceSeconds, listOf(0, 30, 60, 300),
                { if (it == 0) "Inmediato" else if (it < 60) "$it segundos" else "${it / 60} min" },
                Modifier.fillMaxWidth()) { seconds -> session.updatePolicy { it.copy(graceSeconds = seconds) } }
            Toggle("Permitir capturas en primer plano", policy.allowCapture) { enabled ->
                if (enabled) captureWarning = true else session.updatePolicy { it.copy(allowCapture = false) }
            }
            OutlinedButton(external.lock) { Text("Bloquear ahora") }
        }
        CsvPanel(journal, session, external)
        BackupPanel(journal, session, policy, external) { frequency ->
            session.options { it.copy(reminder = frequency) }
            if (frequency != Reminder.OFF && Build.VERSION.SDK_INT >= 33) {
                external.beginning()
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        Panel(Modifier.fillMaxWidth()) {
            Text("Datos del dispositivo", style = MaterialTheme.typography.titleMedium)
            TextButton({ wipe = true }) { Text("Eliminar todos los datos", color = MaterialTheme.colorScheme.error) }
        }
        Panel(Modifier.fillMaxWidth()) {
            Text("Acerca de Privé", style = MaterialTheme.typography.titleMedium)
            Text("Versión 1.1.0 · Diario personal para Android")
            Text("Funciona sin cuenta ni conexión. Los registros y las fotos se guardan cifrados en este dispositivo.")
            Text("Interfaz en Kotlin y Jetpack Compose. Almacenamiento con Room y SQLCipher.")
            Text("Uso privado. Las bibliotecas conservan sus licencias de origen.", style = MaterialTheme.typography.bodySmall)
            Text(CYCLE_NOTICE, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (captureWarning) Confirm("¿Permitir capturas?", "Las capturas o grabaciones que hagas pueden incluir textos y fotos del diario.",
        "Permitir", { captureWarning = false }) {
        captureWarning = false
        session.updatePolicy { it.copy(allowCapture = true) }
    }
    if (wipe) {
        var confirmation by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { wipe = false }, title = { Text("¿Borrar el diario de este dispositivo?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Se eliminarán perfiles, fotos, catálogos, encuentros y ajustes. Las copias externas permanecen disponibles.")
                    OutlinedTextField(confirmation, { confirmation = it }, label = { Text("Escribe BORRAR para confirmar") }, singleLine = true)
                }
            }, confirmButton = {
                TextButton({
                    wipe = false
                    external.reauthenticate { session.reset(external.lock) }
                }, enabled = confirmation == "BORRAR") { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
            }, dismissButton = { TextButton({ wipe = false }) { Text("Cancelar") } })
    }
}

@Composable
private fun BackupPanel(
    journal: Journal, session: JournalSession, policy: DevicePolicy, external: ExternalActions,
    reminder: (Reminder) -> Unit
) {
    var mode by remember { mutableStateOf<BackupMode?>(null) }
    var passwordDialog by remember { mutableStateOf(false) }
    var pickedUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var sending by remember { mutableStateOf(false) }
    val progress by session.progress.collectAsStateWithLifecycle()

    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        external.ending()
        if (uri != null && mode != null) {
            pickedUri = uri
            passwordDialog = true
        } else mode = null
    }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        external.ending()
        sending = false
        val password = session.takeExportPassword()
        if (uri != null && password != null) session.backup(BackupMode.CREATE, uri, password)
        else {
            password?.fill('\u0000')
            if (uri != null) session.notice = "La sesión cambió. Crea de nuevo el respaldo."
        }
        mode = null
    }

    fun start(kind: BackupMode) {
        external.reauthenticate {
            mode = kind
            if (kind == BackupMode.CREATE) passwordDialog = true
            else {
                external.beginning()
                open.launch(arrayOf("*/*"))
            }
        }
    }

    Panel(Modifier.fillMaxWidth()) {
        Text("Respaldo y restauración", style = MaterialTheme.typography.titleMedium)
        Text(policy.lastBackup?.let {
            "Último respaldo · ${it.localTimestamp()} · " +
                if (policy.lastBackupVerified) "verificado" else "verificación del archivo guardado pendiente"
        } ?: "Aún no hay respaldos creados en este dispositivo.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ start(BackupMode.CREATE) }) { Text("Crear respaldo") }
            OutlinedButton({ start(BackupMode.CHECK) }) { Text("Verificar") }
            OutlinedButton({ start(BackupMode.RESTORE) }) { Text("Restaurar") }
        }
        Choice("Recordatorio", journal.options.reminder, Reminder.entries, Reminder::label, Modifier.fillMaxWidth(), reminder)
    }

    val active = mode
    if (passwordDialog && active != null) BackupPassword(active,
        cancel = { passwordDialog = false; mode = null; pickedUri = null }
    ) { password ->
        passwordDialog = false
        if (active == BackupMode.CREATE) {
            session.retainExportPassword(password)
            sending = true
            external.beginning()
            val timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("uuuu-MM-dd_HHmm", MX))
            create.launch("Prive_$timestamp.prive")
        } else {
            val uri = pickedUri
            if (uri != null) session.backup(active, uri, password) else password.fill('\u0000')
            mode = null
            pickedUri = null
        }
    }

    val summary = session.backupSummary
    if (summary != null && !passwordDialog && !sending && progress == null) {
        val replace = journal.people.isNotEmpty() || journal.encounters.isNotEmpty() ||
            journal.places.isNotEmpty() || journal.activities.isNotEmpty() || journal.options != Options()
        AlertDialog(onDismissRequest = session::clearBackup, title = {
            Text(if (session.restoreReady) "Restaurar este respaldo" else "Respaldo verificado")
        }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val time = Instant.parse(summary.createdUtc).toEpochMilli()
                Text("${time.localTimestamp()} · Esquema ${summary.schema} · Privé ${summary.app}")
                Text("${summary.counts["people"]} perfiles · ${summary.counts["encounters"]} encuentros")
                Text("${summary.counts["photos"]} fotos · ${summary.counts["periods"]} registros menstruales")
                if (session.restoreReady && replace) {
                    Text("La restauración reemplazará los datos de este dispositivo.")
                    TextButton({ start(BackupMode.CREATE) }) { Text("Crear un respaldo de seguridad") }
                }
            }
        }, confirmButton = {
            if (session.restoreReady) TextButton(session::applyRestore) {
                Text(if (replace) "Reemplazar y restaurar" else "Restaurar")
            } else TextButton(session::clearBackup) { Text("Cerrar") }
        }, dismissButton = {
            if (session.restoreReady) TextButton(session::clearBackup) { Text("Cancelar") }
        })
    }
}

@Composable
private fun BackupPassword(mode: BackupMode, cancel: () -> Unit, use: (CharArray) -> Unit) {
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    val create = mode == BackupMode.CREATE
    val enabled = if (create) password.length >= 12 && confirmation == password else password.isNotEmpty()
    AlertDialog(onDismissRequest = cancel, title = { Text(mode.title) }, text = {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (create) Text("Usa una frase de al menos 12 caracteres. Si la pierdes, el respaldo será irrecuperable.")
            val keyboard = KeyboardOptions(keyboardType = KeyboardType.Password)
            OutlinedTextField(password, { password = it.take(256) }, label = { Text("Contraseña del respaldo") },
                singleLine = true, keyboardOptions = keyboard, visualTransformation = PasswordVisualTransformation())
            if (create) OutlinedTextField(confirmation, { confirmation = it.take(256) },
                label = { Text("Repetir contraseña") }, singleLine = true, keyboardOptions = keyboard,
                visualTransformation = PasswordVisualTransformation(),
                isError = confirmation.isNotEmpty() && confirmation != password)
        }
    }, confirmButton = {
        TextButton({
            val secret = password.toCharArray()
            password = ""
            confirmation = ""
            use(secret)
        }, enabled = enabled) { Text(if (create) "Elegir destino" else "Comprobar archivo") }
    }, dismissButton = { TextButton(cancel) { Text("Cancelar") } })
}
