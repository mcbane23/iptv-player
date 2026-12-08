package com.bane23.iptvplayer.ui.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.cast.CastMedia
import com.bane23.iptvplayer.data.repo.VodItem
import com.bane23.iptvplayer.ui.common.AppMessages
import com.bane23.iptvplayer.ui.common.cast.CastPickerViewModel
import com.bane23.iptvplayer.ui.common.icons.AppIcons
import com.bane23.iptvplayer.ui.common.theme.Glass
import com.bane23.iptvplayer.ui.common.theme.glass

/**
 * Slanje na TV iz spiskova (veza pre izbora sadržaja). Daje ga koren aplikacije na telefonu; kad ga
 * nema (npr. na TV-u), dugme za cast i stavke „Pusti na TV-u” se ne prikazuju.
 */
interface CastNav {
    /** Veza sa TV-om postoji u ovom trenutku. */
    fun isConnected(): Boolean

    /** Daljinski za ono što se pušta na TV-u. */
    fun openRemote()

    /** „Pusti na TV-u”: kanal, film ili epizoda ide na TV; ako veze nema, prvo se bira TV. */
    fun channel(channelId: Long, categoryId: Long?)

    fun movie(item: VodItem)

    fun episode(seriesId: Long, episodeId: Long)
}

val LocalCastNav = staticCompositionLocalOf<CastNav?> { null }

/**
 * Dugme za cast u zaglavlju. Bez veze otvara izbor TV-a i samo pravi vezu; dok je veza aktivna,
 * ikonica je u boji teme i otvara daljinski. [compact] je manje dugme za položen telefon.
 */
@Composable
fun MobileCastButton(compact: Boolean = false) {
    val nav = LocalCastNav.current ?: return
    val picker: CastPickerViewModel = hiltViewModel()
    val state by picker.state.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    val connected = state.deviceName != null
    val description = if (connected) {
        stringResource(R.string.cast_connected_to, state.deviceName.orEmpty())
    } else {
        stringResource(R.string.cast_connect_title)
    }
    val onClick: () -> Unit = {
        if (connected) {
            nav.openRemote()
        } else {
            open = true
        }
    }
    val icon = if (connected) AppIcons.CastConnected else AppIcons.Cast
    val tint = if (connected) MaterialTheme.colorScheme.primary else LocalContentColor.current
    if (compact) {
        Box(
            modifier = Modifier
                .size(COMPACT_ICON)
                .clip(CircleShape)
                .clickable(onClickLabel = description, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(imageVector = icon, contentDescription = description, tint = tint, modifier = Modifier.size(20.dp))
        }
    } else {
        IconButton(onClick = onClick) {
            Icon(imageVector = icon, contentDescription = description, tint = tint)
        }
    }
    if (open) {
        MobileCastDialog(
            media = null,
            onStarted = { open = false },
            onDismiss = {
                picker.cancelConnect()
                open = false
            },
            viewModel = picker,
        )
    }
}

/**
 * Traka iznad donjeg menija dok je veza sa TV-om aktivna, u svim karticama. Dodir otvara daljinski,
 * „Prekini” gasi vezu.
 */
@Composable
fun MobileCastBar() {
    val nav = LocalCastNav.current ?: return
    val picker: CastPickerViewModel = hiltViewModel()
    val state by picker.state.collectAsStateWithLifecycle()
    val device = state.deviceName ?: return
    Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(Glass.PillShape)
                .glass(Glass.PillShape, strong = true)
                .clickable(onClick = nav::openRemote)
                .height(52.dp)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = AppIcons.CastConnected,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
            ) {
                Text(
                    text = stringResource(R.string.cast_connected_to, device),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = state.media?.title ?: stringResource(R.string.cast_connected_pick),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = picker::disconnect) { Text(stringResource(R.string.cast_disconnect_short)) }
        }
    }
}

/**
 * Umesto plejera na telefonu: izabrani sadržaj ide na TV. Kad je veza već tu, šalje se odmah;
 * inače se prvo bira TV. [onStarted] otvara daljinski, [onCancel] vraća na spisak.
 */
@Composable
fun MobileCastHandoff(
    media: suspend (CastPickerViewModel) -> CastMedia?,
    onStarted: () -> Unit,
    onCancel: () -> Unit,
    viewModel: CastPickerViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    // Odluka se donosi jednom, pri otvaranju: kasniji prekid veze ne menja šta ovaj ekran radi.
    val connected = remember { viewModel.state.value.deviceName != null }
    AppScaffold { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }
    }
    if (connected) {
        LaunchedEffect(Unit) {
            val current = media(viewModel)
            if (current == null) {
                AppMessages.show(context, R.string.cast_no_source)
                onCancel()
            } else {
                viewModel.play(current)
                onStarted()
            }
        }
    } else {
        MobileCastDialog(
            media = { media(viewModel) },
            onStarted = onStarted,
            onDismiss = {
                viewModel.cancelConnect()
                onCancel()
            },
            viewModel = viewModel,
        )
    }
}

/** Prva stavka menija na dugi pritisak za kanal, film ili epizodu. */
@Composable
fun PlayOnTvMenuItem(onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(R.string.cast_play_on_tv)) },
        leadingIcon = { Icon(AppIcons.Cast, contentDescription = null) },
        onClick = onClick,
    )
}

/** „Pusti na TV-u” za poster: samo film (serija nema jednu stvar za puštanje). */
@Composable
fun playOnTv(series: Boolean, item: VodItem): (() -> Unit)? {
    val nav = LocalCastNav.current ?: return null
    return if (series) null else ({ nav.movie(item) })
}
