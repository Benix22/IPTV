package com.benix22.parrilla.settings

import android.app.Activity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.benix22.parrilla.R
import com.benix22.parrilla.data.Prefs
import com.benix22.parrilla.player.PlayerEngine
import java.util.Locale

/** Ajustes de reproducción y de la aplicación. El acceso (Xtream, M3U) está en «Listas». */
class SettingsScreen(
    private val activity: Activity,
    private val prefs: Prefs,
    private val engine: PlayerEngine,
    private val onReload: () -> Unit
) {
    private val box: LinearLayout = activity.findViewById(R.id.settingsRows)

    private val format = row("Formato de imagen", "Cómo se adapta el vídeo a la pantalla")
    private val audio = row("Idioma de audio", "Se recuerda el último que elijas. Pulsa para olvidarlo")
    private val reload = row("Actualizar listas", "Descarga de nuevo canales, películas y series")
    private val version = row("Versión", "IPTV Me")

    init {
        format.setOnClickListener {
            engine.cycleFormat()
            render()
        }
        audio.setOnClickListener {
            prefs.prefAudio = ""
            render()
        }
        reload.setOnClickListener { onReload() }
    }

    fun open() {
        render()
        format.requestFocus()
    }

    private fun render() {
        value(format, engine.formatName)
        val lang = prefs.prefAudio
        value(
            audio,
            if (lang.isBlank()) "El del vídeo"
            else Locale.forLanguageTag(lang).getDisplayLanguage(Locale("es")).replaceFirstChar { it.uppercase() }
        )
        value(reload, "")
        value(version, activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: "")
    }

    private fun value(v: View, text: String) {
        v.findViewById<TextView>(R.id.sValue).text = text
    }

    private fun row(label: String, help: String): View {
        val v = activity.layoutInflater.inflate(R.layout.item_setting, box, false)
        v.findViewById<TextView>(R.id.sLabel).text = label
        v.findViewById<TextView>(R.id.sHelp).text = help
        box.addView(v)
        return v
    }
}
