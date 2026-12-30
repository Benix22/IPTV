package com.benix22.parrilla

import android.content.ComponentCallbacks2
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewStub
import androidx.activity.addCallback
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
import com.benix22.parrilla.data.HistoryItem
import com.benix22.parrilla.data.Library
import com.benix22.parrilla.data.PlaylistRepo
import com.benix22.parrilla.data.Prefs
import com.benix22.parrilla.data.Section
import com.benix22.parrilla.data.SeriesRef
import com.benix22.parrilla.data.SERIES_SCHEME
import com.benix22.parrilla.detail.DetailScreen
import com.benix22.parrilla.history.HistoryScreen
import com.benix22.parrilla.home.HomeScreen
import com.benix22.parrilla.input.AppActions
import com.benix22.parrilla.input.RemoteControl
import com.benix22.parrilla.nav.BottomBar
import com.benix22.parrilla.nav.Destination
import com.benix22.parrilla.nav.MenuScreen
import com.benix22.parrilla.nav.MoreScreen
import com.benix22.parrilla.nav.Sidebar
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
import com.benix22.parrilla.settings.SettingsScreen
import com.benix22.parrilla.ui.Form
import com.benix22.parrilla.ui.Overlays
import com.benix22.parrilla.ui.ScreenMode
import java.util.concurrent.Executors

/** Monta las piezas y decide qué pantalla se ve en cada momento. La lógica vive en cada paquete. */
class MainActivity : AppCompatActivity(),
    CatalogPanel.Events, DetailScreen.Events, HomeScreen.Events, AppActions.Navigator {

    private val ui = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val session = PlaybackSession()

    private lateinit var form: Form
    private lateinit var screenMode: ScreenMode
    private lateinit var repo: PlaylistRepo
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
    private lateinit var pip: PictureInPicture
    private lateinit var detail: DetailScreen
    private lateinit var menu: MenuScreen
    private lateinit var remote: RemoteControl
    private lateinit var home: HomeScreen
    private lateinit var history: HistoryScreen
    private lateinit var settings: SettingsScreen

    /** El menú solo se abre solo una vez, al arrancar. */
    private var menuOffered = false

    /** Pantalla desde la que se empezó a reproducir, para volver a ella. */
    private var origin: Destination? = null

    private val setupLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                menuOffered = session.current != null
                browser.reset()
            }
        }

    // ---------------------------------------------------------------- ciclo de vida

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        form = Form.of(this)
        screenMode = ScreenMode(this, form)
        screenMode.menu()
        setContentView(R.layout.activity_main)
        inflate(R.id.menuStub, form.menu)
        inflate(R.id.detailStub, form.detail)
        screenMode.fitMenus(findViewById(R.id.panel), findViewById(R.id.detail))
        val prefs = Prefs(this)
        repo = PlaylistRepo(this, prefs)
        build(prefs)
        // Desde Android 16 el gesto de volver ya no llama a onBackPressed().
        onBackPressedDispatcher.addCallback(this) { goBack() }

        // Control táctil (móvil o tableta): tocar la pantalla abre o cierra el menú.
        findViewById<View>(R.id.root).setOnClickListener {
            when {
                menu.visible -> if (session.current != null) closeMenu()
                catalog.isEmpty -> openSetup()
                session.current != null -> if (bar.visible) bar.hide() else bar.show()
                else -> openPanel()
            }
        }
        panel.render()
        if (repo.hasSource()) browser.start() else openSetup()
    }

    private fun inflate(stub: Int, layout: Int) {
        val s = findViewById<ViewStub>(stub)
        s.layoutResource = layout
        s.inflate()
    }

    private fun build(prefs: Prefs) {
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
        panel = CatalogPanel(this, ui, catalog, search, epg, overlays, library::isFav, { session.current?.url }, form, this)
        val nav = if (form.isPhone) BottomBar(this, { go(it) }, { closeMenu() })
        else Sidebar(this, { go(it) }, { closeMenu() })
        if (form.isPhone) MoreScreen(this) { go(it) }
        menu = MenuScreen(this, overlays, nav, repo::xtreamMode)
        browser = CatalogController(
            ui, io, repo, library, catalog, search, panel, overlays,
            onViewChanged = { menu.show(if (menu.current.isCatalog) catalogDestination() else menu.current) },
            onLiveReady = { offerMenu() }
        )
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
        val dialer = ChannelDialer(ui, overlays) { n ->
            val ch = catalog.live.getOrNull(n - 1)
            if (ch == null) overlays.osd("No existe el canal $n") else playback.play(ch, Section.LIVE)
        }

        detail = DetailScreen(this, ui, io, repo, library, this)
        home = HomeScreen(this, ui, io, repo, library, { catalog.live }, this)
        history = HistoryScreen(this, library, form.historyItem, repo::xtreamMode) { onPlaySaved(it) }
        settings = SettingsScreen(this, prefs, engine) { browser.reload() }
        remote = RemoteControl(AppActions(catalog, browser, panel, menu, detail, playback, bar, dialer, this))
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

    override fun openSetup() {
        overlays.hideSplash()
        setupLauncher.launch(Intent(this, SetupActivity::class.java))
    }

    /** Al arrancar: el inicio si hay algo que enseñar; si no, los canales. */
    private fun offerMenu() {
        if (session.current != null || menuOffered) return
        menuOffered = true
        if (home.hasContent()) openMenu(Destination.HOME) else openPanel()
    }

    private fun catalogDestination(): Destination =
        if (catalog.favView) Destination.FAVS else Destination.of(catalog.section)

    /** Se eligió una opción de la barra lateral. */
    private fun go(dest: Destination) {
        panel.hideKeyboard()
        if (dest == Destination.LISTS) {
            openSetup()
            return
        }
        menu.show(dest)
        fill(dest)
    }

    private fun fill(dest: Destination) {
        when (dest) {
            Destination.HOME -> home.open()
            Destination.HISTORY -> history.open()
            Destination.SETTINGS -> settings.open()
            Destination.FAVS -> browser.openFavs()
            else -> dest.section?.let { browser.openSection(it) }
        }
    }

    /** Muestra el menú en una pantalla que no es la rejilla. */
    private fun openMenu(dest: Destination) {
        uncoverMenu(dest)
        fill(dest)
    }

    /** Muestra la rejilla tal como estaba, con el foco en lo que se reproduce. */
    override fun openPanel() = openPanel(focusOn = session.current?.url)

    private fun openPanel(focusOn: String?) {
        browser.syncTo(session.current?.url, session.section)
        uncoverMenu(catalogDestination())
        panel.focusOn(focusOn)
    }

    private fun uncoverMenu(dest: Destination) {
        screenMode.menu()
        overlays.hideSplash()
        bar.hide()
        playback.saveProgress()
        val playing = session.current != null
        menu.open(dest, playing, overVideo = playing && !session.isVod)
    }

    private fun closeMenu() {
        panel.hideKeyboard()
        menu.close()
        if (session.current != null) screenMode.video()
    }

    /** Desde la reproducción: si es un capítulo, vuelve a la ficha de su serie; si no, a la lista. */
    override fun openPlayingList() {
        val series = session.currentSeries
        openPanel()
        series?.let { detail.show(it) }
    }

    private fun playFrom(ch: Channel, sec: Section, startMs: Long) {
        if (menu.visible) origin = menu.current
        playback.play(ch, sec, startMs)
        closeMenu()
        if (startMs > 0) overlays.osd("Reanudando en " + timeText(startMs))
    }

    /** Reproduce algo guardado. Si es un capítulo, recupera su serie para poder pasar al siguiente. */
    private fun playSaved(ch: Channel, sec: Section, series: SeriesRef?) {
        val start = if (sec == Section.LIVE) 0L else library.resumePos(ch.url)
        if (series == null) {
            playFrom(ch, sec, start)
            return
        }
        val ep = ch.copy(name = ch.name.removePrefix(series.name + " · "))
        session.setEpisodes(Channel(series.name, "", ch.logo, series.url), listOf(ep))
        playFrom(ep, sec, start)
        io.execute {
            try {
                val all = repo.loadEpisodes(series.url.removePrefix(SERIES_SCHEME))
                ui.post { session.completeEpisodes(series.url, all) }
            } catch (e: Exception) {
                // sin red: se ve el capítulo, pero sin anterior ni siguiente
            }
        }
    }

    // ---------------------------------------------------------------- inicio e historial

    override fun onPlaySaved(item: HistoryItem) {
        browser.prepareSection(item.section)
        playSaved(Channel(item.name, "", item.logo, item.url), item.section, item.series)
    }

    override fun onInfo(ch: Channel) = detail.show(ch)

    override fun onGoLive() = go(Destination.LIVE)

    override fun onSearch() {
        go(Destination.LIVE)
        panel.focusSearch()
    }

    private fun goBack() {
        when {
            detail.visible -> detail.hide()
            menu.visible && session.current != null -> closeMenu()
            // Con una búsqueda hecha, el primer Atrás la quita; el siguiente ya sale de la lista.
            menu.visible && menu.current.isCatalog && search.active -> browser.leaveSearch()
            menu.visible && form.isPhone && menu.current.inMore -> go(Destination.MORE)
            menu.visible && menu.current != Destination.HOME && (home.hasContent() || !menu.current.isCatalog) ->
                go(Destination.HOME)
            menu.visible -> confirmExit()
            bar.visible -> bar.hide()
            // Atrás viendo algo: para y vuelve adonde se eligió. En la tele, con un canal, pregunta si salir.
            session.isVod || (form.isPhone && session.current != null) -> {
                val series = session.currentSeries
                val watched = series?.url ?: session.current?.url
                playback.stop()
                origin?.takeIf { !it.isCatalog }?.let { openMenu(it) } ?: openPanel(focusOn = watched)
                series?.let { detail.show(it) }
            }
            else -> confirmExit()
        }
    }

    private fun confirmExit() {
        AlertDialog.Builder(this)
            .setTitle("¿Salir de la app?")
            .setPositiveButton("Salir") { _, _ -> finish() }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // ---------------------------------------------------------------- rejilla

    override fun onGroup(pos: Int) = browser.openGroup(pos)

    override fun onGroupLong(pos: Int) {
        catalog.groups.getOrNull(pos)?.let { organize.showFor(it) }
    }

    override fun onChannel(pos: Int) {
        val ch = catalog.shown.getOrNull(pos) ?: return
        val sec = catalog.section
        val continuing = catalog.isContinue && !search.active
        if (sec == Section.LIVE) playFrom(ch, sec, 0L)
        else if (continuing) playSaved(ch, sec, library.progressFor(ch.url)?.series)
        else detail.show(ch)
    }

    override fun onChannelLong(pos: Int) = browser.toggleFav(pos)

    override fun onOrganize() = organize.show()

    // ---------------------------------------------------------------- ficha

    override fun onDetailShown() = menu.blockFocus()

    override fun onDetailHidden(closed: Channel?) {
        val restored = menu.unblockFocus(restore = closed != null)
        if (closed != null && menu.current.isCatalog) {
            panel.focusChannel(catalog.indexOf(closed.url).coerceAtLeast(0))
        } else if (closed != null && !restored) {
            fill(menu.current)
        }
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

    override fun showTracks() {
        if (engine.exo == null || session.current == null) {
            overlays.osd("Primero reproduce algo")
            return
        }
        closeMenu()
        tracks.showAll()
    }

    // ---------------------------------------------------------------- ventana flotante

    private fun enterPip() {
        if (!pip.supported || session.current == null) return
        bar.hide()
        closeMenu()
        if (!pip.enter()) overlays.osd("No se pudo abrir la ventana flotante")
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (session.current != null && form != Form.TV) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        if (isInPictureInPictureMode) {
            bar.hide()
            closeMenu()
            overlays.hideOsd()
        }
    }
}
