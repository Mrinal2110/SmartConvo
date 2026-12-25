package com.folenzo.app.ui

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Dates the way people say them (Bru, 22 Dec): Today, Yesterday, Sunday, Last week, 8 December, 8 December 2025. */
internal fun sayDay(millis: Long, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String {
    val day = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val ago = ChronoUnit.DAYS.between(day, today)
    return when {
        ago <= 0 -> "Today"
        ago == 1L -> "Yesterday"
        ago < 7 -> day.format(DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH))
        ago < 14 -> "Last week"
        else -> day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "d MMMM" else "d MMMM yyyy", Locale.ENGLISH))
    }
}

/** The same with the time of today: Just now, 5 minutes ago, 2 hours ago, Yesterday. */
internal fun sayWhen(millis: Long, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String {
    val minutes = (now - millis) / 60_000
    val day = sayDay(millis, now, zone)
    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> if (minutes == 1L) "1 minute ago" else "$minutes minutes ago"
        day == "Today" -> (minutes / 60).let { if (it == 1L) "1 hour ago" else "$it hours ago" }
        else -> day
    }
}

/** The heading a file stands under in a long My Space: This week, Last week, then the month. */
internal fun sayGroup(millis: Long, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String {
    val day = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
    val today: LocalDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val ago = ChronoUnit.DAYS.between(day, today)
    return when {
        ago < 7 -> "This week"
        ago < 14 -> "Last week"
        else -> day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "MMMM" else "MMMM yyyy", Locale.ENGLISH))
    }
}
