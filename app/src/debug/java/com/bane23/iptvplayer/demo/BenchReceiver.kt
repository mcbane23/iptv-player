package com.bane23.iptvplayer.demo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.paging.PagingSource
import com.bane23.iptvplayer.data.db.AppDatabase
import com.bane23.iptvplayer.data.prefs.SettingsStore
import com.bane23.iptvplayer.data.repo.ChannelRepository
import com.bane23.iptvplayer.data.repo.VodKind
import com.bane23.iptvplayer.data.repo.VodRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Samo debug build: meri koliko traju tipični upiti nad aktivnom listom (kanali, filmovi, serije) i koliko
 * Java memorije posle njih ostaje zauzeto, da se vidi šta raste sa veličinom liste. Rezultat ide u logcat
 * (oznaka GlowboxBench). Poziva se samo preko adb-a (dozvola DUMP):
 *
 * adb shell am broadcast -n com.bane23.iptvplayer.dev/com.bane23.iptvplayer.demo.BenchReceiver
 */
@AndroidEntryPoint
class BenchReceiver : BroadcastReceiver() {

    @Inject lateinit var database: AppDatabase

    @Inject lateinit var channels: ChannelRepository

    @Inject lateinit var vod: VodRepository

    @Inject lateinit var settings: SettingsStore

    override fun onReceive(context: Context, intent: Intent) {
        val query = intent.getStringExtra("query") ?: "arena"
        // Bez goAsync: merenje traje duže od roka za prijemnik, a aplikacija je na ekranu, pa proces ostaje.
        scope.launch {
            try {
                run(query)
            } catch (e: Throwable) {
                Log.e(TAG, "BENCH FAILED", e)
            } finally {
                Log.i(TAG, "BENCH DONE")
            }
        }
    }

    private suspend fun run(query: String) {
        val playlistId = settings.activePlaylistId.first()
        if (playlistId == null) {
            Log.w(TAG, "BENCH nema aktivne liste")
            return
        }
        val dao = database.channelDao()
        val now = System.currentTimeMillis()
        heap("start")
        step("kanali: prva stranica Svi kanali (sa brojanjem)") {
            val source = dao.pagingSource(playlistId, null, now)
            source.load(PagingSource.LoadParams.Refresh(null, PAGE, true))
        }
        step("kanali: stranica duboko u Svi kanali (sa brojanjem)") {
            val source = dao.pagingSource(playlistId, null, now)
            source.load(PagingSource.LoadParams.Refresh(DEEP_KEY, PAGE, true))
        }
        step("kanali: kategorije sa brojem kanala") { database.categoryDao().observeLiveWithCount(playlistId).first() }
        step("kanali: pretraga '$query' (top 20)") { channels.searchTop(playlistId, query, 20) }
        step("kanali: pretraga '${query}x' bez tačnog pogotka (top 20)") { channels.searchTop(playlistId, query + "x", 20) }
        heap("posle kanala")
        for (kind in listOf(VodKind.MOVIES, VodKind.SERIES)) {
            val categories = step("$kind: kategorije") { vod.categories(kind) }
            categories.firstOrNull { it.id.all(Char::isDigit) }?.let { category ->
                step("$kind: prva kategorija (${category.name})") { vod.items(kind, category.id) }
            }
            step("$kind: Nedavno dodato 20") { vod.recentlyAdded(kind, 20) }
            val sample = step("$kind: ceo spisak") { vod.allItems(kind) }.let { all ->
                Log.i(TAG, "BENCH $kind broj ${all.size}")
                all.take(PAGE)
            }
            step("$kind: jedna kartica po naslovu (60)") { vod.oneCardPerTitle(kind, sample) }
            step("$kind: pretraga '$query'") { vod.search(kind, query, 40, emptySet()) }
            step("$kind: pretraga '${query}x' (uz grešku)") { vod.search(kind, query + "x", 40, emptySet()) }
            heap("posle $kind")
        }
        vod.releaseMemory()
        heap("posle releaseMemory")
    }

    private suspend fun <T> step(name: String, block: suspend () -> T): T {
        val start = SystemClock.elapsedRealtime()
        val result = block()
        Log.i(TAG, "BENCH ${SystemClock.elapsedRealtime() - start} ms  $name")
        return result
    }

    private fun heap(name: String) {
        val runtime = Runtime.getRuntime()
        runtime.gc()
        System.runFinalization()
        runtime.gc()
        val used = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
        Log.i(TAG, "BENCH HEAP $used MB  $name (max ${runtime.maxMemory() / (1024 * 1024)} MB)")
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        const val TAG = "GlowboxBench"
        const val PAGE = 60
        const val DEEP_KEY = 150_000
    }
}
