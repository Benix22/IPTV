package com.benix22.parrilla.player

import android.app.Activity
import androidx.appcompat.app.AlertDialog
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import com.benix22.parrilla.data.Prefs
import com.benix22.parrilla.ui.Overlays
import java.util.Locale

/** Menús para elegir pista de audio y subtítulos. */
class TrackMenu(
    private val activity: Activity,
    private val engine: PlayerEngine,
    private val prefs: Prefs,
    private val overlays: Overlays
) {
    fun showAll() {
        AlertDialog.Builder(activity)
            .setTitle("Audio y subtítulos")
            .setItems(arrayOf("Audio", "Subtítulos")) { _, which -> if (which == 0) showAudio() else showSubtitles() }
            .show()
    }

    fun showAudio() = choose(C.TRACK_TYPE_AUDIO)

    fun showSubtitles() = choose(C.TRACK_TYPE_TEXT)

    private fun trackName(f: Format, n: Int): String {
        var name = f.label
        if (name.isNullOrBlank()) {
            val lang = f.language
            if (!lang.isNullOrBlank() && lang != "und") {
                name = Locale.forLanguageTag(lang).getDisplayLanguage(Locale.getDefault())
                    .replaceFirstChar { it.uppercase() }
            }
        }
        if (name.isNullOrBlank()) name = "Pista $n"
        if (f.channelCount > 2) name += " (${f.channelCount} canales)"
        return name
    }

    private fun choose(type: Int) {
        val p = engine.exo ?: return
        val isText = type == C.TRACK_TYPE_TEXT
        val groups = p.currentTracks.groups.filter { it.type == type && it.length > 0 }
        if (groups.isEmpty()) {
            overlays.osd(if (isText) "Este contenido no trae subtítulos" else "Este contenido no trae más audios")
            return
        }
        val names = ArrayList<String>()
        val picks = ArrayList<Pair<Tracks.Group, Int>?>()
        var checked = -1
        if (isText) {
            names.add("Desactivados")
            picks.add(null)
            if (p.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)) checked = 0
        }
        var n = 1
        for (g in groups) {
            for (i in 0 until g.length) {
                if (!g.isTrackSupported(i)) continue
                names.add(trackName(g.getTrackFormat(i), n++))
                picks.add(Pair(g, i))
                if (g.isTrackSelected(i) && (!isText || checked < 0)) checked = names.size - 1
            }
        }
        if (names.isEmpty()) {
            overlays.osd("No hay pistas compatibles")
            return
        }
        AlertDialog.Builder(activity)
            .setTitle(if (isText) "Subtítulos" else "Audio")
            .setSingleChoiceItems(names.toTypedArray(), checked) { d, which ->
                val b = p.trackSelectionParameters.buildUpon()
                val pick = picks[which]
                if (pick == null) {
                    b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                } else {
                    b.setTrackTypeDisabled(type, false)
                    b.setOverrideForType(TrackSelectionOverride(pick.first.mediaTrackGroup, pick.second))
                }
                p.trackSelectionParameters = b.build()
                val lang = pick?.first?.getTrackFormat(pick.second)?.language
                if (!isText && !lang.isNullOrBlank() && lang != "und") prefs.prefAudio = lang
                overlays.osd(names[which])
                d.dismiss()
            }
            .show()
    }
}
