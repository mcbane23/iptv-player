package com.bane23.iptvplayer.data.diag

import java.util.Locale
import java.util.concurrent.atomic.AtomicLongArray
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer

/**
 * Samo test verzija: koliko je aplikacija preuzela i za šta (vodič, liste, katalog filmova i serija, slike, strim),
 * da se u [BackgroundLog] vidi ko troši podatke (Bane, 26. 12. 2026). Svaki red dnevnika dobija zbir od
 * prethodnog reda. Zvanično izdanje ništa ne broji.
 */
object NetUsage {
    enum class Kind(val label: String) {
        GUIDE("vodič"),
        LIST("lista"),
        CATALOG("filmovi/serije"),
        IMAGES("slike"),
        STREAM("strim"),
        OTHER("ostalo"),
    }

    @Volatile
    var enabled = false

    private val bytes = AtomicLongArray(Kind.entries.size)

    fun add(kind: Kind, count: Long) {
        if (enabled && count > 0) bytes.addAndGet(kind.ordinal, count)
    }

    /** Šta je preuzeto od prethodnog poziva (npr. „vodič 88.0 MB, slike 1.2 MB”), ili null kad ništa. */
    fun takeSummary(): String? {
        val parts = Kind.entries.mapNotNull { kind ->
            val value = bytes.getAndSet(kind.ordinal, 0)
            if (value < MIN_BYTES) {
                if (value > 0) bytes.addAndGet(kind.ordinal, value)
                null
            } else {
                "${kind.label} %.1f MB".format(Locale.US, value / MB)
            }
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(", ")
    }

    /** Broji telo odgovora; [fixed] za klijenta koji preuzima samo jednu vrstu (slike). */
    fun interceptor(fixed: Kind? = null): Interceptor = Interceptor { chain ->
        val response = chain.proceed(chain.request())
        if (!enabled) return@Interceptor response
        val body = response.body ?: return@Interceptor response
        val kind = fixed ?: kindOf(chain.request().url)
        response.newBuilder().body(counting(body, kind)).build()
    }

    internal fun kindOf(url: HttpUrl): Kind {
        val last = url.pathSegments.lastOrNull().orEmpty().lowercase()
        val action = url.queryParameter("action").orEmpty().lowercase()
        return when {
            last == "xmltv.php" || last.endsWith(".xml") || last.endsWith(".xml.gz") || "epg" in last -> Kind.GUIDE
            last == "get.php" || last.endsWith(".m3u") -> Kind.LIST
            last == "player_api.php" && (action.startsWith("get_vod") || action.startsWith("get_series")) -> Kind.CATALOG
            last == "player_api.php" -> Kind.LIST
            last.endsWith(".ts") || last.endsWith(".m3u8") || last.endsWith(".mp4") || last.endsWith(".mkv") -> Kind.STREAM
            else -> Kind.OTHER
        }
    }

    private fun counting(body: ResponseBody, kind: Kind): ResponseBody {
        val source = object : ForwardingSource(body.source()) {
            override fun read(sink: Buffer, byteCount: Long): Long {
                val read = super.read(sink, byteCount)
                if (read > 0) add(kind, read)
                return read
            }
        }
        return source.buffer().asResponseBody(body.contentType(), body.contentLength())
    }

    private const val MB = 1024.0 * 1024.0
    private const val MIN_BYTES = 50L * 1024
}
