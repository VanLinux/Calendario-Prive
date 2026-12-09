package com.vanlinux.prive.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File

@Dao
interface JournalDao {
    @Query("SELECT * FROM people ORDER BY nameKey, createdAt")
    suspend fun people(): List<Person>

    @Query("SELECT * FROM places ORDER BY nameKey")
    suspend fun places(): List<Place>

    @Query("SELECT * FROM activities ORDER BY position, nameKey")
    suspend fun activities(): List<ActivityType>

    @Query("SELECT * FROM encounters ORDER BY date DESC, time DESC, createdAt DESC")
    suspend fun encounters(): List<Encounter>

    @Query("SELECT * FROM encounter_people")
    suspend fun participants(): List<EncounterPerson>

    @Query("SELECT * FROM encounter_activities")
    suspend fun assignments(): List<EncounterActivity>

    @Query("SELECT * FROM protection_details")
    suspend fun details(): List<ProtectionDetail>

    @Query("SELECT * FROM menstrual_settings")
    suspend fun tracking(): List<MenstrualSettings>

    @Query("SELECT * FROM periods ORDER BY start DESC")
    suspend fun periods(): List<Period>

    @Query("SELECT * FROM preferences WHERE id = 1")
    suspend fun options(): Options?

    @Query("SELECT id, personId, width, height, byteCount, sha256 FROM photos ORDER BY id")
    suspend fun photos(): List<PhotoAsset>

    @Query("SELECT ciphertext FROM photos WHERE id = :id")
    suspend fun photoBytes(id: String): ByteArray?

    @Query("SELECT * FROM people WHERE id = :id")
    suspend fun person(id: String): Person?

    @Query("SELECT * FROM encounters WHERE id = :id")
    suspend fun encounter(id: String): Encounter?

    @Query("SELECT COUNT(*) FROM encounters WHERE placeId = :id")
    suspend fun placeUse(id: String): Int

    @Query("SELECT COUNT(*) FROM encounter_activities WHERE activityId = :id")
    suspend fun activityUse(id: String): Int

    @Query("SELECT EXISTS(SELECT 1 FROM places WHERE nameKey = :key AND id != :id)")
    suspend fun duplicatePlace(key: String, id: String): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM activities WHERE nameKey = :key AND id != :id)")
    suspend fun duplicateActivity(key: String, id: String): Boolean

    @Query("SELECT * FROM periods WHERE personId = :id")
    suspend fun periodsFor(id: String): List<Period>

    @Upsert suspend fun save(row: Person)
    @Upsert suspend fun save(row: Place)
    @Upsert suspend fun save(row: ActivityType)
    @Upsert suspend fun save(row: Encounter)
    @Upsert suspend fun save(row: MenstrualSettings)
    @Upsert suspend fun save(row: Period)
    @Upsert suspend fun save(row: Options)
    @Insert suspend fun save(row: PhotoRow)

    @Insert suspend fun putPeople(rows: List<Person>)
    @Insert suspend fun putPlaces(rows: List<Place>)
    @Insert suspend fun putActivities(rows: List<ActivityType>)
    @Insert suspend fun putEncounters(rows: List<Encounter>)
    @Insert suspend fun putParticipants(rows: List<EncounterPerson>)
    @Insert suspend fun putAssignments(rows: List<EncounterActivity>)
    @Insert suspend fun putDetails(rows: List<ProtectionDetail>)
    @Insert suspend fun putTracking(rows: List<MenstrualSettings>)
    @Insert suspend fun putPeriods(rows: List<Period>)

    @Query("DELETE FROM encounter_people WHERE encounterId = :id")
    suspend fun clearParticipants(id: String)

    @Query("DELETE FROM encounter_activities WHERE encounterId = :id")
    suspend fun clearAssignments(id: String)

    @Query("DELETE FROM protection_details WHERE encounterId = :id")
    suspend fun clearDetails(id: String)

    @Query("DELETE FROM photos WHERE personId = :id")
    suspend fun deletePhoto(id: String)

    @Query("DELETE FROM people WHERE id = :id")
    suspend fun deletePerson(id: String)

    @Query("DELETE FROM places WHERE id = :id")
    suspend fun deletePlace(id: String)

    @Query("DELETE FROM activities WHERE id = :id")
    suspend fun deleteActivity(id: String)

    @Query("DELETE FROM encounters WHERE id = :id")
    suspend fun deleteEncounter(id: String)

    @Query("DELETE FROM periods WHERE id = :id")
    suspend fun deletePeriod(id: String)

    @Query("DELETE FROM periods WHERE personId = :id")
    suspend fun deletePeriods(id: String)

    @Query("DELETE FROM menstrual_settings WHERE personId = :id")
    suspend fun deleteTracking(id: String)

    @Query("""
        SELECT encounterId FROM encounter_people
        WHERE personId = :id AND (
            SELECT COUNT(*) FROM encounter_people AS other
            WHERE other.encounterId = encounter_people.encounterId
        ) = 1
    """)
    suspend fun exclusiveEncounters(id: String): List<String>

    @Query("UPDATE encounters SET anonymous = 1, updatedAt = MAX(:now, updatedAt) WHERE id = :id")
    suspend fun anonymize(id: String, now: Long)

    @Query("DELETE FROM encounters")
    suspend fun clearEncounters()

    @Query("DELETE FROM people")
    suspend fun clearPeople()

    @Query("DELETE FROM places")
    suspend fun clearPlaces()

    @Query("DELETE FROM activities")
    suspend fun clearActivities()

    @Query("DELETE FROM preferences")
    suspend fun clearOptions()
}

@Database(
    entities = [Person::class, Place::class, ActivityType::class, Encounter::class,
        EncounterPerson::class, EncounterActivity::class, ProtectionDetail::class,
        MenstrualSettings::class, Period::class, PhotoRow::class, Options::class],
    version = 1, exportSchema = true
)
abstract class JournalDatabase : RoomDatabase() {
    abstract fun journal(): JournalDao

    companion object {
        fun path(context: Context) = File(context.noBackupFilesDir, "journal.db")

        fun open(context: Context, password: ByteArray, path: File = path(context)): JournalDatabase {
            System.loadLibrary("sqlcipher")
            return Room.databaseBuilder(context, JournalDatabase::class.java, path.absolutePath)
                .openHelperFactory(SupportOpenHelperFactory(password, null, true))
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .addCallback(object : Callback() {
                    override fun onOpen(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.query("PRAGMA secure_delete=ON").use { cursor ->
                            check(cursor.moveToFirst() && cursor.getInt(0) == 1)
                        }
                    }
                }).build()
        }
    }
}
