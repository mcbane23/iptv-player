package com.bane23.iptvplayer

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.crossfade
import android.app.Application
import android.content.Context
import com.bane23.iptvplayer.data.LowMemory
import com.bane23.iptvplayer.data.crash.CrashLog
import com.bane23.iptvplayer.data.download.DownloadRepository
import com.bane23.iptvplayer.data.recording.RecordingRepository
import com.bane23.iptvplayer.data.reminder.ReminderRepository
import com.bane23.iptvplayer.data.watchnext.WatchNextSync
import com.bane23.iptvplayer.ui.common.DeviceType
import com.bane23.iptvplayer.ui.common.FirstRun
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.bane23.iptvplayer.data.trakt.TraktTokenStore
import com.bane23.iptvplayer.ui.common.AppLocale
import com.bane23.iptvplayer.work.EpgScheduler
import com.bane23.iptvplayer.work.TraktScheduler
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.contentcapture.ContentCaptureManager
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import com.bane23.iptvplayer.cast.CastConnect

@HiltAndroidApp
class IptvApplication : Application(), SingletonImageLoader.Factory {

    /** Logoi i posteri se meko pojave kad stignu, umesto da iskoče u punoj jačini. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .crossfade(IMAGE_FADE_MS)
            .components {
                // Test verzija broji preuzete slike za dnevnik pozadine (u izdanju brojač ništa ne radi).
                add(
                    coil3.network.okhttp.OkHttpNetworkFetcherFactory(
                        callFactory = {
                            okhttp3.OkHttpClient.Builder()
                                .addNetworkInterceptor(
                                    com.bane23.iptvplayer.data.diag.NetUsage.interceptor(com.bane23.iptvplayer.data.diag.NetUsage.Kind.IMAGES),
                                )
                                .build()
                        },
                    ),
                )
            }
            .build()


    @Inject
    lateinit var castConnect: dagger.Lazy<CastConnect>

    @Inject
    lateinit var epgScheduler: EpgScheduler

    @Inject
    lateinit var traktScheduler: TraktScheduler

    @Inject
    lateinit var traktTokens: TraktTokenStore

    /** Čim se napravi, vraća budilnike zakazanih snimanja (ne preživljavaju gašenje uređaja). */
    @Inject
    lateinit var recordings: RecordingRepository

    /** Čim se napravi, nastavlja preuzimanja koja su ostala u redu. */
    @Inject
    lateinit var downloads: DownloadRepository

    @Inject
    lateinit var reminders: ReminderRepository

    @Inject
    lateinit var watchNext: WatchNextSync

    @Inject
    lateinit var channelRules: com.bane23.iptvplayer.data.repo.ChannelRulesSync

    @Inject
    lateinit var channelSearch: com.bane23.iptvplayer.data.repo.ChannelSearchBackfill

    @Inject
    lateinit var vodSearch: com.bane23.iptvplayer.data.repo.VodSearchIndex

    /** Jezik izabran u podešavanjima važi i za tekstove van aktivnosti (obaveštenja, kratke poruke). */
    override fun attachBaseContext(base: Context) {
        // Pre svega ostalog, da se zabeleži i pad pri samom pokretanju.
        CrashLog.install(base)
        super.attachBaseContext(AppLocale.wrap(base))
    }

    @OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate() {
        // Pre svega ostalog, dok baza sigurno još nije otvorena: da li aplikacija ima ikakve podatke.
        FirstRun.hadData = getDatabasePath(FirstRun.DATABASE_NAME).exists()
        super.onCreate()
        // Test verzija: dnevnik rada u pozadini (Podešavanja › O aplikaciji).
        com.bane23.iptvplayer.data.diag.BackgroundLog.start(this)
        // Compose inače posle svake promene na ekranu prolazi kroz celo stablo elemenata i šalje ga
        // sistemskoj usluzi „content capture” (kad je uređaj ima). Na TV-u je to bio veliki deo cene
        // svakog koraka kroz spisak kanala, a aplikaciji ne treba (i ne šalje ništa o korisniku).
        ContentCaptureManager.isEnabled = false
        epgScheduler.schedulePeriodic()
        epgScheduler.schedulePlaylistRefresh()
        // Pravila za kanale (SD kad postoji HD, kanali +1, istoimeni) prate podešavanja i osvežavanje lista.
        channelRules.start()
        // Kolona za brzu pretragu kanala, jednom posle ažuriranja.
        channelSearch.start()
        // Indeks reči za pretragu filmova i serija, jednom posle ažuriranja.
        vodSearch.start()
        // Budilnici podsetnika ne preživljavaju gašenje uređaja.
        CoroutineScope(Dispatchers.IO).launch { reminders.restoreAlarms() }
        // Pri svakom pokretanju preuzima se ono što je na Trakt nalogu gledano drugde.
        // Bez prijave posao se odmah završava.
        if (traktTokens.isAvailable) traktScheduler.syncSoon()
        // Red „Nastavite sa gledanjem” na početnom ekranu postoji samo na TV uređajima.
        if (DeviceType.isTv(this)) watchNext.start()
        // TV: telefon preko Chromecast-a može da otvori aplikaciju i kad nije pokrenuta (Cast Connect).
        if (DeviceType.isTv(this)) castConnect.get().init()
    }

    @Inject
    lateinit var vod: dagger.Lazy<com.bane23.iptvplayer.data.repo.VodRepository>

    /**
     * Sistem javlja da mu treba memorija (ili da aplikacija više nije na ekranu): na uređaju sa malo
     * memorije spiskovi filmova i serija se puštaju iz memorije i kasnije čitaju ponovo.
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (LowMemory.small && level >= TRIM_MEMORY_UI_HIDDEN) vod.get().releaseMemory()
    }

    private companion object {
        const val IMAGE_FADE_MS = 200
    }
}
