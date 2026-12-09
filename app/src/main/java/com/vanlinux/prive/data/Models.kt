package com.vanlinux.prive.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()

@Serializable
enum class Protection(val label: String) {
    UNRECORDED("Sin registrar"), YES("Sí"), NO("No"),
    PARTIAL("Parcialmente"), NOT_APPLICABLE("No aplica")
}

@Serializable
enum class Appearance(val label: String) {
    SYSTEM("Sistema"), LIGHT("Claro"), DARK("Oscuro"), AMOLED("AMOLED")
}

@Serializable
enum class Regularity(val label: String) {
    UNKNOWN("Sin registrar"), REGULAR("Regular"), IRREGULAR("Irregular")
}

@Serializable
enum class Bleeding(val label: String) {
    MENSTRUAL("Menstruación"), OTHER("Sangrado no menstrual")
}

@Serializable
enum class Reminder(val label: String, val days: Long) {
    OFF("Desactivado", 0), DAILY("Diario", 1), WEEKLY("Semanal", 7), MONTHLY("Cada 30 días", 30)
}

@Serializable
@Entity(tableName = "people", indices = [Index("nameKey")])
data class Person(
    @PrimaryKey val id: String = newId(),
    val alias: String,
    val nameKey: String = nameKey(alias),
    val fullName: String = "",
    val phone: String = "",
    val notes: String = "",
    val color: Int = 0,
    val tracking: Boolean = false,
    val archived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt
)

@Serializable
@Entity(tableName = "places", indices = [Index("nameKey", unique = true)])
data class Place(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val nameKey: String = nameKey(name),
    val description: String = "",
    val color: Int = 0,
    val icon: String = "●",
    val archived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt
)

@Serializable
@Entity(tableName = "activities", indices = [Index("nameKey", unique = true)])
data class ActivityType(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val nameKey: String = nameKey(name),
    val description: String = "",
    val color: Int = 0,
    val icon: String = "●",
    val position: Int = 0,
    val archived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt
)

@Serializable
@Entity(
    tableName = "encounters",
    foreignKeys = [ForeignKey(
        entity = Place::class, parentColumns = ["id"], childColumns = ["placeId"]
    )],
    indices = [Index("date"), Index("placeId"), Index("protection"), Index("rating")]
)
data class Encounter(
    @PrimaryKey val id: String = newId(),
    val date: String,
    val time: String? = null,
    val zone: String? = null,
    val placeId: String? = null,
    val protection: Protection = Protection.UNRECORDED,
    val rating: Int? = null,
    val notes: String = "",
    val anonymous: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt
) {
    fun day(): LocalDate = LocalDate.parse(date)
}

@Serializable
@Entity(
    tableName = "encounter_people", primaryKeys = ["encounterId", "personId"],
    foreignKeys = [
        ForeignKey(entity = Encounter::class, parentColumns = ["id"], childColumns = ["encounterId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Person::class, parentColumns = ["id"], childColumns = ["personId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("personId")]
)
data class EncounterPerson(val encounterId: String, val personId: String)

@Serializable
@Entity(
    tableName = "encounter_activities", primaryKeys = ["encounterId", "activityId"],
    foreignKeys = [
        ForeignKey(entity = Encounter::class, parentColumns = ["id"], childColumns = ["encounterId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = ActivityType::class, parentColumns = ["id"], childColumns = ["activityId"])
    ],
    indices = [Index("activityId")]
)
data class EncounterActivity(val encounterId: String, val activityId: String)

@Serializable
@Entity(
    tableName = "protection_details",
    foreignKeys = [
        ForeignKey(entity = Encounter::class, parentColumns = ["id"], childColumns = ["encounterId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Person::class, parentColumns = ["id"], childColumns = ["personId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = ActivityType::class, parentColumns = ["id"], childColumns = ["activityId"])
    ],
    indices = [Index("encounterId"), Index("personId"), Index("activityId")]
)
data class ProtectionDetail(
    @PrimaryKey val id: String = newId(),
    val encounterId: String,
    val personId: String? = null,
    val activityId: String? = null,
    val status: Protection = Protection.UNRECORDED
)

@Serializable
@Entity(
    tableName = "menstrual_settings",
    foreignKeys = [ForeignKey(entity = Person::class, parentColumns = ["id"], childColumns = ["personId"], onDelete = ForeignKey.CASCADE)]
)
data class MenstrualSettings(
    @PrimaryKey val personId: String,
    val typicalCycle: Int? = null,
    val typicalPeriod: Int? = null,
    val regularity: Regularity = Regularity.UNKNOWN,
    val hormonal: Boolean = false,
    val contraceptionNotes: String = "",
    val predictions: Boolean = false,
    val notes: String = ""
)

@Serializable
@Entity(
    tableName = "periods",
    foreignKeys = [ForeignKey(entity = Person::class, parentColumns = ["id"], childColumns = ["personId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("personId", "kind", "start", unique = true)]
)
data class Period(
    @PrimaryKey val id: String = newId(),
    val personId: String,
    val kind: Bleeding = Bleeding.MENSTRUAL,
    val start: String,
    val end: String? = null,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt
)

@Serializable
data class PhotoAsset(
    val id: String = newId(), val personId: String, val width: Int, val height: Int,
    val byteCount: Int, val sha256: String
)

@Entity(
    tableName = "photos",
    foreignKeys = [ForeignKey(entity = Person::class, parentColumns = ["id"], childColumns = ["personId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("personId", unique = true)]
)
data class PhotoRow(
    @PrimaryKey val id: String, val personId: String, val width: Int, val height: Int,
    val byteCount: Int, val sha256: String, val ciphertext: ByteArray
)

@Serializable
@Entity(tableName = "preferences")
data class Options(
    @PrimaryKey val id: Int = 1,
    val appearance: Appearance = Appearance.SYSTEM,
    val accent: Int = 0,
    val mondayFirst: Boolean = true,
    val menstrualLayers: Boolean = true,
    val calendarPhotos: Boolean = false,
    val calendarNames: Boolean = true,
    val calendarLegend: Boolean = true,
    val reminder: Reminder = Reminder.OFF
)

data class Entry(
    val encounter: Encounter,
    val people: Set<String> = emptySet(),
    val activities: Set<String> = emptySet(),
    val details: List<ProtectionDetail> = emptyList()
)

data class Journal(
    val people: List<Person> = emptyList(),
    val places: List<Place> = emptyList(),
    val activities: List<ActivityType> = emptyList(),
    val encounters: List<Encounter> = emptyList(),
    val participants: List<EncounterPerson> = emptyList(),
    val assignments: List<EncounterActivity> = emptyList(),
    val details: List<ProtectionDetail> = emptyList(),
    val tracking: List<MenstrualSettings> = emptyList(),
    val periods: List<Period> = emptyList(),
    val photos: List<PhotoAsset> = emptyList(),
    val options: Options = Options()
) {
    val personById = people.associateBy { it.id }
    val placeById = places.associateBy { it.id }
    val activityById = activities.associateBy { it.id }
    val photoByPerson = photos.associateBy { it.personId }
    private val detailsByEntry = details.groupBy { it.encounterId }
    private val peopleByEntry = participants.groupBy { it.encounterId }
    private val activitiesByEntry = assignments.groupBy { it.encounterId }

    val entries = encounters.map { encounter ->
        Entry(
            encounter,
            peopleByEntry[encounter.id].orEmpty().mapTo(linkedSetOf()) { it.personId },
            activitiesByEntry[encounter.id].orEmpty().mapTo(linkedSetOf()) { it.activityId },
            detailsByEntry[encounter.id].orEmpty()
        )
    }
    val entryById = entries.associateBy { it.encounter.id }
    val entriesByDate = entries.groupBy { it.encounter.date }
    val entriesByPerson = entries.flatMap { entry -> entry.people.map { it to entry } }
        .groupBy({ it.first }, { it.second })
}
