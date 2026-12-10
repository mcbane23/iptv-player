package com.bane23.iptvplayer

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import com.bane23.iptvplayer.ui.common.UserActivity
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bane23.iptvplayer.data.lan.TransferTarget
import com.bane23.iptvplayer.ui.common.AppLocale
import com.bane23.iptvplayer.ui.common.AppLocaleConfiguration
import com.bane23.iptvplayer.ui.common.DeviceType
import com.bane23.iptvplayer.ui.common.AppMessageHost
import com.bane23.iptvplayer.ui.common.AppMessages
import com.bane23.iptvplayer.ui.common.CrashReportPrompt
import com.bane23.iptvplayer.ui.common.DisclaimerDialog
import com.bane23.iptvplayer.ui.common.installedBefore
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.bane23.iptvplayer.player.PlaybackActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import com.bane23.iptvplayer.ui.common.SemanticsWhenNeeded
import com.bane23.iptvplayer.ui.common.UpdateDialog
import com.bane23.iptvplayer.data.prefs.SettingsStore
import com.bane23.iptvplayer.data.watchnext.WatchNextLink
import com.bane23.iptvplayer.ui.common.theme.AccentColor
import com.bane23.iptvplayer.ui.common.theme.AppTheme
import com.bane23.iptvplayer.ui.common.theme.IptvTheme
import com.bane23.iptvplayer.ui.common.theme.ScaledUi
import com.bane23.iptvplayer.ui.common.theme.UiScale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import com.bane23.iptvplayer.data.repo.LockRepository
import com.bane23.iptvplayer.cast.CastConnect
import com.bane23.iptvplayer.data.trakt.TraktRepository
import com.bane23.iptvplayer.ui.common.ScreenPosition
import com.bane23.iptvplayer.ui.mobile.AppFullScreen
import com.bane23.iptvplayer.ui.mobile.AppOrientation
import com.bane23.iptvplayer.ui.mobile.MobileApp
import com.bane23.iptvplayer.ui.tv.TvApp
import com.bane23.iptvplayer.ui.tv.TvEdgeScroll
import com.bane23.iptvplayer.ui.tv.TvScreenDim
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    /** Adresa TV-a iz linka `iptvplayer://send`, dok je ekran za slanje ne preuzme. */
    private var sendTarget by mutableStateOf<String?>(null)

    /** Telefon: dodir na obaveštenje dok se pušta na TV-u otvara daljinski. */
    private var openCastRemote by mutableStateOf(false)

    /** Film ili serija izabrana u redu „Nastavite sa gledanjem” na početnom ekranu TV-a. */
    private var watchLink by mutableStateOf<WatchNextLink?>(null)

    @Inject lateinit var settingsStore: SettingsStore

    @Inject lateinit var trakt: TraktRepository

    @Inject lateinit var locks: LockRepository

    /** Samo na TV-u; Lazy, da telefon pri pokretanju ništa od toga ne pravi. */
    @Inject lateinit var castConnectLazy: dagger.Lazy<CastConnect>

    private val isTvDevice by lazy { DeviceType.isTv(this) }

    /** Jezik izabran u podešavanjima važi za sve tekstove aktivnosti. */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Okretanje ne pravi aktivnost iznova, a Android tada vrati jezik uređaja kao podrazumevani.
        AppLocale.reapplyDefault(this)
    }

    /** Pri svakom povratku u aplikaciju preuzima se ono što je u međuvremenu gledano na drugom uređaju. */
    override fun onStart() {
        super.onStart()
        trakt.refreshIfStale()
        if (isTvDevice) castConnectLazy.get().onStart()
    }

    /**
     * Uneti PIN važi dok se ne izađe iz aplikacije: čim ona ode u pozadinu (ili se TV ugasi ili uspava),
     * zaključane kategorije su opet zaključane. Okretanje ekrana i slika u slici se ne računaju.
     */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) locks.lockAgain()
        if (isTvDevice) castConnectLazy.get().onStop()
    }

    /**
     * Svaki taster i dodir odlažu čuvar ekrana. Lint javlja RestrictedApi za svako preklapanje
     * dispatchKeyEvent u ComponentActivity, iako je to javna metoda Activity-ja.
     */
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        UserActivity.touch()
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        UserActivity.touch()
        return super.dispatchTouchEvent(event)
    }

    /**
     * Roditeljska zaštita se sama zaključa posle izabranog vremena bez tastera i dodira (Bane, 10. 12. 2026).
     * Svaki taster ili dodir, i svako puštanje, kreće odbrojavanje iznova; dok nešto ide, vreme ne teče.
     */
    private fun autoLock() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(locks.unlocked, settingsStore.autoLockMinutes, PlaybackActivity.playing, UserActivity.ticks) { open, minutes, playing, _ ->
                    if (open && minutes > 0 && !playing) minutes else 0
                }.collectLatest { minutes ->
                    if (minutes > 0) {
                        delay(minutes * 60_000L)
                        locks.lockAgain()
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        autoLock()
        val isTv = DeviceType.isTv(this)
        if (!isTv) enableEdgeToEdge()
        // Posle obnavljanja aktivnosti link je već obrađen i ekran je na steku.
        if (savedInstanceState == null) {
            // Novo pokretanje: poruke prethodnog (npr. „Pritisnite ponovo za izlaz”) ne važe.
            AppMessages.clear()
            sendTarget = sendTargetOf(intent)
            watchLink = WatchNextLink.of(intent)
            openCastRemote = castRemoteRequested(intent)
            // TV: aplikaciju je otvorio Chromecast jer telefon šalje na nju (Cast Connect).
            if (isTv) castConnectLazy.get().handle(intent)
        }
        // Boja se čita pre prvog crtanja, da se pri pokretanju ne vidi podrazumevana pa tek onda izabrana.
        val savedAccent = runBlocking { settingsStore.accentColor.first() }
        val savedBlack = runBlocking { settingsStore.blackTheme.first() }
        val savedTheme = runBlocking { settingsStore.appTheme.first() }
        val savedClassic = runBlocking { settingsStore.classicLook.first() }
        // Isto važi za veličinu prikaza, da se ekran pri pokretanju ne iscrta pa tek onda smanji.
        val savedScale = runBlocking { settingsStore.uiScale.first() }
        // I zatamnjenje na TV-u, da slika pri pokretanju ne blesne punim sjajem.
        val savedDim = if (isTv) runBlocking { settingsStore.screenDim.first() } else 0
        // I margine, da se prikaz pri pokretanju ne iscrta preko celog ekrana pa tek onda smanji.
        val savedMargin = if (isTv) runBlocking { settingsStore.screenMargin.first() } else 0
        // I ceo ekran na telefonu, da se trake pri pokretanju ne pojave pa tek onda sakriju.
        val savedFullScreen = !isTv && runBlocking { settingsStore.appFullScreen.first() }
        // I položaj ekrana, da se aplikacija ne otvori uspravno pa tek onda okrene.
        val savedPosition = if (isTv) null else runBlocking { settingsStore.screenPosition.first() }
        if (!isTv) requestedOrientation = ScreenPosition.fromName(savedPosition).request
        // Napomena o sadržaju: nova instalacija (ili posle brisanja podataka) je prihvata jednom; ranije korišćena se ne pita.
        val savedDisclaimer = runBlocking {
            settingsStore.disclaimerAccepted.first() ?: installedBefore().also {
                settingsStore.setDisclaimerAccepted(it)
            }
        }
        setContent { AppLocaleConfiguration {
            val accent by settingsStore.accentColor.collectAsStateWithLifecycle(initialValue = savedAccent)
            val scale by settingsStore.uiScale.collectAsStateWithLifecycle(initialValue = savedScale)
            val black by settingsStore.blackTheme.collectAsStateWithLifecycle(initialValue = savedBlack)
            val theme by settingsStore.appTheme.collectAsStateWithLifecycle(initialValue = savedTheme)
            val classic by settingsStore.classicLook.collectAsStateWithLifecycle(initialValue = savedClassic)
            IptvTheme(
                accent = AccentColor.fromName(accent),
                theme = AppTheme.fromName(theme),
                black = black,
                classic = classic,
            ) {
                ScaledUi(UiScale.fromName(scale, isTv)) {
                    SemanticsWhenNeeded {
                        if (isTv) {
                            // Na celom TV interfejsu se pomera fokus, a spisak tek kad fokus priđe ivici.
                            val margin by settingsStore.screenMargin.collectAsStateWithLifecycle(initialValue = savedMargin)
                            TvEdgeScroll {
                                TvApp(watchLink = watchLink, onWatchLinkHandled = { watchLink = null }, screenMargin = margin)
                            }
                        } else {
                            val fullScreen by settingsStore.appFullScreen.collectAsStateWithLifecycle(initialValue = savedFullScreen)
                            val position by settingsStore.screenPosition.collectAsStateWithLifecycle(initialValue = savedPosition)
                            AppOrientation(ScreenPosition.fromName(position)) {
                                AppFullScreen(enabled = fullScreen) {
                                    MobileApp(
                                        sendTarget = sendTarget,
                                        onSendTargetHandled = { sendTarget = null },
                                        openCastRemote = openCastRemote,
                                        onCastRemoteHandled = { openCastRemote = false },
                                    )
                                }
                            }
                        }
                        val disclaimerAccepted by settingsStore.disclaimerAccepted
                            .collectAsStateWithLifecycle(initialValue = savedDisclaimer)
                        val scope = rememberCoroutineScope()
                        if (disclaimerAccepted == false) {
                            DisclaimerDialog(
                                onAccept = { scope.launch { settingsStore.setDisclaimerAccepted(true) } },
                                onClose = { finishAffinity() },
                            )
                        } else {
                            UpdateDialog()
                            CrashReportPrompt()
                        }
                        AppMessageHost()
                        // Zatamnjenje ide preko svega, i preko poruka, da ništa ne svetli u mraku.
                        if (isTv) {
                            val dim by settingsStore.screenDim.collectAsStateWithLifecycle(initialValue = savedDim)
                            TvScreenDim(dim)
                        }
                    }
                }
            }
        } }
    }

    /** Aplikacija je zatvorena (npr. drugim „Nazad”): poruka ne sme da sačeka sledeće otvaranje. */
    override fun onDestroy() {
        if (isFinishing) AppMessages.clear()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isTvDevice && castConnectLazy.get().handle(intent)) return
        sendTargetOf(intent)?.let { sendTarget = it }
        WatchNextLink.of(intent)?.let { watchLink = it }
        if (castRemoteRequested(intent)) openCastRemote = true
    }

    private fun castRemoteRequested(intent: Intent?): Boolean =
        intent?.getBooleanExtra(com.bane23.iptvplayer.cast.CastNotificationService.EXTRA_OPEN_REMOTE, false) == true

    /** Adresa iz linka sa stranice TV-a. Proverava je ekran za slanje, pre nego što išta pošalje. */
    private fun sendTargetOf(intent: Intent?): String? {
        val data = intent?.data ?: return null
        if (intent.action != Intent.ACTION_VIEW) return null
        if (data.scheme != TransferTarget.SCHEME || data.host != TransferTarget.HOST) return null
        return data.getQueryParameter(TransferTarget.PARAM_TO)
    }
}
