package com.benix22.parrilla.detail

import com.benix22.parrilla.R
import com.benix22.parrilla.data.Channel

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.dispose
import coil.load

/** Fila horizontal de capítulos de una temporada, con imagen, duración y progreso. */
class EpAdapter(var onClickEp: (Channel) -> Unit) : RecyclerView.Adapter<EpAdapter.VH>() {

    var items: List<Channel> = emptyList()
    var fraction: (Channel) -> Int = { 0 }
    var seen: (Channel) -> Boolean = { false }
    var fallbackImage = ""
    var current = ""

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val img: ImageView = v.findViewById(R.id.epImg)
        val num: TextView = v.findViewById(R.id.epNum)
        val seen: TextView = v.findViewById(R.id.epSeen)
        val bar: View = v.findViewById(R.id.epBar)
        val name: TextView = v.findViewById(R.id.epName)
        val dur: TextView = v.findViewById(R.id.epDur)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_ep, parent, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val ch = items[position]
        h.num.text = "E" + ch.num
        h.name.text = "E" + ch.num + " · " + ch.name.substringAfter(" · ")
        h.dur.text = ch.dur.ifEmpty { " " }
        val src = if (ch.logo.startsWith("http")) ch.logo else fallbackImage
        if (src.startsWith("http")) {
            h.img.visibility = View.VISIBLE
            h.img.load(src) { crossfade(120) }
        } else {
            h.img.dispose()
            h.img.visibility = View.GONE
        }
        val f = fraction(ch)
        val lp = h.bar.layoutParams as FrameLayout.LayoutParams
        if (f in 1..99) {
            h.bar.visibility = View.VISIBLE
            val w = (168 - 10) * h.itemView.resources.displayMetrics.density
            lp.width = (w * f / 100).toInt()
            h.bar.layoutParams = lp
        } else {
            h.bar.visibility = View.GONE
        }
        h.seen.visibility = if (seen(ch)) View.VISIBLE else View.GONE
        h.itemView.isSelected = ch.url == current
        h.itemView.setOnClickListener { onClickEp(ch) }
    }

    override fun onViewRecycled(h: VH) {
        h.img.dispose()
    }
}
