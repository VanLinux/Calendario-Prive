package com.vanlinux.prive.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vanlinux.prive.PriveApp
import com.vanlinux.prive.backup.BackupService
import com.vanlinux.prive.backup.Manifest
import com.vanlinux.prive.backup.PreparedBackup
import com.vanlinux.prive.data.*
import com.vanlinux.prive.domain.Filters
import com.vanlinux.prive.security.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.time.LocalDate
import java.time.ZoneId

enum class BackupMode(val title: String) {
    CREATE("Crear respaldo"), CHECK("Verificar respaldo"), RESTORE("Restaurar respaldo")
}

class JournalSession(
    context: Context,
    private val database: JournalDatabase,
    private val databaseKey: ByteArray,
    private val photoKey: ByteArray,
    initialJournal: Journal
) {
    private val app = context.applicationContext as PriveApp
    private val sessionJob = SupervisorJob()
    private val scope = CoroutineScope(sessionJob + Dispatchers.Main.immediate)
    val repository = JournalRepository(database, PhotoCrypt(photoKey))
    private val backup = BackupService(app, repository)
    val journal = repository.changes.flowOn(Dispatchers.IO)
        .catch { notice = "No se pudo actualizar el diario cifrado." }
        .stateIn(scope, SharingStarted.Eagerly, initialJournal)
    val progress = MutableStateFlow<String?>(null)
    var notice by mutableStateOf<String?>(null)
    var draft by mutableStateOf<Entry?>(null)
    var duplicateDraft by mutableStateOf(false)
    var calendarMonth by mutableStateOf(java.time.YearMonth.now())
    var calendarDay by mutableStateOf(LocalDate.now())
    var calendarPerson by mutableStateOf<String?>(null)
    var entryId by mutableStateOf<String?>(null)
    var filters by mutableStateOf(Filters())
    var profileId by mutableStateOf<String?>(null)
    var backupSummary by mutableStateOf<Manifest?>(null)
        private set
    var restoreReady by mutableStateOf(false)
        private set
    private var prepared: PreparedBackup? = null
    private var exportPassword: CharArray? = null

    fun retainExportPassword(password: CharArray) {
        exportPassword?.fill('\u0000')
        exportPassword = password
    }

    fun takeExportPassword(): CharArray? = exportPassword.also { exportPassword = null }
    private var task: Job? = null

    fun startDraft(day: LocalDate, personId: String? = null) {
        duplicateDraft = false
        draft = Entry(Encounter(date = day.toString()), listOfNotNull(personId).toSet())
    }

    fun duplicate(entry: Entry) {
        duplicateDraft = true
        if (entry.people.isEmpty()) {
            notice = "Elige una persona para guardar una copia de un encuentro anonimizado."
        }
        draft = Entry(
            Encounter(date = LocalDate.now().toString(), placeId = entry.encounter.placeId, notes = entry.encounter.notes),
            entry.people, entry.activities
        )
    }

    fun updatePolicy(transform: (DevicePolicy) -> DevicePolicy) {
        work("Guardando…", { app.devicePolicy.updateData(transform) })
    }

    fun options(change: (Options) -> Options) {
        work("Guardando preferencias…", {
            val old = repository.snapshot().options
            val next = change(old)
            repository.options(next)
            if (old.reminder != next.reminder) BackupReminder.schedule(app, next.reminder)
        })
    }

    fun storeDraft(onSuccess: () -> Unit) {
        val edited = draft ?: return
        val record = edited.encounter
        val old = journal.value.entryById[record.id]?.encounter
        val dateZone = when {
            record.time == null -> null
            old?.time == record.time -> old.zone
            else -> ZoneId.systemDefault().id
        }
        val updating = edited.copy(encounter = record.copy(
            zone = dateZone,
            anonymous = record.anonymous && edited.people.isEmpty(),
            updatedAt = maxOf(record.updatedAt, System.currentTimeMillis())
        ))
        work("Guardando encuentro…", { repository.saveEntry(updating) }, {
            draft = null
            notice = "Encuentro guardado."
            onSuccess()
        })
    }

    fun backup(mode: BackupMode, uri: Uri, password: CharArray) {
        if (task?.isActive == true) {
            password.fill('\u0000')
            return
        }
        if (mode != BackupMode.CREATE) clearBackup()
        work("Preparando respaldo…", {
            try {
                if (mode == BackupMode.CREATE) {
                    val verified = backup.export(uri, password) { progress.value = it }
                    val savedDate = try {
                        app.devicePolicy.updateData { it.copy(
                            lastBackup = System.currentTimeMillis(), lastBackupVerified = verified
                        ) }
                        true
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        false
                    }
                    val status = if (verified) "Respaldo creado y verificado." else
                        "Respaldo creado. El proveedor no permitió volver a verificarlo."
                    notice = if (savedDate) status else "$status No se pudo guardar la fecha en Ajustes."
                } else {
                    val candidate = backup.inspect(uri, password) { progress.value = it }
                    if (mode == BackupMode.CHECK) {
                        candidate.use { backupSummary = it.manifest }
                    } else {
                        prepared = candidate
                        backupSummary = candidate.manifest
                        restoreReady = true
                    }
                }
            } finally {
                password.fill('\u0000')
            }
        })
    }

    fun applyRestore() {
        val source = prepared ?: return
        work("Restaurando datos…", {
            try {
                backup.restore(source)
                val reminder = runCatching { BackupReminder.schedule(app, source.journal.options.reminder) }
                notice = if (reminder.isSuccess) "Respaldo restaurado." else
                    "Respaldo restaurado. Revisa el recordatorio en Ajustes."
                profileId = null
                filters = Filters()
                draft = null
            } finally {
                clearBackup()
            }
        })
    }

    fun clearBackup() {
        runCatching { prepared?.close() }
        prepared = null
        restoreReady = false
        backupSummary = null
    }

    fun reset(onSuccess: () -> Unit) {
        work("Eliminando los datos…", {
            repository.reset()
            BackupReminder.schedule(app, Reminder.OFF)
            app.devicePolicy.updateData { DevicePolicy() }
        }, {
            clearBackup()
            draft = null
            notice = "Se eliminaron los datos del dispositivo."
            onSuccess()
        })
    }

    fun cancelOperation() { task?.cancel() }

    fun <T> work(
        label: String,
        operation: suspend () -> T,
        success: (T) -> Unit = {},
        onError: (String) -> Unit = { notice = it }
    ) {
        if (task?.isActive == true) return
        progress.value = label
        task = scope.launch {
            try {
                success(operation())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: RuleViolation) {
                onError(error.message ?: "Revisa los datos e inténtalo de nuevo.")
            } catch (_: Exception) {
                onError("No se pudo completar la operación. Comprueba el archivo, el espacio disponible y vuelve a intentarlo.")
            } finally {
                progress.value = null
            }
        }
    }

    fun close() {
        sessionJob.cancel()
        takeExportPassword()?.fill('\u0000')
        draft = null
        profileId = null
        backupSummary = null
        notice = null
        CoroutineScope(Dispatchers.IO).launch {
            sessionJob.join()
            runCatching { prepared?.close() }
            database.close()
            databaseKey.fill(0)
            photoKey.fill(0)
        }
    }
}

class MainModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PriveApp
    val policy = app.devicePolicy.data.catch { emit(DevicePolicy()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, DevicePolicy())
    var session by mutableStateOf<JournalSession?>(null)
        private set
    var opening by mutableStateOf(false)
        private set
    var lockMessage by mutableStateOf<String?>(null)
    private var unlockJob: Job? = null
    private var expiry: Job? = null
    private var backgroundTime: Long? = null
    private var grace = 0L
    var external = false

    fun unlock() {
        if (session != null || opening) return
        opening = true
        lockMessage = null
        unlockJob = viewModelScope.launch {
            var opened: JournalSession? = null
            try {
                withContext(Dispatchers.IO) {
                    val secret = VaultKeys(app).unwrap()
                    val databaseKey = secret.copyOfRange(0, 32)
                    val photoKey = secret.copyOfRange(32, 64)
                    secret.fill(0)
                    var database: JournalDatabase? = null
                    try {
                        database = JournalDatabase.open(app, databaseKey)
                        val initial = JournalRepository(database, PhotoCrypt(photoKey)).snapshot()
                        opened = JournalSession(app, database, databaseKey, photoKey, initial)
                    } finally {
                        if (opened == null) {
                            database?.close()
                            databaseKey.fill(0)
                            photoKey.fill(0)
                        }
                    }
                }
                session = opened
                opened = null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: android.security.keystore.UserNotAuthenticatedException) {
                lockMessage = "La credencial expiró. Vuelve a desbloquear."
            } catch (_: Exception) {
                lockMessage = "El diario cifrado sigue cerrado. Comprueba la credencial del dispositivo. Si la clave perdió validez, necesitarás un respaldo en una instalación nueva."
            } finally {
                opened?.close()
                opening = false
            }
        }
    }

    fun background() {
        if (session == null && !opening) return
        val seconds = if (external) 180L else policy.value.graceSeconds.toLong()
        if (seconds <= 0) {
            lock()
            return
        }
        backgroundTime = android.os.SystemClock.elapsedRealtime()
        grace = seconds * 1000
        expiry?.cancel()
        expiry = viewModelScope.launch {
            delay(grace)
            lock()
        }
    }

    fun foreground() {
        expiry?.cancel()
        val since = backgroundTime
        if (since != null && android.os.SystemClock.elapsedRealtime() - since >= grace) lock()
        backgroundTime = null
    }

    fun lock() {
        expiry?.cancel()
        backgroundTime = null
        external = false
        unlockJob?.cancel()
        val current = session
        session = null
        current?.close()
    }

    override fun onCleared() {
        lock()
        super.onCleared()
    }
}
