package com.bane23.iptvplayer.data.repo

import android.util.Log
import androidx.room.withTransaction
import com.bane23.iptvplayer.data.db.AppDatabase
import com.bane23.iptvplayer.data.text.SearchText
import com.bane23.iptvplayer.work.StartupQuiet
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Popunjava kolonu `channels.searchName` (sređen naziv za pretragu) za kanale upisane pre nje. Novi
 * kanali je dobijaju pri upisu, pa ovo radi samo jednom posle ažuriranja aplikacije. Dok nije gotovo,
 * pretraga uz promašeno slovo koristi stari, sporiji put ([ready] je false).
 *
 * Upisuje se po 5.000 kanala u transakciji: jedna velika transakcija bi za to vreme zadržala sve ostale
 * upite (ekrani bi stajali na učitavanju), a mnogo malih bi stalno ponovo učitavalo otvorene spiskove.
 */
@Singleton
class ChannelSearchBackfill @Inject constructor(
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
                val dao = db.channelDao()
                if (dao.withoutSearchName(0, 1).isEmpty()) {
                    ready = true
                    return@launch
                }
                // Posle ažuriranja ne otima procesor dok se prvi ekran crta, ni dok se gleda.
                while (!StartupQuiet.await()) Unit
                var filled = 0
                var after = 0L
                while (true) {
                    val rows = dao.withoutSearchName(after, CHUNK)
                    if (rows.isEmpty()) break
                    val values = rows.map { it.id to SearchText.searchColumn(it.name) }
                    // Kratke transakcije: dok traje upis, ostali upiti čekaju.
                    db.withTransaction { for ((id, name) in values) dao.setSearchName(id, name) }
                    filled += rows.size
                    after = rows.last().id
                }
                Log.i(TAG, "searchName popunjen za $filled kanala")
                ready = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Pretraga i dalje radi starim putem; pokušava se ponovo pri sledećem pokretanju.
                Log.w(TAG, "searchName nije popunjen", e)
            }
        }
    }

    private companion object {
        const val TAG = "ChannelSearch"
        const val CHUNK = 5_000
    }
}
