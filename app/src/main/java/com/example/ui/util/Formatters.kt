package com.example.ui.util

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val indianLocale = Locale.Builder().setLanguage("en").setRegion("IN").build()

fun formatInrFromPaise(paise: Long, includeDecimals: Boolean = true): String {
  val rupees = paise / 100.0
  val formatter =
    NumberFormat.getCurrencyInstance(indianLocale).apply {
      minimumFractionDigits = if (includeDecimals) 2 else 0
      maximumFractionDigits = if (includeDecimals) 2 else 0
    }
  return formatter.format(rupees)
}

fun formatIndianInteger(value: Int): String {
  return NumberFormat.getIntegerInstance(indianLocale).format(value)
}

fun formatShortTimestamp(epochMs: Long): String {
  if (epochMs <= 0L) return "Not saved yet"
  val formatter = SimpleDateFormat("dd MMM yyyy, hh:mm a", indianLocale)
  return formatter.format(Date(epochMs))
}

/**
 * Parses a decimal INR string (e.g. "125.50" or "450") into exact integer paise.
 * Returns null if blank, invalid, negative, or exceeding 2 decimal places.
 */
fun parseRupeesToPaise(raw: String): Long? {
  val cleaned = raw.trim().replace(",", "")
  if (cleaned.isEmpty()) return null
  return runCatching {
    val decimal = BigDecimal(cleaned)
    if (decimal.signum() < 0) return null
    val scaled = decimal.setScale(2, RoundingMode.UNNECESSARY)
    scaled.multiply(BigDecimal(100)).longValueExact()
  }.getOrNull()
}

fun formatPaiseForInput(paise: Long?): String {
  if (paise == null || paise <= 0L) return ""
  val rupees = BigDecimal(paise).divide(BigDecimal(100)).stripTrailingZeros()
  return rupees.toPlainString()
}

fun formatSignedBalanceInr(paise: Long): String {
  return when {
    paise > 0L -> "${formatInrFromPaise(paise)} Dr"
    paise < 0L -> "${formatInrFromPaise(-paise)} Cr"
    else -> "${formatInrFromPaise(0L)} Settled"
  }
}

fun formatFileSize(bytes: Long): String {
  if (bytes <= 0L) return "File"
  val kb = bytes / 1024.0
  return when {
    kb < 1024 -> String.format(indianLocale, "%.0f KB", kb.coerceAtLeast(1.0))
    else -> String.format(indianLocale, "%.1f MB", kb / 1024.0)
  }
}
