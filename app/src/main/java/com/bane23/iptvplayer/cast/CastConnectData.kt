package com.bane23.iptvplayer.cast

import com.bane23.iptvplayer.data.cast.CastCodec
import com.bane23.iptvplayer.data.cast.CastMatch
import com.bane23.iptvplayer.data.cast.CastPlayRequest
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Dodatak uz zahtev za Chromecast: sve adrese strima i zaglavlja koja provajder traži. Google-ov
 * plejer ga ne čita, a Glowbox na TV-u (Cast Connect) iz njega pušta isto što i telefon.
 */
object CastConnectData {
    private const val KEY_URLS = "glowboxUrls"
    private const val KEY_USER_AGENT = "glowboxUserAgent"
    private const val KEY_REFERRER = "glowboxReferrer"
    private const val KEY_MATCH = "glowboxMatch"

    fun encode(media: CastMedia): JSONObject = JSONObject().apply {
        put(KEY_URLS, JSONArray(media.urls))
        media.userAgent?.let { put(KEY_USER_AGENT, it) }
        media.referrer?.let { put(KEY_REFERRER, it) }
        media.match?.let { put(KEY_MATCH, CastCodec.encode(it)) }
    }

    /** Zahtev za plejer na TV-u, ili null kad u njemu nema nijedne adrese. */
    fun decode(load: MediaLoadRequestData): CastPlayRequest? {
        val info: MediaInfo = load.mediaInfo ?: return null
        val extra = load.customData ?: info.customData
        val urls = buildList {
            val list = extra?.optJSONArray(KEY_URLS)
            if (list != null) {
                for (i in 0 until list.length()) {
                    try {
                        add(list.getString(i))
                    } catch (_: JSONException) {
                        // preskače se neispravna stavka
                    }
                }
            }
            if (isEmpty()) (info.contentUrl ?: info.contentId)?.let { add(it) }
        }.filter { it.startsWith("http://") || it.startsWith("https://") }
        if (urls.isEmpty()) return null
        return CastPlayRequest(
            title = info.metadata?.getString(MediaMetadata.KEY_TITLE).orEmpty(),
            urls = urls,
            userAgent = extra?.optString(KEY_USER_AGENT)?.takeIf { it.isNotBlank() },
            referrer = extra?.optString(KEY_REFERRER)?.takeIf { it.isNotBlank() },
            live = info.streamType == MediaInfo.STREAM_TYPE_LIVE,
            positionMs = load.currentTime.coerceAtLeast(0),
            match = extra?.optString(KEY_MATCH)?.takeIf { it.isNotBlank() }?.let { CastCodec.decode<CastMatch>(it) },
        )
    }
}
