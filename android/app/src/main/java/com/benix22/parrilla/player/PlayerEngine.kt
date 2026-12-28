package com.benix22.parrilla.player

import android.content.Context
import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.benix22.parrilla.data.Channel
import com.benix22.parrilla.data.Prefs

/** Envuelve ExoPlayer: ciclo de vida, búfer, reintentos, velocidad y formato. No sabe nada de listas ni menús. */
class PlayerEngine(
    private val context: Context,
    private val view: PlayerView,
    private val prefs: Prefs,
    private val ui: Handler
) {
    interface Events {
        fun onBuffering()
        fun onReady()
        fun onEnded()
        fun onRetry(attempt: Int, max: Int)
        fun onFailed(errorName: String, httpCode: Int?)
    }

    var events: Events? = null

    /** El reproductor mientras la app está en pantalla; null en segundo plano. */
    var exo: ExoPlayer? = null
        private set
    private var item: Channel? = null
    private var retries = 0

    private val speeds = floatArrayOf(0.75f, 1f, 1.25f, 1.5f, 2f)
    private var speedIdx = NORMAL_SPEED

    private val resizeModes = intArrayOf(
        AspectRatioFrameLayout.RESIZE_MODE_FIT,
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
        AspectRatioFrameLayout.RESIZE_MODE_FILL
    )
    private val resizeNames = arrayOf("Ajustar", "Ampliar", "Estirar")

    val position: Long get() = exo?.currentPosition ?: 0L

    /** Duración en milisegundos, o 0 si no se conoce (directo). */
    val duration: Long get() = exo?.duration?.takeIf { it != C.TIME_UNSET } ?: 0L
    val playing: Boolean get() = exo?.playWhenReady ?: false
    val speedText: String get() = speeds[speedIdx].toString().removeSuffix(".0") + "x"

    init {
        view.useController = false
        view.resizeMode = resizeModes[prefs.resizeMode.coerceIn(0, resizeModes.size - 1)]
    }

    fun start() {
        if (exo != null) return
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(prefs.userAgent)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(20000)
        val sources = DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http))
        // Buffer acotado: el valor por defecto reserva más de 100 MB en 4K y el Fire Stick se queda sin memoria.
        val load = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15000, 30000, 2500, 5000)
            .setTargetBufferBytes(40 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        val p = ExoPlayer.Builder(context)
            .setMediaSourceFactory(sources)
            .setLoadControl(load)
            .build()
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> events?.onBuffering()
                    Player.STATE_READY -> {
                        retries = 0
                        events?.onReady()
                    }
                    Player.STATE_ENDED -> events?.onEnded()
                    else -> {}
                }
            }

            override fun onPlayerError(error: PlaybackException) = onError(error)
        })
        view.player = p
        exo = p
    }

    fun release() {
        view.player = null
        exo?.release()
        exo = null
    }

    /** Empieza a reproducir. Devuelve false si la app no está en pantalla y no hay reproductor. */
    fun load(ch: Channel, startMs: Long): Boolean {
        item = ch
        retries = 0
        val p = exo ?: return false
        val tb = p.trackSelectionParameters.buildUpon().clearOverrides()
        if (prefs.prefAudio.isNotBlank()) tb.setPreferredAudioLanguage(prefs.prefAudio)
        // Los subtítulos siempre empiezan desactivados; se activan desde el menú.
        tb.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        p.trackSelectionParameters = tb.build()
        speedIdx = NORMAL_SPEED
        p.setPlaybackSpeed(1f)
        p.setMediaItem(MediaItem.fromUri(ch.url), if (startMs > 0) startMs else C.TIME_UNSET)
        p.prepare()
        p.playWhenReady = true
        return true
    }

    fun stop() {
        item = null
        exo?.stop()
    }

    private fun onError(error: PlaybackException) {
        val ch = item ?: return
        if (retries < MAX_RETRIES) {
            retries++
            events?.onRetry(retries, MAX_RETRIES)
            ui.postDelayed({ if (item === ch) exo?.prepare() }, 2000)
            return
        }
        val http = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
        events?.onFailed(error.errorCodeName, http)
    }

    fun togglePause() {
        exo?.let { it.playWhenReady = !it.playWhenReady }
    }

    fun seekTo(ms: Long) {
        exo?.seekTo(ms)
    }

    /** Avanza o retrocede sin salirse del vídeo. Devuelve la posición nueva. */
    fun seekBy(deltaMs: Long): Long {
        var pos = (position + deltaMs).coerceAtLeast(0)
        if (duration > 0) pos = pos.coerceAtMost(duration)
        seekTo(pos)
        return pos
    }

    fun cycleSpeed() {
        speedIdx = (speedIdx + 1) % speeds.size
        exo?.setPlaybackSpeed(speeds[speedIdx])
    }

    val formatName: String get() = resizeNames[prefs.resizeMode.coerceIn(0, resizeNames.size - 1)]

    /** Pasa al siguiente formato de imagen y devuelve su nombre. */
    fun cycleFormat(): String {
        val i = (prefs.resizeMode + 1) % resizeModes.size
        prefs.resizeMode = i
        view.resizeMode = resizeModes[i]
        return resizeNames[i]
    }

    private companion object {
        const val MAX_RETRIES = 3
        const val NORMAL_SPEED = 1
    }
}
