package com.benix22.parrilla.catalog

import android.app.Activity
import androidx.appcompat.app.AlertDialog
import com.benix22.parrilla.data.Prefs
import com.benix22.parrilla.data.Section
import com.benix22.parrilla.ui.Overlays

/** Ordenar la lista y elegir qué categorías se ven. */
class OrganizeMenu(
    private val activity: Activity,
    private val catalog: Catalog,
    private val prefs: Prefs,
    private val overlays: Overlays,
    private val onSorted: () -> Unit,
    private val onVisibilityChanged: () -> Unit
) {
    fun show() {
        if (catalog.favView) {
            overlays.osd("No disponible aquí")
            return
        }
        if (catalog.all.isEmpty()) return
        val order = when (catalog.sortMode) {
            Catalog.SORT_NAME -> "nombre A–Z"
            Catalog.SORT_NEWEST -> "novedades"
            else -> "orden del proveedor"
        }
        AlertDialog.Builder(activity)
            .setTitle("Organizar " + catalog.section.noun)
            .setItems(arrayOf("Ordenar por: $order", "Categorías visibles…")) { _, which ->
                if (which == 0) showSort() else showCategories()
            }
            .show()
    }

    /** Pulsación larga sobre una categoría. */
    fun showFor(group: String) {
        if (catalog.favView || group == Catalog.ALL || group == Catalog.CONT) {
            show()
            return
        }
        AlertDialog.Builder(activity)
            .setTitle("«$group»")
            .setItems(arrayOf("Ocultar esta categoría", "Organizar…")) { _, which ->
                if (which == 1) show() else saveHidden(catalog.hidden + group)
            }
            .show()
    }

    private fun showSort() {
        val opts = if (catalog.section == Section.LIVE) arrayOf("Orden del proveedor", "Nombre A–Z")
        else arrayOf("Orden del proveedor", "Nombre A–Z", "Novedades primero")
        AlertDialog.Builder(activity)
            .setTitle("Ordenar " + catalog.section.noun)
            .setSingleChoiceItems(opts, catalog.sortMode) { d, which ->
                prefs.setSortMode(catalog.section.key, which)
                d.dismiss()
                onSorted()
            }
            .show()
    }

    private fun showCategories() {
        val cats = catalog.all.map { it.group }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER)
        val hidden = catalog.hidden
        val checked = BooleanArray(cats.size) { cats[it] !in hidden }
        AlertDialog.Builder(activity)
            .setTitle("Categorías visibles")
            .setMultiChoiceItems(cats.toTypedArray(), checked) { _, i, on -> checked[i] = on }
            .setPositiveButton("Guardar") { _, _ -> saveHidden(cats.filterIndexed { i, _ -> !checked[i] }.toSet()) }
            .setNeutralButton("Mostrar todas") { _, _ -> saveHidden(emptySet()) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun saveHidden(groups: Set<String>) {
        prefs.setHiddenGroups(catalog.section.key, groups)
        onVisibilityChanged()
    }
}
