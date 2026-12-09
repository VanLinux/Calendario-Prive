package com.vanlinux.prive.data

import java.text.Normalizer
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

const val MAX_PHOTO_BYTES = 512 * 1024
const val MAX_PHOTO_DIMENSION = 720
const val MIN_YEAR = 1900
const val MAX_YEAR = 2199
const val MAX_NOTES = 4000
const val MAX_NAME = 100
const val MAX_RECORDS = 50_000
const val MAX_PHOTOS = 3_000
val catalogIcons = listOf("●", "◆", "■", "▲", "✦", "○")

private val spacing = Regex("[\\s\\p{Z}]+")
private val uuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
private val hash = Regex("[0-9a-f]{64}")

class RuleViolation(message: String) : IllegalArgumentException(message)

fun rule(condition: Boolean, message: String) {
    if (!condition) throw RuleViolation(message)
}

fun cleanName(value: String) = Normalizer.normalize(value, Normalizer.Form.NFKC)
    .replace(spacing, " ").trim()

fun nameKey(value: String) = cleanName(value).lowercase(Locale.ROOT)

fun validationDate(value: String): LocalDate {
    val parsed = runCatching { LocalDate.parse(value) }.getOrNull()
    rule(parsed != null && parsed.year in MIN_YEAR..MAX_YEAR && parsed.toString() == value,
        "Elige una fecha entre $MIN_YEAR y $MAX_YEAR.")
    return checkNotNull(parsed)
}

fun validateName(value: String, key: String) {
    rule(value.isNotBlank() && value == cleanName(value) && value.length <= MAX_NAME &&
        value.none { it.isISOControl() } && key == nameKey(value),
        "Escribe un nombre válido de hasta $MAX_NAME caracteres.")
}

private fun id(value: String) = rule(uuid.matches(value), "El identificador no es válido.")
private fun dates(createdAt: Long, updatedAt: Long) =
    rule(createdAt >= 0 && updatedAt >= createdAt, "La fecha interna no es válida.")

private fun color(value: Int) = rule(value in 0..4, "El color no es válido.")
private fun notes(value: String) = rule(value.length <= MAX_NOTES, "El texto excede $MAX_NOTES caracteres.")

fun validate(entry: Entry) {
    val e = entry.encounter
    id(e.id)
    dates(e.createdAt, e.updatedAt)
    validationDate(e.date)
    rule(e.rating == null || e.rating in 1..5, "Selecciona de una a cinco estrellas.")
    rule(e.time == null || runCatching { LocalTime.parse(e.time).toString() == e.time }.getOrDefault(false),
        "La hora no es válida.")
    rule(
        (e.time == null && e.zone == null) ||
            (e.time != null && e.zone != null && runCatching { ZoneId.of(e.zone) }.isSuccess),
        "La zona horaria de la hora registrada no es válida."
    )
    notes(e.notes)
    rule(entry.people.isNotEmpty() || e.anonymous, "Agrega al menos una persona.")
    rule(!e.anonymous || entry.people.isEmpty(), "Un registro identificado requiere un perfil vinculado.")
    rule(entry.activities.isNotEmpty(), "Agrega al menos una actividad.")
    rule(entry.details.size <= 250, "Se admiten hasta 250 detalles por encuentro.")
    val scopes = mutableSetOf<Pair<String?, String?>>()
    for (detail in entry.details) {
        id(detail.id)
        rule(detail.encounterId == e.id && (detail.personId != null || detail.activityId != null) &&
            (detail.personId == null || detail.personId in entry.people) &&
            (detail.activityId == null || detail.activityId in entry.activities),
            "Vincula cada detalle a una persona o actividad seleccionada.")
        rule(scopes.add(detail.personId to detail.activityId), "Ya hay un detalle para esa selección.")
        val consistent = when (e.protection) {
            Protection.UNRECORDED, Protection.PARTIAL -> true
            Protection.YES -> detail.status !in setOf(Protection.NO, Protection.PARTIAL)
            Protection.NO -> detail.status !in setOf(Protection.YES, Protection.PARTIAL)
            Protection.NOT_APPLICABLE -> detail.status in setOf(Protection.UNRECORDED, Protection.NOT_APPLICABLE)
        }
        rule(consistent, "El estado general y el detalle tienen valores incompatibles. Usa «Parcialmente» para un resultado mixto o «Sin registrar» si desconoces el resumen.")
    }
}

fun validate(person: Person) {
    id(person.id)
    validateName(person.alias, person.nameKey)
    dates(person.createdAt, person.updatedAt)
    color(person.color)
    notes(person.notes)
    rule(person.fullName.length <= 200 && person.phone.length <= 100, "Revisa el tamaño de los datos de contacto.")
}

fun validate(place: Place) {
    id(place.id)
    validateName(place.name, place.nameKey)
    color(place.color)
    notes(place.description)
    dates(place.createdAt, place.updatedAt)
    rule(place.icon in catalogIcons, "El icono no es válido.")
}

fun validate(activity: ActivityType) {
    id(activity.id)
    validateName(activity.name, activity.nameKey)
    color(activity.color)
    notes(activity.description)
    dates(activity.createdAt, activity.updatedAt)
    rule(activity.icon in catalogIcons && activity.position in 0..MAX_RECORDS, "El icono o el orden no es válido.")
}

fun validate(settings: MenstrualSettings) {
    id(settings.personId)
    rule(settings.typicalCycle == null || settings.typicalCycle in 15..90,
        "La duración típica del ciclo admite de 15 a 90 días.")
    rule(settings.typicalPeriod == null || settings.typicalPeriod in 1..30,
        "La duración típica de menstruación admite de 1 a 30 días.")
    notes(settings.notes)
    notes(settings.contraceptionNotes)
}

fun validate(period: Period) {
    id(period.id)
    id(period.personId)
    val start = validationDate(period.start)
    if (period.end != null) rule(!validationDate(period.end).isBefore(start), "El fin debe ser igual o posterior al inicio.")
    dates(period.createdAt, period.updatedAt)
    notes(period.notes)
}

fun validatePhoto(photo: PhotoAsset) {
    id(photo.id)
    id(photo.personId)
    rule(photo.width in 1..MAX_PHOTO_DIMENSION && photo.height in 1..MAX_PHOTO_DIMENSION &&
        photo.byteCount in 1..MAX_PHOTO_BYTES && hash.matches(photo.sha256),
        "La información de una foto no es válida.")
}

fun validate(options: Options) {
    rule(options.id == 1, "La configuración no es válida.")
    color(options.accent)
}

private fun <T, R> unique(items: List<T>, key: (T) -> R) {
    rule(items.size <= MAX_RECORDS && items.map(key).toSet().size == items.size,
        "El respaldo contiene duplicados o excede el límite de registros por tabla.")
}

fun validateJournal(journal: Journal) = with(journal) {
    unique(people, Person::id)
    unique(places, Place::id)
    unique(places, Place::nameKey)
    unique(activities, ActivityType::id)
    unique(activities, ActivityType::nameKey)
    unique(encounters, Encounter::id)
    unique(participants) { it.encounterId to it.personId }
    unique(assignments) { it.encounterId to it.activityId }
    unique(details, ProtectionDetail::id)
    unique(tracking, MenstrualSettings::personId)
    unique(periods, Period::id)
    unique(periods) { Triple(it.personId, it.kind, it.start) }
    unique(photos, PhotoAsset::id)
    unique(photos, PhotoAsset::personId)
    rule(photos.size <= MAX_PHOTOS, "El respaldo excede el límite de fotografías.")
    people.forEach(::validate)
    places.forEach(::validate)
    activities.forEach(::validate)
    tracking.forEach(::validate)
    periods.forEach(::validate)
    photos.forEach(::validatePhoto)
    validate(options)
    for (link in participants) {
        rule(link.encounterId in entryById && link.personId in personById, "Hay participantes sin su registro de origen.")
    }
    for (link in assignments) {
        rule(link.encounterId in entryById && link.activityId in activityById, "Hay actividades sin su registro de origen.")
    }
    rule(details.all { it.encounterId in entryById }, "Hay detalles de preservativo sin encuentro.")
    rule(tracking.all { it.personId in personById } && periods.all { it.personId in personById } &&
        photos.all { it.personId in personById }, "Hay ciclos o fotos sin un perfil.")
    for (entry in entries) {
        validate(entry)
        val place = entry.encounter.placeId
        rule(place == null || place in placeById, "Un encuentro referencia un lugar inexistente.")
    }
    for (sequence in periods.groupBy { it.personId to it.kind }.values) {
        val sorted = sequence.sortedBy { it.start }
        rule(sorted.zipWithNext().all { (first, second) -> (first.end ?: first.start) < second.start },
            "Existen periodos del mismo tipo con fechas superpuestas.")
    }
}
