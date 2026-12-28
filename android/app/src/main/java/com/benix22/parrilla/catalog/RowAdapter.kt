package com.benix22.parrilla.catalog

import com.benix22.parrilla.R

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

/** Lista de filas de texto que se rellena bajo demanda (hay listas con miles de canales). */
class RowAdapter(
    private val itemLayout: Int,
    private val onClick: (Int) -> Unit,
    private val onLong: (Int) -> Unit
) : RecyclerView.Adapter<RowAdapter.VH>() {

    var size: Int = 0
    var selected: Int = -1
    var label: (Int) -> String = { "" }
    var count: (Int) -> Int? = { null }
    var onFocusItem: (TextView, Boolean) -> Unit = { _, _ -> }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val label: TextView = v.findViewById(R.id.rLabel)
        val count: TextView = v.findViewById(R.id.rCount)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        return VH(LayoutInflater.from(parent.context).inflate(itemLayout, parent, false))
    }

    override fun getItemCount(): Int = size

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.label.text = label(position)
        holder.count.text = count(position)?.toString() ?: ""
        holder.itemView.isSelected = position == selected
        holder.itemView.setOnFocusChangeListener { _, f -> onFocusItem(holder.label, f) }
        holder.itemView.setOnClickListener {
            val p = holder.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION) onClick(p)
        }
        holder.itemView.setOnLongClickListener {
            val p = holder.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION) onLong(p)
            true
        }
    }
}
