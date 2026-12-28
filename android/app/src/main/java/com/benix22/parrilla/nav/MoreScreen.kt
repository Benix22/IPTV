package com.benix22.parrilla.nav

import android.app.Activity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.benix22.parrilla.R

/** Pestaña «Más» del móvil. */
class MoreScreen(activity: Activity, onSelect: (Destination) -> Unit) {
    init {
        val box: LinearLayout = activity.findViewById(R.id.moreRows)
        val rows = listOf(
            Destination.FAVS to "Canales, películas y series guardadas",
            Destination.HISTORY to "Lo último que has visto",
            Destination.LISTS to "Tu acceso Xtream o enlace M3U",
            Destination.SETTINGS to "Reproducción y aplicación"
        )
        for ((d, help) in rows) {
            val v: View = activity.layoutInflater.inflate(R.layout.item_more, box, false)
            v.id = d.id
            v.findViewById<ImageView>(R.id.mIcon).setImageResource(d.icon)
            v.findViewById<TextView>(R.id.mLabel).text = d.label
            v.findViewById<TextView>(R.id.mHelp).text = help
            v.setOnClickListener { onSelect(d) }
            box.addView(v)
        }
    }
}
