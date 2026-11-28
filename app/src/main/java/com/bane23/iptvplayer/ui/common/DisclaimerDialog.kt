package com.bane23.iptvplayer.ui.common

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bane23.iptvplayer.R

/**
 * Napomena pri prvom pokretanju nove instalacije: aplikacija je samo plejer, bez ikakvog sadržaja.
 * Ne zatvara se dodirom pored ni tasterom Nazad, nego samo jednim od dva dugmeta.
 */
@Composable
fun DisclaimerDialog(onAccept: () -> Unit, onClose: () -> Unit) {
    UpdateAlert(
        AlertContent(
            title = stringResource(R.string.disclaimer_title),
            text = stringResource(R.string.disclaimer_text),
            confirm = stringResource(R.string.disclaimer_accept) to onAccept,
            onDismiss = {},
            dismiss = stringResource(R.string.disclaimer_close) to onClose,
        ),
    )
}

/**
 * Da li je aplikacija bila instalirana i pre ove verzije. Takvi korisnici napomenu ne dobijaju u
 * dijalogu (vide je u O aplikaciji); dijalog je samo za nove instalacije, kod kojih je vreme
 * instalacije isto kao vreme poslednjeg ažuriranja.
 */
fun installedBefore(context: Context): Boolean = runCatching {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    info.firstInstallTime != info.lastUpdateTime
}.getOrDefault(false)
