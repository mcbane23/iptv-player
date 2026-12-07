package com.bane23.iptvplayer.ui.common.backup

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bane23.iptvplayer.cast.LanCastSender
import com.bane23.iptvplayer.cast.LanDevice
import com.bane23.iptvplayer.data.backup.BackupCodec
import com.bane23.iptvplayer.data.backup.BackupRead
import com.bane23.iptvplayer.data.backup.BackupRepository
import com.bane23.iptvplayer.data.cast.CastCodec
import com.bane23.iptvplayer.data.cast.CastPairConfirm
import com.bane23.iptvplayer.data.cast.CastPairResult
import com.bane23.iptvplayer.data.cast.CastServer
import com.bane23.iptvplayer.data.prefs.SettingsStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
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

enum class SendBackupError {
    /** Fajl ne može da se pročita ili je prevelik. */
    UNREADABLE,

    /** Fajl nije izvoz ove aplikacije. */
    INVALID,

    /** TV se ne javlja: aplikacija na njemu nije otvorena ili telefon nije na istoj mreži. */
    UNREACHABLE,

    /** Na TV-u je starija verzija aplikacije, koja ne prima fajl. */
    OLD_TV,

    /** TV je odbio fajl iz drugog razloga. */
    REFUSED,
}

data class SendBackupUiState(
    val loading: Boolean = true,
    /** Naziv izabranog fajla, kad ga sistem kaže. */
    val fileName: String? = null,
    val devices: List<LanDevice> = emptyList(),
    val selected: LanDevice? = null,
    /** TV je prikazao kod za prvo povezivanje i čeka da se prepiše. */
    val pairing: Boolean = false,
    val codeWrong: Boolean = false,
    val sending: Boolean = false,
    val sent: Boolean = false,
    val error: SendBackupError? = null,
    /** Tehnički razlog kad se TV ne javlja, da kvar može da se prijavi. */
    val errorDetail: String? = null,
    /** TV se ne javlja, a na telefonu je uključen VPN: poruka kaže da VPN treba da propusti kućnu mrežu. */
    val vpnHint: Boolean = false,
) {
    /** Fajl je pročitan i ispravan, pa može da se pošalje. */
    val canSend: Boolean get() = !loading && !sent && error != SendBackupError.UNREADABLE && error != SendBackupError.INVALID
}

/**
 * Telefon: šalje izabrani fajl izvoza podešavanja na TV u kućnoj mreži. Fajl ide kakav jeste (i
 * zaštićen lozinkom); lozinka i izbor između dopune i zamene se unose na TV-u. Tako TV uvozi fajl
 * sa drugog uređaja bez dozvole za čitanje tuđih fajlova.
 */
@HiltViewModel
class SendBackupToTvViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val backups: BackupRepository,
    private val lan: LanCastSender,
    private val settings: SettingsStore,
    httpClient: OkHttpClient,
    private val lanSockets: LanSocketFactory,
) : ViewModel() {
    private val _state = MutableStateFlow(SendBackupUiState())
    val state: StateFlow<SendBackupUiState> = _state.asStateFlow()

    // Veliki fajl preko Wi-Fi-ja može da traje.
    private val client = httpClient.newBuilder()
        .socketFactory(lanSockets)
        .writeTimeout(WRITE_TIMEOUT_MINUTES, TimeUnit.MINUTES)
        .build()
    private var text: String? = null
    private var prepared = false

    fun prepare(uri: Uri) {
        if (prepared) return
        prepared = true
        viewModelScope.launch {
            val read = backups.readText(uri)
            val error = when {
                read == null -> SendBackupError.UNREADABLE
                // TV proverava i lozinku; ovde samo da fajl uopšte jeste izvoz.
                withContext(Dispatchers.Default) { BackupCodec.decode(read) } == BackupRead.Invalid -> SendBackupError.INVALID
                else -> null
            }
            text = read.takeIf { error == null }
            _state.update { it.copy(loading = false, fileName = displayName(uri), error = error) }
        }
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

    private suspend fun displayName(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: RuntimeException) {
            null
        }
    }

    fun startDiscovery() = lan.startDiscovery()

    fun stopDiscovery() = lan.stopDiscovery()

    fun select(device: LanDevice) {
        if (_state.value.sending) return
        _state.update { it.copy(selected = device, pairing = false, codeWrong = false, error = null, errorDetail = null) }
    }

    fun send() {
        val state = _state.value
        val device = state.selected ?: return
        val body = text ?: return
        if (state.sending || !state.canSend) return
        _state.update { it.copy(sending = true, pairing = false, codeWrong = false, error = null, errorDetail = null) }
        viewModelScope.launch {
            val key = settings.castPeers.first()[device.name]
            if (key == null) beginPairing(device) else sendToDevice(device, key, body)
        }
    }

    /** Kod koji je korisnik prepisao sa ekrana TV-a; tačan kod odmah nastavlja slanje. */
    fun confirmCode(code: String) {
        val state = _state.value
        val device = state.selected ?: return
        val body = text ?: return
        if (!state.pairing || state.sending) return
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
                    sendToDevice(device, key, body)
                }
            }
        }
    }

    private suspend fun sendToDevice(device: LanDevice, key: String, body: String) {
        val outcome = call("${device.baseUrl}${CastServer.KEY_PREFIX}$key/${CastServer.BACKUP_ACTION}", body)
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

    private fun finish(outcome: Outcome) {
        val vpn = outcome is Unreachable && lanSockets.vpnActive()
        _state.update {
            when (outcome) {
                is Unreachable -> it.copy(sending = false, error = SendBackupError.UNREACHABLE, errorDetail = outcome.detail, vpnHint = vpn)
                is Response -> when (outcome.code) {
                    HTTP_OK -> it.copy(sending = false, sent = true)
                    HTTP_NOT_FOUND -> it.copy(sending = false, error = SendBackupError.OLD_TV)
                    else -> it.copy(sending = false, error = SendBackupError.REFUSED)
                }
            }
        }
    }

    private suspend fun call(url: String, body: String): Outcome = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(url).post(body.toRequestBody(JSON)).build()
            client.newCall(request).execute().use { response -> Response(response.code, response.body.string()) }
        } catch (e: IOException) {
            // Poruka sadrži samo adresu TV-a u kućnoj mreži, ne i sadržaj fajla.
            Unreachable(listOfNotNull(e.javaClass.simpleName, e.message).joinToString(": ").take(MAX_DETAIL_LENGTH))
        } catch (e: IllegalArgumentException) {
            Unreachable(e.javaClass.simpleName)
        }
    }

    private sealed interface Outcome

    private class Response(val code: Int, val body: String) : Outcome

    private class Unreachable(val detail: String) : Outcome

    override fun onCleared() {
        lan.stopDiscovery()
    }

    private companion object {
        const val WRITE_TIMEOUT_MINUTES = 5L
        const val MAX_DETAIL_LENGTH = 200
        const val HTTP_OK = 200
        const val HTTP_FORBIDDEN = 403
        const val HTTP_NOT_FOUND = 404
        val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
