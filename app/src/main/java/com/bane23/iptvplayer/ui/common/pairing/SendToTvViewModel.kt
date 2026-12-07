package com.bane23.iptvplayer.ui.common.pairing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bane23.iptvplayer.cast.LanCastSender
import com.bane23.iptvplayer.cast.LanDevice
import com.bane23.iptvplayer.data.cast.CastCodec
import com.bane23.iptvplayer.data.cast.CastPairConfirm
import com.bane23.iptvplayer.data.cast.CastPairResult
import com.bane23.iptvplayer.data.cast.CastServer
import com.bane23.iptvplayer.data.lan.TransferAccounts
import com.bane23.iptvplayer.data.lan.TransferBundle
import com.bane23.iptvplayer.data.lan.TransferCodec
import com.bane23.iptvplayer.data.lan.TransferLocks
import com.bane23.iptvplayer.data.lan.TransferResult
import com.bane23.iptvplayer.data.lan.TransferTarget
import com.bane23.iptvplayer.data.lan.TransferTraktLogin
import com.bane23.iptvplayer.data.prefs.SettingsStore
import com.bane23.iptvplayer.data.repo.TransferRepository
import com.bane23.iptvplayer.data.trakt.TokenResponse
import com.bane23.iptvplayer.data.trakt.TraktLoginResult
import com.bane23.iptvplayer.data.trakt.TraktRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import com.bane23.iptvplayer.data.lan.LanSocketFactory
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

enum class SendError {
    /** Link nije adresa TV-a u lokalnoj mreži. */
    BAD_TARGET,

    /** TV se ne javlja: ekran sa kodom je zatvoren ili telefon nije na istoj mreži. */
    UNREACHABLE,

    /** TV je odbio paket (kod je istekao ili je na TV-u starija verzija aplikacije). */
    REFUSED,
}

/** Delovi paketa koje korisnik može da isključi pre slanja; uz liste idu samo delovi označeni ovde. */
enum class SendPart {
    /** Omiljeni kanali i sekcije omiljenih. */
    CHANNEL_FAVORITES,

    /** Omiljeni filmovi i serije. */
    VOD_FAVORITES,

    /** Sakrivene kategorije, njihov redosled i sakriveni kanali. */
    CATEGORIES,

    /** PIN i zaključane kategorije. */
    PARENTAL,

    /** Podešavanja plejera, titla i izgleda, i spajanje lista. */
    SETTINGS,

    /** OpenSubtitles nalog. */
    OPENSUBTITLES,
}

/** Lista na telefonu koja može da se pošalje. */
data class SendPlaylist(val index: Int, val name: String)

data class SendToTvUiState(
    val loading: Boolean = true,
    /** Adresa TV-a za prikaz (`adresa:port`). */
    val address: String = "",
    /** Liste koje mogu da se pošalju, redom kao na telefonu. */
    val playlists: List<SendPlaylist> = emptyList(),
    /** Liste koje je korisnik označio za slanje ([SendPlaylist.index]). */
    val chosenPlaylists: Set<Int> = emptySet(),
    /** Delovi koji na telefonu postoje, pa može da se bira da li idu. */
    val parts: List<SendPart> = emptyList(),
    /** Delovi koje je korisnik označio za slanje. */
    val chosenParts: Set<SendPart> = emptySet(),
    /** Liste koje ne mogu da se pošalju (učitane iz fajla na telefonu). */
    val skipped: Int = 0,
    val sending: Boolean = false,
    val result: TransferResult? = null,
    val error: SendError? = null,
    /** Tehnički razlog kada se TV ne javlja (vrsta greške veze), da kvar može da se prijavi. */
    val errorDetail: String? = null,
    /** TV se ne javlja, a na telefonu je uključen VPN: poruka kaže da VPN treba da propusti kućnu mrežu. */
    val vpnHint: Boolean = false,
    /** Korisničko ime OpenSubtitles naloga koji se šalje uz liste, ili null. */
    val openSubtitlesUser: String? = null,
    /** Da li aplikacija ima Trakt (tada može da se zatraži posebna prijava za TV). */
    val traktAvailable: Boolean = false,
    val trakt: TvTraktLogin = TvTraktLogin.None,
    /** Broj omiljenih kanala, odnosno filmova i serija, koji idu uz liste. */
    val favoriteChannels: Int = 0,
    val favoriteVod: Int = 0,
    /** Otvoreno iz podešavanja: TV se bira sa spiska uređaja u mreži, a ne adresom iz QR koda. */
    val discovery: Boolean = false,
    /** Televizori u kućnoj mreži na kojima je aplikacija otvorena. */
    val devices: List<LanDevice> = emptyList(),
    val selected: LanDevice? = null,
    /** TV je prikazao kod za prvo povezivanje i čeka da se prepiše. */
    val pairing: Boolean = false,
    val codeWrong: Boolean = false,
) {
    /** Broj lista koje će biti poslate. */
    val playlistCount: Int get() = chosenPlaylists.size

    /** Ima li ičega na telefonu što može da se pošalje. */
    val hasContent: Boolean get() = playlists.isNotEmpty() || parts.isNotEmpty()

    /** Ima li šta da se pošalje od onoga što je označeno. */
    val canSend: Boolean
        get() = chosenPlaylists.isNotEmpty() ||
            (chosenParts - LIST_PARTS).isNotEmpty() ||
            trakt == TvTraktLogin.Ready

    companion object {
        /** Delovi koji pripadaju listama, pa bez nijedne označene liste nemaju šta da nose. */
        val LIST_PARTS = setOf(SendPart.CHANNEL_FAVORITES, SendPart.VOD_FAVORITES, SendPart.CATEGORIES)
    }
}

/** Posebna Trakt prijava za TV: telefon je traži, korisnik je odobrava na Trakt stranici. */
sealed interface TvTraktLogin {
    data object None : TvTraktLogin

    data object Starting : TvTraktLogin

    /** Čeka se da korisnik odobri [code] na stranici [url]. */
    data class Waiting(val code: String, val url: String) : TvTraktLogin

    /** Prijava je dobijena i ide uz sledeće slanje. */
    data object Ready : TvTraktLogin

    data class Failed(val reason: TraktLoginResult) : TvTraktLogin
}

/**
 * Slanje svih lista, omiljenih, podešavanja i naloga na TV. Otvara se linkom sa stranice TV-a (QR kod)
 * ili iz podešavanja, kada se TV bira sa spiska uređaja u mreži. Ništa se ne šalje dok korisnik ne
 * potvrdi, jer paket sadrži lozinke naloga.
 */
@HiltViewModel
class SendToTvViewModel @Inject constructor(
    private val transfers: TransferRepository,
    private val trakt: TraktRepository,
    private val lan: LanCastSender,
    private val settings: SettingsStore,
    httpClient: OkHttpClient,
    private val lanSockets: LanSocketFactory,
) : ViewModel() {
    private val _state = MutableStateFlow(SendToTvUiState())
    val state: StateFlow<SendToTvUiState> = _state.asStateFlow()

    // Novija verzija na TV-u odgovara odmah; starija tek kad učita svaku listu, pa odgovor može da kasni.
    private val client = httpClient.newBuilder()
        .socketFactory(lanSockets)
        .readTimeout(READ_TIMEOUT_MINUTES, TimeUnit.MINUTES)
        .build()
    private var target: String? = null
    private var bundle: TransferBundle? = null
    private var traktToken: TokenResponse? = null
    private var traktJob: Job? = null
    private var traktSent = false

    fun prepare(rawTarget: String) {
        if (target != null || _state.value.error != null) return
        val valid = TransferTarget.validate(rawTarget)
        if (valid == null) {
            _state.update { it.copy(loading = false, error = SendError.BAD_TARGET) }
            return
        }
        target = valid
        viewModelScope.launch { export(address = TransferTarget.displayAddress(valid)) }
    }

    /** Priprema za slanje na TV koji korisnik izabere sa spiska (stavka u podešavanjima). */
    fun prepareDiscovery() {
        if (_state.value.discovery) return
        _state.update { it.copy(discovery = true) }
        viewModelScope.launch { export(address = "") }
        viewModelScope.launch {
            lan.picker.collect { picker ->
                _state.update { state ->
                    val devices = picker.devices.sortedBy { it.name }
                    // Izabrani TV se prati po imenu, jer mu se adresa menja kad se aplikacija ponovo otvori.
                    val selected = devices.firstOrNull { it.name == state.selected?.name }
                        ?: state.selected.takeIf { state.sending || state.pairing }
                        ?: devices.singleOrNull()
                    state.copy(devices = devices, selected = selected)
                }
            }
        }
    }

    fun startDiscovery() = lan.startDiscovery()

    fun stopDiscovery() = lan.stopDiscovery()

    fun select(device: LanDevice) {
        if (_state.value.sending) return
        _state.update { it.copy(selected = device, pairing = false, codeWrong = false, error = null, errorDetail = null) }
    }

    private suspend fun export(address: String) {
        val export = transfers.exportBundle()
        bundle = export.bundle
        val lists = export.bundle.playlists
        val parts = buildList {
            if (lists.any { it.favorites.isNotEmpty() || it.favoriteLists.isNotEmpty() }) add(SendPart.CHANNEL_FAVORITES)
            if (lists.any { it.vodFavorites.isNotEmpty() }) add(SendPart.VOD_FAVORITES)
            if (lists.isNotEmpty()) add(SendPart.CATEGORIES)
            if (export.bundle.pinRecord != null || lists.any { it.locked.hasAny() }) add(SendPart.PARENTAL)
            if (export.bundle.settings != null) add(SendPart.SETTINGS)
            if (export.bundle.accounts?.openSubtitles != null) add(SendPart.OPENSUBTITLES)
        }
        _state.update { state ->
            state.copy(
                loading = false,
                address = address,
                playlists = lists.mapIndexed { index, item -> SendPlaylist(index, item.name) },
                // Podrazumevano ide sve, kao i pre nego što je moglo da se bira.
                chosenPlaylists = lists.indices.toSet(),
                parts = parts,
                chosenParts = parts.toSet(),
                skipped = export.skipped,
                openSubtitlesUser = export.bundle.accounts?.openSubtitles?.username,
                traktAvailable = trakt.isAvailable,
                favoriteChannels = lists.sumOf { it.favorites.size },
                favoriteVod = lists.sumOf { it.vodFavorites.size },
            )
        }
    }

    private fun TransferLocks?.hasAny(): Boolean =
        this != null && (live.isNotEmpty() || movies.isNotEmpty() || series.isNotEmpty())

    fun togglePlaylist(index: Int) {
        if (_state.value.sending) return
        _state.update { state ->
            val chosen = if (index in state.chosenPlaylists) state.chosenPlaylists - index else state.chosenPlaylists + index
            state.copy(chosenPlaylists = chosen)
        }
    }

    fun togglePart(part: SendPart) {
        if (_state.value.sending) return
        _state.update { state ->
            val chosen = if (part in state.chosenParts) state.chosenParts - part else state.chosenParts + part
            state.copy(chosenParts = chosen)
        }
    }

    /** Traži od Trakt-a novu prijavu namenjenu TV-u; korisnik je odobrava na stranici koju otvara ekran. */
    fun requestTrakt() {
        if (traktJob?.isActive == true || traktToken != null) return
        _state.update { it.copy(trakt = TvTraktLogin.Starting) }
        traktJob = viewModelScope.launch {
            val pending = try {
                trakt.startLogin()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(trakt = TvTraktLogin.Failed(TraktLoginResult.FAILED)) }
                return@launch
            }
            val code = pending.code
            _state.update {
                it.copy(trakt = TvTraktLogin.Waiting(code.userCode, code.verificationUrl.trimEnd('/') + "/" + code.userCode))
            }
            val (result, token) = trakt.awaitToken(pending)
            traktToken = token
            _state.update { it.copy(trakt = if (token != null) TvTraktLogin.Ready else TvTraktLogin.Failed(result)) }
        }
    }

    fun cancelTrakt() {
        traktJob?.cancel()
        traktJob = null
        if (traktToken == null) _state.update { it.copy(trakt = TvTraktLogin.None) }
    }

    fun send() {
        val state = _state.value
        if (state.sending || !state.canSend) return
        val payload = payload() ?: return
        if (state.discovery) {
            val device = state.selected ?: return
            _state.update { it.copy(sending = true, pairing = false, codeWrong = false, error = null, errorDetail = null, result = null) }
            viewModelScope.launch {
                val key = settings.castPeers.first()[device.name]
                if (key == null) beginPairing(device) else sendToDevice(device, key, payload)
            }
        } else {
            val url = target ?: return
            _state.update { it.copy(sending = true, error = null, errorDetail = null, result = null) }
            viewModelScope.launch { finish(postBundle(url + TransferTarget.BUNDLE_PATH, payload)) }
        }
    }

    /** Kod koji je korisnik prepisao sa ekrana TV-a; tačan kod odmah nastavlja slanje. */
    fun confirmCode(code: String) {
        val state = _state.value
        val device = state.selected ?: return
        if (!state.pairing || state.sending) return
        val payload = payload() ?: return
        _state.update { it.copy(sending = true, codeWrong = false) }
        viewModelScope.launch {
            val response = call(device.baseUrl + CastServer.CONFIRM_PATH, CastCodec.encode(CastPairConfirm(code)))
            val key = (response as? Response)?.takeIf { it.code == HTTP_OK }
                ?.let { CastCodec.decode<CastPairResult>(it.body)?.key }
            when {
                response is Unreachable -> finish(response)
                key.isNullOrEmpty() -> _state.update { it.copy(sending = false, codeWrong = true) }
                else -> {
                    settings.setCastPeer(device.name, key)
                    _state.update { it.copy(pairing = false) }
                    sendToDevice(device, key, payload)
                }
            }
        }
    }

    /** Paket sa onim što je korisnik označio, i sa prijavom za Trakt ako je dobijena. */
    private fun payload(): TransferBundle? {
        val base = bundle?.let { chosen(it, _state.value) } ?: return null
        val token = traktToken ?: return base
        val login = TransferTraktLogin(token.accessToken, token.refreshToken, token.expiresIn, token.createdAt)
        return base.copy(accounts = (base.accounts ?: TransferAccounts()).copy(trakt = login))
    }

    /** Iz celog paketa ostavlja samo označene liste i delove. */
    private fun chosen(full: TransferBundle, state: SendToTvUiState): TransferBundle {
        val parts = state.chosenParts
        val playlists = full.playlists.filterIndexed { index, _ -> index in state.chosenPlaylists }.map { item ->
            var result = item
            if (SendPart.CHANNEL_FAVORITES !in parts) result = result.copy(favorites = emptyList(), favoriteLists = emptyList())
            if (SendPart.VOD_FAVORITES !in parts) result = result.copy(vodFavorites = emptyList())
            if (SendPart.CATEGORIES !in parts) {
                result = result.copy(
                    categories = emptyList(),
                    vodCategories = null,
                    hiddenChannels = emptyList(),
                    keepCategories = true,
                )
            }
            if (SendPart.PARENTAL !in parts) result = result.copy(locked = null)
            if (SendPart.SETTINGS !in parts) result = result.copy(merged = null)
            result
        }
        val openSubtitles = full.accounts?.openSubtitles?.takeIf { SendPart.OPENSUBTITLES in parts }
        return full.copy(
            playlists = playlists,
            settings = full.settings?.takeIf { SendPart.SETTINGS in parts },
            pinRecord = full.pinRecord?.takeIf { SendPart.PARENTAL in parts },
            accounts = full.accounts?.copy(openSubtitles = openSubtitles)?.takeIf { openSubtitles != null },
        )
    }

    private suspend fun sendToDevice(device: LanDevice, key: String, payload: TransferBundle) {
        val outcome = postBundle("${device.baseUrl}${CastServer.KEY_PREFIX}$key/${CastServer.BUNDLE_ACTION}", payload)
        // TV više ne priznaje ključ (npr. aplikacija je ponovo instalirana): povezuje se iznova.
        if (outcome is Response && outcome.code == HTTP_FORBIDDEN) beginPairing(device) else finish(outcome)
    }

    /** Traži od TV-a da prikaže kod za prvo povezivanje. */
    private suspend fun beginPairing(device: LanDevice) {
        when (val response = call(device.baseUrl + CastServer.PAIR_PATH, "{}")) {
            is Response ->
                if (response.code == HTTP_OK) {
                    _state.update { it.copy(sending = false, pairing = true, codeWrong = false) }
                } else {
                    finish(response)
                }

            is Unreachable -> finish(response)
        }
    }

    private suspend fun postBundle(url: String, payload: TransferBundle): Outcome {
        if (payload.accounts?.trakt != null) traktSent = true
        return call(url, TransferCodec.encode(payload))
    }

    private fun finish(outcome: Outcome) {
        val vpn = outcome is Unreachable && lanSockets.vpnActive()
        _state.update {
            when (outcome) {
                is Unreachable -> it.copy(sending = false, error = SendError.UNREACHABLE, errorDetail = outcome.detail, vpnHint = vpn)

                is Response -> {
                    val result = if (outcome.code == HTTP_OK) TransferCodec.decodeResult(outcome.body) else null
                    if (result != null) it.copy(sending = false, result = result) else it.copy(sending = false, error = SendError.REFUSED)
                }
            }
        }
    }

    private suspend fun call(url: String, json: String): Outcome = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(url).post(json.toRequestBody(JSON)).build()
            client.newCall(request).execute().use { response -> Response(response.code, response.body.string()) }
        } catch (e: IOException) {
            // Poruka sadrži samo adresu TV-a u kućnoj mreži, ne i sadržaj paketa.
            Unreachable(listOfNotNull(e.javaClass.simpleName, e.message).joinToString(": ").take(MAX_DETAIL_LENGTH))
        } catch (e: IllegalArgumentException) {
            Unreachable(e.javaClass.simpleName)
        }
    }

    private sealed interface Outcome

    private class Response(val code: Int, val body: String) : Outcome

    private class Unreachable(val detail: String) : Outcome

    override fun onCleared() {
        if (_state.value.discovery) lan.stopDiscovery()
        // Prijava koja nije stigla do TV-a se opoziva, da ne ostane neiskorišćena na nalogu.
        val unused = traktToken?.takeIf { !traktSent } ?: return
        cleanupScope.launch { trakt.discard(unused) }
    }

    private companion object {
        const val READ_TIMEOUT_MINUTES = 15L
        const val MAX_DETAIL_LENGTH = 200
        const val HTTP_OK = 200
        const val HTTP_FORBIDDEN = 403

        /** Nadživljava ekran: opoziv neupotrebljene prijave ide posle njegovog zatvaranja. */
        val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
