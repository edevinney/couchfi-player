package com.couchfi.player.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WpfwTest {

    private fun resource(name: String) =
        javaClass.classLoader!!.getResource(name)!!.readText()

    @Test fun archiveGroupsByShowAndSkipsTheLiveButton() {
        val shows = WpfwArchive.parse(resource("wpfw_archive.html"))
        assertEquals(listOf("Don't Forget The Blues", "The Labor Heritage Power Hour"), shows.map { it.title })
        val labor = shows[1]
        assertEquals("labor", labor.code)
        assertEquals(listOf(1798135200_000L, 1797530400_000L), labor.episodes.map { it.airTimeMs })
        assertEquals(3_603_000L, labor.episodes[0].durationMs)
        assertEquals(3_314_000L, labor.episodes[1].durationMs)
        assertEquals(59, labor.episodes[0].daysLeft)
        assertTrue(labor.episodes[0].isTalk)
        assertFalse(shows[0].episodes[0].isTalk)
    }

    @Test fun airTimeIsShownInStationTime() {
        assertEquals("Thursday, December 24 · 1:00 PM", WpfwArchive.formatAirTime(1798135200_000L))
    }

    private fun row(time: String, artist: String, song: String) =
        "<tr><td align=\"right\">$time</td><td>$artist</td><td>$song</td><td>Album</td><td>Label</td></tr>"

    private fun block(host: String, show: String, vararg rows: String) =
        "<div class=\"showName\"><b>$host&emsp;&mdash;&emsp;$show</b></div>" +
        "<div class=\"playList\"><table><tr><td><b>Time</b></td><td><b>Artist</b></td><td><b>Song Title</b></td></tr>" +
        rows.joinToString("") + "</table></div>"

    private val day = WpfwPlaylist.parseDay(
        block("A Host", "Jazz &amp; Justice - Jazz Stories",
            row("03:01 PM", "First", "One"), row("04:20 PM", "Second", "Two")) +
        block("B Host", "Later Show"),
        "12/24/2026",
    )

    // 4:20 PM Eastern on December 24, 2026.
    private val fourTwenty = 1798147200_000L

    @Test fun dayListSplitsIntoShows() {
        assertEquals(listOf("Jazz & Justice - Jazz Stories", "Later Show"), day.map { it.showName })
        assertEquals(2, day[0].tracks.size)
        assertEquals(fourTwenty, day[0].tracks[1].timeMs)
        assertTrue(day[1].tracks.isEmpty())
    }

    @Test fun onlyARecentTrackCountsAsCurrent() {
        val show = "Jazz & Justice - Jazz Stories"
        assertEquals("Two", WpfwPlaylist.recentTrack(day, show, fourTwenty + 5 * 60_000)?.song)
        assertNull(WpfwPlaylist.recentTrack(day, show, fourTwenty + 16 * 60_000))
        assertNull(WpfwPlaylist.recentTrack(day, "Later Show", fourTwenty))
    }

    @Test fun episodeFallsBackToItsTimeWindow() {
        val threePm = fourTwenty - 80 * 60_000
        val tracks = WpfwPlaylist.tracksForEpisode(day, "Jazz Stories", threePm, 2 * 3_600_000L)
        assertEquals(listOf("Two", "One"), tracks.map { it.song })
    }

    @Test fun onAirReadsOnlyTheCurrentEntry() {
        val json = """[{"global":{"x":"ignored"}},{"current":{"sh_name":"Jazz &amp; Justice","pl_song":"","pl_artist":""}}]"""
        assertEquals(WpfwOnAir("Jazz & Justice", "", ""), WpfwPlaylist.parseOnAir(json))
    }

    @Test fun recognizesOnlyWpfwStreams() {
        assertTrue(WpfwPlaylist.isWpfwStream("https://streams.pacifica.org:9000/wpfw_128"))
        assertTrue(WpfwPlaylist.isWpfwStream("http://stations1.pacifica.org:7267/wpfw_128"))
        assertFalse(WpfwPlaylist.isWpfwStream("https://streams.pacifica.org:9000/kpfa"))
        assertFalse(WpfwPlaylist.isWpfwStream("https://example.org/wpfw"))
    }
}
