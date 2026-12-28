package com.benix22.parrilla.data

import com.benix22.parrilla.history.dayText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryTest {
    private fun item(url: String, sec: Section = Section.LIVE) = HistoryItem(url, url, "", sec, null, 1)

    @Test fun latestGoesFirstWithoutRepeating() {
        val h = listOf(item("a"), item("b")).withLatest(item("b"))
        assertEquals(listOf("b", "a"), h.map { it.url })
    }

    @Test fun zappingDoesNotEvictMovies() {
        var h = listOf(item("peli", Section.MOVIES))
        repeat(300) { h = h.withLatest(item("canal$it")) }
        assertEquals(41, h.size)
        assertTrue(h.any { it.url == "peli" })
        assertEquals("canal299", h[0].url)
    }

    @Test fun dayNames() {
        val day = 24 * 3600_000L
        val noon = java.util.Calendar.getInstance().apply { set(2026, 11, 28, 12, 0, 0) }.timeInMillis
        assertEquals("Hoy", dayText(noon - 3600_000, noon))
        assertEquals("Ayer", dayText(noon - day, noon))
        assertEquals("26 dic", dayText(noon - 2 * day, noon))
        assertEquals("", dayText(0, noon))
    }
}
