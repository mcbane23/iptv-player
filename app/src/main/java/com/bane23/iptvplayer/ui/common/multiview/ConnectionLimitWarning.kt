package com.bane23.iptvplayer.ui.common.multiview

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.ui.common.theme.Glass

/**
 * Upozorenje da je pušteno više kanala nego što nalog kod provajdera dozvoljava. Ništa ne zabranjuje.
 * Pločica je kao kratke poruke (boja površine iz teme, staklena ivica), a tekst je u boji greške iz teme.
 */
@Composable
fun ConnectionLimitWarning(limit: Int, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    BasicText(
        text = pluralStringResource(R.plurals.multiview_connection_limit, limit, limit),
        style = MaterialTheme.typography.bodyMedium.copy(color = colors.error, textAlign = TextAlign.Center),
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .padding(12.dp)
            .background(colors.surfaceVariant.copy(alpha = Glass.SIDE_PANEL), Glass.RowShape)
            .border(1.dp, Glass.Border, Glass.RowShape)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}
