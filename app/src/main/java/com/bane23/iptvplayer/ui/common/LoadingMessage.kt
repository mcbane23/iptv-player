package com.bane23.iptvplayer.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.ui.common.theme.OnBackground
import kotlinx.coroutines.delay

/**
 * Točkić i „Učitavanje…” u sredini mesta gde treba da bude sadržaj, dok se sadržaj čita iz baze (Bane,
 * 13. 12. 2026: aplikacija ne sme da izgleda zaglavljeno). Pojavljuje se tek posle [LOADING_DELAY_MS], da
 * brzo čitanje ne trepne porukom. Isti izgled kao poruka pri učitavanju filmova (VodLoading), bez pozadine
 * i efekata, pa je lagan i na TV-u i radi u oba izgleda.
 */
@Composable
fun LoadingMessage(modifier: Modifier = Modifier) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LOADING_DELAY_MS)
        shown = true
    }
    if (!shown) return
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(
            color = accent,
            trackColor = accent.copy(alpha = 0.18f),
            strokeWidth = 4.dp,
            modifier = Modifier.size(44.dp),
        )
        BasicText(
            text = stringResource(R.string.loading_data),
            style = TextStyle(color = OnBackground, fontSize = 17.sp, textAlign = TextAlign.Center),
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}

/** Posle koliko se poruka pojavi (Bane izabrao pola sekunde). */
const val LOADING_DELAY_MS = 500L
