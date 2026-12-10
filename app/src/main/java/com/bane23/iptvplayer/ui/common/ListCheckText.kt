package com.bane23.iptvplayer.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.data.repo.CheckLevel
import com.bane23.iptvplayer.data.repo.ListCheck
import com.bane23.iptvplayer.data.repo.ListStats
import java.text.NumberFormat
import java.text.DateFormat
import java.util.Date

/** Broj sa razdvajanjem hiljada po jeziku uređaja (1.240). */
fun formatCount(value: Int): String = NumberFormat.getIntegerInstance().format(value)

/** Datum na kartici liste, svuda isti (npr. „10. 12. 2026.”): osvežavanje, istek naloga, kraj vodiča. */
fun formatListDate(timeMs: Long): String =
    DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(timeMs))

/** Datum i vreme na kartici liste, u istom obliku datuma kao [formatListDate]. */
fun formatListDateTime(timeMs: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(timeMs))

/**
 * Pločice za karticu liste: naslov i vrednost. Filmovi i serije samo kad se znaju (Xtream, posle
 * prvog učitavanja spiska); vodič uvek, i kad nije učitan.
 */
@Composable
fun ListStats.tiles(): List<Pair<String, String>> = buildList {
    movies?.let { add(stringResource(R.string.playlist_stat_movies) to formatCount(it)) }
    series?.let { add(stringResource(R.string.playlist_stat_series) to formatCount(it)) }
    if (radio > 0) add(stringResource(R.string.playlist_stat_radio) to formatCount(radio))
    val until = guideUntil
    if (until == null) {
        add(stringResource(R.string.playlist_stat_guide) to stringResource(R.string.playlist_stat_guide_none))
    } else {
        add(stringResource(R.string.playlist_stat_guide_until) to formatListDate(until))
        add(
            stringResource(R.string.playlist_stat_guide_channels) to
                stringResource(R.string.playlist_stat_percent, formatCount(guideChannels), guidePercent),
        )
    }
}

/** Oznaka koraka provere: kvačica, upozorenje, greška ili crtica za preskočeno. */
fun CheckLevel.mark(): String = when (this) {
    CheckLevel.OK -> "✓"
    CheckLevel.WARN -> "⚠"
    CheckLevel.FAIL -> "✗"
    CheckLevel.SKIPPED -> "–"
}

/** Koraci provere liste kao redovi teksta (oznaka, naslov i objašnjenje), redom kako su rađeni. */
@Composable
fun ListCheck.lines(): List<Pair<CheckLevel, String>> = buildList {
    // Server
    val server = when {
        serverLevel == CheckLevel.SKIPPED -> stringResource(R.string.check_server_file)
        serverLevel == CheckLevel.FAIL -> stringResource(R.string.check_server_fail)
        serverLevel == CheckLevel.WARN -> stringResource(R.string.check_server_slow, serverMs ?: 0L)
        else -> stringResource(R.string.check_server_ok, serverMs ?: 0L)
    }
    add(serverLevel to server)
    // Nalog
    if (accountLevel != CheckLevel.SKIPPED) {
        val parts = mutableListOf(
            stringResource(if (accountLevel == CheckLevel.FAIL) R.string.check_account_fail else R.string.check_account_ok),
        )
        accountExpiresAt?.let { parts += stringResource(R.string.check_account_until, formatListDate(it)) }
        val max = maxConnections
        val active = activeConnections
        if (max != null && active != null) parts += stringResource(R.string.check_account_connections, active, max)
        add(accountLevel to parts.joinToString(" · "))
    }
    // Spisak
    val contents = listOfNotNull(
        pluralStringResource(R.plurals.channel_count, stats.channels, stats.channels),
        stats.movies?.let { pluralStringResource(R.plurals.movie_count, it, formatCount(it)) },
        stats.series?.let { pluralStringResource(R.plurals.series_count, it, formatCount(it)) },
    ).joinToString(" · ")
    add(contentsLevel to stringResource(R.string.check_contents, contents))
    // Vodič
    val until = stats.guideUntil
    val guide = if (guideLevel == CheckLevel.FAIL || until == null) {
        stringResource(R.string.check_guide_none)
    } else {
        stringResource(R.string.check_guide, formatListDate(until), formatCount(stats.guideChannels), formatCount(stats.channels))
    }
    add(guideLevel to guide)
    // Probno puštanje
    val channel = streamChannel.orEmpty()
    val seconds = streamMs?.let { String.format(LocalConfiguration.current.locales[0], "%.1f", it / 1000.0) }.orEmpty()
    val stream = when (streamLevel) {
        CheckLevel.SKIPPED -> stringResource(R.string.check_stream_busy)
        CheckLevel.FAIL -> if (channel.isEmpty()) stringResource(R.string.check_stream_none) else stringResource(R.string.check_stream_fail, channel)
        CheckLevel.WARN -> stringResource(R.string.check_stream_slow, channel, seconds)
        CheckLevel.OK -> stringResource(R.string.check_stream_ok, channel, seconds)
    }
    add(streamLevel to stream)
}
