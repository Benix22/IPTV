package com.benix22.parrilla.home

import android.app.Activity
import android.os.Handler
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import coil.load
import com.benix22.parrilla.R
import com.benix22.parrilla.data.Channel
import com.benix22.parrilla.data.HistoryItem
import com.benix22.parrilla.data.Library
import com.benix22.parrilla.data.PlaylistRepo
import com.benix22.parrilla.data.Progress
import com.benix22.parrilla.data.Section
import com.benix22.parrilla.player.durationText
import com.benix22.parrilla.player.remainingText
import com.benix22.parrilla.ui.loadOver
import com.benix22.parrilla.ui.setMark
import java.util.concurrent.Executor

/** Inicio: lo que quedó a medias, los canales favoritos y los últimos vistos. Solo muestra datos reales. */
class HomeScreen(
    private val activity: Activity,
    private val ui: Handler,
    private val io: Executor,
    private val repo: PlaylistRepo,
    private val library: Library,
    private val liveChannels: () -> List<Channel>,
    private val events: Events
) {
    interface Events {
        fun onPlaySaved(item: HistoryItem)
        fun onInfo(ch: Channel)
        fun onGoLive()
        fun onSearch()
    }

    private val screen: View = view(R.id.home)
    private val hero: View = view(R.id.homeHero)
    private val rows: LinearLayout = view(R.id.homeRows)
    private val empty: View = view(R.id.homeEmpty)
    private val heroPlay: Button = view(R.id.heroPlay)
    private val heroMeta: TextView = view(R.id.heroMeta)
    private val heroBackdrop: ImageView = view(R.id.heroBackdrop)
    private val heroFade: View = view(R.id.heroFade)
    private val heroPoster: ImageView = view(R.id.heroPoster)
    private val heroTitle: TextView = view(R.id.heroTitle)
    private val heroPlot: TextView = view(R.id.heroPlot)
    private var heroUrl = ""

    init {
        view<View>(R.id.homeGoLive).setOnClickListener { events.onGoLive() }
        // Solo está en el móvil; en la tele el buscador es una tecla del mando.
        activity.findViewById<View?>(R.id.homeSearch)?.setOnClickListener { events.onSearch() }
        heroPoster.clipToOutline = true
    }

    fun hasContent(): Boolean =
        library.inProgress().isNotEmpty() || favourites().isNotEmpty() || lastChannels().isNotEmpty()

    private fun favourites(): List<Channel> = liveChannels().filter { library.isFav(it.url) }.take(MAX_ITEMS)

    private fun lastChannels(): List<HistoryItem> =
        library.history().filter { it.section == Section.LIVE }.take(MAX_ITEMS)

    /** Rellena la pantalla y deja el foco en lo primero que haya. */
    fun open() {
        val pending = library.inProgress()
        renderHero(pending.firstOrNull())
        rows.removeAllViews()
        // Lo primero ya sale en grande arriba.
        addRow(R.id.homeCont, "Continuar viendo", pending.drop(1).take(MAX_ITEMS).map { progressCard(it) })
        addRow(R.id.homeFavs, "Canales favoritos", favourites().map { ch ->
            channelCard(ch.name, ch.logo) { events.onPlaySaved(HistoryItem(ch.url, ch.name, ch.logo, Section.LIVE)) }
        })
        addRow(R.id.homeLast, "Últimos canales", lastChannels().map { x ->
            channelCard(x.name, x.logo) { events.onPlaySaved(x) }
        })
        empty.visibility = if (pending.isEmpty() && rows.childCount == 0) View.VISIBLE else View.GONE
        screen.scrollTo(0, 0)
        focusFirst()
    }

    fun focusFirst() {
        val target: View? = when {
            hero.visibility == View.VISIBLE -> heroPlay
            rows.childCount > 0 -> rows.findViewById<LinearLayout>(R.id.rowItems).getChildAt(0)
            else -> view(R.id.homeGoLive)
        }
        target?.requestFocus()
    }

    // ---------------------------------------------------------------- destacado

    private fun renderHero(p: Progress?) {
        hero.visibility = if (p == null) View.GONE else View.VISIBLE
        heroBackdrop.setImageDrawable(null)
        heroFade.visibility = View.GONE
        heroPoster.visibility = View.GONE
        heroPlot.visibility = View.GONE
        heroUrl = p?.url ?: return
        view<TextView>(R.id.heroLeft).text = "Sigue donde lo dejaste  ·  Quedan " + remainingText(p.dur - p.pos)
        // En un capítulo, la serie es el título y el capítulo va debajo.
        heroTitle.text = p.series?.name ?: p.name
        val episode = p.series?.let { p.name.removePrefix(it.name + " · ") } ?: ""
        renderMeta(episode)
        heroPlay.text = "▶ Reanudar"
        heroPlay.setOnClickListener { events.onPlaySaved(p.asItem()) }
        val card = p.infoCard()
        val info: View = view(R.id.heroInfo)
        info.visibility = if (card == null) View.GONE else View.VISIBLE
        info.setOnClickListener { card?.let { events.onInfo(it) } }
        if (card != null) loadInfo(p, card, episode) else showPoster(p.logo)
    }

    private fun renderMeta(vararg parts: String) {
        heroMeta.text = parts.filter { it.isNotBlank() }.joinToString("  ·  ")
        heroMeta.visibility = if (heroMeta.text.isEmpty()) View.GONE else View.VISIBLE
    }

    /** Sin imagen apaisada, la carátula ocupa su sitio. */
    private fun showPoster(logo: String) {
        if (!logo.startsWith("http")) return
        heroPoster.setImageDrawable(null)
        heroPoster.visibility = View.VISIBLE
        heroPoster.load(logo) { crossfade(150) }
    }

    /** Título limpio, año, duración, género, sinopsis e imagen de fondo, si el proveedor los tiene. */
    private fun loadInfo(p: Progress, card: Channel, episode: String) {
        io.execute {
            val info = try {
                repo.loadInfo(card.url)
            } catch (e: Exception) {
                null
            }
            ui.post {
                if (heroUrl != p.url) return@post
                if (info == null) {
                    showPoster(p.logo)
                    return@post
                }
                if (p.series == null && info.title.isNotBlank()) heroTitle.text = info.title
                if (episode.isEmpty()) renderMeta(info.year, durationText(info.duration), info.genre)
                else renderMeta(episode, info.genre)
                heroPlot.text = info.plot
                heroPlot.visibility = if (info.plot.isBlank()) View.GONE else View.VISIBLE
                if (info.backdrop.isEmpty()) {
                    showPoster(p.logo)
                } else {
                    heroFade.visibility = View.VISIBLE
                    heroBackdrop.load(info.backdrop) {
                        crossfade(200)
                        listener(onError = { _, _ -> if (heroUrl == p.url) showPoster(p.logo) })
                    }
                }
            }
        }
    }

    /** Lo que abre «Ver ficha». Los capítulos guardados por versiones antiguas no saben de qué serie son. */
    private fun Progress.infoCard(): Channel? = when {
        series != null -> Channel(series.name, "", logo, series.url)
        section == Section.MOVIES.key -> Channel(name, "", logo, url)
        else -> null
    }

    private fun Progress.asItem(): HistoryItem {
        val sec = Section.values().firstOrNull { it.key == section } ?: Section.MOVIES
        return HistoryItem(url, name, logo, sec, series)
    }

    // ---------------------------------------------------------------- filas

    private fun addRow(id: Int, title: String, cards: List<View>) {
        if (cards.isEmpty()) return
        val row = activity.layoutInflater.inflate(R.layout.item_home_row, rows, false)
        row.id = id
        row.findViewById<TextView>(R.id.rowTitle).text = title
        val box = row.findViewById<LinearLayout>(R.id.rowItems)
        cards.forEach { box.addView(it) }
        rows.addView(row)
    }

    private fun progressCard(p: Progress): View {
        val v = activity.layoutInflater.inflate(R.layout.item_home, rows, false)
        v.findViewById<View>(R.id.hClip).clipToOutline = true
        v.findViewById<TextView>(R.id.hName).text = p.name
        v.findViewById<TextView>(R.id.hSub).text = "Quedan " + remainingText(p.dur - p.pos)
        v.findViewById<ProgressBar>(R.id.hBar).progress = if (p.dur > 0) (p.pos * 100 / p.dur).toInt() else 0
        if (p.logo.startsWith("http")) v.findViewById<ImageView>(R.id.hImg).load(p.logo) { crossfade(150) }
        v.setOnClickListener { events.onPlaySaved(p.asItem()) }
        return v
    }

    private fun channelCard(name: String, logo: String, open: () -> Unit): View {
        val v = activity.layoutInflater.inflate(R.layout.item_home_channel, rows, false)
        v.findViewById<TextView>(R.id.hName).text = name
        val mark = v.findViewById<TextView>(R.id.hMark)
        mark.setMark(name)
        v.findViewById<ImageView>(R.id.hImg).loadOver(mark, logo)
        v.setOnClickListener { open() }
        return v
    }

    private fun <T : View> view(id: Int): T = activity.findViewById(id)

    private companion object {
        const val MAX_ITEMS = 12
    }
}
