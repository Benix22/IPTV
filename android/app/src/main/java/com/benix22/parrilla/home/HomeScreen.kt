package com.benix22.parrilla.home

import android.app.Activity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import coil.load
import com.benix22.parrilla.R
import com.benix22.parrilla.data.Channel
import com.benix22.parrilla.data.Library
import com.benix22.parrilla.data.Section

/** Pantalla de inicio: lo último visto de canales, películas y series. */
class HomeScreen(
    private val activity: Activity,
    private val library: Library,
    private val sections: () -> List<Section>,
    private val onOpen: (Section, Channel) -> Unit,
    onMenu: () -> Unit
) {
    private class Column(val section: Section, val column: Int, val box: Int)

    private val screen: View = activity.findViewById(R.id.home)
    private val btnMenu: View = activity.findViewById(R.id.btnHomeMenu)
    private val columns = listOf(
        Column(Section.LIVE, R.id.homeColLive, R.id.homeLive),
        Column(Section.MOVIES, R.id.homeColMovies, R.id.homeMovies),
        Column(Section.SERIES, R.id.homeColSeries, R.id.homeSeries)
    )

    val visible: Boolean get() = screen.visibility == View.VISIBLE

    init {
        btnMenu.setOnClickListener { onMenu() }
    }

    /** Abre el inicio. Devuelve false, sin abrirlo, si todavía no se ha visto nada. */
    fun show(): Boolean {
        if (!library.hasRecents()) return false
        screen.visibility = View.VISIBLE
        var first: View? = null
        for (c in columns) {
            activity.findViewById<View>(c.column).visibility =
                if (c.section in sections()) View.VISIBLE else View.GONE
            val v = fill(c)
            if (first == null) first = v
        }
        (first ?: btnMenu).requestFocus()
        return true
    }

    fun hide() {
        screen.visibility = View.GONE
    }

    /** Rellena una columna y devuelve su primera fila, si tiene. */
    private fun fill(c: Column): View? {
        val box = activity.findViewById<LinearLayout>(c.box)
        box.removeAllViews()
        val items = library.recents(c.section).take(4)
        if (items.isEmpty()) {
            val t = TextView(activity)
            t.text = "Aún no has visto nada"
            t.setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
            t.textSize = 13f
            box.addView(t)
            return null
        }
        for (r in items) {
            val v = activity.layoutInflater.inflate(R.layout.item_home, box, false)
            v.findViewById<TextView>(R.id.hName).text = r.name
            val img = v.findViewById<ImageView>(R.id.hImg)
            img.scaleType =
                if (c.section == Section.LIVE) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
            if (r.logo.startsWith("http")) img.load(r.logo) { crossfade(150) }
            v.setOnClickListener { onOpen(c.section, Channel(r.name, "", r.logo, r.url)) }
            box.addView(v)
        }
        return box.getChildAt(0)
    }
}
