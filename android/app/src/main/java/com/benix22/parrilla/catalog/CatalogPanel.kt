package com.benix22.parrilla.catalog

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.benix22.parrilla.R
import com.benix22.parrilla.data.Section
import com.benix22.parrilla.player.EpgGuide
import com.benix22.parrilla.ui.Overlays

/** Vistas del menú: carril lateral, categorías, rejilla, buscador y guía. Pinta el catálogo; no decide nada. */
class CatalogPanel(
    private val activity: Activity,
    private val ui: Handler,
    private val catalog: Catalog,
    private val search: CatalogSearch,
    private val epg: EpgGuide,
    private val overlays: Overlays,
    private val isFav: (String) -> Boolean,
    private val currentUrl: () -> String?,
    private val events: Events
) {
    interface Events {
        fun onSection(sec: Section)
        fun onFavs()
        fun onGroup(pos: Int)
        fun onGroupLong(pos: Int)
        fun onChannel(pos: Int)
        fun onChannelLong(pos: Int)
        fun onOrganize()
        fun onSettings()
        fun onClose()
    }

    private val panel: ViewGroup = view(R.id.panel)
    private val groupList: RecyclerView = view(R.id.groupList)
    private val channelList: RecyclerView = view(R.id.channelList)
    private val info: TextView = view(R.id.info)
    private val epgLine: TextView = view(R.id.epgLine)
    private val searchBox: EditText = view(R.id.searchBox)
    private val sectionButtons: Map<Section, View> = mapOf(
        Section.LIVE to view<View>(R.id.btnLive),
        Section.MOVIES to view<View>(R.id.btnMovies),
        Section.SERIES to view<View>(R.id.btnSeries)
    )
    private val btnFavs: View = view(R.id.btnFavs)
    private val btnSettings: View = view(R.id.btnSettings)

    private val groupAdapter = RowAdapter(onClick = events::onGroup, onLong = events::onGroupLong)
    private val channelAdapter = CardAdapter(onClick = events::onChannel, onLong = events::onChannelLong)

    private var muteSearch = false
    private var epgPos = -1
    private val epgTask = Runnable { loadEpg() }

    var visible = false
        private set

    private val hasEpg: Boolean get() = catalog.section == Section.LIVE && catalog.sections.size > 1

    init {
        for ((sec, v) in sectionButtons) v.setOnClickListener { events.onSection(sec) }
        btnFavs.setOnClickListener { events.onFavs() }
        btnSettings.setOnClickListener { events.onSettings() }
        view<View>(R.id.btnOrganize).setOnClickListener { events.onOrganize() }
        view<View>(R.id.btnClose).setOnClickListener { events.onClose() }
        for (v in sectionButtons.values + listOf(btnFavs, btnSettings)) {
            v.setOnFocusChangeListener { b, focused -> overlays.railLabel(b, focused) }
        }

        searchBox.doAfterTextChanged { if (!muteSearch) search.setQuery(it?.toString() ?: "") }
        searchBox.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                hideKeyboard()
                focusChannel(0)
                true
            } else false
        }

        groupAdapter.label = { i -> catalog.groups[i] }
        groupAdapter.onFocusItem = { v, f -> overlays.focusLabel(v as TextView, f) }
        groupList.layoutManager = LinearLayoutManager(activity)
        groupList.adapter = groupAdapter

        channelAdapter.title = { i -> catalog.shown[i].name }
        channelAdapter.logo = { i -> catalog.shown[i].logo }
        channelAdapter.fav = { i -> isFav(catalog.shown[i].url) }
        channelAdapter.onFocusTitle = { tv, f -> overlays.focusLabel(tv, f) }
        channelAdapter.onFocus = { pos ->
            epgPos = pos
            ui.removeCallbacks(epgTask)
            ui.postDelayed(epgTask, 300)
        }
        channelList.layoutManager = GridLayoutManager(activity, 4)
        channelList.adapter = channelAdapter
    }

    // ---------------------------------------------------------------- abrir y cerrar

    /** [playing]: hay algo de fondo, así que se puede cerrar. [overVideo]: deja entrever el directo. */
    fun open(playing: Boolean, overVideo: Boolean) {
        panel.setBackgroundColor(if (overVideo) 0xEE090B10.toInt() else 0xFF090B10.toInt())
        view<View>(R.id.btnClose).visibility = if (playing) View.VISIBLE else View.GONE
        panel.visibility = View.VISIBLE
        visible = true
        if (catalog.shown.isEmpty()) {
            groupList.postDelayed({
                groupList.findViewHolderForAdapterPosition(catalog.groupIndex)?.itemView?.requestFocus()
            }, 60)
        } else {
            focusChannel(catalog.indexOf(currentUrl()).coerceAtLeast(0))
        }
    }

    fun close() {
        hideKeyboard()
        overlays.hideLabels()
        panel.visibility = View.GONE
        visible = false
    }

    /** Mientras la ficha está encima, el mando no debe poder bajar al menú. */
    fun blockFocus(blocked: Boolean) {
        panel.descendantFocusability =
            if (blocked) ViewGroup.FOCUS_BLOCK_DESCENDANTS else ViewGroup.FOCUS_BEFORE_DESCENDANTS
    }

    // ---------------------------------------------------------------- pintar

    fun render() {
        groupAdapter.size = catalog.groups.size
        groupAdapter.selected = catalog.groupIndex
        groupAdapter.notifyDataSetChanged()
        val poster = catalog.section != Section.LIVE
        channelAdapter.poster = poster
        epgLine.text = ""
        epgLine.visibility = if (hasEpg) View.INVISIBLE else View.GONE
        (channelList.layoutManager as GridLayoutManager).spanCount = spanFor(poster)
        renderInfo()
        searchBox.hint = "Buscar en " + catalog.section.noun
        channelAdapter.size = catalog.shown.size
        renderPlaying()
    }

    /** Vuelve a marcar en la rejilla lo que se está reproduciendo. */
    fun renderPlaying() {
        channelAdapter.selected = catalog.indexOf(currentUrl())
        channelAdapter.notifyDataSetChanged()
    }

    fun renderChannel(pos: Int) = channelAdapter.notifyItemChanged(pos)

    fun renderRail() {
        view<View>(R.id.sectionRow).visibility = if (catalog.sections.size > 1) View.VISIBLE else View.GONE
        for ((sec, v) in sectionButtons) v.isSelected = !catalog.favView && catalog.section == sec
        btnFavs.isSelected = catalog.favView
        // Arriba y abajo recorren solo los iconos del menú lateral, en orden.
        val items = ArrayList<View>()
        if (catalog.sections.size > 1) items.addAll(sectionButtons.values)
        items.add(btnFavs)
        items.add(btnSettings)
        for (i in items.indices) {
            items[i].nextFocusUpId = items[maxOf(i - 1, 0)].id
            items[i].nextFocusDownId = items[minOf(i + 1, items.size - 1)].id
        }
    }

    fun clearInfo() {
        info.text = ""
    }

    private fun renderInfo() {
        val n = catalog.shown.size
        if (search.active) {
            info.text = when {
                search.hits == null -> "Buscando «${search.query}»…"
                n == 0 -> "Sin resultados para «${search.query}»"
                else -> "Resultados para «${search.query}»  ·  $n"
            }
            return
        }
        val head = if (catalog.favView) "💫 Favoritos · " + catalog.section.label else catalog.section.label
        val where = if (catalog.group == Catalog.ALL || catalog.favView) "" else "  ·  " + catalog.group
        info.text = "$head$where  ·  $n"
    }

    private fun spanFor(poster: Boolean): Int {
        val m = activity.resources.displayMetrics
        val avail = m.widthPixels - (64 + 34 + 160 + 12 + 24) * m.density
        val cell = ((if (poster) CardAdapter.POSTER_W else CardAdapter.WIDE_W) + 14) * m.density
        return (avail / cell).toInt().coerceAtLeast(2)
    }

    private fun loadEpg() {
        val pos = epgPos
        val ch = catalog.shown.getOrNull(pos)
        if (ch == null || catalog.section != Section.LIVE || !visible) return
        epg.load(ch.url) { t ->
            if (epgPos == pos && epgLine.visibility != View.GONE) {
                epgLine.text = t.replace("\n", "  ·  ")
                epgLine.visibility = View.VISIBLE
            }
        }
    }

    // ---------------------------------------------------------------- foco y buscador

    fun focusChannel(pos: Int) {
        if (catalog.shown.isEmpty()) return
        channelList.scrollToPosition(pos)
        channelList.postDelayed({
            val holder = channelList.findViewHolderForAdapterPosition(pos)
            if (holder != null) holder.itemView.requestFocus() else channelList.requestFocus()
        }, 60)
    }

    /** Posición del canal que tiene el foco, o -1. */
    fun focusedChannel(): Int {
        val f = activity.currentFocus ?: return -1
        return if (f.parent === channelList) channelList.getChildAdapterPosition(f) else -1
    }

    fun clearSearchBox() {
        if (searchBox.text.isEmpty()) return
        muteSearch = true
        searchBox.setText("")
        muteSearch = false
    }

    fun focusSearch() {
        searchBox.requestFocus()
        searchBox.post { keyboard().showSoftInput(searchBox, InputMethodManager.SHOW_IMPLICIT) }
    }

    private fun hideKeyboard() {
        keyboard().hideSoftInputFromWindow(searchBox.windowToken, 0)
    }

    private fun keyboard() = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager

    private fun <T : View> view(id: Int): T = activity.findViewById(id)
}
