package com.couchfi.player.audio

/**
 * The recent past of a live stream, held in memory so it can be rewound.
 * Holds compressed frames with their time since tuning in; the oldest are
 * dropped once the time or size limit is passed. Thread-safe.
 */
class LiveBuffer(
    private val maxDurationUs: Long = 30L * 60 * 1_000_000,
    private val maxBytes: Long = 48L * 1024 * 1024,
) {
    class Frame(val data: ByteArray, val timeUs: Long)

    private val frames = ArrayDeque<Frame>()
    private val titles = ArrayDeque<Pair<Long, String>>()
    private var bytes = 0L
    private var first = 0L
    private var finished = false

    /** Sequence number of the oldest frame still held. */
    val firstSeq: Long @Synchronized get() = first
    /** Sequence number the next added frame will get. */
    val nextSeq: Long @Synchronized get() = first + frames.size
    val startUs: Long @Synchronized get() = frames.firstOrNull()?.timeUs ?: 0L
    val endUs: Long @Synchronized get() = frames.lastOrNull()?.timeUs ?: 0L
    /** True once nothing more will be added. */
    val isFinished: Boolean @Synchronized get() = finished

    @Synchronized fun add(data: ByteArray, timeUs: Long) {
        frames.addLast(Frame(data, timeUs))
        bytes += data.size
        while (frames.size > 1 &&
            (bytes > maxBytes || timeUs - frames.first().timeUs > maxDurationUs)) {
            bytes -= frames.removeFirst().data.size
            first++
        }
        // Keep the one title that was current at the oldest frame.
        while (titles.size > 1 && titles[1].first <= frames.first().timeUs) titles.removeFirst()
    }

    /** Record that the stream announced [title] at the newest point. */
    @Synchronized fun addTitle(title: String) { titles.addLast(endUs to title) }

    @Synchronized fun finish() { finished = true }

    @Synchronized fun frame(seq: Long): Frame? {
        val i = seq - first
        return if (i < 0 || i >= frames.size) null else frames[i.toInt()]
    }

    /** Sequence number of the first frame at or after [timeUs]. */
    @Synchronized fun seqAt(timeUs: Long): Long {
        var lo = 0
        var hi = frames.size
        while (lo < hi) {
            val mid = (lo + hi) / 2
            if (frames[mid].timeUs < timeUs) lo = mid + 1 else hi = mid
        }
        return first + lo
    }

    @Synchronized fun titleAt(timeUs: Long): String =
        titles.lastOrNull { it.first <= timeUs }?.second.orEmpty()
}
