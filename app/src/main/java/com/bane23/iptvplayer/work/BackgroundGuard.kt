package com.bane23.iptvplayer.work

import android.content.Context
import android.net.ConnectivityManager
import com.bane23.iptvplayer.ui.common.DeviceType

/**
 * Zaštita poslova u pozadini (vodič, liste) od uzaludnog trošenja (Bane, 24. 12. 2026). Dnevnik pozadine je
 * pokazao da sistem prekida posao posle par sekundi i odmah ga pokreće ponovo, a svaki put se ceo vodič
 * preuzima iznova: za 80 s je otišlo oko 400 MB preko mobilne mreže.
 *
 * - Na telefonu se posao koji niko nije tražio ne radi na mobilnoj mreži, ni kad je zakazan pre nego što
 *   je uveden uslov Wi-Fi mreže.
 * - Ponovljen pokušaj (posle prekida) ne preuzima istu listu ili njen vodič ako je to već pokušano
 *   pre manje od [RETRY_PAUSE_MS]; tada se čeka sledeće redovno osvežavanje.
 */
internal object BackgroundGuard {
    private const val PREFS = "background_attempts"
    const val RETRY_PAUSE_MS = 30 * 60_000L

    /** Da li sme da se preuzima u pozadini: TV uvek, telefon samo na mreži koja se ne naplaćuje po potrošnji. */
    fun networkAllowed(context: Context): Boolean {
        if (DeviceType.isTv(context)) return true
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return true
        return !connectivity.isActiveNetworkMetered
    }

    /** Da li je [key] pokušan pre manje od [RETRY_PAUSE_MS]. */
    fun triedRecently(context: Context, key: String): Boolean {
        val at = prefs(context).getLong(key, 0L)
        val now = System.currentTimeMillis()
        return at in (now - RETRY_PAUSE_MS + 1)..now
    }

    /** Beleži da pokušaj za [key] počinje sada. */
    fun markTried(context: Context, key: String) {
        prefs(context).edit().putLong(key, System.currentTimeMillis()).apply()
    }

    fun epgKey(playlistId: Long) = "epg-$playlistId"

    fun playlistKey(playlistId: Long) = "playlist-$playlistId"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
