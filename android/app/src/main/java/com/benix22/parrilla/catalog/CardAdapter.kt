package com.benix22.parrilla.catalog

import com.benix22.parrilla.R

import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.benix22.parrilla.ui.setMark
import coil.dispose
import coil.load

/** Rejilla de tarjetas con carátula: pósters para películas y series, formato ancho para canales. */
class CardAdapter(
    private val onClick: (Int) -> Unit,
    private val onLong: (Int) -> Unit
) : RecyclerView.Adapter<CardAdapter.VH>() {

    companion object {
        const val POSTER_W = 112
        const val POSTER_H = 168
        const val WIDE_W = 140
        const val WIDE_H = 74
    }

    var size = 0
    var selected = -1
    var poster = true

    /** Ancho de la tarjeta en píxeles; la altura guarda la proporción. */
    var cardWidth = 0
    var title: (Int) -> String = { "" }
    var logo: (Int) -> String = { "" }
    var fav: (Int) -> Boolean = { false }
    var onFocus: (Int) -> Unit = {}
    var onFocusTitle: (TextView, Boolean) -> Unit = { _, _ -> }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val frame: FrameLayout = v.findViewById(R.id.frame)
        val img: ImageView = v.findViewById(R.id.img)
        val ph: TextView = v.findViewById(R.id.ph)
        val star: TextView = v.findViewById(R.id.star)
        val title: TextView = v.findViewById(R.id.title)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_card, parent, false)
        return VH(v)
    }

    override fun getItemCount(): Int = size

    override fun onBindViewHolder(h: VH, position: Int) {
        val d = h.itemView.resources.displayMetrics.density
        val w = cardWidth
        val ht = if (poster) w * POSTER_H / POSTER_W else (WIDE_H * d).toInt()
        val lp = h.frame.layoutParams
        if (lp.width != w || lp.height != ht) {
            lp.width = w
            lp.height = ht
            h.frame.layoutParams = lp
        }
        val tlp = h.title.layoutParams
        if (tlp.width != w) {
            tlp.width = w
            h.title.layoutParams = tlp
        }

        val name = title(position)
        h.title.text = name
        h.star.visibility = if (fav(position)) View.VISIBLE else View.GONE
        h.itemView.isSelected = position == selected

        // Los canales son una tarjeta con el nombre dentro; las carátulas llevan el título debajo.
        h.itemView.setBackgroundResource(if (poster) R.drawable.card_bg else R.drawable.surface_card_bg)
        h.frame.setBackgroundResource(if (poster) R.drawable.thumb_bg else 0)
        h.title.setLines(if (poster) 2 else 1)
        h.title.gravity = if (poster) Gravity.START else Gravity.CENTER_HORIZONTAL
        val pad3 = (3 * d).toInt()
        h.itemView.setPadding(pad3, pad3, pad3, if (poster) pad3 else (8 * d).toInt())

        h.ph.setMark(name)
        h.img.scaleType = if (poster) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
        h.img.setPadding(0, 0, 0, 0)
        if (!poster) {
            val pad = (8 * d).toInt()
            h.img.setPadding(pad, pad, pad, pad)
        }

        val url = logo(position)
        h.img.dispose()
        h.img.setImageDrawable(null)
        if (url.startsWith("http")) {
            h.img.load(url) {
                crossfade(150)
                size(w, ht)
                listener(onSuccess = { _, _ -> h.ph.visibility = View.GONE })
            }
        }

        h.itemView.setOnFocusChangeListener { _, focused ->
            onFocusTitle(h.title, focused)
            if (focused) {
                val p = h.bindingAdapterPosition
                if (p != RecyclerView.NO_POSITION) onFocus(p)
            }
        }
        h.itemView.setOnClickListener {
            val p = h.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION) onClick(p)
        }
        h.itemView.setOnLongClickListener {
            val p = h.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION) onLong(p)
            true
        }
    }

    override fun onViewRecycled(h: VH) {
        h.img.dispose()
        h.img.setImageDrawable(null)
    }
}
