package com.benix22.parrilla.data

data class Channel(
    val name: String,
    val group: String,
    val logo: String,
    val url: String,
    val added: Long = 0L,
    val season: Int = 0,
    val num: Int = 0,
    val dur: String = ""
)

/** Las series no se reproducen: llevan una dirección interna series://ID y se abren en su ficha. */
const val SERIES_SCHEME = "series://"

val Channel.isSeries: Boolean get() = url.startsWith(SERIES_SCHEME)
