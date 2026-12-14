package com.benix22.parrilla

import android.app.PictureInPictureParams
import android.app.UiModeManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.util.Rational
import androidx.media3.ui.AspectRatioFrameLayout
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.ImageView
import coil.load
import java.text.SimpleDateFormat
import java.util.Date
import android.widget.EditText
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import java.text.Normalizer
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.appcompat.app.AlertDialog
import java.util.Locale
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    companion object {
        const val ALL = "Todos"
        const val BACK = "◀ Series"
        const val CONT = "▶ Continuar viendo"
        const val SERIES_SCHEME = "series://"
    }

    private lateinit var prefs: Prefs
    private lateinit var repo: PlaylistRepo
    private lateinit var playerView: PlayerView
    private lateinit var panel: View
    private lateinit var groupList: RecyclerView
    private lateinit var channelList: RecyclerView
    private lateinit var osd: TextView
    private lateinit var status: TextView
    private lateinit var info: TextView
    private lateinit var sectionRow: View
    private lateinit var btnLive: View
    private lateinit var btnMovies: View
    private lateinit var btnSeries: View
    private lateinit var railLabel: TextView
    private lateinit var searchBox: EditText

    private var player: ExoPlayer? = null
    private val io = Executors.newSingleThreadExecutor()
    private val searchIo = Executors.newSingleThreadExecutor()
    private val preloadIo = Executors.newSingleThreadExecutor()
    private var preloadStarted = false

    // Búsqueda: solo dentro de la lista que se está viendo (canales, películas, series o episodios)
    private var query = ""
    private var hits: List<Channel>? = null
    private var searchToken = 0
    private var muteSearch = false
    private var normFor: List<Channel>? = null
    private var normNames: List<String> = emptyList()
    private val diacritics = Regex("\\p{Mn}+")
    private val runSearchTask = Runnable { runSearch() }
    private val ui = Handler(Looper.getMainLooper())

    private var section = Section.LIVE
    private var liveList: List<Channel> = emptyList()
    private val lists = HashMap<Section, List<Channel>>()
    private var loadToken = 0

    private var all: List<Channel> = emptyList()
    private var shown: List<Channel> = emptyList()
    private var groups: List<String> = listOf(ALL)
    private var groupIndex = 0
    private var favView = false
    private lateinit var home: View
    private lateinit var focusLabel: TextView
    private lateinit var btnFavs: View
    private var homeShown = false
    private var favs: MutableSet<String> = LinkedHashSet()

    // Episodios de una serie abierta (se guarda la lista de series para volver)
    private var inEpisodes = false
    private var savedAll: List<Channel> = emptyList()
    private var savedGroups: List<String> = emptyList()
    private var savedIndex = 0

    private var current: Channel? = null
    private var vodPlaying = false
    private var resumeMs = 0L
    private var retries = 0
    private var panelVisible = false

    private val hideOsd = Runnable { osd.visibility = View.GONE }

    private val groupAdapter = RowAdapter(
        onClick = { pos -> onGroupClick(pos) },
        onLong = { pos -> onGroupLong(pos) }
    )
    private val channelAdapter = CardAdapter(
        onClick = { pos -> onChannelClick(pos) },
        onLong = { pos -> toggleFav(pos) }
    )

    private val setupLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                // Puede haber cambiado la cuenta: se descartan películas y series guardadas.
                repo.clearVodCache()
                lists.clear()
                preloadStarted = false
                clearSearch()
                section = Section.LIVE
                inEpisodes = false
                favView = false
                homeShown = true
                updateSectionButtons()
                refresh(false)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = Prefs(this)
        repo = PlaylistRepo(this, prefs)
        favs = prefs.loadFavs()

        playerView = findViewById(R.id.player)
        playerView.useController = false
        panel = findViewById(R.id.panel)
        groupList = findViewById(R.id.groupList)
        channelList = findViewById(R.id.channelList)
        osd = findViewById(R.id.osd)
        status = findViewById(R.id.status)
        info = findViewById(R.id.info)
        sectionRow = findViewById(R.id.sectionRow)
        btnLive = findViewById(R.id.btnLive)
        btnMovies = findViewById(R.id.btnMovies)
        btnSeries = findViewById(R.id.btnSeries)
        btnFavs = findViewById(R.id.btnFavs)
        home = findViewById(R.id.home)
        focusLabel = findViewById(R.id.focusLabel)
        railLabel = findViewById(R.id.railLabel)
        for (id in intArrayOf(
            R.id.btnLive, R.id.btnMovies, R.id.btnSeries, R.id.btnFavs,
            R.id.btnSettings
        )) {
            findViewById<View>(id).setOnFocusChangeListener { v, focused ->
                if (focused) showRailLabel(v) else railLabel.visibility = View.GONE
            }
        }
        searchBox = findViewById(R.id.searchBox)
        searchBox.doAfterTextChanged { if (!muteSearch) onQueryChanged(it?.toString() ?: "") }
        searchBox.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                hideKeyboard()
                focusChannel(0)
                true
            } else false
        }

        // Control táctil (móvil o tableta): tocar la pantalla abre o cierra el menú.
        findViewById<View>(R.id.root).setOnClickListener {
            when {
                panelVisible -> closePanel()
                liveList.isEmpty() && all.isEmpty() -> openSetup()
                current != null -> if (barVisible()) hideBar() else showBar()
                else -> openPanel()
            }
        }

        groupAdapter.label = { i -> groups[i] }
        channelAdapter.title = { i -> shown[i].name }
        channelAdapter.logo = { i -> shown[i].logo }
        channelAdapter.fav = { i -> favs.contains(shown[i].url) }

        groupList.layoutManager = LinearLayoutManager(this)
        groupList.adapter = groupAdapter
        channelList.layoutManager = GridLayoutManager(this, 4)
        channelList.adapter = channelAdapter

        btnLive.setOnClickListener { switchSection(Section.LIVE) }
        btnMovies.setOnClickListener { switchSection(Section.MOVIES) }
        btnSeries.setOnClickListener { switchSection(Section.SERIES) }
        btnFavs.setOnClickListener { openFavs() }
        findViewById<View>(R.id.btnHomeMenu).setOnClickListener { hideHome(); openPanel() }
        epAdapter = EpAdapter { }
        findViewById<RecyclerView>(R.id.dEps).apply {
            layoutManager = LinearLayoutManager(this@MainActivity, LinearLayoutManager.HORIZONTAL, false)
            adapter = epAdapter
            itemAnimator = null
        }
        groupAdapter.onFocusItem = { v, f -> if (f) showFocusLabel(v as TextView) else focusLabel.visibility = View.GONE }
        channelAdapter.onFocusTitle = { tv, f -> if (f) showFocusLabel(tv) else focusLabel.visibility = View.GONE }
        findViewById<View>(R.id.btnClose).setOnClickListener { closePanel() }
        findViewById<View>(R.id.btnOrganize).setOnClickListener { showOrganize() }
        findViewById<View>(R.id.btnSettings).setOnClickListener { openSetup() }
        playBar = findViewById(R.id.playBar)
        splash = findViewById(R.id.splash)
        detail = findViewById(R.id.detail)
        epgLine = findViewById(R.id.epgLine)
        channelAdapter.onFocus = { pos ->
            epgPos = pos
            ui.removeCallbacks(epgTask)
            ui.postDelayed(epgTask, 300)
        }
        findViewById<View>(R.id.barAudio).setOnClickListener { hideBar(); chooseTrack(C.TRACK_TYPE_AUDIO) }
        findViewById<View>(R.id.barSubs).setOnClickListener { hideBar(); chooseTrack(C.TRACK_TYPE_TEXT) }
        findViewById<View>(R.id.barList).setOnClickListener { hideBar(); openListFromPlayback() }
        findViewById<View>(R.id.barFormat).setOnClickListener { cycleFormat(); keepBar() }
        findViewById<View>(R.id.barSpeed).setOnClickListener { cycleSpeed(); keepBar() }
        findViewById<View>(R.id.barLast).setOnClickListener { hideBar(); goPrevious() }
        findViewById<View>(R.id.barSleep).setOnClickListener { hideBar(); showSleepMenu() }
        findViewById<View>(R.id.barPip).setOnClickListener { enterPip() }
        playerView.resizeMode = resizeModes[prefs.resizeMode.coerceIn(0, resizeModes.size - 1)]
        seekBar = findViewById(R.id.seekBar)
        seekPos = findViewById(R.id.seekPos)
        seekDur = findViewById(R.id.seekDur)
        seekBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: android.widget.SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val d = player?.duration ?: return
                if (d == C.TIME_UNSET || d <= 0) return
                seekPos.text = fmt(d * progress / 1000)
            }
            override fun onStartTrackingTouch(sb: android.widget.SeekBar) {
                ui.removeCallbacks(autoHideBar)
                seeking = true
            }
            override fun onStopTrackingTouch(sb: android.widget.SeekBar) {
                seeking = false
                val d = player?.duration ?: return
                if (d != C.TIME_UNSET && d > 0) player?.seekTo(d * sb.progress / 1000)
                ui.postDelayed(autoHideBar, 7000)
            }
        })
        findViewById<View>(R.id.barBack).setOnClickListener { seekBy(-15000); keepBar() }
        findViewById<View>(R.id.barFwd).setOnClickListener { seekBy(30000); keepBar() }
        findViewById<View>(R.id.barPlay).setOnClickListener { togglePause(); keepBar() }
        findViewById<View>(R.id.barNext).setOnClickListener { stepEpisode(1) }
        findViewById<View>(R.id.barPrev).setOnClickListener { stepEpisode(-1) }

        updateSectionButtons()
        refreshLists()

        if (!repo.hasSource()) {
            openSetup()
        } else {
            val cached = repo.cachedText()
            if (cached != null) {
                io.execute {
                    val list = M3uParser.parse(cached)
                    ui.post {
                        liveList = list
                        if (section == Section.LIVE) setChannels(list, true)
                    }
                }
                refresh(true)
            } else {
                refresh(false)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        startPlayer()
        current?.let { play(it, resumeMs) }
        resumeMs = 0
    }

    override fun onStop() {
        super.onStop()
        saveProgressNow()
        resumeMs = if (vodPlaying) (player?.currentPosition ?: 0L) else 0L
        releasePlayer()
    }

    override fun onDestroy() {
        super.onDestroy()
        ui.removeCallbacksAndMessages(null)
        io.shutdownNow()
        searchIo.shutdownNow()
        preloadIo.shutdownNow()
        epgIo.shutdownNow()
        ui.removeCallbacks(sleepTask)
    }

    // ---------------------------------------------------------------- reproductor

    private fun startPlayer() {
        if (player != null) return
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(prefs.userAgent)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(20000)
        val sources = DefaultMediaSourceFactory(DefaultDataSource.Factory(this, http))
        // Buffer acotado: el valor por defecto reserva más de 100 MB en 4K y el Fire Stick se queda sin memoria.
        val load = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15000, 30000, 2500, 5000)
            .setTargetBufferBytes(40 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        val p = ExoPlayer.Builder(this)
            .setMediaSourceFactory(sources)
            .setLoadControl(load)
            .build()
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> if (current != null) showStatus("Cargando…")
                    Player.STATE_READY -> {
                        retries = 0
                        hideStatus()
                    }
                    Player.STATE_ENDED -> if (vodPlaying) {
                        current?.let { prefs.removeProgress(it.url) }
                        playNextEpisode()
                    }
                    else -> {}
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                handlePlayerError(error)
            }
        })
        playerView.player = p
        player = p
    }

    /** Suelta las listas de las otras secciones y la caché de búsqueda; se vuelven a leer del archivo si hacen falta. */
    private fun freeMemory() {
        val keep = section
        lists.keys.filter { it != keep }.forEach { lists.remove(it) }
        normNames = emptyList()
        normFor = null
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            freeMemory()
            coil.Coil.imageLoader(this).memoryCache?.clear()
        }
    }

    private fun releasePlayer() {
        playerView.player = null
        player?.release()
        player = null
    }

    private fun play(ch: Channel, startMs: Long = 0L) {
        val old = current
        if (old != null && !vodPlaying && section == Section.LIVE && old.url != ch.url) prevLive = old
        current = ch
        vodPlaying = section != Section.LIVE
        playSection = section
        if (vodPlaying) freeMemory()
        retries = 0
        if (!vodPlaying) prefs.lastUrl = ch.url
        val inEpNow = vodPlaying && epList.any { it.url == ch.url }
        prefs.addRecent(
            playSection.key,
            if (inEpNow) Recent(ch.url, "$seriesTitle · ${ch.name}", seriesLogo.ifBlank { ch.logo }, seriesTitle)
            else Recent(ch.url, ch.name, ch.logo, "")
        )
        showOsd(if (!vodPlaying) channelNumber(ch).toString() + "  " + ch.name else ch.name)
        ui.removeCallbacks(progressTick)
        if (vodPlaying) ui.postDelayed(progressTick, 10000)
        else epgFor(ch.url) { t ->
            if (t.isNotEmpty() && current?.url == ch.url) {
                showOsd(channelNumber(ch).toString() + "  " + ch.name + "\n" + t)
            }
        }
        val p = player ?: return
        val tb = p.trackSelectionParameters.buildUpon().clearOverrides()
        if (prefs.prefAudio.isNotBlank()) tb.setPreferredAudioLanguage(prefs.prefAudio)
        // Los subtítulos siempre empiezan desactivados; se activan desde el menú.
        tb.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        p.trackSelectionParameters = tb.build()
        speedIdx = 1
        p.setPlaybackSpeed(1f)
        p.setMediaItem(MediaItem.fromUri(ch.url), if (startMs > 0) startMs else C.TIME_UNSET)
        p.prepare()
        p.playWhenReady = true
        showStatus("Cargando…")
        channelAdapter.selected = shown.indexOfFirst { it.url == ch.url }
        channelAdapter.notifyDataSetChanged()
    }

    private fun handlePlayerError(error: PlaybackException) {
        val ch = current ?: return
        if (retries < 3) {
            retries++
            showStatus("Reintentando ($retries/3)…")
            ui.postDelayed({
                if (current === ch) player?.prepare()
            }, 2000)
            return
        }
        val cause = error.cause
        val http = if (cause is HttpDataSource.InvalidResponseCodeException) {
            " (HTTP ${cause.responseCode})"
        } else ""
        showStatus(
            "No se pudo reproducir «${ch.name}»\n${error.errorCodeName}$http\n\n" +
                "Toca la pantalla o pulsa OK para elegir otro."
        )
    }

    private fun step(delta: Int) {
        if (shown.isEmpty()) return
        val i = shown.indexOfFirst { it.url == current?.url }
        val n = if (i < 0) {
            if (delta > 0) 0 else shown.size - 1
        } else {
            (i + delta + shown.size) % shown.size
        }
        val ch = shown[n]
        if (!ch.url.startsWith(SERIES_SCHEME)) play(ch)
    }

    /** Al acabar un episodio pasa al siguiente de la misma temporada. */
    private fun playNextEpisode() {
        val i = epList.indexOfFirst { it.url == current?.url }
        if (i >= 0 && i + 1 < epList.size) play(epList[i + 1])
    }

    // ---------------------------------------------------------------- audio y subtítulos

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

    private fun showTrackMenu() {
        val p = player
        if (p == null || current == null) {
            showOsd("Primero reproduce algo")
            return
        }
        closePanel()
        AlertDialog.Builder(this)
            .setTitle("Audio y subtítulos")
            .setItems(arrayOf("Audio", "Subtítulos")) { _, which ->
                chooseTrack(if (which == 0) C.TRACK_TYPE_AUDIO else C.TRACK_TYPE_TEXT)
            }
            .show()
    }

    private fun chooseTrack(type: Int) {
        val p = player ?: return
        val isText = type == C.TRACK_TYPE_TEXT
        val groups = p.currentTracks.groups.filter { it.type == type && it.length > 0 }
        if (groups.isEmpty()) {
            showOsd(if (isText) "Este contenido no trae subtítulos" else "Este contenido no trae más audios")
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
            showOsd("No hay pistas compatibles")
            return
        }
        AlertDialog.Builder(this)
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
                val known = !lang.isNullOrBlank() && lang != "und"
                if (!isText && known) prefs.prefAudio = lang!!
                showOsd(names[which])
                d.dismiss()
            }
            .show()
    }

    // ---------------------------------------------------------------- organizar

    private fun sortedList(l: List<Channel>): List<Channel> {
        var mode = prefs.sortMode(section.key)
        if (section == Section.LIVE && mode == 2) mode = 0
        return when (mode) {
            1 -> l.sortedWith { a, b -> a.name.trim().compareTo(b.name.trim(), ignoreCase = true) }
            2 -> l.sortedByDescending { it.added }
            else -> l
        }
    }

    private fun sortLabel(): String = when {
        prefs.sortMode(section.key) == 1 -> "nombre A–Z"
        prefs.sortMode(section.key) == 2 && section != Section.LIVE -> "novedades"
        else -> "orden del proveedor"
    }

    private fun showOrganize() {
        if (inEpisodes || favView) {
            showOsd("No disponible aquí")
            return
        }
        if (all.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle("Organizar " + section.noun)
            .setItems(arrayOf("Ordenar por: " + sortLabel(), "Categorías visibles…")) { _, which ->
                if (which == 0) showSortMenu() else showCategoryManager()
            }
            .show()
    }

    private fun showSortMenu() {
        val opts = if (section == Section.LIVE) arrayOf("Orden del proveedor", "Nombre A–Z")
        else arrayOf("Orden del proveedor", "Nombre A–Z", "Novedades primero")
        var cur = prefs.sortMode(section.key)
        if (cur >= opts.size) cur = 0
        AlertDialog.Builder(this)
            .setTitle("Ordenar " + section.noun)
            .setSingleChoiceItems(opts, cur) { d, which ->
                prefs.setSortMode(section.key, which)
                d.dismiss()
                applyFilter()
                focusChannel(0)
            }
            .show()
    }

    private fun showCategoryManager() {
        val cats = all.map { it.group }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER)
        if (cats.isEmpty()) return
        val hidden = prefs.hiddenGroups(section.key)
        val checked = BooleanArray(cats.size) { cats[it] !in hidden }
        AlertDialog.Builder(this)
            .setTitle("Categorías visibles")
            .setMultiChoiceItems(cats.toTypedArray(), checked) { _, i, on -> checked[i] = on }
            .setPositiveButton("Guardar") { _, _ ->
                val h = LinkedHashSet<String>()
                for (i in cats.indices) if (!checked[i]) h.add(cats[i])
                prefs.setHiddenGroups(section.key, h)
                setChannels(all, false)
                focusChannel(0)
            }
            .setNeutralButton("Mostrar todas") { _, _ ->
                prefs.setHiddenGroups(section.key, emptySet())
                setChannels(all, false)
                focusChannel(0)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun onGroupLong(pos: Int) {
        val g = groups.getOrNull(pos) ?: return
        if (favView || inEpisodes || g == ALL || g == CONT || g == BACK) {
            showOrganize()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("«$g»")
            .setItems(arrayOf("Ocultar esta categoría", "Organizar…")) { _, which ->
                if (which == 1) {
                    showOrganize()
                } else {
                    val h = prefs.hiddenGroups(section.key)
                    h.add(g)
                    prefs.setHiddenGroups(section.key, h)
                    setChannels(all, false)
                    focusChannel(0)
                }
            }
            .show()
    }

    // ---------------------------------------------------------------- extras de reproducción

    private var prevLive: Channel? = null
    private var numberBuf = ""
    private val numberTask = Runnable { applyNumber() }
    private var sleepAt = 0L
    private val sleepTask = Runnable { sleepNow() }
    private val speeds = floatArrayOf(0.75f, 1f, 1.25f, 1.5f, 2f)
    private var speedIdx = 1
    private val resizeModes = intArrayOf(
        AspectRatioFrameLayout.RESIZE_MODE_FIT,
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
        AspectRatioFrameLayout.RESIZE_MODE_FILL
    )
    private val resizeNames = arrayOf("Ajustar", "Ampliar", "Estirar")

    private fun channelNumber(ch: Channel): Int = liveList.indexOfFirst { it.url == ch.url } + 1

    private fun goPrevious() {
        val ch = prevLive
        if (ch == null || vodPlaying) {
            showOsd("No hay canal anterior")
            return
        }
        play(ch)
    }

    private fun typeDigit(d: Int) {
        if (numberBuf.length >= 4) numberBuf = ""
        numberBuf += d
        showOsd("Canal " + numberBuf + "_")
        ui.removeCallbacks(numberTask)
        ui.postDelayed(numberTask, 1800)
    }

    private fun applyNumber() {
        val n = numberBuf.toIntOrNull()
        numberBuf = ""
        if (n == null) return
        val ch = liveList.getOrNull(n - 1)
        if (ch == null) showOsd("No existe el canal $n") else play(ch)
    }

    private fun cycleFormat() {
        val i = (prefs.resizeMode + 1) % resizeModes.size
        prefs.resizeMode = i
        playerView.resizeMode = resizeModes[i]
        showOsd("Formato: " + resizeNames[i])
    }

    private fun cycleSpeed() {
        speedIdx = (speedIdx + 1) % speeds.size
        player?.setPlaybackSpeed(speeds[speedIdx])
        updateSpeedLabel()
        showOsd("Velocidad " + speedText())
    }

    private fun speedText(): String = speeds[speedIdx].toString().removeSuffix(".0") + "x"

    private fun updateSpeedLabel() {
        findViewById<Button>(R.id.barSpeed).text = speedText()
    }

    private fun showSleepMenu() {
        val opts = arrayOf("Desactivado", "15 minutos", "30 minutos", "45 minutos", "60 minutos", "90 minutos")
        val mins = intArrayOf(0, 15, 30, 45, 60, 90)
        AlertDialog.Builder(this)
            .setTitle(if (sleepAt > 0) "Temporizador (quedan " + sleepLeft() + ")" else "Temporizador para dormir")
            .setItems(opts) { _, which ->
                ui.removeCallbacks(sleepTask)
                if (mins[which] == 0) {
                    sleepAt = 0L
                    showOsd("Temporizador desactivado")
                } else {
                    sleepAt = System.currentTimeMillis() + mins[which] * 60000L
                    ui.postDelayed(sleepTask, mins[which] * 60000L)
                    showOsd("Se parará en " + opts[which])
                }
                updateSleepLabel()
            }
            .show()
    }

    private fun sleepLeft(): String {
        val m = ((sleepAt - System.currentTimeMillis()) / 60000L).coerceAtLeast(0) + 1
        return "$m min"
    }

    private fun updateSleepLabel() {
        findViewById<Button>(R.id.barSleep).text = if (sleepAt > 0) "Dormir · " + sleepLeft() else "Dormir"
    }

    private fun sleepNow() {
        sleepAt = 0L
        saveProgressNow()
        player?.stop()
        current = null
        vodPlaying = false
        hideStatus()
        hideBar()
        openPanel()
        showOsd("⏲ Temporizador: reproducción detenida")
    }

    private fun isTv(): Boolean =
        (getSystemService(UI_MODE_SERVICE) as UiModeManager).currentModeType == Configuration.UI_MODE_TYPE_TELEVISION

    private fun pipSupported(): Boolean =
        Build.VERSION.SDK_INT >= 26 && packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    private fun enterPip() {
        if (!pipSupported() || current == null) return
        hideBar()
        closePanel()
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
            }
        } catch (e: Exception) {
            showOsd("No se pudo abrir la ventana flotante")
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (current != null && !isTv()) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        if (isInPictureInPictureMode) {
            hideBar()
            closePanel()
            osd.visibility = View.GONE
        }
    }

    // ---------------------------------------------------------------- guía, progreso y fichas

    private val epgIo = Executors.newSingleThreadExecutor()
    private val epgCache = HashMap<String, Pair<Long, String>>()
    private var epgPos = -1
    private lateinit var epgLine: TextView
    private var playSection = Section.LIVE
    private var seriesLogo = ""
    private var epList: List<Channel> = emptyList()
    private var epSeries: Channel? = null
    private var detailEps: List<Channel> = emptyList()
    private var detailSeason = 0
    private lateinit var epAdapter: EpAdapter
    private lateinit var detail: View
    private var detailCh: Channel? = null

    private val epgTask = Runnable {
        val pos = epgPos
        val ch = shown.getOrNull(pos)
        if (ch == null || section != Section.LIVE || !panelVisible) return@Runnable
        epgFor(ch.url) { t ->
            if (epgPos == pos && epgLine.visibility != View.GONE) {
                epgLine.text = t.replace("\n", "  ·  ")
            }
        }
    }

    private val progressTick = object : Runnable {
        override fun run() {
            saveProgressNow()
            if (vodPlaying) ui.postDelayed(this, 10000)
        }
    }

    private fun hm(sec: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(sec * 1000))

    private fun epgText(list: List<EpgItem>): String {
        val now = System.currentTimeMillis() / 1000
        val up = list.filter { it.end > now }.sortedBy { it.start }
        if (up.isEmpty()) return ""
        val a = up[0]
        val sb = StringBuilder(if (a.start <= now) "Ahora: " else "A continuación: ")
        sb.append(a.title).append(" (").append(hm(a.start)).append("–").append(hm(a.end)).append(")")
        up.getOrNull(1)?.let { sb.append("\nDespués: ").append(it.title).append(" (").append(hm(it.start)).append(")") }
        return sb.toString()
    }

    /** Guía del canal (Ahora / Después). Solo con acceso Xtream; guarda 2 minutos en memoria. */
    private fun epgFor(url: String, cb: (String) -> Unit) {
        if (!url.contains("/live/") || !repo.xtreamMode()) return
        val c = epgCache[url]
        if (c != null && System.currentTimeMillis() - c.first < 120000) {
            cb(c.second)
            return
        }
        try {
            epgIo.execute {
                val t = try { epgText(repo.shortEpg(url)) } catch (e: Exception) { "" }
                ui.post {
                    epgCache[url] = Pair(System.currentTimeMillis(), t)
                    cb(t)
                }
            }
        } catch (e: Exception) {
            // la actividad se está cerrando
        }
    }

    private fun resumePos(url: String): Long {
        val p = prefs.progressFor(url) ?: return 0L
        return if (p.pos > 15000) p.pos else 0L
    }

    private fun contList(): List<Channel> =
        prefs.loadProgress().filter { it.section == section.key }.map { Channel(it.name, CONT, it.logo, it.url) }

    /** Guarda dónde va la película o el episodio; si está casi acabado lo quita de «Continuar viendo». */
    private fun saveProgressNow() {
        val p = player ?: return
        val ch = current ?: return
        if (!vodPlaying) return
        val dur = p.duration
        val pos = p.currentPosition
        if (dur == C.TIME_UNSET || dur <= 0 || pos < 20000) return
        if (dur - pos < 90000 || pos * 100 / dur >= 95) {
            prefs.removeProgress(ch.url)
            prefs.markSeen(ch.url)
            return
        }
        val inEp = epList.any { it.url == ch.url }
        val name = if (inEp) "$seriesTitle · ${ch.name}" else ch.name
        val logo = if (inEp && seriesLogo.isNotBlank()) seriesLogo else ch.logo
        prefs.saveProgress(Progress(ch.url, name, logo, playSection.key, pos, dur, System.currentTimeMillis()))
    }

    private fun toggleFavUrl(url: String) {
        if (!favs.add(url)) favs.remove(url)
        prefs.saveFavs(favs)
        val copy = LinkedHashSet(favs)
        io.execute {
            try {
                repo.pushFavs(copy)
            } catch (e: Exception) {
                // sin servidor o sin red: los favoritos siguen guardados en el dispositivo
            }
        }
    }

    private fun detailVisible() = detail.visibility == View.VISIBLE

    private fun updateDetailFav() {
        val ch = detailCh ?: return
        findViewById<Button>(R.id.dFav).text = if (favs.contains(ch.url)) "★ En favoritos" else "☆ Favorito"
    }

    private fun showDetail(ch: Channel) {
        detailCh = ch
        val isSeries = ch.url.startsWith(SERIES_SCHEME)
        val start = if (isSeries) 0L else resumePos(ch.url)
        findViewById<TextView>(R.id.dTitle).text = ch.name
        findViewById<TextView>(R.id.dMeta).text = ""
        findViewById<TextView>(R.id.dPlot).text = "Cargando…"
        val poster = findViewById<ImageView>(R.id.dPoster)
        poster.setImageDrawable(null)
        if (ch.logo.startsWith("http")) poster.load(ch.logo) { crossfade(150) }

        val play = findViewById<Button>(R.id.dPlay)
        val restart = findViewById<Button>(R.id.dRestart)
        play.text = when {
            isSeries -> "Cargando episodios…"
            start > 0 -> "▶ Reanudar " + fmt(start)
            else -> "▶ Reproducir"
        }
        restart.visibility = if (start > 0) View.VISIBLE else View.GONE
        findViewById<View>(R.id.dTabsScroll).visibility = View.GONE
        findViewById<View>(R.id.dEps).visibility = View.GONE
        play.setOnClickListener {
            if (!isSeries) playFromDetail(ch, start)
        }
        restart.setOnClickListener {
            prefs.removeProgress(ch.url)
            playFromDetail(ch, 0L)
        }
        if (isSeries) loadSeriesEpisodes(ch)
        findViewById<View>(R.id.dFav).setOnClickListener {
            toggleFavUrl(ch.url)
            updateDetailFav()
            channelAdapter.notifyDataSetChanged()
        }
        findViewById<View>(R.id.dClose).setOnClickListener { hideDetail() }
        updateDetailFav()

        (panel as android.view.ViewGroup).descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
        detail.visibility = View.VISIBLE
        play.requestFocus()

        io.execute {
            try {
                val inf = repo.loadInfo(ch.url)
                ui.post {
                    if (detailCh?.url != ch.url) return@post
                    findViewById<TextView>(R.id.dTitle).text = inf.title.ifBlank { ch.name }
                    findViewById<TextView>(R.id.dMeta).text =
                        listOf(inf.year, inf.duration, inf.genre, if (inf.rating.isNotBlank()) "★ " + inf.rating else "")
                            .filter { it.isNotBlank() }.joinToString("  ·  ")
                    var plot = inf.plot.ifBlank { "Sin sinopsis disponible." }
                    if (inf.cast.isNotBlank()) plot += "\n\nReparto: " + inf.cast
                    findViewById<TextView>(R.id.dPlot).text = plot
                    if (!ch.logo.startsWith("http") && inf.cover.startsWith("http")) {
                        poster.load(inf.cover) { crossfade(150) }
                    }
                }
            } catch (e: Exception) {
                ui.post {
                    if (detailCh?.url == ch.url) {
                        findViewById<TextView>(R.id.dPlot).text = "Sin más información disponible."
                    }
                }
            }
        }
    }

    /** Carga los episodios de la serie y monta las pestañas de temporada en la ficha. */
    private fun loadSeriesEpisodes(ch: Channel) {
        detailEps = emptyList()
        io.execute {
            try {
                val eps = repo.loadEpisodes(ch.url.removePrefix(SERIES_SCHEME))
                ui.post {
                    if (detailCh?.url != ch.url) return@post
                    setupSeriesDetail(ch, eps)
                }
            } catch (e: Exception) {
                ui.post {
                    if (detailCh?.url != ch.url) return@post
                    findViewById<Button>(R.id.dPlay).text = "No se pudieron cargar los episodios"
                }
            }
        }
    }

    private fun epFraction(c: Channel): Int {
        val p = prefs.progressFor(c.url) ?: return 0
        return if (p.dur > 0) (p.pos * 100 / p.dur).toInt() else 0
    }

    private fun setupSeriesDetail(ch: Channel, eps: List<Channel>) {
        detailEps = eps
        // Episodio por el que seguir: el último empezado; si no hay, el primero sin ver.
        val resume = eps.mapNotNull { e -> prefs.progressFor(e.url)?.let { e to it } }
            .maxByOrNull { it.second.ts }
        val target = resume?.first ?: eps.firstOrNull { !prefs.isSeen(it.url) } ?: eps.first()
        val pos = resume?.second?.pos?.takeIf { it > 15000 } ?: 0L
        val label = "T" + target.season + " · E" + target.num
        val play = findViewById<Button>(R.id.dPlay)
        play.text = if (pos > 0) "▶ Continuar $label  " + fmt(pos) else "▶ Reproducir $label"
        play.setOnClickListener { playEpisode(ch, target, pos) }
        val restart = findViewById<Button>(R.id.dRestart)
        if (pos > 0) {
            restart.visibility = View.VISIBLE
            restart.text = "↺ Desde el principio"
            restart.setOnClickListener {
                prefs.removeProgress(target.url)
                playEpisode(ch, target, 0L)
            }
        } else restart.visibility = View.GONE

        epAdapter.fallbackImage = ch.logo
        epAdapter.fraction = { epFraction(it) }
        epAdapter.seen = { prefs.isSeen(it.url) }
        epAdapter.onClickEp = { e -> playEpisode(ch, e, resumePos(e.url)) }

        val seasons = eps.map { it.season }.distinct().sorted()
        val tabs = findViewById<android.widget.LinearLayout>(R.id.dTabs)
        tabs.removeAllViews()
        for (s in seasons) {
            val b = layoutInflater.inflate(R.layout.item_tab, tabs, false) as Button
            b.text = "Temporada $s"
            b.tag = s
            b.setOnFocusChangeListener { _, f -> if (f) selectSeason(s) }
            b.setOnClickListener {
                selectSeason(s)
                findViewById<RecyclerView>(R.id.dEps).requestFocus()
            }
            tabs.addView(b)
        }
        findViewById<View>(R.id.dTabsScroll).visibility = View.VISIBLE
        findViewById<View>(R.id.dEps).visibility = View.VISIBLE
        selectSeason(target.season)
    }

    private fun selectSeason(s: Int) {
        if (detailSeason == s && epAdapter.items.isNotEmpty()) return
        detailSeason = s
        val tabs = findViewById<android.widget.LinearLayout>(R.id.dTabs)
        for (i in 0 until tabs.childCount) tabs.getChildAt(i).isSelected = (tabs.getChildAt(i).tag == s)
        epAdapter.items = detailEps.filter { it.season == s }
        epAdapter.current = current?.url ?: ""
        epAdapter.notifyDataSetChanged()
    }

    private fun playEpisode(series: Channel, ep: Channel, startMs: Long) {
        epList = detailEps
        epSeries = series
        seriesTitle = series.name
        seriesLogo = series.logo
        playFromDetail(ep, startMs)
    }

    private fun hideDetail(restoreFocus: Boolean = true) {
        val ch = detailCh
        detail.visibility = View.GONE
        detailCh = null
        detailSeason = 0
        epAdapter.items = emptyList()
        epAdapter.notifyDataSetChanged()
        (panel as android.view.ViewGroup).descendantFocusability = android.view.ViewGroup.FOCUS_BEFORE_DESCENDANTS
        if (restoreFocus && ch != null) {
            val i = shown.indexOfFirst { it.url == ch.url }
            focusChannel(if (i < 0) 0 else i)
        }
    }

    private fun playFromDetail(ch: Channel, startMs: Long) {
        hideDetail(false)
        play(ch, startMs)
        closePanel()
        if (startMs > 0) showOsd("Reanudando en " + fmt(startMs))
        if (searching()) {
            clearSearch()
            applyFilter()
        }
    }

    private lateinit var playBar: View
    private lateinit var splash: View

    private fun hideSplash() {
        if (splash.visibility == View.VISIBLE) splash.visibility = View.GONE
    }
    private val autoHideBar = Runnable { hideBar() }

    private fun barVisible() = playBar.visibility == View.VISIBLE

    private lateinit var seekBar: android.widget.SeekBar
    private lateinit var seekPos: TextView
    private lateinit var seekDur: TextView
    private var seeking = false
    private val tick = object : Runnable {
        override fun run() {
            if (!barVisible()) return
            val p = player
            if (p != null && !seeking) {
                val d = p.duration
                val pos = p.currentPosition
                seekPos.text = fmt(pos)
                if (d != C.TIME_UNSET && d > 0) {
                    seekDur.text = fmt(d)
                    seekBar.progress = (pos * 1000 / d).toInt().coerceIn(0, 1000)
                }
            }
            ui.postDelayed(this, 500)
        }
    }

    private fun keepBar() {
        ui.removeCallbacks(autoHideBar)
        ui.postDelayed(autoHideBar, 7000)
    }

    private fun episodePos(): Int = epList.indexOfFirst { it.url == current?.url }

    private fun stepEpisode(delta: Int) {
        val i = episodePos()
        val j = i + delta
        if (i >= 0 && j in epList.indices) {
            hideBar()
            play(epList[j])
        }
    }

    private fun showBar() {
        if (current == null) return
        val vod = vodPlaying
        findViewById<View>(R.id.seekRow).visibility = if (vod) View.VISIBLE else View.GONE
        findViewById<TextView>(R.id.barTitle).text = nowTitle()
        val i = episodePos()
        findViewById<View>(R.id.barPrev).visibility = if (i > 0) View.VISIBLE else View.GONE
        findViewById<View>(R.id.barNext).visibility =
            if (i >= 0 && i + 1 < epList.size) View.VISIBLE else View.GONE
        playBar.visibility = View.VISIBLE
        findViewById<View>(R.id.barSpeed).visibility = if (vod) View.VISIBLE else View.GONE
        findViewById<View>(R.id.barLast).visibility = if (!vod && prevLive != null) View.VISIBLE else View.GONE
        findViewById<View>(R.id.barPip).visibility = if (pipSupported()) View.VISIBLE else View.GONE
        updateSpeedLabel()
        updateSleepLabel()
        val be = findViewById<TextView>(R.id.barEpg)
        be.visibility = View.GONE
        if (!vod) current?.let { c ->
            epgFor(c.url) { t ->
                if (t.isNotEmpty() && barVisible() && current?.url == c.url) {
                    be.text = t
                    be.visibility = View.VISIBLE
                }
            }
        }
        findViewById<View>(if (vod) R.id.barPlay else R.id.barAudio).requestFocus()
        keepBar()
        ui.removeCallbacks(tick)
        ui.post(tick)
    }

    private fun hideBar() {
        ui.removeCallbacks(autoHideBar)
        ui.removeCallbacks(tick)
        playBar.visibility = View.GONE
    }

    private fun togglePause() {
        val p = player ?: return
        p.playWhenReady = !p.playWhenReady
        showOsd(nowTitle() + "\n" + (if (p.playWhenReady) "▶ " else "⏸ ") + clock(p.currentPosition, p.duration))
    }

    private fun seekBy(deltaMs: Long) {
        val p = player ?: return
        val dur = p.duration
        var pos = p.currentPosition + deltaMs
        if (pos < 0) pos = 0
        if (dur != C.TIME_UNSET && pos > dur) pos = dur
        p.seekTo(pos)
        showOsd(clock(pos, dur))
    }

    private fun fmt(ms: Long): String {
        val s = ms / 1000
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }

    private fun clock(pos: Long, dur: Long): String =
        fmt(pos) + if (dur != C.TIME_UNSET && dur > 0) " / " + fmt(dur) else ""

    // ---------------------------------------------------------------- lista

    private fun setChannels(list: List<Channel>, auto: Boolean) {
        hideSplash()
        if (favView && !inEpisodes) {
            all = list.filter { favs.contains(it.url) }
            groups = favSections().map { it.label }
            groupIndex = favSections().indexOf(section).coerceAtLeast(0)
            applyFilter()
            updateInfo()
            hideStatus()
            return
        }
        all = list
        val hidden = prefs.hiddenGroups(section.key)
        val names = list.map { it.group }.distinct().filter { it !in hidden }
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
        groups = (if (section == Section.LIVE) listOf(ALL) else listOf(ALL, CONT)) + names
        val idx = if (section == Section.LIVE) groups.indexOf(prefs.lastGroup) else -1
        groupIndex = if (idx < 0) 0 else idx
        applyFilter()
        updateInfo()
        hideStatus()
        if (searching()) {
            hits = null
            runSearch()
        }

        if (auto && current == null && list.isNotEmpty()) showHome()
    }

    private var seriesTitle = ""

    private fun updateInfo() {
        if (searching()) {
            info.text = when {
                hits == null -> "Buscando «$query»…"
                shown.isEmpty() -> "Sin resultados para «$query»"
                else -> "Resultados para «$query»  ·  ${shown.size}"
            }
            return
        }
        val g = groups.getOrElse(groupIndex) { ALL }
        val head = if (inEpisodes) seriesTitle else if (favView) "💫 Favoritos · " + section.label else section.label
        val where = if (g == ALL || favView || inEpisodes && g == BACK) "" else "  ·  $g"
        info.text = head + where + "  ·  ${shown.size}"
    }

    private fun spanFor(poster: Boolean): Int {
        val d = resources.displayMetrics.density
        val avail = resources.displayMetrics.widthPixels - (64 + 34 + 160 + 12 + 24) * d
        val cell = ((if (poster) CardAdapter.POSTER_W else CardAdapter.WIDE_W) + 14) * d
        return (avail / cell).toInt().coerceAtLeast(2)
    }

    private fun applyFilter() {
        if (searching()) {
            shown = hits ?: shown
            refreshLists()
            return
        }
        val g = groups.getOrElse(groupIndex) { ALL }
        val favList = favView && !inEpisodes
        shown = when {
            favList -> all
            g == ALL -> all
            g == CONT -> contList()
            else -> all.filter { it.group == g }
        }
        if (g == ALL && !inEpisodes && !favView) {
            val hid = prefs.hiddenGroups(section.key)
            if (hid.isNotEmpty()) shown = shown.filter { it.group !in hid }
        }
        if (g != CONT && !inEpisodes) shown = sortedList(shown)
        refreshLists()
    }

    private fun refreshLists() {
        groupAdapter.size = groups.size
        groupAdapter.selected = groupIndex
        groupAdapter.notifyDataSetChanged()
        val poster = !inEpisodes && section != Section.LIVE
        channelAdapter.poster = poster
        epgLine.text = ""
        epgLine.visibility =
            if (section == Section.LIVE && !inEpisodes && repo.xtreamMode()) View.INVISIBLE else View.GONE
        (channelList.layoutManager as GridLayoutManager).spanCount = spanFor(poster)
        updateInfo()
        updateSearchHint()
        channelAdapter.size = shown.size
        channelAdapter.selected = shown.indexOfFirst { it.url == current?.url }
        channelAdapter.notifyDataSetChanged()
    }

    /** Descarga de nuevo los canales en directo. */
    private fun refresh(silent: Boolean) {
        if (!silent) showStatus("Descargando lista…")
        io.execute {
            try {
                val loaded = repo.download()
                val list = M3uParser.parse(loaded.text)
                ui.post {
                    loaded.favs?.let {
                        favs = LinkedHashSet(it)
                        prefs.saveFavs(favs)
                    }
                    liveList = list
                    if (section == Section.LIVE) setChannels(list, true) else hideStatus()
                    updateSectionButtons()
                }
            } catch (e: Exception) {
                ui.post {
                    hideSplash()
                    if (liveList.isEmpty()) {
                        showStatus(
                            "No se pudo cargar la lista\n${e.message ?: e.javaClass.simpleName}\n\n" +
                                "Toca la pantalla o pulsa OK para abrir los ajustes."
                        )
                    } else if (!silent) {
                        showStatus("No se pudo actualizar: ${e.message ?: e.javaClass.simpleName}")
                        ui.postDelayed({ hideStatus() }, 4000)
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- secciones

    private fun updateSectionButtons() {
        sectionRow.visibility = if (repo.xtreamMode()) View.VISIBLE else View.GONE
        btnLive.isSelected = !favView && section == Section.LIVE
        btnMovies.isSelected = !favView && section == Section.MOVIES
        btnSeries.isSelected = !favView && section == Section.SERIES
        btnFavs.isSelected = favView
        linkRail()
    }

    /** Arriba y abajo recorren solo los iconos del menú lateral, en orden. */
    private fun linkRail() {
        val items = ArrayList<View>()
        if (repo.xtreamMode()) {
            items.add(btnLive)
            items.add(btnMovies)
            items.add(btnSeries)
        }
        items.add(btnFavs)
        items.add(findViewById(R.id.btnSettings))
        for (i in items.indices) {
            val v = items[i]
            v.nextFocusUpId = items[maxOf(i - 1, 0)].id
            v.nextFocusDownId = items[minOf(i + 1, items.size - 1)].id
        }
    }

    private fun switchSection(sec: Section, force: Boolean = false) {
        clearSearch()
        inEpisodes = false
        favView = false
        section = sec
        updateSectionButtons()
        val token = ++loadToken

        if (sec == Section.LIVE) {
            setChannels(liveList, false)
            focusChannel(0)
            return
        }

        val cached = if (force) null else lists[sec]
        if (cached != null) {
            setChannels(cached, false)
            focusChannel(0)
            return
        }

        all = emptyList()
        shown = emptyList()
        groups = listOf(ALL)
        groupIndex = 0
        refreshLists()
        info.text = ""
        showStatus("Cargando ${sec.noun}…\nLa primera vez puede tardar un poco.")
        io.execute {
            try {
                val list = repo.loadVodSection(sec, force)
                ui.post {
                    if (token != loadToken) return@post
                    lists[sec] = list
                    setChannels(list, false)
                    focusChannel(0)
                }
            } catch (e: Exception) {
                ui.post {
                    if (token != loadToken) return@post
                    section = Section.LIVE
                    updateSectionButtons()
                    setChannels(liveList, false)
                    showStatus(
                        "No se pudieron cargar las ${sec.noun}\n${e.message ?: e.javaClass.simpleName}"
                    )
                    ui.postDelayed({ hideStatus() }, 5000)
                }
            }
        }
    }

    private fun openSeries(ch: Channel) {
        val id = ch.url.removePrefix(SERIES_SCHEME)
        seriesLogo = ch.logo
        showStatus("Cargando episodios de «${ch.name}»…")
        val token = ++loadToken
        io.execute {
            try {
                val eps = repo.loadEpisodes(id)
                ui.post {
                    if (token != loadToken) return@post
                    enterEpisodes(ch.name, eps)
                }
            } catch (e: Exception) {
                ui.post {
                    if (token != loadToken) return@post
                    showStatus("No se pudo abrir la serie\n${e.message ?: e.javaClass.simpleName}")
                    ui.postDelayed({ hideStatus() }, 4000)
                }
            }
        }
    }

    private fun enterEpisodes(title: String, eps: List<Channel>) {
        clearSearch()
        if (!inEpisodes) {
            savedAll = all
            savedGroups = groups
            savedIndex = groupIndex
        }
        inEpisodes = true
        all = eps
        val seasons = eps.map { it.group }.distinct()
            .sortedBy { s -> s.filter { it.isDigit() }.toIntOrNull() ?: 0 }
        groups = listOf(BACK) + seasons
        groupIndex = 1.coerceAtMost(groups.size - 1)
        applyFilter()
        seriesTitle = title
        updateInfo()
        hideStatus()
        focusChannel(0)
    }

    private fun leaveEpisodes() {
        if (!inEpisodes) return
        clearSearch()
        inEpisodes = false
        all = savedAll
        groups = savedGroups
        groupIndex = savedIndex
        applyFilter()
        updateInfo()
    }

    private fun favSections(): List<Section> =
        if (repo.xtreamMode()) listOf(Section.LIVE, Section.MOVIES, Section.SERIES) else listOf(Section.LIVE)

    private fun openFavs() {
        clearSearch()
        inEpisodes = false
        favView = true
        showFavCategory(if (section in favSections()) section else Section.LIVE)
    }

    private fun showFavCategory(sec: Section) {
        section = sec
        updateSectionButtons()
        val token = ++loadToken
        val base = if (sec == Section.LIVE) liveList else lists[sec]
        if (base != null) {
            setChannels(base, false)
            focusChannel(0)
            return
        }
        setChannels(emptyList(), false)
        showStatus("Cargando ${sec.noun}…")
        io.execute {
            try {
                val list = repo.loadVodSection(sec, false)
                ui.post {
                    if (token != loadToken || !favView) return@post
                    lists[sec] = list
                    setChannels(list, false)
                    focusChannel(0)
                }
            } catch (e: Exception) {
                ui.post {
                    if (token != loadToken) return@post
                    showStatus("No se pudieron cargar las ${sec.noun}")
                    ui.postDelayed({ hideStatus() }, 4000)
                }
            }
        }
    }

    private fun onGroupClick(pos: Int) {
        clearSearch()
        if (favView && !inEpisodes) {
            favSections().getOrNull(pos)?.let { showFavCategory(it) }
            return
        }
        if (inEpisodes && pos == 0) {
            leaveEpisodes()
            focusChannel(0)
            return
        }
        groupIndex = pos
        if (section == Section.LIVE) prefs.lastGroup = groups[pos]
        applyFilter()
        focusChannel(0)
    }

    private fun onChannelClick(pos: Int) {
        val ch = shown.getOrNull(pos) ?: return
        val cont = !searching() && groups.getOrElse(groupIndex) { ALL } == CONT
        if (section != Section.LIVE && !inEpisodes && !cont) {
            showDetail(ch)
            return
        }
        if (ch.url.startsWith(SERIES_SCHEME)) {
            openSeries(ch)
            return
        }
        val start = if (section != Section.LIVE) resumePos(ch.url) else 0L
        play(ch, start)
        closePanel()
        if (start > 0) showOsd("Reanudando en " + fmt(start))
        if (searching()) {
            clearSearch()
            applyFilter()
        }
    }

    private fun toggleFav(pos: Int) {
        val ch = shown.getOrNull(pos) ?: return
        toggleFavUrl(ch.url)
        if (favView && !inEpisodes) {
            all = all.filter { favs.contains(it.url) }
            applyFilter()
            focusChannel(pos.coerceAtMost(shown.size - 1))
        } else {
            channelAdapter.notifyItemChanged(pos)
        }
    }

    private fun favFocused() {
        val f = currentFocus ?: return
        if (f.parent === channelList) {
            val pos = channelList.getChildAdapterPosition(f)
            if (pos >= 0) toggleFav(pos)
        }
    }

    // ---------------------------------------------------------------- precarga

    /**
     * Con acceso Xtream, cuando ya están los canales se descargan en segundo plano las películas
     * y luego las series, para que al abrir esas pestañas estén listas. Se espera unos segundos
     * para no competir con el arranque del canal.
     */
    private fun startPreload() {
        if (preloadStarted || !repo.xtreamMode()) return
        preloadStarted = true
        ui.postDelayed({
            preloadIo.execute {
                for (sec in listOf(Section.MOVIES, Section.SERIES)) {
                    try {
                        val l = repo.loadVodSection(sec, false)
                        ui.post { if (lists[sec] == null) lists[sec] = l }
                    } catch (e: Exception) {
                        // sin red o sin esa sección: se pedirá al abrir la pestaña
                    }
                }
            }
        }, 4000)
    }

    // ---------------------------------------------------------------- búsqueda

    private fun searching() = query.length >= 2

    private fun norm(s: String): String =
        diacritics.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "").lowercase()

    private fun onQueryChanged(text: String) {
        query = text.trim()
        ui.removeCallbacks(runSearchTask)
        if (searching()) {
            ui.postDelayed(runSearchTask, 200)
        } else {
            searchToken++
            hits = null
            applyFilter()
        }
    }

    private fun clearSearch() {
        ui.removeCallbacks(runSearchTask)
        searchToken++
        query = ""
        hits = null
        if (searchBox.text.isNotEmpty()) {
            muteSearch = true
            searchBox.setText("")
            muteSearch = false
        }
    }

    /** Filtra en segundo plano para que escribir no se atasque con listas de miles de títulos. */
    private fun runSearch() {
        if (!searching()) return
        val q = norm(query)
        val base = all
        val hid = if (favView) emptySet() else prefs.hiddenGroups(section.key).toSet()
        val token = ++searchToken
        searchIo.execute {
            var names = normNames
            if (normFor !== base) {
                names = base.map { norm(it.name) }
                normNames = names
                normFor = base
            }
            val out = ArrayList<Channel>()
            for (i in base.indices) if (names[i].contains(q) && (hid.isEmpty() || base[i].group !in hid)) out.add(base[i])
            ui.post {
                if (token == searchToken && base === all) {
                    hits = out
                    applyFilter()
                }
            }
        }
    }

    private fun updateSearchHint() {
        searchBox.hint = when {
            inEpisodes -> "Buscar en episodios"
            section == Section.LIVE -> "Buscar en canales"
            section == Section.MOVIES -> "Buscar en películas"
            else -> "Buscar en series"
        }
    }

    private fun focusSearch() {
        searchBox.requestFocus()
        searchBox.post {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(searchBox, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(searchBox.windowToken, 0)
    }

    // ---------------------------------------------------------------- interfaz

    /** Nombre del botón del carril lateral, flotando a su derecha mientras tiene el foco. */
    private fun showRailLabel(v: View) {
        val text = v.contentDescription ?: return
        railLabel.text = text
        railLabel.visibility = View.VISIBLE
        railLabel.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val a = IntArray(2)
        val b = IntArray(2)
        v.getLocationInWindow(a)
        findViewById<View>(R.id.root).getLocationInWindow(b)
        railLabel.translationY = (a[1] - b[1] + (v.height - railLabel.measuredHeight) / 2).toFloat()
    }

    // ---------------------------------------------------------------- inicio y etiqueta de foco

    private fun homeVisible() = home.visibility == View.VISIBLE

    private fun hideHome() {
        home.visibility = View.GONE
    }

    private fun showHome() {
        if (homeShown) return
        homeShown = true
        hideSplash()
        home.visibility = View.VISIBLE
        if (!fillHome()) {
            hideHome()
            openPanel()
        }
    }

    /** Rellena las tres columnas con lo último visto. Devuelve false si no hay nada. */
    private fun fillHome(): Boolean {
        val cols = listOf(
            Triple(R.id.homeLive, Section.LIVE, R.id.homeColLive),
            Triple(R.id.homeMovies, Section.MOVIES, R.id.homeColMovies),
            Triple(R.id.homeSeries, Section.SERIES, R.id.homeColSeries)
        )
        var any = false
        var first: View? = null
        for ((boxId, sec, colId) in cols) {
            val col = findViewById<View>(colId)
            col.visibility = if (sec != Section.LIVE && !repo.xtreamMode()) View.GONE else View.VISIBLE
            val box = findViewById<android.widget.LinearLayout>(boxId)
            box.removeAllViews()
            val items = prefs.recents(sec.key).take(4)
            if (items.isEmpty()) {
                val t = TextView(this)
                t.text = "Aún no has visto nada"
                t.setTextColor(0xFF8A90A2.toInt())
                t.textSize = 13f
                box.addView(t)
                continue
            }
            any = true
            for (r in items) {
                val v = layoutInflater.inflate(R.layout.item_home, box, false)
                v.findViewById<TextView>(R.id.hName).text = r.name
                val img = v.findViewById<ImageView>(R.id.hImg)
                img.scaleType = if (sec == Section.LIVE) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
                if (r.logo.startsWith("http")) img.load(r.logo) { crossfade(150) }
                v.setOnClickListener { openFromHome(sec, Channel(r.name, "", r.logo, r.url)) }
                box.addView(v)
                if (first == null) first = v
            }
        }
        if (!any) return false
        (first ?: findViewById<View>(R.id.btnHomeMenu)).requestFocus()
        return true
    }

    private fun openFromHome(sec: Section, ch: Channel) {
        hideHome()
        section = sec
        inEpisodes = false
        favView = false
        updateSectionButtons()
        if (sec == Section.LIVE) {
            setChannels(liveList, false)
            play(ch)
            return
        }
        val start = resumePos(ch.url)
        play(ch, start)
        if (start > 0) showOsd("Reanudando en " + fmt(start))
        // Deja cargada la lista de esa sección por si se abre el menú.
        val cached = lists[sec]
        if (cached != null) {
            setChannels(cached, false)
        } else {
            io.execute {
                try {
                    val l = repo.loadVodSection(sec, false)
                    ui.post {
                        lists[sec] = l
                        if (section == sec && !inEpisodes && !favView) setChannels(l, false)
                    }
                } catch (e: Exception) {
                    // sin red: se cargará al abrir la pestaña
                }
            }
        }
    }

    /** Muestra el nombre completo del elemento enfocado, aunque salga de su columna. */
    private fun showFocusLabel(tv: TextView) {
        val lay = tv.layout
        val cut = lay != null && lay.lineCount > 0 && lay.getEllipsisCount(lay.lineCount - 1) > 0
        if (!cut) {
            focusLabel.visibility = View.GONE
            return
        }
        focusLabel.text = tv.text
        focusLabel.visibility = View.VISIBLE
        focusLabel.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val a = IntArray(2)
        val b = IntArray(2)
        tv.getLocationInWindow(a)
        findViewById<View>(R.id.root).getLocationInWindow(b)
        val rootW = findViewById<View>(R.id.root).width
        val x = (a[0] - b[0]).coerceAtMost(rootW - focusLabel.measuredWidth - 8).coerceAtLeast(0)
        focusLabel.translationX = x.toFloat()
        focusLabel.translationY = (a[1] - b[1]).toFloat()
    }

    private fun openSetup() {
        hideSplash()
        closePanel()
        setupLauncher.launch(Intent(this, SetupActivity::class.java))
    }

    /** Desde la reproducción: si es un capítulo, vuelve a la ficha de su serie; si no, a la lista. */
    private fun openListFromPlayback() {
        val s = epSeries.takeIf { vodPlaying && epList.any { e -> e.url == current?.url } }
        openPanel()
        if (s != null) showDetail(s)
    }

    /** Título de lo que se reproduce; en un capítulo, con el nombre de la serie. */
    private fun nowTitle(): String {
        val c = current ?: return ""
        return if (epList.any { it.url == c.url }) seriesTitle + " · " + c.name else c.name
    }

    private fun openPanel() {
        hideSplash()
        hideHome()
        hideBar()
        saveProgressNow()
        if (!searching() && groups.getOrElse(groupIndex) { ALL } == CONT) applyFilter()
        syncGroupToCurrent()
        val playingLive = current != null && !vodPlaying
        panel.setBackgroundColor(if (playingLive) 0xEE0B0D12.toInt() else 0xFF0B0D12.toInt())
        findViewById<View>(R.id.btnClose).visibility = if (current != null) View.VISIBLE else View.GONE
        panel.visibility = View.VISIBLE
        panelVisible = true
        val idx = shown.indexOfFirst { it.url == current?.url }
        if (shown.isEmpty()) {
            groupList.postDelayed({
                groupList.findViewHolderForAdapterPosition(groupIndex)?.itemView?.requestFocus()
            }, 60)
        } else {
            focusChannel(if (idx < 0) 0 else idx)
        }
    }

    /** Si el grupo abierto no contiene lo que se está reproduciendo, vuelve al grupo de ese canal. */
    private fun syncGroupToCurrent() {
        val c = current ?: return
        if (searching() || inEpisodes || favView || playSection != section) return
        if (shown.any { it.url == c.url }) return
        val target = all.firstOrNull { it.url == c.url }?.group ?: return
        val i = groups.indexOf(target)
        if (i < 0) return
        groupIndex = i
        if (section == Section.LIVE) prefs.lastGroup = target
        applyFilter()
    }

    private fun closePanel() {
        hideKeyboard()
        railLabel.visibility = View.GONE
        focusLabel.visibility = View.GONE
        panel.visibility = View.GONE
        panelVisible = false
    }

    private fun focusChannel(pos: Int) {
        if (shown.isEmpty()) return
        channelList.scrollToPosition(pos)
        channelList.postDelayed({
            val holder = channelList.findViewHolderForAdapterPosition(pos)
            if (holder != null) holder.itemView.requestFocus() else channelList.requestFocus()
        }, 60)
    }

    private fun showOsd(text: String) {
        osd.text = text
        osd.visibility = View.VISIBLE
        ui.removeCallbacks(hideOsd)
        ui.postDelayed(hideOsd, 3000)
    }

    private fun showStatus(text: String) {
        status.text = text
        status.visibility = View.VISIBLE
    }

    private fun hideStatus() {
        status.visibility = View.GONE
    }

    // ---------------------------------------------------------------- mando

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val down = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
        val downRepeat = event.action == KeyEvent.ACTION_DOWN

        if (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
            if (down) togglePause()
            return true
        }

        if (code == KeyEvent.KEYCODE_SEARCH) {
            if (down) {
                if (!panelVisible) openPanel()
                focusSearch()
            }
            return true
        }

        if (code == KeyEvent.KEYCODE_CAPTIONS || code == KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK) {
            if (down) showTrackMenu()
            return true
        }

        if (detailVisible()) {
            if (code == KeyEvent.KEYCODE_MENU) return true
            return super.dispatchKeyEvent(event)
        }

        if (homeVisible()) {
            if (code == KeyEvent.KEYCODE_MENU) {
                if (down) { hideHome(); openPanel() }
                return true
            }
            return super.dispatchKeyEvent(event)
        }

        if (panelVisible) {
            if (code == KeyEvent.KEYCODE_MENU) {
                if (down) favFocused()
                return true
            }
            return super.dispatchKeyEvent(event)
        }

        if (barVisible()) {
            if (code == KeyEvent.KEYCODE_MENU) {
                if (down) { hideBar(); openListFromPlayback() }
                return true
            }
            if (code == KeyEvent.KEYCODE_DPAD_UP && !vodPlaying &&
                currentFocus?.parent === findViewById<View>(R.id.barRowA)
            ) {
                if (down) hideBar()
                return true
            }
            ui.removeCallbacks(autoHideBar)
            ui.postDelayed(autoHideBar, 7000)
            return super.dispatchKeyEvent(event)
        }

        if (vodPlaying) {
            when (code) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    if (down) togglePause()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    if (downRepeat) seekBy(-15000)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    if (downRepeat) seekBy(30000)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (down) showBar()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_MENU -> {
                    if (down) openListFromPlayback()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_CHANNEL_UP -> {
                    if (down) step(1)
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                    if (down) step(-1)
                    return true
                }
            }
            return super.dispatchKeyEvent(event)
        }

        if (code == KeyEvent.KEYCODE_LAST_CHANNEL) {
            if (down) goPrevious()
            return true
        }
        if (code in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 || code in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9) {
            if (down && current != null && section == Section.LIVE) {
                typeDigit(if (code >= KeyEvent.KEYCODE_NUMPAD_0) code - KeyEvent.KEYCODE_NUMPAD_0 else code - KeyEvent.KEYCODE_0)
            }
            return true
        }

        when (code) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                if (down) step(-1)
                return true
            }
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_UP -> {
                if (down) step(1)
                return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (down) {
                    if (current != null) showBar()
                    else if (liveList.isEmpty() && all.isEmpty()) openSetup() else openPanel()
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MENU -> {
                if (down) {
                    if (liveList.isEmpty() && all.isEmpty()) openSetup() else openPanel()
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        when {
            detailVisible() -> hideDetail()
            panelVisible && current == null && Section.values().any { prefs.recents(it.key).isNotEmpty() } -> {
                closePanel()
                homeShown = false
                showHome()
            }
            panelVisible -> closePanel()
            barVisible() -> hideBar()
            vodPlaying -> {
                // Atrás durante una película o serie: para y vuelve al menú.
                saveProgressNow()
                val toSeries = epSeries.takeIf { epList.any { e -> e.url == current?.url } }
                player?.stop()
                current = null
                vodPlaying = false
                hideStatus()
                openPanel()
                toSeries?.let { showDetail(it) }
            }
            else -> AlertDialog.Builder(this)
                .setTitle("¿Salir de la app?")
                .setPositiveButton("Salir") { _, _ -> finish() }
                .setNegativeButton("Cancelar", null)
                .show()
        }
    }
}
