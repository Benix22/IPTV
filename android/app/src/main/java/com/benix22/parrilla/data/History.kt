package com.benix22.parrilla.data

/** Algo que se ha visto. [at] es 0 en lo guardado por versiones antiguas, que no apuntaban la fecha. */
data class HistoryItem(
    val url: String,
    val name: String,
    val logo: String,
    val section: Section,
    val series: SeriesRef? = null,
    val at: Long = 0L
)

/** Serie a la que pertenece un capítulo guardado. */
data class SeriesRef(val name: String, val url: String)

private const val MAX_CHANNELS = 40
private const val MAX_VOD = 160

/**
 * Pone lo recién visto el primero, sin repetir. Los canales tienen su propio límite para que hacer
 * zapping no borre las películas y series del historial.
 */
fun List<HistoryItem>.withLatest(item: HistoryItem): List<HistoryItem> {
    var channels = 0
    var vod = 0
    return (listOf(item) + filter { it.url != item.url }).filter {
        if (it.section == Section.LIVE) ++channels <= MAX_CHANNELS else ++vod <= MAX_VOD
    }
}
