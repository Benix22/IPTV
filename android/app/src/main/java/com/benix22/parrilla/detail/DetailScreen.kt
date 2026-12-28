package com.benix22.parrilla.detail

import android.app.Activity
import android.os.Handler
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.benix22.parrilla.R
import com.benix22.parrilla.data.Channel
import com.benix22.parrilla.data.Library
import com.benix22.parrilla.data.PlaylistRepo
import com.benix22.parrilla.data.SERIES_SCHEME
import com.benix22.parrilla.data.VodInfo
import com.benix22.parrilla.data.isSeries
import com.benix22.parrilla.player.durationText
import com.benix22.parrilla.player.timeText
import java.util.concurrent.Executor

/** Ficha de una película o una serie, con temporadas y capítulos. */
class DetailScreen(
    private val activity: Activity,
    private val ui: Handler,
    private val io: Executor,
    private val repo: PlaylistRepo,
    private val library: Library,
    private val events: Events
) {
    interface Events {
        fun onDetailShown()

        /** [closed] es lo que se estaba viendo si el usuario volvió atrás; null si va a reproducir. */
        fun onDetailHidden(closed: Channel?)
        fun onPlayMovie(ch: Channel, startMs: Long)
        fun onPlayEpisode(series: Channel, all: List<Channel>, ep: Channel, startMs: Long)
        fun onFavChanged()
        fun playingUrl(): String?
    }

    private val screen: View = view(R.id.detail)
    private val title: TextView = view(R.id.dTitle)
    private val meta: TextView = view(R.id.dMeta)
    private val plot: TextView = view(R.id.dPlot)
    private val cast: TextView = view(R.id.dCast)
    private val poster: ImageView = view(R.id.dPoster)
    private val backdrop: ImageView = view(R.id.dBackdrop)

    /** Solo en la tele: allí la sinopsis se recorta y este botón la enseña entera. */
    private val infoButton: View? = activity.findViewById(R.id.dInfo)
    private val play: Button = view(R.id.dPlay)
    private val restart: Button = view(R.id.dRestart)
    private val favButton: Button = view(R.id.dFav)
    private val tabsScroll: View = view(R.id.dTabsScroll)
    private val tabs: LinearLayout = view(R.id.dTabs)
    private val epRow: RecyclerView = view(R.id.dEps)
    private val epAdapter = EpAdapter { }

    private var item: Channel? = null
    private var episodes: List<Channel> = emptyList()
    private var season = 0

    val visible: Boolean get() = screen.visibility == View.VISIBLE

    init {
        epRow.layoutManager = LinearLayoutManager(activity, LinearLayoutManager.HORIZONTAL, false)
        epRow.adapter = epAdapter
        epRow.itemAnimator = null
        epAdapter.fraction = { library.percent(it.url) }
        epAdapter.seen = { library.isSeen(it.url) }
        poster.clipToOutline = true
        // El botón de volver solo está en el móvil; en la tele es la tecla Atrás.
        activity.findViewById<View?>(R.id.dClose)?.setOnClickListener { hide() }
        infoButton?.setOnClickListener { showFullInfo() }
        favButton.setOnClickListener {
            item?.let { library.toggleFav(it.url) }
            renderFav()
            events.onFavChanged()
        }
    }

    fun show(ch: Channel) {
        item = ch
        title.text = ch.name
        meta.text = ""
        meta.visibility = View.VISIBLE
        plot.text = "Cargando…"
        if (infoButton != null) plot.maxLines = if (ch.isSeries) 3 else 5
        cast.visibility = View.GONE
        backdrop.setImageDrawable(null)
        poster.setImageDrawable(null)
        if (ch.logo.startsWith("http")) poster.load(ch.logo) { crossfade(150) }
        tabsScroll.visibility = View.GONE
        epRow.visibility = View.GONE
        renderFav()
        if (ch.isSeries) {
            play.text = "Cargando episodios…"
            play.setOnClickListener(null)
            restart.visibility = View.GONE
            loadEpisodes(ch)
        } else {
            val start = library.resumePos(ch.url)
            play.text = if (start > 0) "▶ Reanudar " + timeText(start) else "▶ Reproducir"
            setButtons(ch.url, start) { from ->
                hide(goingToPlay = true)
                events.onPlayMovie(ch, from)
            }
        }
        events.onDetailShown()
        screen.visibility = View.VISIBLE
        play.requestFocus()
        loadInfo(ch)
    }

    fun hide(goingToPlay: Boolean = false) {
        val closed = item
        screen.visibility = View.GONE
        item = null
        season = 0
        epAdapter.items = emptyList()
        epAdapter.notifyDataSetChanged()
        events.onDetailHidden(if (goingToPlay) null else closed)
    }

    /** «Reproducir» continúa por donde iba; «Desde el principio» solo aparece si hay algo que reanudar. */
    private fun setButtons(url: String, start: Long, go: (Long) -> Unit) {
        play.setOnClickListener { go(start) }
        restart.visibility = if (start > 0) View.VISIBLE else View.GONE
        restart.setOnClickListener {
            library.removeProgress(url)
            go(0L)
        }
    }

    private fun renderFav() {
        val ch = item ?: return
        favButton.text = if (library.isFav(ch.url)) "✓ En Mi lista" else "+ Mi lista"
    }

    /** Lee en segundo plano y entrega el resultado solo si la ficha sigue abierta en lo mismo. */
    private fun <T> fetch(ch: Channel, read: () -> T, ok: (T) -> Unit, failed: () -> Unit) {
        io.execute {
            val r = try {
                Result.success(read())
            } catch (e: Exception) {
                Result.failure(e)
            }
            ui.post { if (item?.url == ch.url) r.fold({ ok(it) }, { failed() }) }
        }
    }

    private fun loadInfo(ch: Channel) = fetch(
        ch, { repo.loadInfo(ch.url) }, { renderInfo(ch, it) }, {
            plot.text = "Sin más información disponible."
            showBackdrop("", ch.logo)
        }
    )

    private fun renderInfo(ch: Channel, inf: VodInfo) {
        title.text = inf.title.ifBlank { ch.name }
        meta.text = listOf(inf.year, durationText(inf.duration), inf.genre, if (inf.rating.isNotBlank()) "★ " + inf.rating else "")
            .filter { it.isNotBlank() }.joinToString("  ·  ")
        meta.visibility = if (meta.text.isEmpty()) View.GONE else View.VISIBLE
        plot.text = inf.plot.ifBlank { "Sin sinopsis disponible." }
        cast.text = "Reparto: " + inf.cast
        cast.visibility = if (inf.cast.isBlank()) View.GONE else View.VISIBLE
        showBackdrop(inf.backdrop, ch.logo.ifBlank { inf.cover })
        if (!ch.logo.startsWith("http") && inf.cover.startsWith("http")) poster.load(inf.cover) { crossfade(150) }
    }

    /** Imagen de fondo; si el proveedor no la da, la carátula muy atenuada. */
    private fun showBackdrop(url: String, fallback: String) {
        val own = url.startsWith("http")
        val src = if (own) url else fallback
        backdrop.alpha = if (own) 1f else 0.35f
        if (src.startsWith("http")) backdrop.load(src) { crossfade(200) }
    }

    private fun showFullInfo() {
        val text = listOf(meta.text, plot.text, if (cast.visibility == View.VISIBLE) cast.text else "")
            .filter { it.isNotBlank() }.joinToString("\n\n")
        AlertDialog.Builder(activity).setTitle(title.text).setMessage(text).setPositiveButton("Cerrar", null).show()
    }

    // ---------------------------------------------------------------- temporadas y capítulos

    private fun loadEpisodes(ch: Channel) {
        episodes = emptyList()
        fetch(
            ch, { repo.loadEpisodes(ch.url.removePrefix(SERIES_SCHEME)) }, { renderEpisodes(ch, it) },
            { play.text = "No se pudieron cargar los episodios" }
        )
    }

    private fun renderEpisodes(ch: Channel, eps: List<Channel>) {
        episodes = eps
        // Episodio por el que seguir: el último empezado; si no hay, el primero sin ver.
        val started = eps.filter { library.progressFor(it.url) != null }
            .maxByOrNull { library.progressFor(it.url)?.ts ?: 0L }
        val target = started ?: eps.firstOrNull { !library.isSeen(it.url) } ?: eps.first()
        val pos = library.resumePos(target.url)
        val label = "T" + target.season + " · E" + target.num
        play.text = if (pos > 0) "▶ Continuar $label  " + timeText(pos) else "▶ Reproducir $label"
        setButtons(target.url, pos) { from -> playEpisode(ch, target, from) }

        epAdapter.fallbackImage = ch.logo
        epAdapter.onClickEp = { e -> playEpisode(ch, e, library.resumePos(e.url)) }

        tabs.removeAllViews()
        for (s in eps.map { it.season }.distinct().sorted()) {
            val b = activity.layoutInflater.inflate(R.layout.item_tab, tabs, false) as Button
            b.text = "Temporada $s"
            b.tag = s
            b.setOnFocusChangeListener { _, f -> if (f) selectSeason(s) }
            b.setOnClickListener {
                selectSeason(s)
                epRow.requestFocus()
            }
            tabs.addView(b)
        }
        tabsScroll.visibility = View.VISIBLE
        epRow.visibility = View.VISIBLE
        selectSeason(target.season)
    }

    private fun selectSeason(s: Int) {
        if (season == s && epAdapter.items.isNotEmpty()) return
        season = s
        for (i in 0 until tabs.childCount) tabs.getChildAt(i).isSelected = tabs.getChildAt(i).tag == s
        epAdapter.items = episodes.filter { it.season == s }
        epAdapter.current = events.playingUrl() ?: ""
        epAdapter.notifyDataSetChanged()
    }

    private fun playEpisode(series: Channel, ep: Channel, startMs: Long) {
        val all = episodes
        hide(goingToPlay = true)
        events.onPlayEpisode(series, all, ep, startMs)
    }

    private fun <T : View> view(id: Int): T = activity.findViewById(id)
}
