package com.benix22.parrilla.player

import com.benix22.parrilla.data.Channel
import com.benix22.parrilla.data.EpgItem
import com.benix22.parrilla.data.Section
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSessionTest {
    private val s = PlaybackSession()
    private val a = Channel("Uno", "", "", "a")
    private val b = Channel("Dos", "", "", "b")
    private val series = Channel("Mi serie", "", "http://logo", "series://1")
    private val eps = listOf(Channel("T1 E1", "", "", "e1"), Channel("T1 E2", "", "", "e2"))

    @Test fun previousLiveSkipsVodAndRepeats() {
        s.start(a, Section.LIVE)
        s.start(a, Section.LIVE)
        assertNull(s.previousLive)
        s.start(b, Section.LIVE)
        assertEquals(a, s.previousLive)
        s.start(eps[0], Section.MOVIES)
        s.start(b, Section.LIVE)
        assertEquals(a, s.previousLive)
    }

    @Test fun episodeKnowsItsSeriesAndNeighbours() {
        s.setEpisodes(series, eps)
        s.start(eps[0], Section.SERIES)
        assertEquals("Mi serie · T1 E1", s.title)
        assertEquals("http://logo", s.logo)
        assertEquals("Mi serie", s.asHistory(5).series?.name)
        assertNull(s.episode(-1))
        assertEquals(eps[1], s.episode(1))
        s.start(eps[1], Section.SERIES)
        assertNull(s.episode(1))
    }

    @Test fun movieAfterSeriesIsNotAnEpisode() {
        s.setEpisodes(series, eps)
        s.start(b, Section.MOVIES)
        assertNull(s.currentSeries)
        assertEquals("Dos", s.title)
        assertNull(s.episode(1))
        s.stop()
        assertEquals("", s.title)
    }

    @Test fun savedEpisodeRecoversItsSeries() {
        s.setEpisodes(series, listOf(eps[0]))
        s.start(eps[0], Section.SERIES)
        assertNull(s.episode(1))
        s.completeEpisodes("series://otra", eps)
        assertNull(s.episode(1))
        s.completeEpisodes("series://1", eps)
        assertEquals(eps[1], s.episode(1))
    }

    @Test fun remainingTime() {
        assertEquals("1 min", remainingText(0))
        assertEquals("39 min", remainingText(39 * 60_000L))
        assertEquals("1 h 04 min", remainingText(64 * 60_000L))
    }

    @Test fun providerDuration() {
        assertEquals("1 h 30 min", durationText("01:30:32"))
        assertEquals("45 min", durationText("00:45:10"))
        assertEquals("90 min", durationText("90 min"))
        assertEquals("", durationText(""))
    }

    @Test fun formatsTime() {
        assertEquals("2:03", timeText(123_000))
        assertEquals("1:02:03", timeText(3_723_000))
        assertEquals("0:05 / 1:00", clockText(5_000, 60_000))
        assertEquals("0:05", clockText(5_000, 0))
    }

    @Test fun epgShowsNowAndNext() {
        val now = 1_000_000L
        val list = listOf(
            EpgItem("Luego", "", now + 100, now + 200), EpgItem("Pasado", "", now - 200, now - 100),
            EpgItem("Actual", "", now - 50, now + 100)
        )
        val t = epgText(list, now)
        assertTrue(t.startsWith("Ahora: Actual ("))
        assertTrue(t.contains("\nDespués: Luego ("))
        assertTrue(epgText(list, now - 210).startsWith("A continuación: Pasado"))
        assertEquals("", epgText(list, now + 500))
    }
}
