package com.benix22.parrilla.history

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** «Hoy», «Ayer» o «26 dic». Vacío si no se sabe cuándo fue. */
fun dayText(at: Long, now: Long): String {
    if (at <= 0) return ""
    val midnight = Calendar.getInstance().apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    if (at >= midnight.timeInMillis) return "Hoy"
    midnight.add(Calendar.DAY_OF_MONTH, -1)
    if (at >= midnight.timeInMillis) return "Ayer"
    return SimpleDateFormat("d MMM", Locale("es")).format(Date(at)).removeSuffix(".")
}
