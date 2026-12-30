package com.benix22.parrilla.catalog

import com.benix22.parrilla.data.CatalogSettings
import com.benix22.parrilla.data.Channel
import com.benix22.parrilla.data.Section
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogTest {
    private class Settings : CatalogSettings {
        override var lastGroup = ""
        val sort = HashMap<String, Int>()
        val hide = HashMap<String, MutableSet<String>>()
        override fun sortMode(key: String) = sort[key] ?: 0
        override fun hiddenGroups(key: String) = hide[key] ?: mutableSetOf()
    }

    private val settings = Settings()
    private val favs = mutableSetOf<String>()
    private var vod = true
    private val watching = listOf(Channel("A medias", Catalog.CONT, "", "m9"))
    private val catalog = Catalog(settings, { it in favs }, { watching }, { vod })

    private val list = listOf(
        Channel("Zeta", "Cine", "", "u1", added = 1),
        Channel("alfa", "Deportes", "", "u2", added = 3),
        Channel("Beta", "Cine", "", "u3", added = 2)
    )

    private fun names() = catalog.shown.map { it.name }

    private fun load(sec: Section) {
        catalog.section = sec
        catalog.store(sec, list)
        catalog.load(list)
    }

    @Test fun liveHasNoContinueWatching() {
        load(Section.LIVE)
        assertEquals(listOf(Catalog.ALL, "Cine", "Deportes"), catalog.groups)
        load(Section.MOVIES)
        assertEquals(listOf(Catalog.ALL, Catalog.CONT, "Cine", "Deportes"), catalog.groups)
        catalog.selectGroup(1)
        assertEquals(listOf("A medias"), names())
    }

    @Test fun remembersLastLiveGroupOnly() {
        load(Section.LIVE)
        catalog.selectGroup(2)
        assertEquals("Deportes", settings.lastGroup)
        load(Section.MOVIES)
        assertEquals(Catalog.ALL, catalog.group)
        catalog.selectGroup(2)
        assertEquals("Deportes", settings.lastGroup)
        load(Section.LIVE)
        assertEquals(listOf("alfa"), names())
    }

    @Test fun sortsByNameAndNewest() {
        settings.sort["movies"] = Catalog.SORT_NAME
        load(Section.MOVIES)
        assertEquals(listOf("alfa", "Beta", "Zeta"), names())
        settings.sort["movies"] = Catalog.SORT_NEWEST
        catalog.filter()
        assertEquals(listOf("alfa", "Beta", "Zeta"), names())
        settings.sort["live"] = Catalog.SORT_NEWEST
        load(Section.LIVE)
        assertEquals(listOf("Zeta", "alfa", "Beta"), names())
    }

    @Test fun hiddenGroupsDisappearFromAllAndFromTheList() {
        settings.hide["movies"] = mutableSetOf("Cine")
        load(Section.MOVIES)
        assertFalse("Cine" in catalog.groups)
        assertEquals(listOf("alfa"), names())
    }

    @Test fun countsPerGroup() {
        load(Section.MOVIES)
        assertEquals(listOf<Int?>(3, 1, 2, 1), catalog.groups.indices.map { catalog.countOf(it) })
        settings.hide["movies"] = mutableSetOf("Cine")
        catalog.load(list)
        assertEquals(1, catalog.countOf(0))
    }

    @Test fun favViewShowsOnlyFavsEvenIfHidden() {
        settings.hide["live"] = mutableSetOf("Cine")
        favs += "u3"
        catalog.favView = true
        load(Section.LIVE)
        assertEquals(listOf("Beta"), names())
        assertEquals(listOf("Directo", "Películas", "Series"), catalog.groups)
        vod = false
        catalog.load(list)
        assertEquals(listOf("Directo"), catalog.groups)
        favs.clear()
        catalog.dropRemovedFavs()
        catalog.filter()
        assertTrue(catalog.shown.isEmpty())
    }

    @Test fun neighbourWrapsAround() {
        load(Section.LIVE)
        assertEquals("u1", catalog.neighbour("u3", 1)?.url)
        assertEquals("u3", catalog.neighbour("u1", -1)?.url)
        assertEquals("u1", catalog.neighbour("otro", 1)?.url)
        assertEquals("u3", catalog.neighbour(null, -1)?.url)
    }

    @Test fun zappingIgnoresTheSearch() {
        load(Section.LIVE)
        catalog.showHits(listOf(list[1]))
        assertEquals("u3", catalog.neighbour("u2", 1)?.url)
        catalog.selectGroup(1)
        catalog.showHits(listOf(list[1]))
        assertEquals("u3", catalog.neighbour("u2", 1)?.url)
    }

    @Test fun revealsTheGroupOfWhatIsPlaying() {
        load(Section.LIVE)
        catalog.selectGroup(2)
        assertTrue(catalog.revealGroupOf("u1"))
        assertEquals("Cine", catalog.group)
        assertFalse(catalog.revealGroupOf("u3"))
        assertFalse(catalog.revealGroupOf("no-existe"))
    }

    @Test fun trimKeepsCurrentSectionAndLive() {
        load(Section.LIVE)
        load(Section.SERIES)
        load(Section.MOVIES)
        catalog.trimMemory()
        assertEquals(null, catalog.cached(Section.SERIES))
        assertEquals(3, catalog.cached(Section.MOVIES)?.size)
        assertEquals(3, catalog.cached(Section.LIVE)?.size)
    }

    @Test fun searchIgnoresAccentsAndCase() = assertEquals("cancion unica", searchKey("Canción ÚNICA"))
}
