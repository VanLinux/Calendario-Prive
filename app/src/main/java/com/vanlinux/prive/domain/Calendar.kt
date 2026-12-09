package com.vanlinux.prive.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

fun monthGrid(month: YearMonth, mondayFirst: Boolean): List<LocalDate> {
    val start = month.atDay(1)
    val firstDay = if (mondayFirst) DayOfWeek.MONDAY else DayOfWeek.SUNDAY
    val first = start.with(TemporalAdjusters.previousOrSame(firstDay))
    val rows = (start.dayOfWeek.value - firstDay.value + 7) % 7 + month.lengthOfMonth()
    return List(((rows + 6) / 7) * 7) { first.plusDays(it.toLong()) }
}
