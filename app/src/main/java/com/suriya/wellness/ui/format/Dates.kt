package com.suriya.wellness.ui.format

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** First day of the week containing [date], for the owner's week-start setting. */
fun weekStartOf(date: LocalDate, weekStart: DayOfWeek): LocalDate =
    date.with(TemporalAdjusters.previousOrSame(weekStart))

fun LocalDate.shortDayName(): String = dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())

fun LocalDate.fullDayName(): String = dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())

fun LocalDate.mediumDate(): String = format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

fun LocalDate.fullDate(): String = format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))

fun Long.shortTime(zone: java.time.ZoneId): String =
    java.time.Instant.ofEpochMilli(this).atZone(zone).toLocalTime()
        .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
