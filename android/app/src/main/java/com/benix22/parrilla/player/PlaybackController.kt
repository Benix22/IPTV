package com.benix22.parrilla.player

import android.os.Handler
import com.benix22.parrilla.data.Channel
import com.benix22.parrilla.data.Library
import com.benix22.parrilla.data.Prefs
import com.benix22.parrilla.data.Progress
import com.benix22.parrilla.data.Section
import com.benix22.parrilla.ui.Overlays

/** Une motor, sesión, progreso y avisos: todo lo que significa «reproducir algo». */
class PlaybackController(
    private val ui: Handler,
    private val prefs: Prefs,
    private val engine: PlayerEngine,
    val session: PlaybackSession,
    private val library: Library,
    private val epg: EpgGuide,
    private val overlays: Overlays,
    private val channelNumber: (Channel) -> Int
) : PlayerEngine.Events {

    /** Se llama en cuanto cambia lo que se reproduce, antes de abrir el vídeo. */
    var onStarted: () -> Unit = {}

    private var resumeMs = 0L

    private val progressTick = object : Runnable {
        override fun run() {
            saveProgress()
            if (session.isVod) ui.postDelayed(this, 10000)
        }
    }

    init {
        engine.events = this
    }

    fun onAppVisible() {
        engine.start()
        session.current?.let { play(it, session.section, resumeMs) }
        resumeMs = 0
    }

    fun onAppHidden() {
        saveProgress()
        resumeMs = if (session.isVod) engine.position else 0L
        engine.release()
    }

    fun play(ch: Channel, section: Section, startMs: Long = 0L) {
        session.start(ch, section)
        onStarted()
        if (!session.isVod) prefs.lastUrl = ch.url
        library.addToHistory(session.asHistory(System.currentTimeMillis()))
        ui.removeCallbacks(progressTick)
        if (session.isVod) {
            overlays.osd(ch.name)
            ui.postDelayed(progressTick, 10000)
        } else {
            val label = channelNumber(ch).toString() + "  " + ch.name
            overlays.osd(label)
            epg.load(ch.url) { t ->
                if (t.isNotEmpty() && session.current?.url == ch.url) overlays.osd(label + "\n" + t)
            }
        }
        if (engine.load(ch, startMs)) overlays.status("Cargando…")
    }

    fun stop() {
        saveProgress()
        session.stop()
        engine.stop()
        overlays.hideStatus()
    }

    fun saveProgress() {
        val ch = session.current ?: return
        if (!session.isVod || engine.exo == null) return
        library.saveProgress(
            Progress(
                ch.url, session.title, session.logo, session.section.key,
                engine.position, engine.duration, System.currentTimeMillis(), session.seriesRef
            )
        )
    }

    fun togglePause() {
        if (engine.exo == null) return
        engine.togglePause()
        val icon = if (engine.playing) "▶ " else "⏸ "
        overlays.osd(session.title + "\n" + icon + clockText(engine.position, engine.duration))
    }

    fun seekBy(deltaMs: Long) {
        if (engine.exo == null) return
        overlays.osd(clockText(engine.seekBy(deltaMs), engine.duration))
    }

    fun playPreviousLive() {
        val ch = session.previousLive
        if (ch == null || session.isVod) overlays.osd("No hay canal anterior") else play(ch, Section.LIVE)
    }

    /** Capítulo anterior o siguiente. Devuelve false si no hay. */
    fun playEpisode(delta: Int): Boolean {
        val ep = session.episode(delta) ?: return false
        play(ep, session.section)
        return true
    }

    override fun onBuffering() {
        if (session.current != null) overlays.status("Cargando…")
    }

    override fun onReady() = overlays.hideStatus()

    override fun onEnded() {
        if (!session.isVod) return
        session.current?.let { library.removeProgress(it.url) }
        playEpisode(1)
    }

    override fun onRetry(attempt: Int, max: Int) = overlays.status("Reintentando ($attempt/$max)…")

    override fun onFailed(errorName: String, httpCode: Int?) {
        val http = if (httpCode != null) " (HTTP $httpCode)" else ""
        overlays.status(
            "No se pudo reproducir «${session.current?.name}»\n$errorName$http\n\n" +
                "Toca la pantalla o pulsa OK para elegir otro."
        )
    }
}
