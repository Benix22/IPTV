package com.benix22.parrilla.data

/** Lo personal del usuario: favoritos, progreso, vistos y últimos vistos. */
class Library(
    private val prefs: Prefs,
    private val onFavsChanged: (Set<String>) -> Unit
) {
    private var favs: MutableSet<String> = prefs.loadFavs()

    fun isFav(url: String): Boolean = favs.contains(url)

    fun toggleFav(url: String) {
        if (!favs.add(url)) favs.remove(url)
        prefs.saveFavs(favs)
        onFavsChanged(LinkedHashSet(favs))
    }

    /** Sustituye los favoritos por los que trae el servidor Parrilla. */
    fun replaceFavs(f: Set<String>) {
        favs = LinkedHashSet(f)
        prefs.saveFavs(favs)
    }

    fun progressFor(url: String): Progress? = prefs.progressFor(url)

    fun removeProgress(url: String) = prefs.removeProgress(url)

    fun isSeen(url: String): Boolean = prefs.isSeen(url)

    /** Punto desde el que reanudar, o 0 si apenas se empezó. */
    fun resumePos(url: String): Long {
        val p = prefs.progressFor(url) ?: return 0L
        return if (p.pos > MIN_RESUME_MS) p.pos else 0L
    }

    /** Porcentaje visto, de 0 a 100. */
    fun percent(url: String): Int {
        val p = prefs.progressFor(url) ?: return 0
        return if (p.dur > 0) (p.pos * 100 / p.dur).toInt() else 0
    }

    fun continueWatching(section: Section, group: String): List<Channel> =
        prefs.loadProgress().filter { it.section == section.key }.map { Channel(it.name, group, it.logo, it.url) }

    /** Todo lo que está a medias, empezando por lo último. */
    fun inProgress(): List<Progress> = prefs.loadProgress().sortedByDescending { it.ts }

    fun history(): List<HistoryItem> = prefs.loadHistory()

    fun addToHistory(item: HistoryItem) = prefs.saveHistory(prefs.loadHistory().withLatest(item))

    fun removeFromHistory(url: String) {
        prefs.saveHistory(prefs.loadHistory().filter { it.url != url })
        prefs.removeProgress(url)
    }

    /** Borra lo visto y lo que está a medias. Los favoritos y los capítulos marcados como vistos se quedan. */
    fun clearHistory() {
        prefs.saveHistory(emptyList())
        prefs.clearProgress()
    }

    /** Guarda dónde va la película o el episodio; si está casi acabado lo quita de «Continuar viendo». */
    fun saveProgress(p: Progress) {
        if (p.dur <= 0 || p.pos < 20000) return
        if (p.dur - p.pos < 90000 || p.pos * 100 / p.dur >= 95) {
            prefs.removeProgress(p.url)
            prefs.markSeen(p.url)
        } else {
            prefs.saveProgress(p)
        }
    }

    companion object {
        const val MIN_RESUME_MS = 15000L
    }
}
