package com.neveloopp.mochat.ui.screens

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val spanish = Locale("es")

fun clock(at: Long): String = SimpleDateFormat("HH:mm", spanish).format(Date(at))

private fun dayKey(at: Long) = Calendar.getInstance().run {
    timeInMillis = at
    get(Calendar.YEAR) * 1000 + get(Calendar.DAY_OF_YEAR)
}

fun sameDay(a: Long, b: Long) = dayKey(a) == dayKey(b)

fun day(at: Long): String = when {
    sameDay(at, System.currentTimeMillis()) -> "Hoy"
    sameDay(at, System.currentTimeMillis() - 86_400_000) -> "Ayer"
    else -> SimpleDateFormat("d 'de' MMMM", spanish).format(Date(at))
}

fun stamp(at: Long): String = if (sameDay(at, System.currentTimeMillis())) clock(at) else SimpleDateFormat("d/M", spanish).format(Date(at))

fun duration(millis: Long): String = "%d:%02d".format(millis / 60000, millis / 1000 % 60)

fun weight(bytes: Long): String = when {
    bytes >= 1_048_576 -> "%.1f MB".format(bytes / 1_048_576.0)
    else -> "${maxOf(1, bytes / 1024)} KB"
}
