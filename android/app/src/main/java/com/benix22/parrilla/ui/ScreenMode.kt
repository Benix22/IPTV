package com.benix22.parrilla.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.view.View
import android.view.WindowManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.benix22.parrilla.R

/** Orientación y barras del sistema: en el móvil, menús en vertical y vídeo apaisado a pantalla completa. */
class ScreenMode(private val activity: Activity, private val form: Form) {

    /**
     * La app dibuja bajo las barras del sistema (obligatorio desde Android 15), así que los menús dejan
     * libre su hueco. El vídeo ocupa toda la pantalla.
     */
    fun fitMenus(menu: View, detail: View) {
        if (form == Form.TV) return
        WindowCompat.setDecorFitsSystemWindows(activity.window, false)
        val nav: View? = if (form.isPhone) menu.findViewById(R.id.navItems) else null
        val navHeight = nav?.layoutParams?.height ?: 0
        ViewCompat.setOnApplyWindowInsetsListener(menu) { _, insets ->
            val s = insets.getInsets(SAFE)
            // En el móvil, la barra inferior crece hasta el borde para que el fondo sea continuo.
            menu.setPadding(s.left, s.top, s.right, if (nav == null) s.bottom else 0)
            nav?.setPadding(0, 0, 0, s.bottom)
            nav?.layoutParams = nav?.layoutParams?.also { it.height = navHeight + s.bottom }
            detail.setPadding(s.left, s.top, s.right, s.bottom)
            insets
        }
    }

    fun menu() {
        activity.requestedOrientation =
            if (form.isPhone) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        if (!form.isPhone) return
        val w = activity.window
        w.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        w.statusBarColor = Color.TRANSPARENT
        w.navigationBarColor = Color.TRANSPARENT
        bars().show(WindowInsetsCompat.Type.systemBars())
    }

    fun video() {
        if (form == Form.TV) return
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        val b = bars()
        b.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        b.hide(WindowInsetsCompat.Type.systemBars())
    }

    private companion object {
        val SAFE = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
    }

    private fun bars() = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
}
