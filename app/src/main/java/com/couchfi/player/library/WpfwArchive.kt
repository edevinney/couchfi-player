package com.couchfi.player.library

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class WpfwEpisode(
    val airTimeMs: Long,
    val durationMs: Long,
    val daysLeft: Int?,
    val url: String,
    val isTalk: Boolean,
)

data class WpfwShow(
    val code: String,
    val title: String,
    /** Newest first. */
    val episodes: List<WpfwEpisode>,
) {
    val sortKey: String get() = title.trimStart('#', ' ').lowercase(Locale.US)
}

/**
 * The WPFW audio archive. https://www.wpfwdc.org/archive only embeds the
 * page read here: one server-rendered table with a row per recording.
 */
object WpfwArchive {

    const val URL = "https://archive.wpfwfm.org/"
    private const val MAX_AGE_MS = 15 * 60 * 1000L

    private var cached: List<WpfwShow> = emptyList()
    private var cachedAt = 0L

    /** Blocking network read. Throws if the page can't be fetched or
     *  holds no recordings. */
    @Synchronized
    fun shows(): List<WpfwShow> {
        val now = System.currentTimeMillis()
        if (cached.isNotEmpty() && now - cachedAt < MAX_AGE_MS) return cached
        val fresh = parse(WpfwHttp.get(URL))
        if (fresh.isEmpty()) throw java.io.IOException("no recordings found on the archive page")
        cached = fresh
        cachedAt = now
        return fresh
    }

    /** Parse the archive page into shows, sorted by title. */
    fun parse(html: String): List<WpfwShow> {
        val titles = LinkedHashMap<String, String>()
        val episodes = HashMap<String, MutableList<WpfwEpisode>>()
        for (row in Jsoup.parse(html).select("tr[name=show]")) {
            val code = row.attr("sho")
            val airTime = row.attr("dt").toLongOrNull() ?: continue
            val button = row.selectFirst("button.play_button[mp3]") ?: continue
            val url = button.attr("mp3")
            if (code.isEmpty() || !url.startsWith("https://") || !url.endsWith(".mp3")) continue
            val title = row.textOf("span.showtitle").ifEmpty { button.attr("title").trim() }
            if (title.isEmpty()) continue
            // Rows run newest first, so the first title seen is the current one.
            titles.getOrPut(code) { title }
            episodes.getOrPut(code) { ArrayList() } += WpfwEpisode(
                airTimeMs  = airTime * 1000L,
                durationMs = parseDuration(row.textOf("span.showlen")),
                daysLeft   = row.textOf("td.daystostay").toIntOrNull(),
                url        = url,
                isTalk     = button.hasAttr("talk"),
            )
        }
        return titles.map { (code, title) ->
            WpfwShow(code, title, episodes.getValue(code).sortedByDescending { it.airTimeMs })
        }.sortedBy { it.sortKey }
    }

    private fun Element.textOf(query: String): String = selectFirst(query)?.text()?.trim().orEmpty()

    /** "1:00:03" or "55:14" → milliseconds; 0 if unreadable. */
    private fun parseDuration(s: String): Long {
        var seconds = 0L
        for (part in s.split(':')) seconds = seconds * 60 + (part.toLongOrNull() ?: return 0L)
        return seconds * 1000L
    }

    /** Air time in the station's own time zone. */
    fun formatAirTime(ms: Long, pattern: String = "EEEE, MMMM d · h:mm a"): String =
        SimpleDateFormat(pattern, Locale.US)
            .apply { timeZone = TimeZone.getTimeZone(WpfwHttp.ZONE) }
            .format(Date(ms))
}
