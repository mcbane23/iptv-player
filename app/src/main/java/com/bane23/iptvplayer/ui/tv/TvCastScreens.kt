package com.bane23.iptvplayer.ui.tv

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import com.bane23.iptvplayer.ui.tv.text.Text
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.cast.IncomingTransfer
import com.bane23.iptvplayer.data.cast.CastPairing
import kotlinx.coroutines.delay
import com.bane23.iptvplayer.ui.common.theme.Glass
import com.bane23.iptvplayer.ui.common.theme.glass

/** Kod za prvo povezivanje telefona, preko bilo kog ekrana. Sklanja se sam kad kod istekne. */
@Composable
fun TvCastPairingCode(code: String?, onExpired: () -> Unit, modifier: Modifier = Modifier) {
    if (code == null) return
    LaunchedEffect(code) {
        delay(CastPairing.VALID_MS)
        onExpired()
    }
    Column(
        modifier = modifier
            .padding(horizontal = 48.dp, vertical = 27.dp)
            .glass(Glass.CardShape, strong = true)
            .padding(horizontal = 28.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.cast_tv_code_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = code.toList().joinToString("  "),
            style = MaterialTheme.typography.displayMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** Obaveštenje preko bilo kog ekrana dok stižu podešavanja sa telefona; ishod se sklanja sam. */
@Composable
fun TvIncomingTransfer(transfer: IncomingTransfer?, onDone: () -> Unit, modifier: Modifier = Modifier) {
    if (transfer == null) return
    val result = transfer.result
    LaunchedEffect(result) {
        if (result != null) {
            delay(TRANSFER_RESULT_MS)
            onDone()
        }
    }
    Column(
        modifier = modifier
            .padding(horizontal = 48.dp, vertical = 27.dp)
            .glass(Glass.CardShape, strong = true)
            .padding(horizontal = 28.dp, vertical = 20.dp),
    ) {
        Text(
            text = stringResource(R.string.transfer_tv_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = when {
                result != null -> stringResource(R.string.transfer_summary, result.added, result.existing, result.failed)
                transfer.total > 0 ->
                    stringResource(R.string.transfer_tv_working, transfer.step.coerceAtLeast(1), transfer.total)
                else -> stringResource(R.string.transfer_tv_applying)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

private const val TRANSFER_RESULT_MS = 8_000L
