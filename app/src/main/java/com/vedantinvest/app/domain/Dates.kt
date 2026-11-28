package com.vedantinvest.app.domain

import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale

// Dates and money, shown the way the website shows them

val zone: ZoneId get() = ZoneId.systemDefault()

fun today(): LocalDate = LocalDate.now(zone)

fun Date.toLocalDate(): LocalDate = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()

fun LocalDate.toDate(): Date = Date.from(atStartOfDay(zone).toInstant())

/** End of a calendar day, as the website stores task deadlines */
fun LocalDate.endOfDay(): Date = Date.from(atTime(23, 59, 59).atZone(zone).toInstant())

private val ISO_PREFIX = Regex("""^(\d{4})-(\d{1,2})-(\d{1,2})""")
private val FALLBACK_FORMATS = listOf("dd/MM/yyyy", "d/M/yyyy", "dd-MM-yyyy", "dd MMM yyyy", "MMM dd, yyyy", "MMMM d, yyyy")
    .map { DateTimeFormatter.ofPattern(it, Locale.ENGLISH) }

/**
 * A stored date (usually yyyy-MM-dd) as a calendar day, or null. Like the website's
 * parseExpiryDate: yyyy-MM-dd is read as a local date, not UTC.
 */
fun parseDay(value: String?): LocalDate? {
    val trimmed = value?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    ISO_PREFIX.find(trimmed)?.let { m ->
        return runCatching {
            LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        }.getOrNull()
    }
    for (format in FALLBACK_FORMATS) {
        runCatching { return LocalDate.parse(trimmed, format) }
    }
    return null
}

fun daysBetween(from: LocalDate, to: LocalDate): Long = ChronoUnit.DAYS.between(from, to)

private val dayFormat = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH)
private val dayTimeFormat = DateTimeFormatter.ofPattern("dd MMM yyyy, h:mm a", Locale.ENGLISH)
private val isoFormat = DateTimeFormatter.ISO_LOCAL_DATE

fun LocalDate.display(): String = format(dayFormat)
fun LocalDate.iso(): String = format(isoFormat)
fun Date.displayDay(): String = toLocalDate().display()
fun Date.displayDayTime(): String = Instant.ofEpochMilli(time).atZone(zone).format(dayTimeFormat)

/** A stored date shown as "05 Mar 2026", or the text as stored if it isn't a date */
fun displayStoredDate(value: String?): String = parseDay(value)?.display() ?: value.orEmpty().ifBlank { "—" }

private val rupeeFormat: NumberFormat = NumberFormat.getNumberInstance(Locale("en", "IN")).apply {
    minimumFractionDigits = 0
    maximumFractionDigits = 2
}

/** "₹1,23,456" (paise shown only when there are any) */
fun rupees(amount: Double): String = "₹" + rupeeFormat.format(amount)

/** "₹1,23,456.00", as on commission statements */
fun rupeesExact(amount: Double): String = "₹" + NumberFormat.getNumberInstance(Locale("en", "IN")).apply {
    minimumFractionDigits = 2
    maximumFractionDigits = 2
}.format(amount)
