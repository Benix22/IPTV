package com.benix22.parrilla.catalog

import android.os.Handler
import com.benix22.parrilla.data.Channel
import com.benix22.parrilla.data.Library
import com.benix22.parrilla.data.M3uParser
import com.benix22.parrilla.data.PlaylistRepo
import com.benix22.parrilla.data.Section
import com.benix22.parrilla.ui.Overlays
import java.util.concurrent.Executor

/** Carga las listas y cambia de sección, categoría o favoritos. Decide; el panel pinta. */
class CatalogController(
    private val ui: Handler,
    private val io: Executor,
    private val repo: PlaylistRepo,
    private val library: Library,
    private val catalog: Catalog,
    private val search: CatalogSearch,
    private val panel: CatalogPanel,
    private val overlays: Overlays,
    private val onViewChanged: () -> Unit,
    private val onLiveReady: () -> Unit
) {
    /** Cada cambio de vista lo aumenta: así una descarga lenta no pisa lo que se abrió después. */
    private var token = 0

    /** Arranque: enseña enseguida la copia guardada y la actualiza por detrás. */
    fun start() {
        val cached = repo.cachedText()
        if (cached == null) {
            refresh(false)
            return
        }
        io.execute {
            val list = M3uParser.parse(cached)
            ui.post { setLive(list) }
        }
        refresh(true)
    }

    /** Se cambió la configuración: se descarta lo que pueda ser de otra cuenta. */
    fun reset() {
        repo.adoptXtreamFromList()
        repo.clearVodCache()
        catalog.clearVod()
        clearSearch()
        catalog.section = Section.LIVE
        catalog.favView = false
        onViewChanged()
        refresh(false)
    }

    /** Desde Ajustes: descarga todo otra vez. Películas y series se piden al abrirlas. */
    fun reload() {
        repo.clearVodCache()
        catalog.clearVod()
        refresh(false) { overlays.osd("Listas actualizadas") }
    }

    /** Descarga de nuevo los canales en directo. */
    private fun refresh(silent: Boolean, onDone: () -> Unit = {}) {
        if (!silent) overlays.status("Descargando lista…")
        io.execute {
            try {
                val loaded = repo.download()
                val list = M3uParser.parse(loaded.text)
                ui.post {
                    loaded.favs?.let { library.replaceFavs(it) }
                    setLive(list)
                    onViewChanged()
                    onDone()
                }
            } catch (e: Exception) {
                ui.post {
                    overlays.hideSplash()
                    if (catalog.live.isEmpty()) {
                        overlays.status(
                            "No se pudo cargar la lista\n${reason(e)}\n\n" +
                                "Toca la pantalla o pulsa OK para abrir los ajustes."
                        )
                    } else if (!silent) {
                        overlays.status("No se pudo actualizar: ${reason(e)}", 4000)
                    }
                }
            }
        }
    }

    private fun setLive(list: List<Channel>) {
        catalog.live = list
        if (catalog.section != Section.LIVE) {
            overlays.hideStatus()
            return
        }
        showList(list)
        if (!catalog.favView && list.isNotEmpty()) onLiveReady()
    }

    /** Pone una lista en pantalla. */
    private fun showList(list: List<Channel>) {
        overlays.hideSplash()
        catalog.load(list)
        if (search.active) search.hits?.let { catalog.showHits(it) }
        panel.render()
        overlays.hideStatus()
        if (search.active && !catalog.favView) search.restart()
    }

    fun openSection(sec: Section) {
        clearSearch()
        catalog.favView = false
        catalog.section = sec
        onViewChanged()
        val mine = ++token
        val known = catalog.cached(sec)
        if (known != null) {
            showList(known)
            panel.focusChannel(0)
            return
        }
        catalog.clear()
        panel.render()
        panel.clearInfo()
        overlays.status("Cargando ${sec.noun}…\nLa primera vez puede tardar un poco.")
        loadVod(sec, mine) { e ->
            catalog.section = Section.LIVE
            onViewChanged()
            showList(catalog.live)
            overlays.status("No se pudieron cargar las ${sec.noun}\n${reason(e)}", 5000)
        }
    }

    fun openFavs() {
        clearSearch()
        catalog.favView = true
        openFavSection(if (catalog.section in catalog.sections) catalog.section else Section.LIVE)
    }

    private fun openFavSection(sec: Section) {
        catalog.section = sec
        onViewChanged()
        val mine = ++token
        val known = catalog.cached(sec)
        showList(known ?: emptyList())
        if (known != null) {
            panel.focusChannel(0)
            return
        }
        overlays.status("Cargando ${sec.noun}…")
        loadVod(sec, mine) { overlays.status("No se pudieron cargar las ${sec.noun}", 4000) }
    }

    private fun loadVod(sec: Section, mine: Int, onError: (Exception) -> Unit) {
        io.execute {
            try {
                val list = repo.loadVodSection(sec, false)
                ui.post {
                    if (mine != token) return@post
                    catalog.store(sec, list)
                    showList(list)
                    panel.focusChannel(0)
                }
            } catch (e: Exception) {
                ui.post { if (mine == token) onError(e) }
            }
        }
    }

    /** Al reproducir desde el inicio: deja lista esa sección por si se abre el menú. */
    fun prepareSection(sec: Section) {
        token++
        catalog.section = sec
        catalog.favView = false
        onViewChanged()
        val known = catalog.cached(sec)
        if (known != null) {
            showList(known)
            return
        }
        io.execute {
            try {
                val list = repo.loadVodSection(sec, false)
                ui.post {
                    catalog.store(sec, list)
                    if (catalog.section == sec && !catalog.favView) showList(list)
                }
            } catch (e: Exception) {
                // sin red: se cargará al abrir la pestaña
            }
        }
    }

    fun openGroup(pos: Int) {
        clearSearch()
        if (catalog.favView) {
            catalog.sections.getOrNull(pos)?.let { openFavSection(it) }
            return
        }
        catalog.selectGroup(pos)
        panel.render()
        panel.focusChannel(0)
    }

    fun toggleFav(pos: Int) {
        val ch = catalog.shown.getOrNull(pos) ?: return
        library.toggleFav(ch.url)
        if (catalog.favView) {
            catalog.dropRemovedFavs()
            applyFilter()
            panel.focusChannel(pos.coerceAtMost(catalog.shown.size - 1))
        } else {
            panel.renderChannel(pos)
        }
    }

    fun applyFilter() {
        if (search.active) search.hits?.let { catalog.showHits(it) } else catalog.filter()
        panel.render()
    }

    /** Tras cambiar el orden o las categorías visibles. */
    fun reorganize() {
        showList(catalog.all)
        panel.focusChannel(0)
    }

    fun clearSearch() {
        search.clear()
        panel.clearSearchBox()
    }

    /** Al empezar a ver algo desde los resultados, la búsqueda ya no hace falta. */
    fun leaveSearch() {
        if (!search.active) return
        clearSearch()
        applyFilter()
    }

    /** Antes de abrir el menú: progreso al día y la categoría de lo que se reproduce. */
    fun syncTo(url: String?, section: Section) {
        if (search.active) return
        if (catalog.isContinue) applyFilter()
        if (url != null && section == catalog.section && catalog.revealGroupOf(url)) panel.render()
    }

    fun trimMemory() {
        catalog.trimMemory()
        search.trimMemory()
    }

    private fun reason(e: Exception): String = e.message ?: e.javaClass.simpleName
}
