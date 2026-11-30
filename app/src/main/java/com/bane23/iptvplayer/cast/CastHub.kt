package com.bane23.iptvplayer.cast

import android.content.Context
import com.bane23.iptvplayer.data.repo.VodRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Način slanja na TV. */
enum class CastKind { CHROMECAST, TV_APP }

/**
 * Jedno mesto za oba načina slanja na TV: Chromecast i ova aplikacija na TV-u. Daljinski radi sa
 * onim načinom kojim je veza uspostavljena.
 */
@Singleton
class CastHub @Inject constructor(
    @ApplicationContext private val context: Context,
    val chromecast: CastSender,
    val tvApp: LanCastSender,
    private val matcher: CastMatcher,
    private val vod: VodRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _kind = MutableStateFlow(CastKind.CHROMECAST)
    val kind: StateFlow<CastKind> = _kind.asStateFlow()

    /** Stanje načina koji se trenutno koristi. */
    val state: StateFlow<CastState> = combine(_kind, chromecast.state, tvApp.state) { kind, cast, lan ->
        if (kind == CastKind.TV_APP) lan else cast
    }.stateIn(scope, SharingStarted.Eagerly, CastState())

    private val onTvApp get() = _kind.value == CastKind.TV_APP

    /** Veza sa TV-om postoji (sa sadržajem ili bez njega). */
    val connected: Boolean get() = state.value.deviceName != null

    private var idleJob: Job? = null

    /** Naše obaveštenje se prikazuje: veza sa TV aplikacijom i na njoj sadržaj. */
    val showNotification: StateFlow<Boolean> = combine(_kind, tvApp.state) { kind, lan ->
        kind == CastKind.TV_APP && lan.deviceName != null && lan.media != null
    }.stateIn(scope, SharingStarted.Eagerly, false)
    private var lastSavedAt = 0L

    init {
        // Dok je na TV aplikaciji sadržaj (pušta ili pauza), telefon pokazuje obaveštenje; servis se sam gasi
        // posle. Za Chromecast Android sam prikazuje svoje obaveštenje, pa naše ne bi bilo duplo.
        scope.launch {
            showNotification.distinctUntilChanged().collect { casting ->
                if (casting) CastNotificationService.start(context)
            }
        }
        // Dokle se stiglo u filmu ili epizodi pamti se i kad daljinski na telefonu nije otvoren.
        scope.launch {
            state.collect { current ->
                if (current.playing && System.currentTimeMillis() - lastSavedAt >= SAVE_EVERY_MS) saveProgress(current)
            }
        }
        // Veza bez sadržaja se sama prekida posle [IDLE_DISCONNECT_MS], da TV ne ostane upaljen ni za šta.
        scope.launch {
            state.map { it.deviceName != null && it.media == null && !it.busy }.distinctUntilChanged().collect { idle ->
                idleJob?.cancel()
                idleJob = if (idle) {
                    scope.launch {
                        delay(IDLE_DISCONNECT_MS)
                        stop()
                    }
                } else {
                    null
                }
            }
        }
    }

    /** Povezuje se sa Chromecast-om; bez [media] samo pravi vezu, pa se sadržaj bira posle. */
    fun connectChromecast(routeId: String, media: CastMedia?) {
        tvApp.cancelPairing()
        _kind.value = CastKind.CHROMECAST
        if (media == null) chromecast.connect(routeId, null) else withMatch(media) { chromecast.connect(routeId, it) }
    }

    fun connectTvApp(device: LanDevice, media: CastMedia?) {
        _kind.value = CastKind.TV_APP
        if (media == null) tvApp.connect(device, null) else withMatch(media) { tvApp.connect(device, it) }
    }

    fun play(media: CastMedia) = withMatch(media) { if (onTvApp) tvApp.play(it) else chromecast.play(it) }

    /** Dodaje podatke po kojima TV otvara isti kanal ili film iz svoje liste, pa šalje. */
    private fun withMatch(media: CastMedia, send: (CastMedia) -> Unit) {
        scope.launch { send(matcher.withMatch(media)) }
    }

    fun togglePlayPause() = if (onTvApp) tvApp.togglePlayPause() else chromecast.togglePlayPause()

    fun seekTo(positionMs: Long) = if (onTvApp) tvApp.seekTo(positionMs) else chromecast.seekTo(positionMs)

    fun seekBy(deltaMs: Long) = if (onTvApp) tvApp.seekBy(deltaMs) else chromecast.seekBy(deltaMs)

    fun changeVolume(up: Boolean) =
        if (onTvApp) tvApp.changeVolume(up) else chromecast.changeVolume(if (up) VOLUME_STEP else -VOLUME_STEP)

    fun stop() {
        saveProgress(state.value, stopped = true)
        if (onTvApp) tvApp.stop() else chromecast.stop()
    }

    /** [stopped]: slanje je prekinuto, pa pozicija ide i na Trakt. */
    private fun saveProgress(current: CastState, stopped: Boolean = false) {
        val item = current.media?.vod ?: return
        if (current.durationMs <= 0 || current.positionMs <= 0) return
        lastSavedAt = System.currentTimeMillis()
        vod.saveProgress(
            itemId = item.id,
            seriesId = item.seriesId,
            positionMs = current.positionMs,
            durationMs = current.durationMs,
            title = item.title,
            poster = item.poster,
            extension = item.extension,
            stopped = stopped,
        )
    }

    private companion object {
        const val VOLUME_STEP = 0.05
        const val IDLE_DISCONNECT_MS = 10 * 60_000L
        const val SAVE_EVERY_MS = 10_000L
    }
}
