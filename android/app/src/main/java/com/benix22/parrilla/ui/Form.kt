package com.benix22.parrilla.ui

import android.app.Activity
import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import com.benix22.parrilla.R

/** Forma del dispositivo y los layouts que le tocan. Las pantallas son las mismas; cambia el dibujo. */
enum class Form(val menu: Int, val detail: Int, val groupItem: Int, val historyItem: Int) {
    TV(R.layout.view_menu, R.layout.view_detail, R.layout.item_row, R.layout.item_history),

    /** En una tableta cabe el mismo diseño que en la tele. */
    TABLET(R.layout.view_menu, R.layout.view_detail, R.layout.item_row, R.layout.item_history),
    PHONE(
        R.layout.view_menu_phone, R.layout.view_detail_phone,
        R.layout.item_group_phone, R.layout.item_history_phone
    );

    val isPhone: Boolean get() = this == PHONE

    companion object {
        fun of(activity: Activity): Form {
            val mode = (activity.getSystemService(Context.UI_MODE_SERVICE) as UiModeManager).currentModeType
            val touch = activity.packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
            return when {
                mode == Configuration.UI_MODE_TYPE_TELEVISION || !touch -> TV
                activity.resources.configuration.smallestScreenWidthDp >= 600 -> TABLET
                else -> PHONE
            }
        }
    }
}
