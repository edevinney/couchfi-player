package com.couchfi.player.library

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection

/** Small blocking GET for WPFW's pages. */
internal object WpfwHttp {

    const val ZONE = "America/New_York"
    private const val MAX_BYTES = 8 * 1024 * 1024

    fun get(url: String): String {
        val conn = java.net.URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 20_000
        conn.setRequestProperty("User-Agent", "CouchFi/0.1")
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code from $url")
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            conn.inputStream.use { input ->
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_BYTES) throw IOException("response too large from $url")
                }
            }
            return out.toString("UTF-8")
        } finally {
            conn.disconnect()
        }
    }
}
