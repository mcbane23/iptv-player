package com.bane23.iptvplayer.cast

import com.google.android.gms.cast.CastMediaControlIntent

/**
 * ID Glowbox prijemnika iz Google Cast konzole (nije tajna). Uz njega Chromecast na TV-u koji ima
 * Glowbox sam otvara aplikaciju (Cast Connect); na običnom Chromecast-u se otvara Google-ov plejer.
 * Kad bi bio prazan, koristio bi se Google-ov podrazumevani prijemnik.
 */
object CastAppId {
    const val GLOWBOX = "F74FFAC6"

    val receiver: String
        get() = GLOWBOX.ifBlank { CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID }
}
