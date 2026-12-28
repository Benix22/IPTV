package com.benix22.parrilla.nav

import android.animation.ValueAnimator
import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.benix22.parrilla.R

/** Menú lateral: iconos cuando el mando está en el contenido, con nombres cuando está en él. */
class Sidebar(
    activity: Activity,
    private val onSelect: (Destination) -> Unit,
    onBackToVideo: () -> Unit
) : NavBar {
    private val bar: View = activity.findViewById(R.id.sidebar)
    private val content: View = activity.findViewById(R.id.content)
    private val box: LinearLayout = activity.findViewById(R.id.navItems)
    private val closedW = activity.resources.getDimensionPixelSize(R.dimen.sidebar_closed)
    private val openW = activity.resources.getDimensionPixelSize(R.dimen.sidebar_open)
    private val items: Map<Destination, View> = Destination.values().filter { it != Destination.MORE }.associateWith { d ->
        addItem(activity, d.id, d.label, d.icon) { onSelect(d) }
    }
    private val backToVideo = addItem(activity, R.id.btnClose, "Volver al vídeo", R.drawable.ic_play, onBackToVideo)

    private var expanded = false
    private var animator: ValueAnimator? = null

    override var current = Destination.HOME
        private set

    init {
        bar.viewTreeObserver.addOnGlobalFocusChangeListener { old, new ->
            val inside = has(new)
            expand(inside)
            // Se entra siempre por la opción en la que se está, no por la que quede a la misma altura.
            val here = items.getValue(current)
            if (inside && !has(old) && new !== here) here.post { if (has(bar.findFocus())) here.requestFocus() }
        }
    }

    private fun has(v: View?): Boolean = v != null && v.parent === box

    private fun addItem(activity: Activity, id: Int, label: String, icon: Int, action: () -> Unit): View {
        val v = activity.layoutInflater.inflate(R.layout.item_nav, box, false)
        v.id = id
        v.contentDescription = label
        v.findViewById<ImageView>(R.id.navIcon).setImageResource(icon)
        v.findViewById<TextView>(R.id.navLabel).text = label
        v.setOnClickListener { action() }
        box.addView(v)
        return v
    }

    /** Películas y series solo aparecen si el acceso las tiene. */
    override fun render(selected: Destination, hasVod: Boolean, playing: Boolean) {
        current = selected
        for ((d, v) in items) {
            v.isSelected = d == selected
            show(v, hasVod || !d.needsVod)
        }
        show(backToVideo, playing)
        // Arriba y abajo recorren solo las opciones visibles.
        val order = (0 until box.childCount).map { box.getChildAt(it) }.filter { it.visibility == View.VISIBLE }
        for (i in order.indices) {
            order[i].nextFocusUpId = order[maxOf(i - 1, 0)].id
            order[i].nextFocusDownId = order[minOf(i + 1, order.size - 1)].id
        }
    }

    override fun focus() {
        items.getValue(current).requestFocus()
    }

    private fun show(v: View, on: Boolean) {
        v.visibility = if (on) View.VISIBLE else View.GONE
    }

    /** El contenido se aparta en lugar de encogerse, para no recolocar toda la rejilla. */
    private fun expand(on: Boolean) {
        if (expanded == on) return
        expanded = on
        animator?.cancel()
        animator = ValueAnimator.ofInt(bar.width.coerceAtLeast(closedW), if (on) openW else closedW).apply {
            duration = 180
            addUpdateListener { a ->
                val w = a.animatedValue as Int
                bar.layoutParams = (bar.layoutParams as ViewGroup.LayoutParams).also { it.width = w }
                content.translationX = (w - closedW).toFloat()
            }
            start()
        }
    }
}
