package com.bane23.iptvplayer.ui.mobile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.LifecycleStartEffect
import com.bane23.iptvplayer.cast.LanDevice
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.ui.common.cast.rememberLocalNetworkPermission
import com.bane23.iptvplayer.ui.common.pairing.SendError
import com.bane23.iptvplayer.ui.common.pairing.SendPart
import com.bane23.iptvplayer.ui.common.pairing.SendToTvUiState
import com.bane23.iptvplayer.ui.common.pairing.SendToTvViewModel
import com.bane23.iptvplayer.ui.common.pairing.TvTraktLogin
import com.bane23.iptvplayer.data.trakt.TraktLoginResult

/**
 * Potvrda i slanje svih lista, omiljenih, podešavanja i naloga na TV. Sa [target] se otvara kada
 * korisnik na stranici TV-a (posle skeniranja QR koda) izabere slanje iz aplikacije; bez njega se
 * otvara iz podešavanja, i TV se bira sa spiska uređaja u kućnoj mreži.
 */
@Composable
fun MobileSendToTvScreen(
    target: String?,
    onClose: () -> Unit,
    viewModel: SendToTvViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val discovery = target == null
    LaunchedEffect(target) { if (target == null) viewModel.prepareDiscovery() else viewModel.prepare(target) }
    val result = state.result
    val context = LocalContext.current
    // Od Androida 17 telefon ne sme da se obrati TV-u u kućnoj mreži dok korisnik to ne dozvoli.
    var permissionDenied by rememberSaveable { mutableStateOf(false) }
    val localNetwork = rememberLocalNetworkPermission { granted ->
        permissionDenied = !granted
        if (granted && !discovery) viewModel.send()
    }
    val needsPermission = permissionDenied && !localNetwork.granted
    if (discovery) {
        // Televizori se traže čim se ekran otvori, pa se i dozvola traži odmah.
        LaunchedEffect(Unit) { localNetwork.request() }
        val granted = localNetwork.granted
        LifecycleStartEffect(granted) {
            if (granted) viewModel.startDiscovery()
            onStopOrDispose { viewModel.stopDiscovery() }
        }
    }

    AppScaffold { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
        SectionTopBar(
            title = stringResource(if (discovery) R.string.transfer_all_title else R.string.transfer_title),
            onBack = onClose,
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when {
                state.loading -> CircularProgressIndicator()

                state.error == SendError.BAD_TARGET -> Body(stringResource(R.string.transfer_bad_target))

                result != null -> {
                    if (result.accepted) {
                        // TV je samo potvrdio prijem i sve radi sam; ishod se vidi na njemu.
                        Body(stringResource(R.string.transfer_tv_accepted))
                    } else if (result.loading > 0) {
                        // Verzija 1.0.13 na TV-u: odmah potvrdio prijem; nove liste učitava sam, pa se ishod vidi na njemu.
                        Body(stringResource(R.string.transfer_tv_loading, result.loading))
                    } else {
                        Body(stringResource(R.string.transfer_summary, result.added, result.existing, result.failed))
                    }
                    result.openSubtitles?.let { ok ->
                        Body(stringResource(if (ok) R.string.transfer_opensubtitles_ok else R.string.transfer_opensubtitles_failed))
                    }
                    result.trakt?.let { ok ->
                        Body(stringResource(if (ok) R.string.transfer_trakt_ok else R.string.transfer_trakt_failed))
                    }
                    Body(stringResource(R.string.transfer_done_hint))
                }

                !state.hasContent && !state.traktAvailable -> {
                    Body(stringResource(R.string.transfer_nothing))
                    if (state.skipped > 0) Body(stringResource(R.string.transfer_skipped_files, state.skipped))
                }

                else -> {
                    if (!discovery) Body(stringResource(R.string.transfer_target, state.address))
                    SendChoices(
                        state = state,
                        onPlaylist = viewModel::togglePlaylist,
                        onPart = viewModel::togglePart,
                    )
                    if (state.skipped > 0) Body(stringResource(R.string.transfer_skipped_files, state.skipped))
                    if (state.traktAvailable && !state.sending) {
                        TraktForTv(
                            login = state.trakt,
                            onRequest = viewModel::requestTrakt,
                            onCancel = viewModel::cancelTrakt,
                        )
                    }
                    if (discovery && !state.sending) {
                        TvPicker(
                            devices = state.devices,
                            selected = state.selected,
                            searching = localNetwork.granted,
                            onSelect = viewModel::select,
                        )
                    }
                    val selected = state.selected
                    if (state.pairing && selected != null && !state.sending) {
                        PairingCodeEntry(deviceName = selected.name, wrong = state.codeWrong, onConfirm = viewModel::confirmCode)
                    }
                    Text(
                        text = stringResource(if (discovery) R.string.transfer_all_warning else R.string.transfer_warning),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.sending) {
                        CircularProgressIndicator()
                        Body(stringResource(R.string.transfer_sending))
                    }
                    val error = when (state.error) {
                        SendError.UNREACHABLE ->
                            stringResource(if (discovery) R.string.transfer_all_unreachable else R.string.transfer_unreachable)

                        SendError.REFUSED ->
                            stringResource(if (discovery) R.string.transfer_all_refused else R.string.transfer_refused)

                        else -> null
                    }
                    if (needsPermission) {
                        Text(
                            text = stringResource(R.string.transfer_permission_needed),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.error,
                        )
                        OutlinedButton(
                            onClick = {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null),
                                    ),
                                )
                            },
                        ) {
                            Text(stringResource(R.string.transfer_open_settings))
                        }
                    } else if (error != null) {
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.error,
                        )
                        if (state.vpnHint) {
                            Text(
                                text = stringResource(R.string.transfer_vpn_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        val detail = state.errorDetail
                        if (state.error == SendError.UNREACHABLE && detail != null) {
                            Text(
                                text = stringResource(R.string.transfer_error_detail, detail),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val canSend = !state.loading && result == null && state.canSend &&
                    state.error != SendError.BAD_TARGET
                if (canSend) {
                    Button(
                        onClick = if (discovery) viewModel::send else localNetwork.request,
                        enabled = !state.sending && (!discovery || state.selected != null),
                    ) {
                        Text(stringResource(R.string.transfer_send))
                    }
                }
                OutlinedButton(onClick = onClose) {
                    Text(stringResource(if (canSend) R.string.action_cancel else R.string.action_close))
                }
            }
        }
        }
    }
}

/** Kvačice za liste i delove paketa; podrazumevano je označeno sve. */
@Composable
private fun SendChoices(state: SendToTvUiState, onPlaylist: (Int) -> Unit, onPart: (SendPart) -> Unit) {
    val enabled = !state.sending
    Column {
        Text(text = stringResource(R.string.transfer_choose_title), style = MaterialTheme.typography.titleMedium)
        if (state.playlists.isNotEmpty()) {
            Text(
                text = stringResource(R.string.transfer_choose_lists),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            for (playlist in state.playlists) {
                ChoiceRow(
                    title = playlist.name,
                    description = null,
                    checked = playlist.index in state.chosenPlaylists,
                    enabled = enabled,
                    onToggle = { onPlaylist(playlist.index) },
                )
            }
        }
        if (state.parts.isNotEmpty()) {
            Text(
                text = stringResource(R.string.transfer_choose_parts),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        val noLists = state.chosenPlaylists.isEmpty()
        for (part in state.parts) {
            // Omiljeni i kategorije pripadaju listama, pa bez označene liste nemaju šta da nose.
            val needsList = part in SendToTvUiState.LIST_PARTS
            ChoiceRow(
                title = stringResource(part.title()),
                description = when (part) {
                    SendPart.CHANNEL_FAVORITES ->
                        pluralStringResource(R.plurals.transfer_part_channels_count, state.favoriteChannels, state.favoriteChannels)
                    SendPart.VOD_FAVORITES ->
                        pluralStringResource(R.plurals.transfer_part_vod_count, state.favoriteVod, state.favoriteVod)
                    SendPart.CATEGORIES -> stringResource(R.string.transfer_part_categories_desc)
                    SendPart.PARENTAL -> stringResource(R.string.transfer_part_parental_desc)
                    SendPart.SETTINGS -> stringResource(R.string.transfer_part_settings_desc)
                    SendPart.OPENSUBTITLES -> state.openSubtitlesUser
                },
                checked = part in state.chosenParts && !(needsList && noLists),
                enabled = enabled && !(needsList && noLists),
                onToggle = { onPart(part) },
            )
        }
    }
}

private fun SendPart.title(): Int = when (this) {
    SendPart.CHANNEL_FAVORITES -> R.string.transfer_part_channels
    SendPart.VOD_FAVORITES -> R.string.transfer_part_vod
    SendPart.CATEGORIES -> R.string.transfer_part_categories
    SendPart.PARENTAL -> R.string.transfer_part_parental
    SendPart.SETTINGS -> R.string.transfer_part_settings
    SendPart.OPENSUBTITLES -> R.string.transfer_part_opensubtitles
}

@Composable
private fun ChoiceRow(title: String, description: String?, checked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Column(modifier = Modifier.padding(start = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (enabled) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (description != null) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Posebna Trakt prijava za TV: jedan dodir ovde, pa potvrda na Trakt stranici. */
@Composable
private fun TraktForTv(login: TvTraktLogin, onRequest: () -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    fun open(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            // Nema pregledača: kod ostaje na ekranu i može da se unese na drugom uređaju.
        }
    }
    // Stranica se otvara sama čim kod stigne, da korisniku ostane samo potvrda.
    val waiting = login as? TvTraktLogin.Waiting
    LaunchedEffect(waiting?.url) { waiting?.let { open(it.url) } }
    when (login) {
        TvTraktLogin.None -> OutlinedButton(onClick = onRequest) { Text(stringResource(R.string.transfer_trakt_add)) }

        TvTraktLogin.Starting -> Body(stringResource(R.string.trakt_waiting))

        is TvTraktLogin.Waiting -> {
            Body(stringResource(R.string.transfer_trakt_waiting, login.code))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { open(login.url) }) { Text(stringResource(R.string.trakt_open_activation)) }
                OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
            }
        }

        TvTraktLogin.Ready -> Body(stringResource(R.string.transfer_trakt_ready))

        is TvTraktLogin.Failed -> {
            Text(
                text = stringResource(
                    when (login.reason) {
                        TraktLoginResult.EXPIRED -> R.string.trakt_error_expired
                        TraktLoginResult.DENIED -> R.string.trakt_error_denied
                        else -> R.string.trakt_error_network
                    },
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error,
            )
            OutlinedButton(onClick = onRequest) { Text(stringResource(R.string.transfer_trakt_add)) }
        }
    }
}

/** Spisak televizora u kućnoj mreži na kojima je aplikacija otvorena; jedan je izabran za slanje. */
@Composable
internal fun TvPicker(devices: List<LanDevice>, selected: LanDevice?, searching: Boolean, onSelect: (LanDevice) -> Unit) {
    Column {
        Text(text = stringResource(R.string.transfer_pick_tv), style = MaterialTheme.typography.titleMedium)
        for (device in devices) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = device.name == selected?.name, role = Role.RadioButton) { onSelect(device) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = device.name == selected?.name, onClick = null)
                Text(
                    text = device.name,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
        }
        if (devices.isEmpty()) {
            if (searching) Body(stringResource(R.string.cast_searching))
            Text(
                text = stringResource(R.string.transfer_pick_tv_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Body(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyLarge)
}
