package com.couchfi.player.audio

import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Reads a live stream into a [LiveBuffer] for as long as the station is
 * tuned in, independently of playback, so pausing and rewinding work.
 */
class LiveRecorder(private val url: String) {

    val buffer = LiveBuffer()

    @Volatile private var closed = false
    @Volatile private var format: MediaFormat? = null
    @Volatile private var connection: IcyHttpDataSource? = null
    private val ready = CountDownLatch(1)
    private val thread = Thread({ record() }, "couchfi-live").also { it.start() }

    /** Blocks until the stream's format is known. Null if the stream
     *  couldn't be opened, or [wanted] turns false. */
    fun awaitFormat(wanted: () -> Boolean): MediaFormat? {
        while (wanted()) {
            if (ready.await(50, TimeUnit.MILLISECONDS)) return format
        }
        return null
    }

    /** Stop recording and drop the connection. */
    fun close() {
        closed = true
        connection?.abort()
        thread.interrupt()
    }

    private fun record() {
        val extractor = MediaExtractor()
        var source: IcyHttpDataSource? = null
        try {
            source = Decoder().openStream(url) { buffer.addTitle(it) }
            connection = source
            if (closed) return
            extractor.setDataSource(source)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: error("no audio track in stream")
            extractor.selectTrack(track)
            format = extractor.getTrackFormat(track)
            val scratch = ByteBuffer.allocate(256 * 1024)
            while (!closed) {
                val n = extractor.readSampleData(scratch, 0)
                if (n < 0) break
                val data = ByteArray(n)
                scratch.position(0)
                scratch.get(data)
                scratch.clear()
                buffer.add(data, extractor.sampleTime)
                ready.countDown()
                extractor.advance()
            }
        } catch (t: Throwable) {
            if (!closed) Log.e(TAG, "live stream failed", t)
        } finally {
            buffer.finish()
            ready.countDown()
            runCatching { extractor.release() }
            runCatching { source?.close() }
        }
    }

    private companion object { const val TAG = "couchfi.live" }
}
