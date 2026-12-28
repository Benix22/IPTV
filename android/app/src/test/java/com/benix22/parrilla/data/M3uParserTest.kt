package com.benix22.parrilla.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uParserTest {
    private val sample = """
        #EXTM3U
        #EXTINF:-1 tvg-logo="http://x/l.png" group-title="Deportes" tvg-added="1700000000",DAZN 1
        http://srv/live/u/p/1.m3u8
        #EXTINF:-1 group-title="Cine",Película, con coma
        http://srv/movie/u/p/2.mp4
        #EXTGRP:Series
        #EXTINF:-1,Sin grupo
        http://srv/live/u/p/3.ts
    """.trimIndent()

    @Test fun parsesNameGroupLogoAndAdded() {
        val c = M3uParser.parse(sample)
        assertEquals(3, c.size)
        assertEquals("DAZN 1", c[0].name)
        assertEquals("Deportes", c[0].group)
        assertEquals("http://x/l.png", c[0].logo)
        assertEquals(1700000000L, c[0].added)
        assertEquals("http://srv/live/u/p/1.m3u8", c[0].url)
    }

    @Test fun keepsCommasInTitle() {
        assertEquals("Película, con coma", M3uParser.parse(sample)[1].name)
    }

    @Test fun emptyGroupBecomesSinGrupo() {
        assertEquals("Sin grupo", M3uParser.parse(sample)[2].group)
    }

    @Test fun ignoresCommentsAndBlankLines() {
        assertTrue(M3uParser.parse("#EXTM3U\n\n# nada\n").isEmpty())
    }

    @Test fun stripsUserAgentSuffixFromUrl() {
        val c = M3uParser.parse("#EXTINF:-1,A\nhttp://h/a.m3u8|User-Agent=x\n")
        assertEquals("http://h/a.m3u8", c[0].url)
    }
}
