package com.bane23.iptvplayer.player

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Jedan plejer (jedna veza sa provajderom) za mali pregled kanala i pravi plejer kanala uživo (Bane, 18. 12.):
 * kad se kanal iz pregleda otvori preko celog ekrana, ili se iz plejera vrati u spisak, strim se ne otvara
 * iznova. Ekran koji odlazi ostavlja plejer ovde ([park]), a sledeći ga uzima ([take]). Plejer koji niko ne
 * uzme posle kratkog vremena se oslobađa, da ne drži jedinu vezu naloga.
 *
 * Plejeri odavde imaju sopstveni opseg korutina, jer prežive model ekrana koji ih je napravio.
 * Sve se zove sa glavne niti.
 */
@Singleton
class LiveEngineHandoff @Inject constructor(@ApplicationContext private val context: Context) {

    private val scopes = HashMap<PlayerEngine, CoroutineScope>()
    private val parked = MutableStateFlow<PlayerEngine?>(null)
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var expiry: Job? = null

    private val _released = MutableSharedFlow<PlayerEngine>(extraBufferCapacity = 4)

    /** Plejer je oslobođen; pregled koji ga je predao pravom plejeru više ne sme da ga prikazuje. */
    val released: SharedFlow<PlayerEngine> = _released

    /** Plejer koji drži pravi plejer kanala; pregled na njega čeka kratko pri povratku u spisak. */
    private var full: PlayerEngine? = null

    /** Novi plejer za pregled ([preview]) ili pravi plejer. */
    fun create(settings: PlayerSettings, preview: Boolean): PlayerEngine {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val engine = PlayerEngine(context, scope, settings, smallBuffer = false, autoTunnel = !preview)
        engine.preview = preview
        scopes[engine] = scope
        return engine
    }

    /** Pravi plejer kanala uzima plejer koji je ostavio pregled, ili pravi nov. */
    fun takeForPlayer(settings: PlayerSettings): PlayerEngine {
        val engine = take()?.also { log("pravi plejer preuzeo strim") } ?: create(settings, preview = false).also { log("pravi plejer: nov strim") }
        engine.preview = false
        engine.autoTunnel = true
        engine.player.volume = 1f
        full = engine
        return engine
    }

    /**
     * Pregled uzima plejer koji je ostavio pravi plejer; ako se pravi plejer još zatvara, kratko čeka na njega.
     * Null kad plejera nema: pregled tada pravi nov.
     */
    suspend fun takeForPreview(): PlayerEngine? {
        val engine = take() ?: if (full != null) {
            withTimeoutOrNull(WAIT_FOR_PLAYER_MS) { parked.first { it != null } }
            take()
        } else {
            null
        }
        log(if (engine != null) "pregled preuzeo strim" else "pregled: nema strima za preuzimanje")
        engine?.let {
            it.player.volume = 0f
            it.preview = true
            it.autoTunnel = false
        }
        return engine
    }

    private fun take(): PlayerEngine? {
        val engine = parked.value ?: return null
        parked.value = null
        expiry?.cancel()
        return engine
    }

    /** Ekran odlazi, a strim [engine] treba da nastavi sledeći ekran; ako ga niko ne uzme brzo, oslobađa se. */
    fun park(engine: PlayerEngine) {
        log("ostavljen plejer")
        if (full === engine) full = null
        // Zvuk staje odmah; pravi plejer ga vraća kad preuzme.
        engine.player.volume = 0f
        parked.value?.takeIf { it !== engine }?.let(::release)
        parked.value = engine
        expiry?.cancel()
        expiry = mainScope.launch {
            delay(PARK_MS)
            if (parked.value === engine) {
                log("ostavljen plejer niko nije preuzeo, oslobađa se")
                parked.value = null
                release(engine)
            }
        }
    }

    /** Oslobađa plejer i njegovu vezu. */
    fun release(engine: PlayerEngine) {
        if (full === engine) full = null
        if (parked.value === engine) {
            parked.value = null
            expiry?.cancel()
        }
        engine.release()
        scopes.remove(engine)?.cancel()
        _released.tryEmit(engine)
    }

    /** Za test verziju: tok predaje strima se vidi u dnevniku (adb logcat -s LiveHandoff i dnevnik pozadine). */
    private fun log(text: String) {
        android.util.Log.d(TAG, text)
        com.bane23.iptvplayer.data.diag.BackgroundLog.add(context, "PREDAJA $text")
    }

    private companion object {
        const val TAG = "LiveHandoff"

        /** Koliko ostavljen plejer čeka da ga sledeći ekran preuzme. */
        const val PARK_MS = 5_000L

        /** Koliko pregled čeka da se pravi plejer zatvori i ostavi strim. */
        // Na sporom projektoru se pravi plejer zatvara i duže od sekunde (Bane, 29. 12.).
        const val WAIT_FOR_PLAYER_MS = 4_000L
    }
}
