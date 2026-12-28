package com.benix22.parrilla

import android.app.UiModeManager
import android.content.ComponentCallbacks2
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import coil.Coil
import com.benix22.parrilla.catalog.Catalog
import com.benix22.parrilla.catalog.CatalogController
import com.benix22.parrilla.catalog.CatalogPanel
import com.benix22.parrilla.catalog.CatalogSearch
import com.benix22.parrilla.catalog.OrganizeMenu
import com.benix22.parrilla.data.Channel
import com.benix22.parrilla.data.Library
import com.benix22.parrilla.data.PlaylistRepo
import com.benix22.parrilla.data.Prefs
import com.benix22.parrilla.data.Section
import com.benix22.parrilla.data.isSeries
import com.benix22.parrilla.detail.DetailScreen
import com.benix22.parrilla.home.HomeScreen
import com.benix22.parrilla.input.RemoteControl
import com.benix22.parrilla.player.ChannelDialer
import com.benix22.parrilla.player.EpgGuide
import com.benix22.parrilla.player.PictureInPicture
import com.benix22.parrilla.player.PlaybackController
import com.benix22.parrilla.player.PlaybackSession
import com.benix22.parrilla.player.PlayerBar
import com.benix22.parrilla.player.PlayerEngine
import com.benix22.parrilla.player.SleepTimer
import com.benix22.parrilla.player.TrackMenu
import com.benix22.parrilla.player.timeText
import com.benix22.parrilla.ui.Overlays
import java.util.concurrent.Executors

/** Monta las piezas y decide qué pantalla se ve en cada momento. La lógica vive en cada paquete. */
class MainActivity : AppCompatActivity(), CatalogPanel.Events, DetailScreen.Events, RemoteControl.Actions {

    private val ui = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val session = PlaybackSession()
    private val remote = RemoteControl(this)

    private lateinit var library: Library
    private lateinit var overlays: Overlays
    private lateinit var epg: EpgGuide
    private lateinit var catalog: Catalog
    private lateinit var search: CatalogSearch
    private lateinit var panel: CatalogPanel
    private lateinit var browser: CatalogController
    private lateinit var organize: OrganizeMenu
    private lateinit var playback: PlaybackController
    private lateinit var engine: PlayerEngine
    private lateinit var tracks: TrackMenu
    private lateinit var bar: PlayerBar
    private lateinit var dialer: ChannelDialer
    private lateinit var pip: PictureInPicture
    private lateinit var detail: DetailScreen
    private lateinit var home: HomeScreen

    /** El inicio solo sale solo una vez, al arrancar. */
    private var homeOffered = false

    private val setupLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                homeOffered = true
                browser.reset()
            }
        }

    // ---------------------------------------------------------------- ciclo de vida

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        val prefs = Prefs(this)
        val repo = PlaylistRepo(this, prefs)
        build(prefs, repo)

        // Control táctil (móvil o tableta): tocar la pantalla abre o cierra el menú.
        findViewById<View>(R.id.root).setOnClickListener {
            when {
                panel.visible -> panel.close()
                catalog.isEmpty -> openSetup()
                session.current != null -> if (bar.visible) bar.hide() else bar.show()
                else -> openPanel()
            }
        }
        panel.renderRail()
        panel.render()
        if (repo.hasSource()) browser.start() else openSetup()
    }

    private fun build(prefs: Prefs, repo: PlaylistRepo) {
        overlays = Overlays(this, ui)
        epg = EpgGuide(repo, ui)
        library = Library(prefs) { favs ->
            io.execute {
                try {
                    repo.pushFavs(favs)
                } catch (e: Exception) {
                    // sin servidor o sin red: los favoritos siguen guardados en el dispositivo
                }
            }
        }

        catalog = Catalog(
            prefs, library::isFav, { library.continueWatching(it, Catalog.CONT) }, repo::xtreamMode
        )
        search = CatalogSearch(ui, catalog) { browser.applyFilter() }
        panel = CatalogPanel(this, ui, catalog, search, epg, overlays, library::isFav, { session.current?.url }, this)
        browser = CatalogController(ui, io, repo, library, catalog, search, panel, overlays) {
            if (session.current == null && !homeOffered) showHome()
        }
        organize = OrganizeMenu(
            this, catalog, prefs, overlays,
            onSorted = { browser.applyFilter(); panel.focusChannel(0) },
            onVisibilityChanged = { browser.reorganize() }
        )

        engine = PlayerEngine(this, findViewById(R.id.player), prefs, ui)
        playback = PlaybackController(ui, prefs, engine, session, library, epg, overlays, catalog::numberOf)
        playback.onStarted = {
            if (session.isVod) browser.trimMemory()
            panel.renderPlaying()
        }
        tracks = TrackMenu(this, engine, prefs, overlays)
        pip = PictureInPicture(this)
        val sleep = SleepTimer(this, ui, overlays) {
            playback.stop()
            openPanel()
            overlays.osd("⏲ Temporizador: reproducción detenida")
        }
        bar = PlayerBar(
            this, ui, engine, playback, epg, sleep, tracks, pip, overlays,
            onList = { openPlayingList() }, onPip = { enterPip() }
        )
        dialer = ChannelDialer(ui, overlays) { n ->
            val ch = catalog.live.getOrNull(n - 1)
            if (ch == null) overlays.osd("No existe el canal $n") else playback.play(ch, Section.LIVE)
        }

        detail = DetailScreen(this, ui, io, repo, library, this)
        home = HomeScreen(this, library, { catalog.sections }, { sec, ch -> openFromHome(sec, ch) }, { openPanel() })
    }

    override fun onStart() {
        super.onStart()
        playback.onAppVisible()
    }

    override fun onStop() {
        super.onStop()
        playback.onAppHidden()
    }

    override fun onDestroy() {
        super.onDestroy()
        ui.removeCallbacksAndMessages(null)
        io.shutdownNow()
        search.shutdown()
        epg.shutdown()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            browser.trimMemory()
            Coil.imageLoader(this).memoryCache?.clear()
        }
    }

    // ---------------------------------------------------------------- navegación entre pantallas

    private fun openSetup() {
        overlays.hideSplash()
        panel.close()
        setupLauncher.launch(Intent(this, SetupActivity::class.java))
    }

    private fun showHome() {
        homeOffered = true
        overlays.hideSplash()
        if (!home.show()) openPanel()
    }

    private fun openPanel() {
        overlays.hideSplash()
        home.hide()
        bar.hide()
        playback.saveProgress()
        browser.syncTo(session.current?.url, session.section)
        val playing = session.current != null
        panel.open(playing, overVideo = playing && !session.isVod)
    }

    /** Desde la reproducción: si es un capítulo, vuelve a la ficha de su serie; si no, a la lista. */
    override fun openPlayingList() {
        val series = session.currentSeries
        openPanel()
        series?.let { detail.show(it) }
    }

    private fun openFromHome(sec: Section, ch: Channel) {
        home.hide()
        browser.prepareSection(sec)
        playFrom(ch, sec, if (sec == Section.LIVE) 0L else library.resumePos(ch.url))
    }

    private fun playFrom(ch: Channel, sec: Section, startMs: Long) {
        playback.play(ch, sec, startMs)
        panel.close()
        if (startMs > 0) overlays.osd("Reanudando en " + timeText(startMs))
        browser.leaveSearch()
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        when {
            detail.visible -> detail.hide()
            panel.visible && session.current == null && library.hasRecents() -> {
                panel.close()
                showHome()
            }
            panel.visible -> panel.close()
            bar.visible -> bar.hide()
            session.isVod -> {
                // Atrás durante una película o serie: para y vuelve al menú.
                val series = session.currentSeries
                playback.stop()
                openPanel()
                series?.let { detail.show(it) }
            }
            else -> AlertDialog.Builder(this)
                .setTitle("¿Salir de la app?")
                .setPositiveButton("Salir") { _, _ -> finish() }
                .setNegativeButton("Cancelar", null)
                .show()
        }
    }

    // ---------------------------------------------------------------- menú

    override fun onSection(sec: Section) = browser.openSection(sec)

    override fun onFavs() = browser.openFavs()

    override fun onGroup(pos: Int) = browser.openGroup(pos)

    override fun onGroupLong(pos: Int) {
        catalog.groups.getOrNull(pos)?.let { organize.showFor(it) }
    }

    override fun onChannel(pos: Int) {
        val ch = catalog.shown.getOrNull(pos) ?: return
        val sec = catalog.section
        val continuing = catalog.isContinue && !search.active
        if (sec == Section.LIVE) playFrom(ch, sec, 0L)
        else if (continuing) playFrom(ch, sec, library.resumePos(ch.url))
        else detail.show(ch)
    }

    override fun onChannelLong(pos: Int) = browser.toggleFav(pos)

    override fun onOrganize() = organize.show()

    override fun onSettings() = openSetup()

    override fun onClose() = panel.close()

    // ---------------------------------------------------------------- ficha

    override fun onDetailShown() = panel.blockFocus(true)

    override fun onDetailHidden(closed: Channel?) {
        panel.blockFocus(false)
        if (closed != null) panel.focusChannel(catalog.indexOf(closed.url).coerceAtLeast(0))
    }

    override fun onPlayMovie(ch: Channel, startMs: Long) = playFrom(ch, Section.MOVIES, startMs)

    override fun onPlayEpisode(series: Channel, all: List<Channel>, ep: Channel, startMs: Long) {
        session.setEpisodes(series, all)
        playFrom(ep, Section.SERIES, startMs)
    }

    override fun onFavChanged() = panel.renderPlaying()

    override fun playingUrl(): String? = session.current?.url

    // ---------------------------------------------------------------- mando

    override fun dispatchKeyEvent(event: KeyEvent): Boolean = remote.handle(event) || super.dispatchKeyEvent(event)

    override val screen: RemoteControl.Screen
        get() = when {
            detail.visible -> RemoteControl.Screen.DETAIL
            home.visible -> RemoteControl.Screen.HOME
            panel.visible -> RemoteControl.Screen.PANEL
            bar.visible -> RemoteControl.Screen.BAR
            session.isVod -> RemoteControl.Screen.VOD
            else -> RemoteControl.Screen.LIVE
        }

    override val canDial: Boolean get() = session.current != null && catalog.section == Section.LIVE

    override fun togglePause() = playback.togglePause()

    override fun openSearch() {
        if (!panel.visible) openPanel()
        panel.focusSearch()
    }

    override fun showTracks() {
        if (engine.exo == null || session.current == null) {
            overlays.osd("Primero reproduce algo")
            return
        }
        panel.close()
        tracks.showAll()
    }

    override fun openMenu() = if (catalog.isEmpty) openSetup() else openPanel()

    override fun toggleFocusedFav() {
        val pos = panel.focusedChannel()
        if (pos >= 0) browser.toggleFav(pos)
    }

    override fun showBar() = bar.show()

    override fun hideBar() = bar.hide()

    override fun keepBarOpen() = bar.keepOpen()

    override fun barAtTop(): Boolean = !session.isVod && bar.focusInTopRow()

    override fun seekBy(ms: Long) = playback.seekBy(ms)

    override fun step(delta: Int) {
        val ch = catalog.neighbour(session.current?.url, delta) ?: return
        if (!ch.isSeries) playback.play(ch, catalog.section)
    }

    override fun previousChannel() = playback.playPreviousLive()

    override fun digit(d: Int) = dialer.type(d)

    override fun okOnLive() = if (session.current != null) bar.show() else openMenu()

    // ---------------------------------------------------------------- ventana flotante

    private fun isTv(): Boolean =
        (getSystemService(UI_MODE_SERVICE) as UiModeManager).currentModeType == Configuration.UI_MODE_TYPE_TELEVISION

    private fun enterPip() {
        if (!pip.supported || session.current == null) return
        bar.hide()
        panel.close()
        if (!pip.enter()) overlays.osd("No se pudo abrir la ventana flotante")
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (session.current != null && !isTv()) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        if (isInPictureInPictureMode) {
            bar.hide()
            panel.close()
            overlays.hideOsd()
        }
    }
}
