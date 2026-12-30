package com.benix22.parrilla.catalog

import com.benix22.parrilla.data.CatalogSettings
import com.benix22.parrilla.data.Channel
import com.benix22.parrilla.data.Section

/** Qué lista se está viendo y con qué filtro: sección, categoría, orden, ocultas y favoritos. Sin Android. */
class Catalog(
    private val settings: CatalogSettings,
    private val isFav: (String) -> Boolean,
    private val continueWatching: (Section) -> List<Channel>,
    private val hasVod: () -> Boolean
) {
    companion object {
        const val ALL = "Todos"
        const val CONT = "▶ Continuar viendo"
        const val SORT_PROVIDER = 0
        const val SORT_NAME = 1
        const val SORT_NEWEST = 2
    }

    var section = Section.LIVE
    var favView = false

    /** Canales en directo; se conservan siempre en memoria. */
    var live: List<Channel> = emptyList()
    private val vod = HashMap<Section, List<Channel>>()

    /** Todo lo de la vista actual, sin filtrar por categoría. */
    var all: List<Channel> = emptyList()
        private set

    /** Lo que se ve en la rejilla. */
    var shown: List<Channel> = emptyList()
        private set

    /** La lista sin contar la búsqueda: es la que recorre el cambio de canal con el mando. */
    private var browsed: List<Channel> = emptyList()
    var groups: List<String> = listOf(ALL)
        private set
    var groupIndex = 0
        private set

    private var counts: Map<String, Int> = emptyMap()

    val group: String get() = groups.getOrElse(groupIndex) { ALL }
    val isContinue: Boolean get() = group == CONT
    val isEmpty: Boolean get() = live.isEmpty() && all.isEmpty()

    /** Secciones que hay con el acceso configurado. */
    val sections: List<Section>
        get() = if (hasVod()) listOf(Section.LIVE, Section.MOVIES, Section.SERIES) else listOf(Section.LIVE)

    val hidden: Set<String> get() = settings.hiddenGroups(section.key)

    fun cached(sec: Section): List<Channel>? = if (sec == Section.LIVE) live else vod[sec]

    fun store(sec: Section, list: List<Channel>) {
        if (sec == Section.LIVE) live = list else vod[sec] = list
    }

    fun clearVod() = vod.clear()

    /** Suelta las listas de las otras secciones; se vuelven a leer del archivo si hacen falta. */
    fun trimMemory() {
        vod.keys.retainAll(setOf(section))
    }

    /** Pone una lista en pantalla y calcula sus categorías. */
    fun load(list: List<Channel>) {
        if (favView) {
            all = list.filter { isFav(it.url) }
            groups = sections.map { it.label }
            groupIndex = sections.indexOf(section).coerceAtLeast(0)
        } else {
            all = list
            val hid = hidden
            val names = list.map { it.group }.distinct().filter { it !in hid }
                .sortedWith(String.CASE_INSENSITIVE_ORDER)
            groups = (if (section == Section.LIVE) listOf(ALL) else listOf(ALL, CONT)) + names
            val last = if (section == Section.LIVE) groups.indexOf(settings.lastGroup) else 0
            groupIndex = last.coerceAtLeast(0)
            counts = list.groupingBy { it.group }.eachCount()
        }
        filter()
    }

    /** Vista vacía mientras se descarga una sección. */
    fun clear() {
        all = emptyList()
        shown = emptyList()
        browsed = emptyList()
        groups = listOf(ALL)
        groupIndex = 0
    }

    fun selectGroup(i: Int) {
        if (i !in groups.indices) return
        groupIndex = i
        if (section == Section.LIVE) settings.lastGroup = groups[i]
        filter()
    }

    fun filter() {
        val g = group
        shown = when {
            favView -> sorted(all)
            g == CONT -> continueWatching(section)
            g == ALL -> hidden.let { hid -> sorted(if (hid.isEmpty()) all else all.filter { it.group !in hid }) }
            else -> sorted(all.filter { it.group == g })
        }
        browsed = shown
    }

    /** Cuántos hay en una categoría; null si no se sabe sin cargar más listas. */
    fun countOf(i: Int): Int? = when (val g = groups.getOrNull(i)) {
        null -> null
        ALL -> if (favView) null else hidden.let { hid -> counts.entries.sumOf { if (it.key in hid) 0 else it.value } }
        CONT -> continueWatching(section).size
        else -> if (favView) null else counts[g]
    }

    fun showHits(hits: List<Channel>) {
        shown = hits
    }

    /** Tras quitar un favorito desde la propia vista de favoritos. */
    fun dropRemovedFavs() {
        all = all.filter { isFav(it.url) }
    }

    /** Orden que se aplica de verdad (los canales no tienen fecha de novedad). */
    val sortMode: Int
        get() = settings.sortMode(section.key)
            .let { if (section == Section.LIVE && it == SORT_NEWEST) SORT_PROVIDER else it }

    private fun sorted(l: List<Channel>): List<Channel> = when (sortMode) {
        SORT_NAME -> l.sortedWith { a, b -> a.name.trim().compareTo(b.name.trim(), ignoreCase = true) }
        SORT_NEWEST -> l.sortedByDescending { it.added }
        else -> l
    }

    /** Si la categoría abierta no contiene ese canal, pasa a la suya. Devuelve true si cambió. */
    fun revealGroupOf(url: String): Boolean {
        if (favView || shown.any { it.url == url }) return false
        val target = all.firstOrNull { it.url == url }?.group ?: return false
        val i = groups.indexOf(target)
        if (i < 0) return false
        selectGroup(i)
        return true
    }

    fun indexOf(url: String?): Int = shown.indexOfFirst { it.url == url }

    /** Canal anterior o siguiente al que suena, dando la vuelta al llegar al final. */
    fun neighbour(url: String?, delta: Int): Channel? {
        // Lo elegido en una búsqueda puede ser de otra categoría: entonces se recorre la sección entera.
        val list = if (browsed.any { it.url == url } || all.none { it.url == url }) browsed else all
        if (list.isEmpty()) return null
        val i = list.indexOfFirst { it.url == url }
        val n = if (i < 0) (if (delta > 0) 0 else list.size - 1) else (i + delta + list.size) % list.size
        return list[n]
    }

    /** Número de canal, contando desde 1 en el orden del proveedor. */
    fun numberOf(ch: Channel): Int = live.indexOfFirst { it.url == ch.url } + 1
}
