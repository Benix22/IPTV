package com.benix22.parrilla.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.benix22.parrilla.R

/** Orientación y barras del sistema: en el móvil, menús en vertical y vídeo apaisado a pantalla completa. */
class ScreenMode(private val activity: Activity, private val form: Form) {

    fun menu() {
        activity.requestedOrientation =
            if (form.isPhone) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        if (!form.isPhone) return
        val w = activity.window
        w.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        w.statusBarColor = ContextCompat.getColor(activity, R.color.background)
        w.navigationBarColor = ContextCompat.getColor(activity, R.color.sidebar)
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

    private fun bars() = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
}
