package com.benix22.parrilla.catalog

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.view.View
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
import com.benix22.parrilla.ui.Form
import com.benix22.parrilla.ui.Overlays

/** Rejilla con categorías, buscador y guía. Pinta el catálogo; no decide nada. */
class CatalogPanel(
    private val activity: Activity,
    private val ui: Handler,
    private val catalog: Catalog,
    private val search: CatalogSearch,
    private val epg: EpgGuide,
    private val overlays: Overlays,
    private val isFav: (String) -> Boolean,
    private val currentUrl: () -> String?,
    private val form: Form,
    private val events: Events
) {
    interface Events {
        fun onGroup(pos: Int)
        fun onGroupLong(pos: Int)
        fun onChannel(pos: Int)
        fun onChannelLong(pos: Int)
        fun onOrganize()
    }

    private val screen: View = view(R.id.catalog)
    private val groupList: RecyclerView = view(R.id.groupList)
    private val channelList: RecyclerView = view(R.id.channelList)
    private val info: TextView = view(R.id.info)
    private val epgLine: TextView = view(R.id.epgLine)
    private val searchBox: EditText = view(R.id.searchBox)
    private val groupAdapter = RowAdapter(form.groupItem, onClick = events::onGroup, onLong = events::onGroupLong)
    private val channelAdapter = CardAdapter(onClick = events::onChannel, onLong = events::onChannelLong)

    private var muteSearch = false
    private var epgPos = -1
    private val epgTask = Runnable { loadEpg() }

    private val hasEpg: Boolean get() = !form.isPhone && catalog.section == Section.LIVE && catalog.sections.size > 1

    init {
        view<View>(R.id.btnOrganize).setOnClickListener { events.onOrganize() }
        searchBox.doAfterTextChanged { if (!muteSearch) search.setQuery(it?.toString() ?: "") }
        searchBox.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                hideKeyboard()
                focusChannel(0)
                true
            } else false
        }

        groupAdapter.label = { i -> catalog.groups[i] }
        groupAdapter.count = { i -> catalog.countOf(i) }
        groupAdapter.onFocusItem = { v, f -> overlays.focusLabel(v, f) }
        groupList.layoutManager = LinearLayoutManager(
            activity, if (form.isPhone) RecyclerView.HORIZONTAL else RecyclerView.VERTICAL, false
        )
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

    // ---------------------------------------------------------------- pintar

    fun render() {
        groupAdapter.size = catalog.groups.size
        groupAdapter.selected = catalog.groupIndex
        groupAdapter.notifyDataSetChanged()
        val poster = catalog.section != Section.LIVE
        channelAdapter.poster = poster
        epgLine.text = ""
        epgLine.visibility = if (hasEpg) View.INVISIBLE else View.GONE
        layoutCards(poster)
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
        val head = if (catalog.favView) "Mi lista  ·  " + catalog.section.label else catalog.section.label
        val where = if (catalog.group == Catalog.ALL || catalog.favView) "" else "  ·  " + catalog.group
        info.text = "$head$where  ·  $n"
    }

    /** En la tele caben las que quepan a su tamaño; en el móvil son siempre tres y se ajusta el ancho. */
    private fun layoutCards(poster: Boolean) {
        val m = activity.resources.displayMetrics
        val gap = 16 * m.density
        val natural = (if (poster) CardAdapter.POSTER_W else CardAdapter.WIDE_W) * m.density
        val grid = channelList.layoutManager as GridLayoutManager
        if (form.isPhone) {
            val screenW = minOf(m.widthPixels, m.heightPixels)
            grid.spanCount = PHONE_COLUMNS
            channelAdapter.cardWidth = ((screenW - 30 * m.density) / PHONE_COLUMNS - gap).toInt()
        } else {
            val avail = maxOf(m.widthPixels, m.heightPixels) - (72 + 20 + 180 + 20 + 8) * m.density
            grid.spanCount = (avail / (natural + gap)).toInt().coerceAtLeast(2)
            channelAdapter.cardWidth = natural.toInt()
        }
    }

    private fun loadEpg() {
        val pos = epgPos
        val ch = catalog.shown.getOrNull(pos)
        if (ch == null || catalog.section != Section.LIVE || !screen.isShown) return
        epg.load(ch.url) { t ->
            if (epgPos == pos && epgLine.visibility != View.GONE) {
                epgLine.text = t.replace("\n", "  ·  ")
                epgLine.visibility = View.VISIBLE
            }
        }
    }

    // ---------------------------------------------------------------- foco y buscador

    /** Al abrir: el foco va a lo que se está reproduciendo o, si no hay nada en la lista, a las categorías. */
    fun focusPlaying() {
        if (catalog.shown.isEmpty()) {
            groupList.postDelayed({
                groupList.findViewHolderForAdapterPosition(catalog.groupIndex)?.itemView?.requestFocus()
            }, 60)
        } else {
            focusChannel(catalog.indexOf(currentUrl()).coerceAtLeast(0))
        }
    }

    fun focusChannel(pos: Int) {
        if (catalog.shown.isEmpty()) return
        channelList.scrollToPosition(pos)
        groupList.scrollToPosition(catalog.groupIndex)
        channelList.postDelayed({
            if (!screen.isShown) return@postDelayed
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

    fun hideKeyboard() {
        keyboard().hideSoftInputFromWindow(searchBox.windowToken, 0)
    }

    private fun keyboard() = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager

    private fun <T : View> view(id: Int): T = activity.findViewById(id)

    private companion object {
        const val PHONE_COLUMNS = 3
    }
}
