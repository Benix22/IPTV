package com.benix22.parrilla.input

import android.view.KeyEvent

/** Traduce las teclas del mando a acciones, según lo que haya en pantalla. */
class RemoteControl(private val app: Actions) {

    enum class Screen { DETAIL, MENU, BAR, VOD, LIVE }

    interface Actions {
        val screen: Screen
        val canDial: Boolean
        fun togglePause()
        fun openSearch()
        fun showTracks()
        fun openMenu()

        /** Sobre un canal lo guarda en Mi lista; en cualquier otro sitio lleva a la barra lateral. */
        fun menuKeyInMenu()
        fun openPlayingList()
        fun showBar()
        fun hideBar()
        fun keepBarOpen()
        fun barAtTop(): Boolean
        fun seekBy(ms: Long)
        fun step(delta: Int)
        fun previousChannel()
        fun digit(d: Int)
        fun okOnLive()
    }

    /** Devuelve true si la tecla queda atendida; false para que siga el curso normal de Android. */
    fun handle(e: KeyEvent): Boolean {
        val pressed = e.action == KeyEvent.ACTION_DOWN
        val first = pressed && e.repeatCount == 0
        val action = actionFor(e.keyCode) ?: return false
        if (if (action.repeats) pressed else first) action.run()
        return true
    }

    private class Action(val repeats: Boolean = false, val run: () -> Unit)

    private fun actionFor(code: Int): Action? {
        when (code) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> return Action { app.togglePause() }
            KeyEvent.KEYCODE_SEARCH -> return Action { app.openSearch() }
            KeyEvent.KEYCODE_CAPTIONS, KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK -> return Action { app.showTracks() }
        }
        val menu = code == KeyEvent.KEYCODE_MENU
        return when (app.screen) {
            Screen.DETAIL -> if (menu) Action { } else null
            Screen.MENU -> if (menu) Action { app.menuKeyInMenu() } else null
            Screen.BAR -> onBar(code)
            Screen.VOD -> onVod(code)
            Screen.LIVE -> onLive(code)
        }
    }

    private fun onBar(code: Int): Action? {
        if (code == KeyEvent.KEYCODE_MENU) return Action { app.openPlayingList() }
        if (code == KeyEvent.KEYCODE_DPAD_UP && app.barAtTop()) return Action { app.hideBar() }
        app.keepBarOpen()
        return null
    }

    private fun onVod(code: Int): Action? = when (code) {
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> Action { app.togglePause() }
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> Action(repeats = true) { app.seekBy(-15000) }
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> Action(repeats = true) { app.seekBy(30000) }
        KeyEvent.KEYCODE_DPAD_DOWN -> Action { app.showBar() }
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_MENU -> Action { app.openPlayingList() }
        KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_CHANNEL_UP -> Action { app.step(1) }
        KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_CHANNEL_DOWN -> Action { app.step(-1) }
        else -> null
    }

    private fun onLive(code: Int): Action? = when (code) {
        KeyEvent.KEYCODE_LAST_CHANNEL -> Action { app.previousChannel() }
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> dial(code - KeyEvent.KEYCODE_0)
        in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> dial(code - KeyEvent.KEYCODE_NUMPAD_0)
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_DOWN -> Action { app.step(-1) }
        KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_UP -> Action { app.step(1) }
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> Action { app.okOnLive() }
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MENU -> Action { app.openMenu() }
        else -> null
    }

    private fun dial(d: Int) = Action { if (app.canDial) app.digit(d) }
}
