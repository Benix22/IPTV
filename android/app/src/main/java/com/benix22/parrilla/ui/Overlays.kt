package com.benix22.parrilla.ui

import android.app.Activity
import android.os.Handler
import android.view.View
import android.widget.TextView
import com.benix22.parrilla.R

/** Lo que flota por encima de todo: avisos, estado de carga, pantalla de arranque y etiquetas de foco. */
class Overlays(activity: Activity, private val ui: Handler) {
    private val root: View = activity.findViewById(R.id.root)
    private val osd: TextView = activity.findViewById(R.id.osd)
    private val status: TextView = activity.findViewById(R.id.status)
    private val splash: View = activity.findViewById(R.id.splash)
    private val railLabel: TextView = activity.findViewById(R.id.railLabel)
    private val focusLabel: TextView = activity.findViewById(R.id.focusLabel)

    private val hideOsdTask = Runnable { hideOsd() }

    /** Aviso breve; se quita solo a los 3 segundos. */
    fun osd(text: String) {
        osd.text = text
        osd.visibility = View.VISIBLE
        ui.removeCallbacks(hideOsdTask)
        ui.postDelayed(hideOsdTask, 3000)
    }

    fun hideOsd() {
        osd.visibility = View.GONE
    }

    /** Mensaje central. Con [forMs] se quita solo; si no, dura hasta hideStatus(). */
    fun status(text: String, forMs: Long = 0L) {
        status.text = text
        status.visibility = View.VISIBLE
        if (forMs > 0) ui.postDelayed({ hideStatus() }, forMs)
    }

    fun hideStatus() {
        status.visibility = View.GONE
    }

    fun hideSplash() {
        splash.visibility = View.GONE
    }

    /** Nombre del botón del carril lateral, flotando a su derecha mientras tiene el foco. */
    fun railLabel(v: View, focused: Boolean) {
        val text = v.contentDescription
        if (!focused || text == null) {
            if (!focused) railLabel.visibility = View.GONE
            return
        }
        railLabel.text = text
        railLabel.visibility = View.VISIBLE
        railLabel.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val y = offsetInRoot(v)[1]
        railLabel.translationY = (y + (v.height - railLabel.measuredHeight) / 2).toFloat()
    }

    /** Muestra el nombre completo del elemento enfocado, aunque salga de su columna. */
    fun focusLabel(tv: TextView, focused: Boolean) {
        val lay = tv.layout
        val cut = lay != null && lay.lineCount > 0 && lay.getEllipsisCount(lay.lineCount - 1) > 0
        if (!focused || !cut) {
            focusLabel.visibility = View.GONE
            return
        }
        focusLabel.text = tv.text
        focusLabel.visibility = View.VISIBLE
        focusLabel.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val at = offsetInRoot(tv)
        val x = at[0].coerceAtMost(root.width - focusLabel.measuredWidth - 8).coerceAtLeast(0)
        focusLabel.translationX = x.toFloat()
        focusLabel.translationY = at[1].toFloat()
    }

    fun hideLabels() {
        railLabel.visibility = View.GONE
        focusLabel.visibility = View.GONE
    }

    private fun offsetInRoot(v: View): IntArray {
        val a = IntArray(2)
        val b = IntArray(2)
        v.getLocationInWindow(a)
        root.getLocationInWindow(b)
        return intArrayOf(a[0] - b[0], a[1] - b[1])
    }
}
