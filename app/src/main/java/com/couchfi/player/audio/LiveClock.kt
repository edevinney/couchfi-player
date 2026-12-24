package com.couchfi.player.audio

/**
 * How far behind "now" the listener is on a live station. It changes only
 * when they pause or seek. It deliberately ignores how much audio has been
 * received, which grows in bursts and would make the position jitter.
 *
 * Positions are times since tuning in; [now] is a monotonic clock. All ms.
 */
class LiveClock(private val maxMs: Long = 30L * 60 * 1_000) {

    private var tunedAt = 0L
    private var behind = 0L
    private var pausedAt: Long? = null

    fun tunedIn(now: Long) {
        tunedAt = now
        behind = 0L
        pausedAt = null
    }

    @Synchronized fun pause(now: Long) { if (pausedAt == null) pausedAt = now }

    @Synchronized fun resume(now: Long) {
        behind = delay(now)
        pausedAt = null
    }

    @Synchronized fun delay(now: Long): Long =
        (behind + (pausedAt?.let { now - it } ?: 0L)).coerceIn(0L, maxMs)

    /** The span shown on the seek bar while playback is at [position]:
     *  its end is now, its length the time that has been recorded. */
    fun window(position: Long, now: Long): Pair<Long, Long> {
        val delay = delay(now)
        val end = position + delay
        val length = (now - tunedAt).coerceAtMost(maxMs).coerceAtLeast(delay).coerceAtLeast(1L)
        return end - length to end
    }

    /**
     * Move from [position] towards [requested], limited to the audio held
     * ([earliest]..[newest]) and never past now. Returns where to play
     * from, or null if that is no real move. Moving forward to within
     * [SNAP_MS] of now goes fully live.
     */
    @Synchronized fun seek(
        position: Long, requested: Long, earliest: Long, newest: Long, now: Long,
    ): Long? {
        val delay = delay(now)
        if (requested > position && requested >= position + delay - SNAP_MS) {
            if (delay == 0L) return null
            behind = 0L
            pausedAt = null
            // "Now" may be a little past what has arrived; play what has.
            return (position + delay).coerceAtMost(newest).coerceAtLeast(earliest)
        }
        val target = requested.coerceAtMost(position + delay)
            .coerceAtMost(newest)
            .coerceAtLeast(earliest)
        if (kotlin.math.abs(target - position) < MIN_MOVE_MS) return null
        behind = (delay + position - target).coerceIn(0L, maxMs)
        pausedAt = null
        return target
    }

    private companion object {
        const val MIN_MOVE_MS = 500L
        const val SNAP_MS = 10_000L
    }
}
