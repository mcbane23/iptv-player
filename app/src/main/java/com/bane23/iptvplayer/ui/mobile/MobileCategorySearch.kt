package com.bane23.iptvplayer.ui.mobile

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.remember
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.ui.common.icons.AppIcons
import com.bane23.iptvplayer.ui.common.theme.Glass
import com.bane23.iptvplayer.ui.common.theme.glass

/** Lupa uz Redosled i Filter: otvara pretragu samo u izabranoj kategoriji (Bane, 16. 12. 2026). */
@Composable
internal fun CategorySearchButton(active: Boolean, onClick: () -> Unit, compact: Boolean = false) {
    IconButton(onClick = onClick, modifier = if (compact) Modifier.size(COMPACT_ICON) else Modifier) {
        Icon(
            imageVector = AppIcons.Search,
            contentDescription = stringResource(R.string.vod_search_in_category),
            modifier = if (compact) Modifier.size(20.dp) else Modifier,
            tint = if (active) MaterialTheme.colorScheme.primary else androidx.compose.material3.LocalContentColor.current,
        )
    }
}

/**
 * Polje pretrage u kategoriji: mreža ispod se sužava dok se kuca. Pri otvaranju dobija fokus i
 * tastaturu; X briše tekst i zatvara polje. [detail] je naziv kategorije i broj pronađenih naslova.
 */
@Composable
internal fun CategorySearchField(
    query: String,
    onQuery: (String) -> Unit,
    category: String,
    detail: String?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        modifier = modifier
            .height(40.dp)
            .clip(Glass.RowShape)
            .glass()
            .border(1.5.dp, colors.primary, Glass.RowShape)
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AppIcons.Search, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (query.isEmpty()) {
                Text(
                    text = stringResource(R.string.vod_search_in_named, category),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus),
            )
        }
        if (query.isNotEmpty() && detail != null) {
            Text(
                text = detail,
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        IconButton(onClick = onClose, modifier = Modifier.size(COMPACT_ICON + 8.dp)) {
            Icon(
                imageVector = AppIcons.Close,
                contentDescription = stringResource(R.string.vod_search_clear),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * Polje za traženje kategorije po nazivu, nisko da stane iznad spiska kategorija na položenom
 * telefonu (Filmovi, Serije i Uživo). X briše upisan tekst.
 */
@Composable
internal fun CategoryFilterField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(Glass.RowShape)
            .glass()
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AppIcons.Search, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp, end = if (value.isEmpty()) 12.dp else 0.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) {
                Text(
                    text = stringResource(R.string.search_categories),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            IconButton(onClick = { onChange("") }, modifier = Modifier.size(COMPACT_ICON + 8.dp)) {
                Icon(
                    imageVector = AppIcons.Close,
                    contentDescription = stringResource(R.string.vod_search_clear),
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
