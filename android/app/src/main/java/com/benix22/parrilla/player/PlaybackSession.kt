package com.benix22.parrilla.player

import com.benix22.parrilla.data.Channel
import com.benix22.parrilla.data.HistoryItem
import com.benix22.parrilla.data.Section
import com.benix22.parrilla.data.SeriesRef

/** Qué se está reproduciendo y en qué contexto (canal, película o capítulo de una serie). Sin Android. */
class PlaybackSession {
    var current: Channel? = null
        private set
    var section = Section.LIVE
        private set
    var isVod = false
        private set

    /** Canal que se veía antes del actual. */
    var previousLive: Channel? = null
        private set

    private var series: Channel? = null
    private var episodes: List<Channel> = emptyList()

    fun start(ch: Channel, sec: Section) {
        val old = current
        if (old != null && !isVod && sec == Section.LIVE && old.url != ch.url) previousLive = old
        current = ch
        section = sec
        isVod = sec != Section.LIVE
    }

    fun stop() {
        current = null
        isVod = false
    }

    fun setEpisodes(series: Channel, episodes: List<Channel>) {
        this.series = series
        this.episodes = episodes
    }

    /** Llega la lista completa de capítulos de una serie que se empezó a ver suelta, desde el inicio. */
    fun completeEpisodes(seriesUrl: String, all: List<Channel>) {
        if (currentSeries?.url == seriesUrl && all.any { it.url == current?.url }) episodes = all
    }

    private fun index(): Int {
        val url = current?.url ?: return -1
        return episodes.indexOfFirst { it.url == url }
    }

    /** Capítulo anterior (-1) o siguiente (+1) al actual, si lo hay. */
    fun episode(delta: Int): Channel? {
        val i = index()
        return if (i < 0) null else episodes.getOrNull(i + delta)
    }

    /** Serie a la que pertenece lo que se reproduce, o null si no es un capítulo. */
    val currentSeries: Channel? get() = if (isVod && index() >= 0) series else null

    /** Título de lo que se reproduce; en un capítulo, con el nombre de la serie. */
    val title: String
        get() {
            val c = current ?: return ""
            val s = currentSeries ?: return c.name
            return s.name + " · " + c.name
        }

    val logo: String
        get() {
            val c = current ?: return ""
            return currentSeries?.logo?.takeIf { it.isNotBlank() } ?: c.logo
        }

    val seriesRef: SeriesRef? get() = currentSeries?.let { SeriesRef(it.name, it.url) }

    fun asHistory(now: Long): HistoryItem = HistoryItem(current?.url ?: "", title, logo, section, seriesRef, now)
}
