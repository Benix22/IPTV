package com.benix22.parrilla.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.os.Build
import android.util.Rational

/** Ventana flotante (móviles y tabletas con Android 8 o posterior). */
class PictureInPicture(private val activity: Activity) {
    val supported: Boolean
        get() = Build.VERSION.SDK_INT >= 26 &&
            activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    /** Devuelve false si el sistema no la pudo abrir. */
    fun enter(): Boolean {
        if (Build.VERSION.SDK_INT < 26) return false
        return try {
            activity.enterPictureInPictureMode(
                PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()
            )
            true
        } catch (e: Exception) {
            false
        }
    }
}
