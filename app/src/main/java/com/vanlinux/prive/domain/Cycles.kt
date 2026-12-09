package com.vanlinux.prive.domain

import com.vanlinux.prive.data.Bleeding
import com.vanlinux.prive.data.MenstrualSettings
import com.vanlinux.prive.data.Period
import com.vanlinux.prive.data.Regularity
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToLong
import kotlin.math.sqrt

const val CYCLE_NOTICE = "Las predicciones son estimaciones basadas en fechas y pueden ser inexactas. No confirman la ovulación ni identifican días seguros para evitar un embarazo. No sustituyen métodos anticonceptivos ni asesoramiento profesional."

data class DurationSummary(
    val count: Int, val mean: Double, val median: Double, val deviation: Double?,
    val minimum: Long, val maximum: Long
) {
    val spread = maximum - minimum
}

data class CyclePrediction(
    val next: LocalDate,
    val periodRange: ClosedRange<LocalDate>,
    val ovulation: LocalDate,
    val fertile: ClosedRange<LocalDate>,
    val fertileRange: ClosedRange<LocalDate>,
    val preliminary: Boolean
)

data class CycleReport(
    val last: LocalDate?,
    val day: Long?,
    val cycle: DurationSummary?,
    val bleeding: DurationSummary?,
    val prediction: CyclePrediction?,
    val explanation: String
)

fun durationSummary(values: List<Long>): DurationSummary? {
    if (values.isEmpty()) return null
    val sorted = values.sorted()
    val mean = sorted.average()
    val median = (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2.0
    val deviation = if (values.size < 2) null else sqrt(sorted.sumOf { (it - mean) * (it - mean) } / (values.size - 1))
    return DurationSummary(values.size, mean, median, deviation, sorted.first(), sorted.last())
}

fun cycleReport(periods: List<Period>, settings: MenstrualSettings?, today: LocalDate): CycleReport {
    val actual = periods.filter { it.kind == Bleeding.MENSTRUAL && LocalDate.parse(it.start) <= today }
        .sortedBy { it.start }
    val starts = actual.map { LocalDate.parse(it.start) }
    val last = starts.lastOrNull()
    val lengths = starts.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b) }.takeLast(6)
    val cycle = durationSummary(lengths)
    val bleeding = durationSummary(actual.mapNotNull { p ->
        p.end?.let { ChronoUnit.DAYS.between(LocalDate.parse(p.start), LocalDate.parse(it)) + 1 }
    }.takeLast(6))
    val day = last?.let { ChronoUnit.DAYS.between(it, today) + 1 }
    fun unavailable(message: String) = CycleReport(last, day, cycle, bleeding, null, message)
    if (settings?.predictions != true) return unavailable("Estimaciones desactivadas en este perfil.")
    if (last == null) return unavailable("Registra una menstruación para contar con una fecha de referencia.")
    if (settings.hormonal) return unavailable("Estimaciones en pausa por el patrón hormonal reportado.")
    if (settings.regularity == Regularity.IRREGULAR || lengths.any { it !in 15..60 } ||
        (cycle != null && cycle.spread > 8)) {
        return unavailable("Estimaciones en pausa por variación del historial o irregularidad reportada.")
    }
    val preliminary = lengths.size < 3
    val typical = settings.typicalCycle?.takeIf { it in 15..60 }?.toLong()
    val center = if (!preliminary && cycle != null) cycle.median.roundToLong() else typical
    if (center == null) return unavailable("Se requieren tres intervalos completos o una duración típica entre 15 y 60 días.")
    if (preliminary && lengths.any { kotlin.math.abs(it - center) > 8 }) {
        return unavailable("La duración típica difiere de los intervalos registrados. Registra más ciclos.")
    }
    val low = if (preliminary) minOf(center, cycle?.minimum ?: center) else checkNotNull(cycle).minimum
    val high = if (preliminary) maxOf(center, cycle?.maximum ?: center) else checkNotNull(cycle).maximum
    if (today > last.plusDays(high + 7)) return unavailable("Actualiza el historial para estimar de nuevo.")
    val next = last.plusDays(center)
    val ovulation = next.minusDays(14)
    val range = last.plusDays(low)..last.plusDays(high)
    return CycleReport(last, day, cycle, bleeding,
        CyclePrediction(next, range, ovulation, maxOf(last, ovulation.minusDays(5))..ovulation.plusDays(1),
            maxOf(last, range.start.minusDays(21))..range.endInclusive.minusDays(9), preliminary),
        if (preliminary) "Estimación preliminar de baja certeza, basada en la duración declarada."
        else "Estimación a partir de la mediana de hasta seis ciclos completos.")
}

fun bleedingOn(period: Period, date: LocalDate): Boolean =
    date >= LocalDate.parse(period.start) && date <= LocalDate.parse(period.end ?: period.start)
