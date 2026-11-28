package com.bane23.iptvplayer.ui.common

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

/** Stanje podataka zabeleženo pri pokretanju procesa, pre nego što se baza otvori. */
object FirstRun {
    /** Ime fajla baze; isto koristi i Room u AppModule. */
    const val DATABASE_NAME = "iptv.db"

    /** Baza je već postojala: aplikacija je ranije korišćena na ovom uređaju i podaci nisu obrisani. */
    @Volatile
    var hadData: Boolean = true
}

/**
 * Da li je aplikacija već korišćena na ovom uređaju. Takvi korisnici napomenu ne dobijaju u dijalogu
 * (vide je u O aplikaciji); dijalog dobija nova instalacija, kao i aplikacija čiji su podaci obrisani,
 * jer tada baza još ne postoji.
 */
fun installedBefore(): Boolean = FirstRun.hadData
