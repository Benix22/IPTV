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

    fun recents(section: Section): List<Recent> = prefs.recents(section.key)

    fun hasRecents(): Boolean = Section.values().any { recents(it).isNotEmpty() }

    fun addRecent(section: Section, r: Recent) = prefs.addRecent(section.key, r)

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
