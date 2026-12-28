package com.benix22.parrilla.catalog

import android.os.Handler
import com.benix22.parrilla.data.Channel
import java.text.Normalizer
import java.util.concurrent.Executors

private val diacritics = Regex("\\p{Mn}+")

/** Minúsculas y sin tildes, para comparar títulos. */
fun searchKey(s: String): String = diacritics.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "").lowercase()

/**
 * Búsqueda dentro de la lista que se está viendo. Filtra en segundo plano para que escribir
 * no se atasque con listas de miles de títulos.
 */
class CatalogSearch(
    private val ui: Handler,
    private val catalog: Catalog,
    private val onChanged: () -> Unit
) {
    private val io = Executors.newSingleThreadExecutor()
    private val task = Runnable { run() }
    private var token = 0
    private var keysFor: List<Channel>? = null
    private var keys: List<String> = emptyList()

    var query = ""
        private set

    /** Resultados, o null mientras se busca. */
    var hits: List<Channel>? = null
        private set

    val active: Boolean get() = query.length >= 2

    fun setQuery(text: String) {
        query = text.trim()
        ui.removeCallbacks(task)
        if (active) {
            ui.postDelayed(task, 200)
        } else {
            token++
            hits = null
            onChanged()
        }
    }

    fun clear() {
        ui.removeCallbacks(task)
        token++
        query = ""
        hits = null
    }

    /** Repite la búsqueda sobre la lista nueva cuando cambia el catálogo. */
    fun restart() {
        hits = null
        run()
    }

    fun trimMemory() {
        keys = emptyList()
        keysFor = null
    }

    fun shutdown() {
        io.shutdownNow()
    }

    private fun run() {
        if (!active) return
        val q = searchKey(query)
        val base = catalog.all
        val hidden = if (catalog.favView) emptySet() else catalog.hidden
        val mine = ++token
        val known = if (keysFor === base) keys else null
        io.execute {
            val k = known ?: base.map { searchKey(it.name) }
            val out = base.filterIndexed { i, ch -> k[i].contains(q) && ch.group !in hidden }
            ui.post {
                if (mine == token && base === catalog.all) {
                    keys = k
                    keysFor = base
                    hits = out
                    onChanged()
                }
            }
        }
    }
}
