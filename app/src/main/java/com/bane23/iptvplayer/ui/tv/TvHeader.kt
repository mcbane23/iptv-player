package com.bane23.iptvplayer.ui.tv

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import com.bane23.iptvplayer.ui.tv.text.Text
import com.bane23.iptvplayer.ui.common.rememberClockText

/**
 * Sat u gornjem desnom uglu TV ekrana, u visini naslova. [overImage]: sat stoji preko slike (Početna),
 * pa je svetliji i ima senku da se čita i preko svetlog dela slike.
 */
@Composable
fun TvClock(modifier: Modifier = Modifier, overImage: Boolean = false) {
    val clock by rememberClockText()
    Text(
        text = clock,
        style = if (overImage) {
            MaterialTheme.typography.titleLarge.copy(
                shadow = Shadow(color = Color.Black.copy(alpha = 0.85f), offset = Offset(0f, 2f), blurRadius = 10f),
            )
        } else {
            MaterialTheme.typography.titleLarge
        },
        color = if (overImage) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier = modifier,
    )
}

/** Naslov ekrana levo i sat desno. */
@Composable
fun TvHeader(title: String, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        TvClock(modifier = Modifier.padding(start = 24.dp))
    }
}
