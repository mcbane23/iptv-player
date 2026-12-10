package com.bane23.iptvplayer.work

import android.os.Process
import android.os.SystemClock
import kotlinx.coroutines.delay

/**
 * Redovni poslovi u pozadini (vodič, osvežavanje lista) ne smeju da se poklope sa pokretanjem aplikacije:
 * na slabom TV-u su se pokretali odmah pri startu (npr. posle gašenja uređaja ili ažuriranja) i
 * otimali procesor i memoriju dok se Početna tek crta. Zato čekaju dok proces ne radi bar [QUIET_MS].
 */
internal object StartupQuiet {
    private const val QUIET_MS = 90_000L

    suspend fun await() {
        val running = SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()
        if (running in 0 until QUIET_MS) delay(QUIET_MS - running)
    }
}
