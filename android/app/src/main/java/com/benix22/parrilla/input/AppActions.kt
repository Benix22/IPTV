package com.benix22.parrilla.input

import com.benix22.parrilla.catalog.Catalog
import com.benix22.parrilla.catalog.CatalogController
import com.benix22.parrilla.catalog.CatalogPanel
import com.benix22.parrilla.data.Section
import com.benix22.parrilla.data.isSeries
import com.benix22.parrilla.detail.DetailScreen
import com.benix22.parrilla.nav.MenuScreen
import com.benix22.parrilla.player.ChannelDialer
import com.benix22.parrilla.player.PlaybackController
import com.benix22.parrilla.player.PlayerBar

/** Lo que hace cada tecla del mando, sobre las piezas de la app. */
class AppActions(
    private val catalog: Catalog,
    private val browser: CatalogController,
    private val panel: CatalogPanel,
    private val menu: MenuScreen,
    private val detail: DetailScreen,
    private val playback: PlaybackController,
    private val bar: PlayerBar,
    private val dialer: ChannelDialer,
    private val nav: Navigator
) : RemoteControl.Actions {

    /** Los cambios de pantalla, que decide la actividad. */
    interface Navigator {
        fun openPanel()
        fun openPlayingList()
        fun openSetup()
        fun showTracks()
    }

    private val session = playback.session

    override val screen: RemoteControl.Screen
        get() = when {
            detail.visible -> RemoteControl.Screen.DETAIL
            menu.visible -> RemoteControl.Screen.MENU
            bar.visible -> RemoteControl.Screen.BAR
            session.isVod -> RemoteControl.Screen.VOD
            else -> RemoteControl.Screen.LIVE
        }

    override val canDial: Boolean get() = session.current != null && catalog.section == Section.LIVE

    override fun togglePause() = playback.togglePause()

    override fun openSearch() {
        if (!menu.visible || !menu.current.isCatalog) nav.openPanel()
        panel.focusSearch()
    }

    override fun showTracks() = nav.showTracks()

    override fun openMenu() = if (catalog.isEmpty) nav.openSetup() else nav.openPanel()

    override fun menuKeyInMenu() {
        val pos = panel.focusedChannel()
        if (pos >= 0) browser.toggleFav(pos) else menu.focusSidebar()
    }

    override fun openPlayingList() = nav.openPlayingList()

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
}
