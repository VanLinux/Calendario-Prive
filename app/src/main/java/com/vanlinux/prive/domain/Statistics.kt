package com.vanlinux.prive.domain

import com.vanlinux.prive.data.Entry
import com.vanlinux.prive.data.Journal
import com.vanlinux.prive.data.Protection
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

enum class Span(val label: String) {
    DAY("Día"), WEEK("Semana"), MONTH("Mes"), YEAR("Año"), ALL("Todo"), CUSTOM("Intervalo")
}

data class Filters(
    val span: Span = Span.MONTH,
    val reference: LocalDate = LocalDate.now(),
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val people: Set<String> = emptySet(),
    val place: String? = null,
    val activity: String? = null,
    val protection: Protection? = null,
    val rating: Int? = null,
    val query: String = ""
) {
    fun dates(mondayFirst: Boolean): ClosedRange<LocalDate>? = when (span) {
        Span.ALL -> null
        Span.DAY -> reference..reference
        Span.WEEK -> {
            val start = reference.with(TemporalAdjusters.previousOrSame(
                if (mondayFirst) DayOfWeek.MONDAY else DayOfWeek.SUNDAY
            ))
            start..start.plusDays(6)
        }
        Span.MONTH -> YearMonth.from(reference).let { it.atDay(1)..it.atEndOfMonth() }
        Span.YEAR -> reference.withDayOfYear(1)..reference.withMonth(12).withDayOfMonth(31)
        Span.CUSTOM -> (from ?: reference)..(to ?: reference)
    }
}

data class Bucket(val start: LocalDate, val end: LocalDate, val encounters: Int, val people: Int)

class Statistics(val entries: List<Entry>, val range: ClosedRange<LocalDate>?, mondayFirst: Boolean) {
    val count = entries.size
    val people = entries.flatMapTo(mutableSetOf()) { it.people }.size
    val byPerson = entries.flatMap { it.people }.groupingBy { it }.eachCount()
    val byActivity = entries.flatMap { it.activities }.groupingBy { it }.eachCount()
    val byPlace = entries.groupingBy { it.encounter.placeId }.eachCount()
    val byProtection = Protection.entries.associateWith { state -> entries.count { it.encounter.protection == state } }
    val rated = entries.mapNotNull { it.encounter.rating }
    val rating = rated.takeIf { it.isNotEmpty() }?.average()
    val byRating = (1..5).associateWith { stars -> rated.count { it == stars } } + (0 to count - rated.size)
    val eligibleProtection = listOf(Protection.YES, Protection.NO, Protection.PARTIAL)
        .sumOf { byProtection.getValue(it) }
    val fullProtectionRate = eligibleProtection.takeIf { it > 0 }
        ?.let { 100.0 * byProtection.getValue(Protection.YES) / it }
    val dayCounts = entries.groupingBy { it.encounter.day() }.eachCount()
    val weekdays = DayOfWeek.entries.associateWith { day ->
        dayCounts.entries.filter { it.key.dayOfWeek == day }.sumOf { it.value }
    }
    val recurrenceDays = entries.map { it.encounter.day() }.sorted().zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b) }
    val recurrenceMinutes = entries.mapNotNull { entry ->
        val record = entry.encounter
        record.time?.let { local ->
            ZonedDateTime.of(record.day(), LocalTime.parse(local), ZoneId.of(record.zone)).toInstant()
        }
    }.sorted().zipWithNext { a, b -> ChronoUnit.MINUTES.between(a, b) }

    val buckets: List<Bucket> = buckets(entries, range, mondayFirst)

    fun activityRate(id: String): Double? =
        count.takeIf { it > 0 }?.let { 100.0 * (byActivity[id] ?: 0) / it }
}

fun statistics(journal: Journal, filters: Filters): Statistics {
    val dates = filters.dates(journal.options.mondayFirst)
    val query = filters.query.trim()
    val entries = journal.entries.asSequence().filter { item ->
        val e = item.encounter
        (dates == null || e.day() in dates) &&
            (filters.people.isEmpty() || item.people.any { it in filters.people }) &&
            (filters.place == null || (e.placeId ?: "") == filters.place) &&
            (filters.activity == null || filters.activity in item.activities) &&
            (filters.protection == null || filters.protection == e.protection) &&
            (filters.rating == null || filters.rating == (e.rating ?: 0)) &&
            (query.isBlank() || e.notes.contains(query, true) ||
                journal.placeById[e.placeId]?.name?.contains(query, true) == true ||
                item.people.any {
                    val person = journal.personById[it]
                    person?.alias?.contains(query, true) == true || person?.fullName?.contains(query, true) == true
                } || item.activities.any { journal.activityById[it]?.name?.contains(query, true) == true })
    }.distinctBy { it.encounter.id }.toList()
    return Statistics(entries, dates, journal.options.mondayFirst)
}

private fun buckets(entries: List<Entry>, explicit: ClosedRange<LocalDate>?, mondayFirst: Boolean): List<Bucket> {
    val first = explicit?.start ?: entries.minOfOrNull { it.encounter.day() } ?: return emptyList()
    val last = explicit?.endInclusive ?: entries.maxOfOrNull { it.encounter.day() } ?: return emptyList()
    val distance = ChronoUnit.DAYS.between(first, last)
    if (distance < 0) return emptyList()
    val firstDay = if (mondayFirst) DayOfWeek.MONDAY else DayOfWeek.SUNDAY
    fun startOf(day: LocalDate): LocalDate = when {
        distance <= 41 -> day
        distance <= 185 -> day.with(TemporalAdjusters.previousOrSame(firstDay))
        distance <= 1_095 -> day.withDayOfMonth(1)
        else -> day.withDayOfYear(1)
    }
    fun next(day: LocalDate): LocalDate = when {
        distance <= 41 -> day.plusDays(1)
        distance <= 185 -> day.plusWeeks(1)
        distance <= 1_095 -> day.plusMonths(1)
        else -> day.plusYears(1)
    }
    val byBucket = entries.groupBy { startOf(it.encounter.day()) }
    return buildList {
        var start = startOf(first)
        while (start <= last) {
            val following = next(start)
            val group = byBucket[start].orEmpty()
            val people = group.flatMapTo(mutableSetOf()) { it.people }
            add(Bucket(maxOf(first, start), minOf(last, following.minusDays(1)), group.size, people.size))
            start = following
        }
    }
}
