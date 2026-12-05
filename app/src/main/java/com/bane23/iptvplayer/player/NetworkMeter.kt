package com.bane23.iptvplayer.player

/**
 * Meri brzinu mreže i protok strima iz preuzetih bajtova, za „Informacije o strimu”.
 * Brzina mreže se računa samo dok plejer skida, jer pun bafer nije spora mreža. Protok strima je
 * odnos preuzetih bajtova i snimka koji je za to vreme stigao u bafer.
 */
class NetworkMeter {
    private var network = 0.0
    private var streamBytes = 0.0
    private var streamMediaMs = 0.0

    /** Brzina preuzimanja u kbit/s, zaokružena na 100; 0 dok se ne izmeri. */
    val networkKbps: Int get() = roundKbps(network)

    /** Protok strima u kbit/s, zaokružen na 100; 0 dok se ne skupi dovoljno snimka. */
    val streamKbps: Int
        get() = if (streamMediaMs < MIN_STREAM_MEDIA_MS) 0 else roundKbps(streamBytes * 8 / streamMediaMs)

    /**
     * Jedno merenje: [bytes] preuzeto za [elapsedMs], dok je u bafer stiglo [mediaMs] snimka.
     * [loading] je true kad je plejer sve vreme skidao.
     */
    fun sample(bytes: Long, elapsedMs: Long, mediaMs: Long, loading: Boolean) {
        if (bytes < 0 || elapsedMs <= 0) return
        if (loading) {
            val rate = bytes * 8.0 / elapsedMs
            network = if (network == 0.0) rate else network + NETWORK_WEIGHT * (rate - network)
        }
        // Skok unazad ili daleko napred pomera kraj bafera bez preuzimanja; takvo merenje se preskače.
        if (bytes > 0 && mediaMs in 1..MAX_MEDIA_STEP_MS) {
            streamBytes = streamBytes * STREAM_DECAY + bytes
            streamMediaMs = streamMediaMs * STREAM_DECAY + mediaMs
        }
    }

    fun reset() {
        network = 0.0
        streamBytes = 0.0
        streamMediaMs = 0.0
    }

    private fun roundKbps(kbps: Double): Int = ((kbps + 50) / 100).toInt() * 100

    private companion object {
        const val NETWORK_WEIGHT = 0.3
        const val STREAM_DECAY = 0.98
        const val MIN_STREAM_MEDIA_MS = 3_000.0
        const val MAX_MEDIA_STEP_MS = 30_000L
    }
}
