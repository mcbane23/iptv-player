package com.bane23.iptvplayer.cast

import com.google.android.gms.cast.CastMediaControlIntent

/**
 * ID Glowbox prijemnika iz Google Cast konzole (nije tajna). Uz njega Chromecast na TV-u koji ima
 * Glowbox sam otvara aplikaciju (Cast Connect); na običnom Chromecast-u se otvara Google-ov plejer.
 * Dok je prazan, koristi se Google-ov podrazumevani prijemnik, kao ranije.
 */
object CastAppId {
    const val GLOWBOX = ""

    val receiver: String
        get() = GLOWBOX.ifBlank { CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID }
}
