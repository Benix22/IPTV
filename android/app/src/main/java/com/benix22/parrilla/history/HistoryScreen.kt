package com.benix22.parrilla.history

import android.app.Activity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.dispose
import com.benix22.parrilla.R
import com.benix22.parrilla.data.HistoryItem
import com.benix22.parrilla.data.Library
import com.benix22.parrilla.data.Progress
import com.benix22.parrilla.data.Section
import com.benix22.parrilla.player.remainingText
import com.benix22.parrilla.ui.loadOver
import com.benix22.parrilla.ui.setMark

/** Todo lo visto, con filtro por tipo. */
class HistoryScreen(
    private val activity: Activity,
    private val library: Library,
    private val itemLayout: Int,
    private val hasVod: () -> Boolean,
    private val onOpen: (HistoryItem) -> Unit
) {
    private val list: RecyclerView = activity.findViewById(R.id.historyList)
    private val tabs: LinearLayout = activity.findViewById(R.id.historyTabs)
    private val empty: View = activity.findViewById(R.id.historyEmpty)
    private val clear: View = activity.findViewById(R.id.historyClear)
    private val adapter = Adapter()
    private var filter: Section? = null
    private var items: List<HistoryItem> = emptyList()
    private var progress: Map<String, Progress> = emptyMap()

    init {
        list.layoutManager = LinearLayoutManager(activity)
        list.adapter = adapter
        list.itemAnimator = null
        clear.setOnClickListener { confirmClear() }
    }

    fun open() {
        filter = null
        renderTabs()
        render()
        focusFirst()
    }

    fun focusFirst() {
        list.scrollToPosition(0)
        list.postDelayed({
            if (!list.isShown) return@postDelayed
            (list.findViewHolderForAdapterPosition(0)?.itemView ?: tabs.getChildAt(0))?.requestFocus()
        }, 60)
    }

    private fun renderTabs() {
        tabs.removeAllViews()
        val options: List<Section?> =
            if (hasVod()) listOf(null, Section.LIVE, Section.MOVIES, Section.SERIES) else emptyList()
        for (sec in options) {
            val b = activity.layoutInflater.inflate(R.layout.item_tab, tabs, false) as Button
            b.text = when (sec) {
                null -> "Todo"
                Section.LIVE -> "Canales"
                else -> sec.label
            }
            b.tag = sec
            b.isSelected = sec == filter
            b.setOnClickListener {
                filter = sec
                for (i in 0 until tabs.childCount) tabs.getChildAt(i).isSelected = tabs.getChildAt(i).tag == sec
                list.scrollToPosition(0)
                render()
            }
            tabs.addView(b)
        }
    }

    private fun render() {
        items = library.history().filter { filter == null || it.section == filter }
        progress = library.inProgress().associateBy { it.url }
        adapter.notifyDataSetChanged()
        empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        clear.visibility = if (items.isEmpty() && filter == null) View.GONE else View.VISIBLE
    }

    private fun confirmClear() {
        AlertDialog.Builder(activity)
            .setTitle("¿Borrar el historial?")
            .setMessage("También se vacía «Continuar viendo». Tus favoritos no se tocan.")
            .setPositiveButton("Borrar") { _, _ ->
                library.clearHistory()
                render()
                focusFirst()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun confirmRemove(item: HistoryItem) {
        AlertDialog.Builder(activity)
            .setTitle(item.name)
            .setItems(arrayOf("Quitar del historial")) { _, _ ->
                library.removeFromHistory(item.url)
                render()
                focusFirst()
            }
            .show()
    }

    private class VH(v: View) : RecyclerView.ViewHolder(v) {
        val mark: TextView = v.findViewById(R.id.xMark)
        val img: ImageView = v.findViewById(R.id.xImg)
        val name: TextView = v.findViewById(R.id.xName)
        val kind: TextView = v.findViewById(R.id.xKind)
        val state: TextView = v.findViewById(R.id.xState)
        val bar: ProgressBar = v.findViewById(R.id.xBar)
        val day: TextView = v.findViewById(R.id.xWhen)
    }

    private inner class Adapter : RecyclerView.Adapter<VH>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            VH(LayoutInflater.from(parent.context).inflate(itemLayout, parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: VH, position: Int) {
            val x = items[position]
            val p = progress[x.url]
            h.mark.setMark(x.series?.name ?: x.name)
            h.img.scaleType =
                if (x.section == Section.LIVE) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
            h.img.loadOver(h.mark, x.logo)
            h.name.text = x.name
            h.kind.text = when (x.section) {
                Section.LIVE -> "Canal"
                Section.MOVIES -> "Película"
                Section.SERIES -> "Serie"
            }
            h.state.text = when {
                x.section == Section.LIVE -> "En directo"
                p != null -> "Quedan " + remainingText(p.dur - p.pos)
                library.isSeen(x.url) -> "Visto"
                else -> ""
            }
            h.bar.visibility = if (p != null && p.dur > 0) View.VISIBLE else View.GONE
            if (p != null && p.dur > 0) h.bar.progress = (p.pos * 100 / p.dur).toInt()
            h.day.text = dayText(x.at, System.currentTimeMillis())
            h.itemView.setOnClickListener { onOpen(x) }
            h.itemView.setOnLongClickListener {
                confirmRemove(x)
                true
            }
        }

        override fun onViewRecycled(h: VH) = h.img.dispose()
    }
}
