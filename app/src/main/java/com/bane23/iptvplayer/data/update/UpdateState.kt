package com.bane23.iptvplayer.data.update

/** Stanje ažuriranja aplikacije, za dijalog i za red u podešavanjima. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    /** Provera je pokrenuta ručno i nema novije verzije. */
    data object UpToDate : UpdateState
    data class Available(val manifest: UpdateManifest) : UpdateState
    /** [progress] je od 0 do 1, ili null kad veličina nije poznata. */
    data class Downloading(val manifest: UpdateManifest, val progress: Float?) : UpdateState
    /** APK je preuzet, ali korisnik mora da dozvoli instaliranje iz ove aplikacije. */
    data class NeedsPermission(val manifest: UpdateManifest) : UpdateState
    /** Sistem prikazuje potvrdu instalacije (ili instalira sam). */
    data class Installing(val manifest: UpdateManifest) : UpdateState
    data class Failed(val reason: UpdateError) : UpdateState
}

enum class UpdateError { NETWORK, BAD_FILE, INSTALL }
