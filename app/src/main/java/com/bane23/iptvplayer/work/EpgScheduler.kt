package com.bane23.iptvplayer.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.bane23.iptvplayer.ui.common.DeviceType
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Zakazuje učitavanje TV vodiča i dnevno osvežavanje lista u pozadini (WorkManager). */
@Singleton
class EpgScheduler @Inject constructor(@ApplicationContext private val context: Context) {

    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /**
     * Mreža za preuzimanja koja niko nije tražio: na telefonu samo Wi-Fi (ili druga mreža bez naplate po
     * potrošnji), da vodič i liste ne troše mobilne podatke i bateriju dok se aplikacija ne koristi
     * (Bane, 22. 12.). TV je uvek na kućnoj mreži, pa tamo ostaje svaka veza.
     */
    private val backgroundNetwork: NetworkType
        get() = if (DeviceType.isTv(context)) NetworkType.CONNECTED else NetworkType.UNMETERED

    /**
     * Redovno osvežavanje vodiča svih lista i brisanje starih emisija. Vodič je veliki fajl, pa se
     * u pozadini ne preuzima dok je baterija pri kraju; ručno osvežavanje radi uvek.
     */
    fun schedulePeriodic() {
        // Telefon ne osvežava u pozadini, nego pri otvaranju aplikacije ([StartupRefresh]).
        if (!DeviceType.isTv(context)) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(backgroundNetwork)
            .setRequiresBatteryNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<EpgRefreshWorker>(REFRESH_HOURS, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        // UPDATE menja uslove već zakazanog posla, a ne pomera vreme sledećeg pokretanja.
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC_WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /**
     * Dnevno osvežavanje lista. Posao se zakazuje uvek, a sam proverava da li je osvežavanje
     * uključeno u podešavanjima; kao i vodič, ne radi dok je baterija pri kraju.
     */
    fun schedulePlaylistRefresh() {
        if (!DeviceType.isTv(context)) {
            WorkManager.getInstance(context).cancelUniqueWork(PLAYLIST_WORK)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(backgroundNetwork)
            .setRequiresBatteryNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<PlaylistRefreshWorker>(PLAYLIST_REFRESH_HOURS, TimeUnit.HOURS)
            .setConstraints(constraints)
            // Ne odmah pri prvom zakazivanju, da se ne poklopi sa pokretanjem aplikacije.
            .setInitialDelay(PLAYLIST_FIRST_DELAY_HOURS, TimeUnit.HOURS)
            .build()
        // UPDATE: već zakazan posao dobija nove uslove (samo Wi-Fi), a vreme sledećeg pokretanja ostaje.
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PLAYLIST_WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /**
     * Učitava vodič jedne liste što pre (posle dodavanja ili osvežavanja liste, ili na zahtev). Posle
     * osvežavanja liste u pozadini ([background]) čeka istu mrežu kao i ono.
     */
    fun refreshNow(playlistId: Long, background: Boolean = false) {
        val constraints = if (background) {
            Constraints.Builder().setRequiredNetworkType(backgroundNetwork).setRequiresBatteryNotLow(true).build()
        } else {
            network
        }
        val request = OneTimeWorkRequestBuilder<EpgRefreshWorker>()
            .setConstraints(constraints)
            .setInputData(
                workDataOf(EpgRefreshWorker.KEY_PLAYLIST_ID to playlistId, EpgRefreshWorker.KEY_BACKGROUND to background),
            )
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork("$ONE_TIME_WORK$playlistId", ExistingWorkPolicy.REPLACE, request)
    }

    private companion object {
        const val REFRESH_HOURS = 12L
        const val PERIODIC_WORK = "epg-refresh"
        const val PLAYLIST_REFRESH_HOURS = 24L
        const val PLAYLIST_FIRST_DELAY_HOURS = 1L
        const val PLAYLIST_WORK = "playlist-refresh"
        const val ONE_TIME_WORK = "epg-refresh-"
    }
}
