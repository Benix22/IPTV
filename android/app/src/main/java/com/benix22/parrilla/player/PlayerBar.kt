package com.benix22.parrilla.player

import android.app.Activity
import android.os.Handler
import android.view.View
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import com.benix22.parrilla.R
import com.benix22.parrilla.ui.Overlays

/** Barra de controles que aparece sobre el vídeo. */
class PlayerBar(
    private val activity: Activity,
    private val ui: Handler,
    private val engine: PlayerEngine,
    private val playback: PlaybackController,
    private val epg: EpgGuide,
    private val sleep: SleepTimer,
    private val tracks: TrackMenu,
    private val pip: PictureInPicture,
    private val overlays: Overlays,
    private val onList: () -> Unit,
    private val onPip: () -> Unit
) {
    private val session = playback.session
    private val bar: View = view(R.id.playBar)
    private val seekBar: SeekBar = view(R.id.seekBar)
    private val seekPos: TextView = view(R.id.seekPos)
    private val seekDur: TextView = view(R.id.seekDur)
    private var seeking = false

    private val autoHide = Runnable { hide() }
    private val tick = object : Runnable {
        override fun run() {
            if (!visible) return
            if (engine.exo != null && !seeking) {
                val pos = engine.position
                val d = engine.duration
                seekPos.text = timeText(pos)
                if (d > 0) {
                    seekDur.text = timeText(d)
                    seekBar.progress = (pos * 1000 / d).toInt().coerceIn(0, 1000)
                }
            }
            ui.postDelayed(this, 500)
        }
    }

    val visible: Boolean get() = bar.visibility == View.VISIBLE

    init {
        click(R.id.barAudio) { hide(); tracks.showAudio() }
        click(R.id.barSubs) { hide(); tracks.showSubtitles() }
        click(R.id.barList) { hide(); onList() }
        click(R.id.barFormat) { overlays.osd("Formato: " + engine.cycleFormat()); keepOpen() }
        click(R.id.barSpeed) {
            engine.cycleSpeed()
            view<Button>(R.id.barSpeed).text = engine.speedText
            overlays.osd("Velocidad " + engine.speedText)
            keepOpen()
        }
        click(R.id.barLast) { hide(); playback.playPreviousLive() }
        click(R.id.barSleep) { hide(); sleep.showMenu() }
        click(R.id.barPip) { onPip() }
        click(R.id.barBack) { playback.seekBy(-15000); keepOpen() }
        click(R.id.barFwd) { playback.seekBy(30000); keepOpen() }
        click(R.id.barPlay) { playback.togglePause(); keepOpen() }
        click(R.id.barNext) { if (playback.playEpisode(1)) hide() }
        click(R.id.barPrev) { if (playback.playEpisode(-1)) hide() }
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser && engine.duration > 0) seekPos.text = timeText(engine.duration * progress / 1000)
            }

            override fun onStartTrackingTouch(sb: SeekBar) {
                ui.removeCallbacks(autoHide)
                seeking = true
            }

            override fun onStopTrackingTouch(sb: SeekBar) {
                seeking = false
                if (engine.duration > 0) engine.seekTo(engine.duration * sb.progress / 1000)
                keepOpen()
            }
        })
    }

    /** Vuelve a contar los 7 segundos que tarda en esconderse sola. */
    fun keepOpen() {
        ui.removeCallbacks(autoHide)
        ui.postDelayed(autoHide, 7000)
    }

    fun show() {
        val ch = session.current ?: return
        val vod = session.isVod
        view<TextView>(R.id.barTitle).text = session.title
        view<Button>(R.id.barSpeed).text = engine.speedText
        view<Button>(R.id.barSleep).text = sleep.label
        shown(R.id.seekRow, vod)
        shown(R.id.barSpeed, vod)
        shown(R.id.barPrev, session.episode(-1) != null)
        shown(R.id.barNext, session.episode(1) != null)
        shown(R.id.barLast, !vod && session.previousLive != null)
        shown(R.id.barPip, pip.supported)
        shown(R.id.barEpg, false)
        bar.visibility = View.VISIBLE
        if (!vod) epg.load(ch.url) { t ->
            if (t.isNotEmpty() && visible && session.current?.url == ch.url) {
                view<TextView>(R.id.barEpg).text = t
                shown(R.id.barEpg, true)
            }
        }
        view<View>(if (vod) R.id.barPlay else R.id.barAudio).requestFocus()
        keepOpen()
        ui.removeCallbacks(tick)
        ui.post(tick)
    }

    fun hide() {
        ui.removeCallbacks(autoHide)
        ui.removeCallbacks(tick)
        bar.visibility = View.GONE
    }

    /** Si el foco está en la fila de arriba (audio, subtítulos, formato). */
    fun focusInTopRow(): Boolean = activity.currentFocus?.parent === view<View>(R.id.barRowA)

    private fun <T : View> view(id: Int): T = activity.findViewById(id)

    private fun shown(id: Int, on: Boolean) {
        view<View>(id).visibility = if (on) View.VISIBLE else View.GONE
    }

    private fun click(id: Int, action: () -> Unit) = view<View>(id).setOnClickListener { action() }
}
