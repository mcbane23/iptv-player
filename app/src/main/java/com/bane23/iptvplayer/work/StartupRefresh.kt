package com.bane23.iptvplayer.work

import android.content.Context
import com.bane23.iptvplayer.data.diag.BackgroundLog
import com.bane23.iptvplayer.data.prefs.SettingsStore
import com.bane23.iptvplayer.data.repo.EpgRepository
import com.bane23.iptvplayer.data.repo.PlaylistRepository
import com.bane23.iptvplayer.player.PlaybackActivity
import com.bane23.iptvplayer.ui.common.DeviceType
import dagger.hilt.android.qualifiers.ApplicationContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Telefon: vodič i liste se osvežavaju samo kad se aplikacija otvori, nikad u pozadini (Bane, 24. 12. 2026:
 * ako je ne otvori dva-tri dana, sve skinuto u međuvremenu je uzalud, a trošilo je bateriju i mobilne podatke).
 * Pri otvaranju se zastarele liste i vodiči skidaju jednom, redom, dok aplikacija normalno radi; na mobilnoj
 * mreži se prvo pita, najviše jednom dnevno. TV i dalje osvežava u pozadini ([EpgScheduler]).
 */
@Singleton
class StartupRefresh @Inject constructor(
    @ApplicationContext private val context: Context,
    private val playlists: PlaylistRepository,
    private val epg: EpgRepository,
    private val settings: SettingsStore,
) {
    sealed interface State {
        data object Idle : State

        /** Ima zastarelog, a telefon je na mobilnoj mreži: čeka se odgovor. */
        data object AskMobile : State

        /** Skida se [step]. od [total]: vodič ([guide]) ili sadržaj liste [name]. */
        data class Running(val step: Int, val total: Int, val guide: Boolean, val name: String) : State
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private var job: Job? = null

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    init {
        // Prelazak na drugu listu: ona se osvežava odmah, kao pri otvaranju aplikacije.
        if (!DeviceType.isTv(context)) {
            scope.launch { settings.activePlaylistId.drop(1).distinctUntilChanged().collect { onAppVisible() } }
        }
    }

    /** Aplikacija je došla na ekran: ako ima zastarelog, skida se (ili se na mobilnoj mreži pita). */
    fun onAppVisible() {
        if (DeviceType.isTv(context)) return
        if (job?.isActive == true || _state.value != State.Idle) return
        job = scope.launch {
            // Ono što je redovno osvežavanje radilo usput: stare emisije se brišu i bez skidanja.
            runCatching { epg.pruneOld() }
            val work = staleWork()
            if (work.isEmpty()) return@launch
            if (!BackgroundGuard.networkAllowed(context)) {
                if (prefs.getString(KEY_DECLINED_ON, null) == today()) return@launch
                _state.value = State.AskMobile
                return@launch
            }
            run(work)
        }
    }

    /** Odgovor na pitanje za mobilnu mrežu. „Ne sad” važi do sutra. */
    fun answerMobile(refresh: Boolean) {
        if (_state.value != State.AskMobile) return
        _state.value = State.Idle
        if (!refresh) {
            prefs.edit().putString(KEY_DECLINED_ON, today()).apply()
            return
        }
        job = scope.launch { run(staleWork()) }
    }

    /** Današnji dan (lokalno vreme), za „Ne sad” koje važi do sutra. */
    private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private data class Item(val playlistId: Long, val guide: Boolean) {
        val key get() = (if (guide) "tried-guide-" else "tried-list-") + playlistId
    }

    private suspend fun staleWork(): List<Item> {
        // Samo liste koje se koriste (Bane, 25. 12.): ostale se osveže kad se pređe na njih.
        val inUse = playlists.inUse()
        val lists = if (settings.autoRefreshPlaylists.first()) {
            playlists.staleLists(LIST_STALE_MS).filter { it in inUse }
        } else {
            emptyList()
        }
        val guides = epg.staleGuides(GUIDE_STALE_MS).filter { it in inUse }
        // Svaka lista i vodič se sami pokušavaju jednom dnevno (Bane, 25. 12.); posle toga samo ručno osvežavanje.
        val today = today()
        return (lists.map { Item(it, guide = false) } + guides.map { Item(it, guide = true) })
            .filter { prefs.getString(it.key, null) != today }
    }

    private suspend fun run(work: List<Item>) {
        if (work.isEmpty()) return
        BackgroundLog.add(context, "START osvežavanje: ${work.count { !it.guide }} lista, ${work.count { it.guide }} vodiča")
        // Završava se i kad aplikacija ode u pozadinu, jednom (servis sa obaveštenjem, vidi RefreshService).
        val firstName = playlists.getPlaylist(work.first().playlistId)?.name.orEmpty()
        _state.value = State.Running(1, work.size, work.first().guide, firstName)
        RefreshService.start(context)
        try {
            work.forEachIndexed { index, item ->
                // Dok se gleda, skidanje čeka: mnogi nalozi dozvoljavaju jednu vezu, a vodič bi je oteo.
                PlaybackActivity.watching.first { !it }
                prefs.edit().putString(item.key, today()).apply()
                val name = playlists.getPlaylist(item.playlistId)?.name.orEmpty()
                _state.value = State.Running(index + 1, work.size, item.guide, name)
                val startMs = android.os.SystemClock.elapsedRealtime()
                try {
                    if (item.guide) {
                        epg.refresh(item.playlistId)
                    } else {
                        // Vodič ove liste ide posle, u istom krugu, a ne kao poseban posao u pozadini.
                        playlists.refreshPlaylist(item.playlistId, refreshGuide = false)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Stari sadržaj ostaje; greška se vidi pri ručnom osvežavanju.
                }
                val seconds = (android.os.SystemClock.elapsedRealtime() - startMs) / 1000
                BackgroundLog.add(context, "START ${if (item.guide) "vodič" else "lista"} liste ${item.playlistId}: ${seconds}s")
            }
        } finally {
            _state.value = State.Idle
            BackgroundLog.add(context, "START osvežavanje gotovo")
        }
    }

    private companion object {
        const val PREFS = "startup_refresh"
        const val KEY_DECLINED_ON = "mobile_declined_on"

        /** Isto kao dnevno osvežavanje lista: lista osvežena u poslednjih 20 sati (npr. ručno) se preskače. */
        const val LIST_STALE_MS = 20L * 60 * 60 * 1000

        /** Vodič se skida kad je stariji od 12 sati (koliko je bilo redovno osvežavanje u pozadini). */
        const val GUIDE_STALE_MS = 12L * 60 * 60 * 1000
    }
}
