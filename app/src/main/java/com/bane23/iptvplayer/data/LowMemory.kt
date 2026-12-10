package com.bane23.iptvplayer.data

/**
 * Uređaj sa malo Java memorije za aplikaciju (npr. projektor sa 192 MB). Na takvom uređaju aplikacija
 * ne drži u memoriji ništa veliko što može ponovo da pročita, naročito dok se gleda.
 */
object LowMemory {
    private const val SMALL_HEAP_BYTES = 256L * 1024 * 1024

    val small: Boolean = Runtime.getRuntime().maxMemory() <= SMALL_HEAP_BYTES
}
