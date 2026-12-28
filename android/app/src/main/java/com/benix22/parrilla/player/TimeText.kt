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
