package com.bane23.iptvplayer.player

import androidx.annotation.OptIn
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator

/**
 * Bafer koji se prilagođava sporoj mreži. Dok mreža stiže, ponaša se kao obični bafer sa [normalMaxMs].
 * Kad film, epizoda ili kanal uživo zastanu jer mreža ne stiže da prati snimak ([slowNetwork]), posle
 * zastoja se čeka da se skupi bar [resumeMs] (umesto nekoliko sekundi) i unapred se skida do [SLOW_MAX_MS],
 * najviše [SLOW_MAX_BYTES] u memoriji. Tako umesto čestih kratkih zastoja ide ređi, a duži.
 */
@OptIn(UnstableApi::class)
class SlowNetworkLoadControl private constructor(
    private val delegate: DefaultLoadControl,
    private val normalMaxMs: Int,
    /** Najviše memorije za bafer na sporoj mreži: [SLOW_MAX_BYTES], a manje kad uređaj ima malo memorije. */
    private val slowMaxBytes: Int,
) : LoadControl {
    // Kotlin ne prosleđuje sam podrazumevane (default) metode Java interfejsa, a one bez ove klase
    // bacaju grešku; zato se svaka metoda koju plejer zove prosleđuje izričito.
    override fun onPrepared(playerId: PlayerId) = delegate.onPrepared(playerId)

    override fun onTracksSelected(
        parameters: LoadControl.Parameters,
        trackGroups: TrackGroupArray,
        trackSelections: Array<out ExoTrackSelection?>,
    ) = delegate.onTracksSelected(parameters, trackGroups, trackSelections)

    override fun onStopped(playerId: PlayerId) = delegate.onStopped(playerId)

    override fun onReleased(playerId: PlayerId) = delegate.onReleased(playerId)

    override fun getAllocator(playerId: PlayerId): Allocator = delegate.getAllocator(playerId)

    override fun getBackBufferDurationUs(playerId: PlayerId): Long = delegate.getBackBufferDurationUs(playerId)

    override fun retainBackBufferFromKeyframe(playerId: PlayerId): Boolean = delegate.retainBackBufferFromKeyframe(playerId)

    override fun shouldContinuePreloading(
        playerId: PlayerId,
        timeline: Timeline,
        mediaPeriodId: MediaSource.MediaPeriodId,
        bufferedDurationUs: Long,
    ): Boolean = delegate.shouldContinuePreloading(playerId, timeline, mediaPeriodId, bufferedDurationUs)

    /** Mreža na ovom snimku ne stiže da prati snimak; postavlja plejer. */
    @Volatile
    var slowNetwork = false

    /**
     * Koliko snimka mora da se skupi posle zastoja na sporoj mreži: [SLOW_RESUME_MS] za film i epizodu,
     * [LIVE_SLOW_RESUME_MS] za kanal uživo. Postavlja plejer.
     */
    @Volatile
    var resumeMs = SLOW_RESUME_MS

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
        val bufferedMs = parameters.bufferedDurationUs / 1_000
        if (bufferedMs >= normalMaxMs) {
            if (!slowNetwork) return false
            if (delegate.getAllocator(parameters.playerId).totalBytesAllocated >= slowMaxBytes) return false
        }
        return delegate.shouldContinueLoading(parameters)
    }

    override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean {
        if (!slowNetwork || !parameters.rebuffering) return delegate.shouldStartPlayback(parameters)
        val playoutMs = Util.getPlayoutDurationForMediaDuration(parameters.bufferedDurationUs, parameters.playbackSpeed) / 1_000
        return playoutMs >= resumeMs ||
            delegate.getAllocator(parameters.playerId).totalBytesAllocated >= slowMaxBytes
    }

    companion object {
        /** Koliko snimka mora da se skupi posle zastoja na sporoj mreži pre nego što gledanje nastavi. */
        const val SLOW_RESUME_MS = 20_000

        /**
         * Isto za kanal uživo. Kanal stiže brzinom emitovanja, pa se bafer puni sporo; duže čekanje bi
         * značilo dugu pauzu, a kraće češće zastoje. Uz mrežu od dve trećine protoka kanala ovo je oko
         * 30 s gledanja na svakih 15 s čekanja (pre: 15 s gledanja na 7 s čekanja).
         */
        const val LIVE_SLOW_RESUME_MS = 10_000

        /** Koliko unapred se skida na sporoj mreži. */
        const val SLOW_MAX_MS = 120_000

        /** Najviše memorije za bafer na sporoj mreži (oko 2 minuta snimka od 4 Mbit/s). */
        const val SLOW_MAX_BYTES = 64 * 1024 * 1024

        /**
         * Bafer sa zadatim trajanjima (kao [DefaultLoadControl.Builder.setBufferDurationsMs]); gornja granica
         * se na sporoj mreži sama podiže do [SLOW_MAX_MS]. Bafer nikad ne zauzima više od [maxBytes] memorije.
         */
        fun create(
            minBufferMs: Int,
            maxBufferMs: Int,
            bufferForPlaybackMs: Int,
            bufferForPlaybackAfterRebufferMs: Int,
            maxBytes: Int,
        ): SlowNetworkLoadControl {
            val delegate = DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    minBufferMs,
                    maxOf(maxBufferMs, SLOW_MAX_MS),
                    bufferForPlaybackMs,
                    bufferForPlaybackAfterRebufferMs,
                )
                // Granica memorije važi uvek; trajanja iznad ostaju, samo se kod visokog protoka ranije stane.
                .setTargetBufferBytes(maxBytes)
                .build()
            return SlowNetworkLoadControl(delegate, maxBufferMs, minOf(SLOW_MAX_BYTES, maxBytes))
        }
    }
}
