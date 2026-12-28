package com.benix22.parrilla.nav

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import com.benix22.parrilla.R
import com.benix22.parrilla.ui.Overlays

/** El menú entero: la barra de navegación y la pantalla elegida. Solo enseña y esconde; no decide. */
class MenuScreen(
    private val activity: Activity,
    private val overlays: Overlays,
    private val nav: NavBar,
    private val hasVod: () -> Boolean
) {
    private val panel: ViewGroup = activity.findViewById(R.id.panel)
    private val home: View = activity.findViewById(R.id.home)
    private val catalog: View = activity.findViewById(R.id.catalog)
    private val history: View = activity.findViewById(R.id.history)
    private val settings: View = activity.findViewById(R.id.settings)
    private val more: View? = activity.findViewById(R.id.more)
    private var playing = false
    private var focusBefore: View? = null

    val current: Destination get() = nav.current
    var visible = false
        private set

    /** [playing]: hay algo de fondo a lo que volver. [overVideo]: deja entrever el directo. */
    fun open(dest: Destination, playing: Boolean, overVideo: Boolean) {
        this.playing = playing
        panel.setBackgroundColor(if (overVideo) 0xEE090B10.toInt() else 0xFF090B10.toInt())
        panel.visibility = View.VISIBLE
        visible = true
        show(dest)
    }

    fun show(dest: Destination) {
        overlays.hideFocusLabel()
        shown(home, dest == Destination.HOME)
        shown(catalog, dest.isCatalog)
        shown(history, dest == Destination.HISTORY)
        shown(settings, dest == Destination.SETTINGS)
        more?.let { shown(it, dest == Destination.MORE) }
        nav.render(dest, hasVod(), playing)
    }

    fun close() {
        overlays.hideFocusLabel()
        panel.visibility = View.GONE
        visible = false
    }

    fun focusNav() = nav.focus()

    /** Mientras la ficha está encima, el mando no debe poder bajar al menú. */
    fun blockFocus() {
        focusBefore = activity.currentFocus?.takeIf { panel.hasFocus() } ?: focusBefore
        panel.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
    }

    /** Devuelve el foco adonde estaba antes de abrir la ficha. */
    fun unblockFocus(restore: Boolean): Boolean {
        panel.descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
        val v = focusBefore
        focusBefore = null
        return restore && v != null && v.isShown && v.requestFocus()
    }

    private fun shown(v: View, on: Boolean) {
        v.visibility = if (on) View.VISIBLE else View.GONE
    }
}
