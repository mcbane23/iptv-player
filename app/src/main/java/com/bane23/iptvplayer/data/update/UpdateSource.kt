package com.bane23.iptvplayer.data.update

/**
 * Gde test verzija (Glowbox Dev) traži nove buildove: javni repo samo sa APK-ovima, izdanje [TAG].
 * U repou svaka aplikacija ima svoja izdanja po imenu taga, pa tu mogu stajati i druge aplikacije.
 * Isti repo i tag koristi `.github/workflows/build.yml`. Tag se ne pomera, CI menja fajlove u njemu.
 * Verzija sa Google Play-a ovo ne koristi: nju ažurira Play.
 *
 * Do decembra 2026 test buildovi su imali isti paket kao zvanična izdanja i kanal „iptv-player-dev”.
 * Glowbox Dev je posebna aplikacija, pa ima nov tag: stari buildovi i dalje čitaju stari opis i ne
 * dobijaju APK drugog paketa, koji ne bi mogli da instaliraju.
 */
object UpdateSource {
    const val REPO = "mcbane23/apps"

    const val TAG = "glowbox-dev"

    const val MANIFEST_FILE = "glowbox-dev.json"

    private const val BASE = "https://github.com/$REPO/releases/download/$TAG/"

    fun manifestUrl(): String = BASE + MANIFEST_FILE

    fun apkUrl(manifest: UpdateManifest): String = BASE + manifest.apk
}
