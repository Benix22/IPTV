package com.benix22.parrilla.nav

import com.benix22.parrilla.R
import com.benix22.parrilla.data.Section

/** Opciones del menú principal, en orden. */
enum class Destination(val id: Int, val label: String, val icon: Int, val section: Section? = null) {
    HOME(R.id.btnHome, "Inicio", R.drawable.ic_home),
    LIVE(R.id.btnLive, "Directo", R.drawable.ic_tv, Section.LIVE),
    MOVIES(R.id.btnMovies, "Películas", R.drawable.ic_film, Section.MOVIES),
    SERIES(R.id.btnSeries, "Series", R.drawable.ic_layers, Section.SERIES),
    FAVS(R.id.btnFavs, "Mi lista", R.drawable.ic_star),
    HISTORY(R.id.btnHistory, "Historial", R.drawable.ic_history),
    LISTS(R.id.btnLists, "Listas", R.drawable.ic_list),
    SETTINGS(R.id.btnSettings, "Ajustes", R.drawable.ic_sliders),

    /** Solo en el móvil: reúne lo que no cabe en la barra inferior. */
    MORE(R.id.btnMore, "Más", R.drawable.ic_menu);

    /** Las que se ven en la rejilla con categorías. */
    val isCatalog: Boolean get() = section != null || this == FAVS

    val needsVod: Boolean get() = this == MOVIES || this == SERIES

    /** En el móvil se abren desde «Más». */
    val inMore: Boolean get() = this == FAVS || this == HISTORY || this == LISTS || this == SETTINGS

    companion object {
        fun of(section: Section): Destination = values().first { it.section == section }
    }
}
