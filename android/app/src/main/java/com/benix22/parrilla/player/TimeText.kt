package com.benix22.parrilla.player

/** Milisegundos como 1:02:03 o 2:03. */
fun timeText(ms: Long): String {
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/** «posición / duración»; sin duración conocida, solo la posición. */
fun clockText(pos: Long, dur: Long): String = timeText(pos) + if (dur > 0) " / " + timeText(dur) else ""

/** Lo que queda por ver, en palabras: «39 min» o «1 h 04 min». */
fun remainingText(ms: Long): String {
    val min = ((ms + 59_999) / 60_000).coerceAtLeast(1)
    return if (min >= 60) "%d h %02d min".format(min / 60, min % 60) else "$min min"
}

private val clockDuration = Regex("(\\d+):(\\d{2}):\\d{2}")

/** Duración del proveedor («01:30:32») en palabras: «1 h 30 min». Si viene de otra forma, se deja igual. */
fun durationText(raw: String): String {
    val m = clockDuration.matchEntire(raw.trim()) ?: return raw
    val h = m.groupValues[1].toInt()
    val min = m.groupValues[2].toInt()
    return if (h > 0) "$h h $min min" else "$min min"
}
