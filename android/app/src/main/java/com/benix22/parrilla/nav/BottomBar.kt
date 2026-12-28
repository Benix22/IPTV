package com.benix22.parrilla.nav

import android.app.Activity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.benix22.parrilla.R

/** Barra inferior del móvil. Lo que no cabe está en «Más». */
class BottomBar(
    activity: Activity,
    onSelect: (Destination) -> Unit,
    onBackToVideo: () -> Unit
) : NavBar {
    private val box: LinearLayout = activity.findViewById(R.id.navItems)
    private val backToVideo: View = activity.findViewById(R.id.btnClose)
    private val items: Map<Destination, View> = TABS.associateWith { d ->
        val v = activity.layoutInflater.inflate(R.layout.item_nav_phone, box, false)
        v.id = d.id
        v.contentDescription = d.label
        v.findViewById<ImageView>(R.id.navIcon).setImageResource(d.icon)
        v.findViewById<TextView>(R.id.navLabel).text = d.label
        v.setOnClickListener { onSelect(d) }
        box.addView(v)
        v
    }

    override var current = Destination.HOME
        private set

    init {
        backToVideo.setOnClickListener { onBackToVideo() }
    }

    override fun render(selected: Destination, hasVod: Boolean, playing: Boolean) {
        current = selected
        for ((d, v) in items) {
            v.isSelected = d == tabOf(selected)
            v.visibility = if (hasVod || !d.needsVod) View.VISIBLE else View.GONE
        }
        backToVideo.visibility = if (playing) View.VISIBLE else View.GONE
    }

    override fun focus() {
        items.getValue(tabOf(current)).requestFocus()
    }

    private fun tabOf(d: Destination) = if (d in TABS) d else Destination.MORE

    private companion object {
        val TABS = listOf(
            Destination.HOME, Destination.LIVE, Destination.MOVIES, Destination.SERIES, Destination.MORE
        )
    }
}
