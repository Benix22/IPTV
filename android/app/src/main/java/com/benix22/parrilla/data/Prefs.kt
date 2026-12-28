package com.benix22.parrilla.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

const val DEFAULT_UA = "VLC/3.0.20 LibVLC/3.0.20"

/** Lee un array JSON de URLs (el mismo formato que guarda la web de Parrilla). */
fun parseFavs(raw: String): MutableSet<String> {
    val out = LinkedHashSet<String>()
    if (raw.isEmpty()) return out
    try {
        val a = JSONArray(raw)
        for (i in 0 until a.length()) out.add(a.getString(i))
    } catch (e: Exception) {
        // formato no válido: se ignora
    }
    return out
}

/** Posición guardada de una película o episodio. */
class Progress(
    val url: String,
    val name: String,
    val logo: String,
    val section: String,
    val pos: Long,
    val dur: Long,
    val ts: Long,
    val series: SeriesRef? = null
)

/** Lo que el catálogo necesita recordar. Separado de Prefs para poder probarlo sin Android. */
interface CatalogSettings {
    var lastGroup: String
    fun sortMode(key: String): Int
    fun hiddenGroups(key: String): MutableSet<String>
}

class Prefs(context: Context) : CatalogSettings {
    private val sp = context.getSharedPreferences("parrilla", Context.MODE_PRIVATE)

    private fun str(key: String, def: String = ""): String = sp.getString(key, def) ?: def
    private fun put(key: String, value: String) {
        sp.edit().putString(key, value).apply()
    }

    var listUrl: String
        get() = str("listUrl")
        set(v) = put("listUrl", v)

    var serverUrl: String
        get() = str("serverUrl")
        set(v) = put("serverUrl", v)

    var token: String
        get() = str("token")
        set(v) = put("token", v)

    var xtreamServer: String
        get() = str("xtreamServer")
        set(v) = put("xtreamServer", v)

    var xtreamUser: String
        get() = str("xtreamUser")
        set(v) = put("xtreamUser", v)

    var xtreamPass: String
        get() = str("xtreamPass")
        set(v) = put("xtreamPass", v)

    var userAgent: String
        get() = str("userAgent", DEFAULT_UA).ifBlank { DEFAULT_UA }
        set(v) = put("userAgent", v)

    var lastUrl: String
        get() = str("lastUrl")
        set(v) = put("lastUrl", v)

    override var lastGroup: String
        get() = str("lastGroup")
        set(v) = put("lastGroup", v)

    var prefAudio: String
        get() = str("prefAudio")
        set(v) = put("prefAudio", v)

    /** "" = sin preferencia, "off" = sin subtítulos, o el idioma elegido. */
    var prefSubs: String
        get() = str("prefSubs")
        set(v) = put("prefSubs", v)

    var resizeMode: Int
        get() = sp.getInt("resizeMode", 0)
        set(v) {
            sp.edit().putInt("resizeMode", v).apply()
        }

    override fun sortMode(key: String): Int = sp.getInt("sort_$key", 0)

    fun setSortMode(key: String, v: Int) {
        sp.edit().putInt("sort_$key", v).apply()
    }

    override fun hiddenGroups(key: String): MutableSet<String> = parseFavs(str("hidden_$key"))

    fun setHiddenGroups(key: String, s: Set<String>) {
        put("hidden_$key", JSONArray(s.toList()).toString())
    }

    fun loadProgress(): List<Progress> {
        val out = ArrayList<Progress>()
        try {
            val a = JSONArray(str("progress", "[]"))
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(
                    Progress(
                        o.getString("u"), o.optString("n"), o.optString("l"), o.optString("s"),
                        o.optLong("p"), o.optLong("d"), o.optLong("t"), readSeries(o)
                    )
                )
            }
        } catch (e: Exception) {
            // datos no válidos: se empieza de cero
        }
        return out
    }

    private fun storeProgress(list: List<Progress>) {
        val a = JSONArray()
        for (p in list.sortedByDescending { it.ts }.take(60)) {
            a.put(
                JSONObject().put("u", p.url).put("n", p.name).put("l", p.logo)
                    .put("s", p.section).put("p", p.pos).put("d", p.dur).put("t", p.ts).putSeries(p.series)
            )
        }
        put("progress", a.toString())
    }

    fun progressFor(url: String): Progress? = loadProgress().firstOrNull { it.url == url }

    fun saveProgress(p: Progress) {
        storeProgress(loadProgress().filter { it.url != p.url } + p)
    }

    fun removeProgress(url: String) {
        val cur = loadProgress()
        if (cur.any { it.url == url }) storeProgress(cur.filter { it.url != url })
    }

    fun isSeen(url: String): Boolean = parseFavs(str("seen")).contains(url)

    fun markSeen(url: String) {
        val s = parseFavs(str("seen"))
        if (s.add(url)) {
            val l = s.toList().takeLast(3000)
            put("seen", JSONArray(l).toString())
        }
    }

    fun clearProgress() = put("progress", "[]")

    private fun readSeries(o: JSONObject): SeriesRef? =
        o.optString("su").takeIf { it.isNotEmpty() }?.let { SeriesRef(o.optString("sn"), it) }

    private fun JSONObject.putSeries(s: SeriesRef?): JSONObject =
        if (s == null) this else put("sn", s.name).put("su", s.url)

    private fun readHistory(key: String, section: Section?): List<HistoryItem> {
        val out = ArrayList<HistoryItem>()
        try {
            val a = JSONArray(str(key, "[]"))
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val sec = section ?: Section.values().first { it.key == o.getString("s") }
                out.add(
                    HistoryItem(
                        o.getString("u"), o.optString("n"), o.optString("l"), sec, readSeries(o), o.optLong("t")
                    )
                )
            }
        } catch (e: Exception) {
            // datos no válidos: se empieza de cero
        }
        return out
    }

    /** Lo visto, de más a menos reciente. La primera vez parte de los «recientes» de versiones anteriores. */
    fun loadHistory(): List<HistoryItem> =
        if (sp.contains("history")) readHistory("history", null)
        else Section.values().flatMap { readHistory("recent_" + it.key, it) }

    fun saveHistory(list: List<HistoryItem>) {
        val a = JSONArray()
        for (x in list) {
            a.put(
                JSONObject().put("u", x.url).put("n", x.name).put("l", x.logo)
                    .put("s", x.section.key).put("t", x.at).putSeries(x.series)
            )
        }
        put("history", a.toString())
    }

    fun loadFavs(): MutableSet<String> = parseFavs(str("favs"))

    fun saveFavs(f: Set<String>) {
        put("favs", JSONArray(f.toList()).toString())
    }
}
