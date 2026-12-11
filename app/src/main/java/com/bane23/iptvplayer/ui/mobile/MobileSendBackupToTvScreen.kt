package com.bane23.iptvplayer.ui.mobile

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.ui.common.backup.SendBackupError
import com.bane23.iptvplayer.ui.common.backup.SendBackupToTvViewModel
import com.bane23.iptvplayer.ui.common.cast.rememberLocalNetworkPermission

/**
 * Telefon: slanje izabranog fajla izvoza na TV u kućnoj mreži. TV se bira sa spiska; pri prvom
 * povezivanju se prepisuje kod sa ekrana TV-a. Lozinka i način uvoza se biraju na TV-u.
 */
@Composable
fun MobileSendBackupToTvScreen(
    fileUri: String,
    onClose: () -> Unit,
    viewModel: SendBackupToTvViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(fileUri) { viewModel.prepare(Uri.parse(fileUri)) }
    // Od Androida 17 telefon ne sme da se obrati TV-u u kućnoj mreži dok korisnik to ne dozvoli.
    var permissionDenied by rememberSaveable { mutableStateOf(false) }
    val localNetwork = rememberLocalNetworkPermission { granted -> permissionDenied = !granted }
    val needsPermission = permissionDenied && !localNetwork.granted
    LaunchedEffect(Unit) { localNetwork.request() }
    val granted = localNetwork.granted
    LifecycleStartEffect(granted) {
        if (granted) viewModel.startDiscovery()
        onStopOrDispose { viewModel.stopDiscovery() }
    }

    AppScaffold { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
        // Zaglavlje sa strelicom nazad, kao „Pošalji na TV” i ostali ekrani na telefonu.
        SectionTopBar(title = stringResource(R.string.backup_send_title), onBack = onClose)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            state.fileName?.let { Body(stringResource(R.string.backup_send_file, it)) }
            when {
                state.loading -> CircularProgressIndicator()

                state.error == SendBackupError.UNREADABLE -> ErrorText(stringResource(R.string.backup_file_unreadable))

                state.error == SendBackupError.INVALID -> ErrorText(stringResource(R.string.backup_file_invalid))

                state.sent -> Body(stringResource(R.string.backup_send_done))

                else -> {
                    if (!state.sending) {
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
                        text = stringResource(R.string.backup_send_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.sending) {
                        CircularProgressIndicator()
                        Body(stringResource(R.string.transfer_sending))
                    }
                    val error = when (state.error) {
                        SendBackupError.UNREACHABLE -> stringResource(R.string.transfer_all_unreachable)
                        SendBackupError.OLD_TV -> stringResource(R.string.backup_send_old_tv)
                        SendBackupError.REFUSED -> stringResource(R.string.transfer_all_refused)
                        else -> null
                    }
                    if (needsPermission) {
                        ErrorText(stringResource(R.string.transfer_permission_needed))
                        OutlinedButton(
                            onClick = {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                                )
                            },
                        ) {
                            Text(stringResource(R.string.transfer_open_settings))
                        }
                    } else if (error != null) {
                        ErrorText(error)
                        if (state.vpnHint) {
                            Text(
                                text = stringResource(R.string.transfer_vpn_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        val detail = state.errorDetail
                        if (state.error == SendBackupError.UNREACHABLE && detail != null) {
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
                if (state.canSend) {
                    Button(onClick = viewModel::send, enabled = !state.sending && state.selected != null) {
                        Text(stringResource(R.string.transfer_send))
                    }
                }
                OutlinedButton(onClick = onClose) {
                    Text(stringResource(if (state.canSend) R.string.action_cancel else R.string.action_close))
                }
            }
        }
        }
    }
}

@Composable
private fun Body(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun ErrorText(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
}
