package com.benix22.parrilla.player

import android.app.Activity
import android.os.Handler
import androidx.appcompat.app.AlertDialog
import com.benix22.parrilla.ui.Overlays

/** Temporizador para dormir. */
class SleepTimer(
    private val activity: Activity,
    private val ui: Handler,
    private val overlays: Overlays,
    private val onFire: () -> Unit
) {
    private var firesAt = 0L
    private val task = Runnable {
        firesAt = 0L
        onFire()
    }

    val label: String get() = if (firesAt > 0) "Dormir · " + left() else "Dormir"

    private fun left(): String {
        val m = ((firesAt - System.currentTimeMillis()) / 60000L).coerceAtLeast(0) + 1
        return "$m min"
    }

    fun showMenu() {
        val opts = arrayOf("Desactivado", "15 minutos", "30 minutos", "45 minutos", "60 minutos", "90 minutos")
        val mins = intArrayOf(0, 15, 30, 45, 60, 90)
        AlertDialog.Builder(activity)
            .setTitle(if (firesAt > 0) "Temporizador (quedan " + left() + ")" else "Temporizador para dormir")
            .setItems(opts) { _, which ->
                ui.removeCallbacks(task)
                if (mins[which] == 0) {
                    firesAt = 0L
                    overlays.osd("Temporizador desactivado")
                } else {
                    firesAt = System.currentTimeMillis() + mins[which] * 60000L
                    ui.postDelayed(task, mins[which] * 60000L)
                    overlays.osd("Se parará en " + opts[which])
                }
            }
            .show()
    }
}
