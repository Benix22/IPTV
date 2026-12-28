package com.benix22.parrilla.player

import android.os.Handler
import com.benix22.parrilla.data.EpgItem
import com.benix22.parrilla.data.PlaylistRepo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** Guía del canal (Ahora / Después). Solo con acceso Xtream; guarda 2 minutos en memoria. */
class EpgGuide(private val repo: PlaylistRepo, private val ui: Handler) {
    private val io = Executors.newSingleThreadExecutor()
    private val cache = HashMap<String, Pair<Long, String>>()

    fun load(url: String, cb: (String) -> Unit) {
        if (!url.contains("/live/") || !repo.xtreamMode()) return
        val c = cache[url]
        if (c != null && System.currentTimeMillis() - c.first < 120000) {
            cb(c.second)
            return
        }
        try {
            io.execute {
                val t = try {
                    epgText(repo.shortEpg(url), System.currentTimeMillis() / 1000)
                } catch (e: Exception) {
                    ""
                }
                ui.post {
                    cache[url] = Pair(System.currentTimeMillis(), t)
                    cb(t)
                }
            }
        } catch (e: Exception) {
            // la actividad se está cerrando
        }
    }

    fun shutdown() {
        io.shutdownNow()
    }
}

private fun hm(sec: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(sec * 1000))

fun epgText(list: List<EpgItem>, now: Long): String {
    val up = list.filter { it.end > now }.sortedBy { it.start }
    if (up.isEmpty()) return ""
    val a = up[0]
    val sb = StringBuilder(if (a.start <= now) "Ahora: " else "A continuación: ")
    sb.append(a.title).append(" (").append(hm(a.start)).append("–").append(hm(a.end)).append(")")
    up.getOrNull(1)?.let { sb.append("\nDespués: ").append(it.title).append(" (").append(hm(it.start)).append(")") }
    return sb.toString()
}
