package com.orderlist.ai.ui.components

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val indonesian = Locale.forLanguageTag("id-ID")

fun formatOrderDate(millis: Long): String =
    SimpleDateFormat("dd MMM yyyy", indonesian).format(Date(millis))

fun formatOrderDateTime(millis: Long): String =
    SimpleDateFormat("dd MMM yyyy · HH:mm", indonesian).format(Date(millis))

fun formatRelative(millis: Long): String {
    val diff = System.currentTimeMillis() - millis
    val minutes = diff / 60_000
    return when {
        minutes < 1 -> "baru saja"
        minutes < 60 -> "$minutes menit lalu"
        minutes < 60 * 24 -> "${minutes / 60} jam lalu"
        minutes < 60 * 24 * 7 -> "${minutes / (60 * 24)} hari lalu"
        else -> formatOrderDate(millis)
    }
}

fun formatBytes(bytes: Long): String = when {
    bytes <= 0 -> "0 KB"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> String.format(Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
}
