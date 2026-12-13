package com.bane23.iptvplayer.data.repo

import android.util.Log
import com.bane23.iptvplayer.data.db.AppDatabase
import com.bane23.iptvplayer.work.StartupQuiet
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Indeks reči za pretragu filmova i serija (tabela `vod_search`, vidi VodSearchFtsEntity). Nove stavke u njega
 * upisuju okidači u bazi; ovo jednom posle ažuriranja upiše stavke koje su bile u bazi pre indeksa. Dok nije
 * gotovo, pretraga ide starim, sporijim putem ([ready] je false).
 */
@Singleton
class VodSearchIndex @Inject constructor(
    private val db: AppDatabase,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var started = false

    @Volatile
    var ready = false
        private set

    fun start() {
        if (started) return
        started = true
        scope.launch {
            try {
                if (complete()) {
                    ready = true
                    return@launch
                }
                // Posle ažuriranja ne otima procesor dok se prvi ekran crta, ni dok se gleda.
                while (!StartupQuiet.await()) Unit
                val started = System.currentTimeMillis()
                // Jedna naredba: ceo indeks iz tabele `vod_items` (samo sređeni nazivi, bez ostalih kolona).
                db.openHelper.writableDatabase.execSQL("INSERT INTO `vod_search`(`vod_search`) VALUES('rebuild')")
                Log.i(TAG, "indeks reči napravljen za ${System.currentTimeMillis() - started} ms")
                ready = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Pretraga i dalje radi starim putem; pokušava se ponovo pri sledećem pokretanju.
                Log.w(TAG, "indeks reči nije napravljen", e)
            }
        }
    }

    /** Indeks ima bar onoliko stavki koliko tabela (FTS4 vodi broj reči svake stavke u `vod_search_docsize`). */
    private fun complete(): Boolean {
        val database = db.openHelper.readableDatabase
        fun count(table: String): Long = database.query("SELECT COUNT(*) FROM `$table`").use { c ->
            if (c.moveToFirst()) c.getLong(0) else 0L
        }
        return count("vod_search_docsize") >= count("vod_items")
    }

    private companion object {
        const val TAG = "VodSearch"
    }
}
