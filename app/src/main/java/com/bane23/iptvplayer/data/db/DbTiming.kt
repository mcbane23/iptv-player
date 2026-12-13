package com.bane23.iptvplayer.data.db

/**
 * Oznaka u logcat-u za trajanje dužih upisa u bazu (osvežavanje liste, spiskovi filmova i serija, indeks
 * reči). Po njoj se na TV-u meri koliko je baza bila zauzeta: `adb logcat -s GlowboxDb`.
 */
object DbTiming {
    const val TAG = "GlowboxDb"
}
