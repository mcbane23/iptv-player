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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Indeks reči za pretragu filmova i serija (tabela `vod_search`, vidi VodSearchFtsEntity). Nove stavke u njega
 * upisuju okidači u bazi; ovo jednom posle ažuriranja upiše stavke koje su bile u bazi pre indeksa. Dok nije
 * gotovo, pretraga ide starim, sporijim putem ([ready] je false).
 */
@Singleton
class VodSearchIndex @Inject constructor(
    private val db: AppDatabase,
    private val catalog: VodCatalogStore,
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
                // U kratkim delovima sa predahom, ne jednom naredbom: ceo indeks odjednom drži bazu zauzetom
                // sekundama, a za to vreme čekaju svi ostali upisi i ekrani koji tek počinju da čitaju.
                // Upis spiska filmova ne sme da teče uporedo (okidači bi upisali iste stavke dvaput).
                catalog.exclusive { rebuildInParts() }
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

    private suspend fun rebuildInParts() {
        val database = db.openHelper.writableDatabase
        database.execSQL("INSERT INTO `vod_search`(`vod_search`) VALUES('delete-all')")
        var after = 0L
        while (true) {
            // Poslednji rowid sledećeg dela; null kad do kraja tabele ima manje od PART stavki.
            val upTo = database.query(
                "SELECT rowid FROM `vod_items` WHERE rowid > ? ORDER BY rowid LIMIT 1 OFFSET ${PART - 1}",
                arrayOf<Any>(after),
            ).use { c -> if (c.moveToFirst()) c.getLong(0) else null }
            database.execSQL(
                "INSERT INTO `vod_search`(`docid`, `searchName`) SELECT rowid, `searchName` FROM `vod_items` " +
                    "WHERE rowid > ? AND rowid <= ?",
                arrayOf<Any>(after, upTo ?: Long.MAX_VALUE),
            )
            if (upTo == null) return
            after = upTo
            delay(PAUSE_MS)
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
        const val PART = 2_000
        const val PAUSE_MS = 15L
    }
}
