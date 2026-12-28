package com.benix22.parrilla.nav

/** El menú principal, sea la barra lateral de la tele o la inferior del móvil. */
interface NavBar {
    val current: Destination

    /** [hasVod]: el acceso tiene películas y series. [playing]: hay un vídeo al que volver. */
    fun render(selected: Destination, hasVod: Boolean, playing: Boolean)

    fun focus()
}
