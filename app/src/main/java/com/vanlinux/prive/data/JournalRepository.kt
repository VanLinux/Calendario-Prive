package com.vanlinux.prive.data

import androidx.room.withTransaction
import com.vanlinux.prive.security.PhotoCrypt
import com.vanlinux.prive.security.PhotoInput
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.map
import java.time.LocalDate

class JournalRepository(private val db: JournalDatabase, private val photoCrypt: PhotoCrypt) {
    private val dao = db.journal()
    private val tables = arrayOf("people", "places", "activities", "encounters", "encounter_people",
        "encounter_activities", "protection_details", "menstrual_settings", "periods", "photos", "preferences")

    val changes = db.invalidationTracker.createFlow(*tables, emitInitialState = true).map { snapshot() }

    suspend fun snapshot(): Journal = db.withTransaction { snapshotInTransaction() }

    private suspend fun snapshotInTransaction() = Journal(
        dao.people(), dao.places(), dao.activities(), dao.encounters(), dao.participants(),
        dao.assignments(), dao.details(), dao.tracking(), dao.periods(), dao.photos(), dao.options() ?: Options()
    )

    suspend fun <T> exportSnapshot(write: suspend (Journal, suspend (String) -> ByteArray) -> T): T =
        db.withTransaction {
            write(snapshotInTransaction()) { id -> checkNotNull(photo(id)) }
        }

    suspend fun photo(id: String): ByteArray? = dao.photoBytes(id)?.let { photoCrypt.open(id, it) }

    suspend fun savePerson(person: Person, photo: PhotoInput? = null, removePhoto: Boolean = false) {
        validate(person)
        db.withTransaction {
            dao.save(person)
            if (photo != null || removePhoto) dao.deletePhoto(person.id)
            if (photo != null) {
                val metadata = photo.asset(person.id)
                putPhoto(metadata, photo.bytes)
            }
        }
    }

    suspend fun archivePerson(id: String, archive: Boolean) {
        db.withTransaction {
            val current = checkNotNull(dao.person(id))
            dao.save(current.copy(archived = archive, updatedAt = maxOf(current.updatedAt, System.currentTimeMillis())))
        }
    }

    suspend fun erasePerson(id: String, eraseExclusive: Boolean) {
        db.withTransaction {
            val now = System.currentTimeMillis()
            for (encounterId in dao.exclusiveEncounters(id)) {
                if (eraseExclusive) dao.deleteEncounter(encounterId) else dao.anonymize(encounterId, now)
            }
            dao.deletePerson(id)
        }
    }

    suspend fun savePlace(row: Place) {
        validate(row)
        db.withTransaction {
            rule(!dao.duplicatePlace(row.nameKey, row.id), "Ya existe un lugar con ese nombre. Puedes reactivarlo desde Ajustes.")
            dao.save(row)
        }
    }

    suspend fun saveActivity(row: ActivityType) {
        validate(row)
        db.withTransaction {
            rule(!dao.duplicateActivity(row.nameKey, row.id), "Ya existe una actividad con ese nombre. Puedes reactivarla desde Ajustes.")
            dao.save(row)
        }
    }

    suspend fun deletePlace(id: String) = db.withTransaction {
        rule(dao.placeUse(id) == 0, "El lugar tiene encuentros vinculados. Puedes archivarlo.")
        dao.deletePlace(id)
    }

    suspend fun deleteActivity(id: String) = db.withTransaction {
        rule(dao.activityUse(id) == 0, "La actividad tiene encuentros vinculados. Puedes archivarla.")
        dao.deleteActivity(id)
    }

    suspend fun saveEntry(entry: Entry) {
        validate(entry)
        val encounter = entry.encounter
        db.withTransaction {
            val prior = dao.encounter(encounter.id)
            rule(encounter.day() <= LocalDate.now() || prior?.date == encounter.date,
                "Elige hoy o una fecha anterior.")
            rule(!encounter.anonymous || prior?.anonymous == true, "Vincula al menos un perfil.")
            dao.save(encounter)
            dao.clearDetails(encounter.id)
            dao.clearParticipants(encounter.id)
            dao.clearAssignments(encounter.id)
            dao.putParticipants(entry.people.map { EncounterPerson(encounter.id, it) })
            dao.putAssignments(entry.activities.map { EncounterActivity(encounter.id, it) })
            dao.putDetails(entry.details)
        }
    }

    suspend fun deleteEncounter(id: String) = dao.deleteEncounter(id)

    suspend fun saveTracking(settings: MenstrualSettings) = db.withTransaction {
        validate(settings)
        rule(dao.person(settings.personId)?.tracking == true, "Activa el seguimiento voluntario en el perfil.")
        dao.save(settings)
    }

    suspend fun savePeriod(period: Period) {
        validate(period)
        db.withTransaction {
            val today = LocalDate.now().toString()
            val others = dao.periodsFor(period.personId)
            val old = others.find { it.id == period.id }
            rule(dao.person(period.personId)?.tracking == true, "Activa el seguimiento voluntario en el perfil.")
            rule((period.start <= today || period.start == old?.start) &&
                (period.end == null || period.end <= today || period.end == old?.end),
                "Elige fechas de hoy o anteriores.")
            rule(others.none {
                it.id != period.id && it.kind == period.kind &&
                    it.start <= (period.end ?: period.start) && period.start <= (it.end ?: it.start)
            }, "Hay un registro del mismo tipo que se superpone con estas fechas.")
            dao.save(period)
        }
    }

    suspend fun deletePeriod(id: String) = dao.deletePeriod(id)

    suspend fun clearCycles(personId: String) = db.withTransaction {
        dao.deletePeriods(personId)
        dao.deleteTracking(personId)
    }

    suspend fun options(options: Options) {
        validate(options)
        dao.save(options)
    }

    suspend fun replace(journal: Journal, photo: suspend (PhotoAsset) -> ByteArray) {
        validateJournal(journal)
        db.withTransaction {
            clear()
            dao.putPeople(journal.people)
            dao.putPlaces(journal.places)
            dao.putActivities(journal.activities)
            dao.putEncounters(journal.encounters)
            dao.putParticipants(journal.participants)
            dao.putAssignments(journal.assignments)
            dao.putDetails(journal.details)
            dao.putTracking(journal.tracking)
            dao.putPeriods(journal.periods)
            dao.save(journal.options)
            for (asset in journal.photos) {
                currentCoroutineContext().ensureActive()
                val clear = photo(asset)
                try {
                    putPhoto(asset, clear)
                } finally {
                    clear.fill(0)
                }
            }
            currentCoroutineContext().ensureActive()
        }
    }

    private suspend fun putPhoto(asset: PhotoAsset, bytes: ByteArray) {
        validatePhoto(asset)
        rule(bytes.size == asset.byteCount, "La foto está incompleta.")
        val ciphertext = photoCrypt.seal(asset.id, bytes)
        val check = photoCrypt.open(asset.id, ciphertext)
        try {
            rule(check.contentEquals(bytes), "No se pudo verificar la foto guardada.")
        } finally {
            check.fill(0)
        }
        dao.save(PhotoRow(asset.id, asset.personId, asset.width, asset.height, asset.byteCount, asset.sha256, ciphertext))
    }

    suspend fun reset() = db.withTransaction { clear() }

    private suspend fun clear() {
        dao.clearEncounters()
        dao.clearPeople()
        dao.clearActivities()
        dao.clearPlaces()
        dao.clearOptions()
    }
}
