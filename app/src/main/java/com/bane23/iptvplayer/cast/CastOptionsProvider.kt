package com.bane23.iptvplayer.cast

import android.content.Context
import com.google.android.gms.cast.LaunchOptions
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider
import com.google.android.gms.cast.framework.media.CastMediaOptions

/**
 * Podešavanja za Google Cast (klasa je navedena u manifestu). Prijemnik je [CastAppId]; na TV-u sa
 * aplikacijom Chromecast otvara samu aplikaciju (Cast Connect). Obaveštenje i kontrole na
 * zaključanom ekranu su Google-ovi isključeni; aplikacija ima svoje ([CastNotificationService]).
 */
class CastOptionsProvider : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions = CastOptions.Builder()
        .setReceiverApplicationId(CastAppId.receiver)
        .setLaunchOptions(LaunchOptions.Builder().setAndroidReceiverCompatible(true).build())
        .setCastMediaOptions(
            CastMediaOptions.Builder()
                .setNotificationOptions(null)
                .setMediaSessionEnabled(false)
                .build(),
        )
        .build()

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}
