package com.benix22.parrilla.player

import android.os.Handler
import com.benix22.parrilla.ui.Overlays

/** Marcar un canal con los números del mando. */
class ChannelDialer(
    private val ui: Handler,
    private val overlays: Overlays,
    private val tune: (Int) -> Unit
) {
    private var digits = ""
    private val apply = Runnable {
        val n = digits.toIntOrNull()
        digits = ""
        if (n != null) tune(n)
    }

    fun type(d: Int) {
        if (digits.length >= 4) digits = ""
        digits += d
        overlays.osd("Canal " + digits + "_")
        ui.removeCallbacks(apply)
        ui.postDelayed(apply, 1800)
    }
}
