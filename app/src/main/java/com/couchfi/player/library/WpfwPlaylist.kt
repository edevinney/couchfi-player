package com.couchfi.player.library

import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class WpfwTrack(
    val timeMs: Long,
    val artist: String,
    val song: String,
    val album: String,
    val label: String,
)

/** One show's section of a day's playlist. */
data class WpfwBlock(val showName: String, val tracks: List<WpfwTrack>)

/** What is on air now. */
data class WpfwOnAir(val showName: String, val song: String, val artist: String)

/**
 * WPFW's published playlists. The live stream carries no track names, so
 * they come from the station's playlist system instead.
 */
object WpfwPlaylist {

    private const val BASE = "https://confessor.wpfwfm.org/playlist/"
    private const val FRESH_MS = 15 * 60 * 1000L
    private const val BEHIND_MS = 60 * 1000L
    private const val CLOCK_SLACK_MS = 2 * 60 * 1000L

    /** Pacifica serves WPFW from more than one host and port. */
    fun isWpfwStream(url: String): Boolean {
        val rest = url.substringAfter("://")
        val host = rest.substringBefore('/').substringBefore(':').lowercase(Locale.US)
        return host.endsWith(".pacifica.org") && rest.substringAfter('/', "").startsWith("wpfw")
    }

    // ── network (blocking) ─────────────────────────────────────────────

    /** The playlist for the station-local day containing [dayMs]. */
    fun day(dayMs: Long): List<WpfwBlock> {
        val date = format("MM/dd/yyyy").format(Date(dayMs))
        val html = WpfwHttp.get("${BASE}pl_daylist.php?dte=${date.replace("/", "%2F")}")
        return parseDay(html, date)
    }

    fun onAir(): WpfwOnAir? = parseOnAir(WpfwHttp.get("${BASE}get_current.php"))

    /** The line to show for the live stream: the current track if one is
     *  known and recent, else the show name. */
    fun nowPlayingLine(behindMs: Long = 0L): String? {
        if (behindMs > BEHIND_MS) {
            // Rewound: the on-air feed is ahead of what's being heard.
            val then = System.currentTimeMillis() - behindMs
            return trackAt(day(then), then)?.let { line(it.song, it.artist) }
        }
        val onAir = onAir() ?: return null
        if (onAir.song.isNotEmpty()) return line(onAir.song, onAir.artist)
        val now = System.currentTimeMillis()
        val track = recentTrack(day(now), onAir.showName, now)
        return track?.let { line(it.song, it.artist) } ?: onAir.showName.ifEmpty { null }
    }

    private fun line(song: String, artist: String) =
        if (artist.isEmpty()) song else "$song — $artist"

    // ── selection ──────────────────────────────────────────────────────

    /** Newest track of [showName] logged within the last 15 minutes. */
    fun recentTrack(blocks: List<WpfwBlock>, showName: String, nowMs: Long): WpfwTrack? =
        tracksForShow(blocks, showName)
            .firstOrNull { it.timeMs <= nowMs + CLOCK_SLACK_MS }
            ?.takeIf { nowMs - it.timeMs <= FRESH_MS }

    /** Whatever had been logged most recently at [atMs], if recently. */
    fun trackAt(blocks: List<WpfwBlock>, atMs: Long): WpfwTrack? =
        blocks.flatMap { it.tracks }
            .filter { it.timeMs <= atMs && atMs - it.timeMs <= FRESH_MS }
            .maxByOrNull { it.timeMs }

    /** All tracks of [showName], newest first. */
    fun tracksForShow(blocks: List<WpfwBlock>, showName: String): List<WpfwTrack> =
        blocks.filter { normalize(it.showName) == normalize(showName) }
            .flatMap { it.tracks }
            .sortedByDescending { it.timeMs }

    /**
     * Tracks for an archived episode. The archive and the playlist don't
     * always spell a show the same way, so match by name first and fall
     * back to whatever was logged while the episode was on air.
     */
    fun tracksForEpisode(
        blocks: List<WpfwBlock>, showName: String, airTimeMs: Long, durationMs: Long,
    ): List<WpfwTrack> {
        val start = airTimeMs - CLOCK_SLACK_MS
        val end = airTimeMs + durationMs + CLOCK_SLACK_MS
        fun List<WpfwTrack>.onAirThen() = filter { it.timeMs in start..end }
        val named = tracksForShow(blocks, showName).onAirThen()
        return named.ifEmpty {
            blocks.flatMap { it.tracks }.onAirThen().sortedByDescending { it.timeMs }
        }
    }

    private fun normalize(name: String): String =
        name.lowercase(Locale.US).filter { it.isLetterOrDigit() }

    // ── parsing ────────────────────────────────────────────────────────

    /** [date] is the page's day as MM/dd/yyyy. */
    fun parseDay(html: String, date: String): List<WpfwBlock> {
        val parser = format("MM/dd/yyyy hh:mm a")
        val blocks = ArrayList<WpfwBlock>()
        var showName: String? = null
        for (el in Jsoup.parse(html).select("div.showName, div.playList")) {
            if (el.hasClass("showName")) {
                // "Host — Show name"
                showName = el.text().substringAfter('—').trim()
                continue
            }
            val name = showName ?: continue
            val tracks = el.select("tr").mapNotNull { row ->
                val cells = row.select("> td").map { it.text().trim() }
                if (cells.size < 3) return@mapNotNull null
                val time = parser.parse("$date ${cells[0]}", ParsePosition(0))
                    ?: return@mapNotNull null   // the column heading row
                WpfwTrack(
                    timeMs = time.time,
                    artist = cells[1],
                    song   = cells[2],
                    album  = cells.getOrElse(3) { "" },
                    label  = cells.getOrElse(4) { "" },
                )
            }
            blocks += WpfwBlock(name, tracks)
            showName = null
        }
        return blocks
    }

    /**
     * Read the on-air show from get_current.php. The response holds much
     * more than the app needs: take only the `current` entry, and never
     * log or store the response.
     */
    fun parseOnAir(json: String): WpfwOnAir? {
        val root = try {
            Yaml(SafeConstructor(LoaderOptions())).load<Any?>(json)
        } catch (t: Throwable) {
            // The parser's message quotes its input, so don't pass it on.
            throw java.io.IOException("unreadable on-air response: ${t.javaClass.simpleName}")
        }
        val current = (root as? List<*>)
            ?.firstNotNullOfOrNull { (it as? Map<*, *>)?.get("current") as? Map<*, *> }
            ?: return null
        fun field(key: String) =
            Parser.unescapeEntities((current[key] as? String).orEmpty(), false).trim()
        return WpfwOnAir(field("sh_name"), field("pl_song"), field("pl_artist"))
    }

    private fun format(pattern: String) = SimpleDateFormat(pattern, Locale.US)
        .apply { timeZone = TimeZone.getTimeZone(WpfwHttp.ZONE) }
}
