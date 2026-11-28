package com.vedantinvest.app.data

import com.google.firebase.Timestamp
import java.util.Date

// Reading Firestore values. The website stores some numbers as text ("1,23,456") and some
// text fields as numbers, so these accept either.

fun Any?.asText(): String = when (this) {
    null -> ""
    is String -> this
    is Long, is Int -> toString()
    is Double -> if (this % 1.0 == 0.0 && kotlin.math.abs(this) < 1e15) toLong().toString() else toString()
    is Float -> toDouble().asText()
    is Boolean -> toString()
    else -> toString()
}

fun Any?.asNumberOrNull(): Double? = when (this) {
    null -> null
    is Number -> toDouble()
    is String -> replace(",", "").trim().toDoubleOrNull()
    else -> null
}

fun Any?.asBool(): Boolean = this == true

fun Any?.asDate(): Date? = when (this) {
    is Timestamp -> toDate()
    is Date -> this
    else -> null
}

@Suppress("UNCHECKED_CAST")
fun Any?.asMapList(): List<Map<String, Any?>> =
    (this as? List<*>)?.mapNotNull { it as? Map<String, Any?> } ?: emptyList()

fun Any?.asStringList(): List<String> = (this as? List<*>)?.mapNotNull { it as? String } ?: emptyList()

/** Firestore rejects nulls in places the website never writes them; drop them before saving */
fun Map<String, Any?>.withoutNulls(): Map<String, Any> =
    entries.filter { it.value != null }.associate { it.key to it.value!! }

/** A positive number from a stored amount, or null (blank, zero or not a number) */
fun Any?.positiveNumber(): Double? = asNumberOrNull()?.takeIf { it > 0 && it.isFinite() }
