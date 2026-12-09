package com.vanlinux.prive

import com.vanlinux.prive.data.*
import com.vanlinux.prive.domain.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class DomainTest {
    private val a = Person(alias = "A")
    private val b = Person(alias = "B")
    private val c = Person(alias = "C")
    private val x = ActivityType(name = "X")
    private val y = ActivityType(name = "Y")
    private val place = Place(name = "Sitio de prueba")
    private val day = LocalDate.of(2024, 2, 29)

    private fun fixture(): Journal {
        val encounters = listOf(
            Encounter(date = day.toString(), placeId = place.id, protection = Protection.YES, rating = 5),
            Encounter(date = day.toString(), protection = Protection.NO),
            Encounter(date = "2024-03-01", protection = Protection.PARTIAL, rating = 3),
            Encounter(date = "2024-03-04", protection = Protection.NOT_APPLICABLE, rating = 4),
            Encounter(date = "2024-03-09")
        )
        val people = listOf(listOf(a, b), listOf(a), listOf(c), listOf(a), listOf(b))
        val activities = listOf(listOf(x, y), listOf(x), listOf(y), listOf(x), listOf(y))
        return Journal(listOf(a, b, c), listOf(place), listOf(x, y), encounters,
            encounters.zip(people).flatMap { (e, members) -> members.map { EncounterPerson(e.id, it.id) } },
            encounters.zip(activities).flatMap { (e, kinds) -> kinds.map { EncounterActivity(e.id, it.id) } })
    }

    @Test
    fun statisticalDenominatorsMatchTheSpecification() {
        val data = statistics(fixture(), Filters(span = Span.ALL))
        assertEquals(5, data.count)
        assertEquals(3, data.people)
        assertEquals(mapOf(a.id to 3, b.id to 2, c.id to 1), data.byPerson)
        assertEquals(6, data.byPerson.values.sum())
        assertEquals(3, data.byActivity[x.id])
        assertEquals(3, data.byActivity[y.id])
        assertEquals(60.0, data.activityRate(x.id)!!, 0.001)
        assertEquals(60.0, data.activityRate(y.id)!!, 0.001)
        assertEquals(4.0, data.rating!!, 0.001)
        assertEquals(3, data.rated.size)
        assertEquals(3, data.eligibleProtection)
        assertEquals(100.0 / 3.0, data.fullProtectionRate!!, 0.001)
        assertEquals(listOf(1, 1, 1, 1, 1), data.byProtection.values.toList())
        assertTrue(0L in data.recurrenceDays)
        assertTrue(data.recurrenceMinutes.isEmpty())
        assertTrue(data.buckets.any { it.encounters == 0 })
    }

    @Test
    fun combinedFiltersAndEmptyIntervals() {
        val journal = fixture()
        val filtered = statistics(journal, Filters(span = Span.CUSTOM, from = day, to = day,
            people = setOf(a.id), place = place.id, activity = y.id, protection = Protection.YES, rating = 5))
        assertEquals(1, filtered.count)
        assertEquals(2, filtered.people)
        assertEquals(5.0, filtered.rating!!, 0.001)
        val empty = statistics(journal, Filters(span = Span.DAY, reference = day.minusDays(1)))
        assertEquals(0, empty.count)
        assertEquals(0, empty.people)
        assertNull(empty.rating)
        assertNull(empty.fullProtectionRate)
        assertNull(empty.activityRate(x.id))
    }

    @Test
    fun calendarAndWeeksCrossLeapDayAndYears() {
        val leap = monthGrid(YearMonth.of(2024, 2), true)
        assertEquals(LocalDate.of(2024, 1, 29), leap.first())
        assertEquals(29, leap.count { it.monthValue == 2 })
        assertEquals(28, monthGrid(YearMonth.of(2025, 2), true).count { it.monthValue == 2 })
        assertEquals(LocalDate.of(2023, 12, 31), monthGrid(YearMonth.of(2024, 1), false).first())
        val week = Filters(span = Span.WEEK, reference = LocalDate.of(2025, 1, 1)).dates(true)!!
        assertEquals(LocalDate.of(2024, 12, 30), week.start)
        assertEquals(LocalDate.of(2025, 1, 5), week.endInclusive)
    }

    @Test
    fun cycleStatisticsUseInclusiveDatesAndExcludeOtherBleeding() {
        val starts = listOf("2024-01-01", "2024-01-29", "2024-02-27", "2024-03-26")
        val periods = starts.map { Period(personId = a.id, start = it, end = LocalDate.parse(it).plusDays(4).toString()) } +
            Period(personId = a.id, start = "2024-03-30", kind = Bleeding.OTHER)
        val report = cycleReport(periods, MenstrualSettings(a.id, predictions = true), LocalDate.of(2024, 4, 3))
        assertEquals(3, report.cycle!!.count)
        assertEquals(28.0, report.cycle.median, 0.001)
        assertEquals(kotlin.math.sqrt(1.0 / 3.0), report.cycle.deviation!!, 0.001)
        assertEquals(5.0, report.bleeding!!.mean, 0.001)
        assertEquals(9L, report.day)
        val estimate = report.prediction!!
        assertEquals(LocalDate.of(2024, 4, 23), estimate.next)
        assertEquals(LocalDate.of(2024, 4, 24), estimate.periodRange.endInclusive)
        assertEquals(LocalDate.of(2024, 4, 9), estimate.ovulation)
        assertEquals(LocalDate.of(2024, 4, 4), estimate.fertile.start)
        assertEquals(LocalDate.of(2024, 4, 10), estimate.fertile.endInclusive)
        assertFalse(estimate.preliminary)
    }

    @Test
    fun estimatesPauseWhenAppropriate() {
        val last = Period(personId = a.id, start = "2024-03-01")
        val today = LocalDate.of(2024, 3, 18)
        val settings = MenstrualSettings(a.id, predictions = true)
        assertNull(cycleReport(listOf(last), settings, today).prediction)
        assertTrue(cycleReport(listOf(last), settings.copy(typicalCycle = 30), today).prediction!!.preliminary)
        assertNull(cycleReport(listOf(last), settings.copy(typicalCycle = 30, hormonal = true), today).prediction)
        assertNull(cycleReport(listOf(last), settings.copy(typicalCycle = 30, regularity = Regularity.IRREGULAR), today).prediction)
        assertNull(cycleReport(listOf(last), settings.copy(typicalCycle = 30), today.plusDays(31)).prediction)
        val short = cycleReport(listOf(last), settings.copy(typicalCycle = 16), today).prediction!!
        assertEquals(LocalDate.of(2024, 3, 1), short.fertile.start)
        assertEquals(LocalDate.of(2024, 3, 1), short.fertileRange.start)
    }

    @Test
    fun rejectsInvalidRelationsRangesAndDetailScopes() {
        val sample = fixture()
        validateJournal(sample)
        assertThrows(RuleViolation::class.java) { validateJournal(sample.copy(people = listOf(a))) }
        val first = sample.entries.first()
        validate(first.copy(details = listOf(ProtectionDetail(encounterId = first.encounter.id,
            activityId = y.id, status = Protection.NOT_APPLICABLE))))
        assertThrows(RuleViolation::class.java) { validate(first.copy(encounter = first.encounter.copy(rating = 0))) }
        assertThrows(RuleViolation::class.java) { validationDate("2023-02-29") }
        assertThrows(RuleViolation::class.java) {
            validate(first.copy(details = listOf(ProtectionDetail(encounterId = first.encounter.id,
                activityId = x.id, status = Protection.NO))))
        }
        assertEquals("lugar dos", nameKey("  Lugar\u00a0 Dos  "))
    }
}
