package com.benix22.parrilla.ui

import android.widget.ImageView
import android.widget.TextView
import coil.dispose
import coil.load
import android.view.View

private val markColors = intArrayOf(
    0xFF8FB4FF.toInt(), 0xFF7FE0B4.toInt(), 0xFFFF9C8F.toInt(), 0xFFF5B928.toInt(),
    0xFFD8A6FF.toInt(), 0xFF9BD98A.toInt(), 0xFFFFB07A.toInt()
)

/** Iniciales de colores en lugar del logo mientras carga, o si no tiene. */
fun TextView.setMark(name: String) {
    text = name.trim().take(2).uppercase()
    setTextColor(markColors[Math.floorMod(name.hashCode(), markColors.size)])
    visibility = View.VISIBLE
}

/** Carga el logo o la carátula; al llegar, esconde las iniciales. */
fun ImageView.loadOver(mark: TextView, url: String) {
    dispose()
    setImageDrawable(null)
    if (url.startsWith("http")) load(url) {
        crossfade(150)
        listener(onSuccess = { _, _ -> mark.visibility = View.INVISIBLE })
    }
}
