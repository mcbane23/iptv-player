package com.bane23.iptvplayer.work

import android.os.Process
import android.os.SystemClock
import com.bane23.iptvplayer.player.PlaybackActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Redovni poslovi u pozadini (vodič, osvežavanje lista) ne smeju da se poklope sa pokretanjem aplikacije:
 * na slabom TV-u su se pokretali odmah pri startu (npr. posle gašenja uređaja ili ažuriranja) i
 * otimali procesor i memoriju dok se Početna tek crta. Zato čekaju dok proces ne radi bar [QUIET_MS].
 *
 * Isto važi za gledanje: dok se gleda film, epizoda ili kanal, ovi poslovi čekaju. Na projektoru
 * (192 MB memorije) je osvežavanje vodiča za vreme serije punilo memoriju, pa je sistem na svake
 * 4 s po 3 s čistio memoriju, a zvuk i slika su za to vreme stajali (Bane, 10. 12. 2026).
 */
internal object StartupQuiet {
    private const val QUIET_MS = 90_000L

    /** Najduže čekanje da se gledanje završi; posle toga posao se odlaže za kasnije. */
    private const val WATCH_WAIT_MS = 8 * 60_000L

    /**
     * Čeka da prođe pokretanje i da se ništa ne gleda. Vraća false kad se i posle [WATCH_WAIT_MS] i dalje
     * gleda: posao tada treba ponoviti kasnije (WorkManager ga sam pokreće ponovo).
     */
    suspend fun await(): Boolean {
        val running = SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()
        if (running in 0 until QUIET_MS) delay(QUIET_MS - running)
        return withTimeoutOrNull(WATCH_WAIT_MS) { PlaybackActivity.watching.first { !it } } != null
    }
}
