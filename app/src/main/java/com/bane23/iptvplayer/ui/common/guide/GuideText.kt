package com.bane23.iptvplayer.ui.common.guide

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.data.repo.EpgStatus
import com.bane23.iptvplayer.domain.NowNext
import com.bane23.iptvplayer.domain.Program
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Vreme u obliku koji je podešen na uređaju (npr. 20:15). */
fun formatTime(timeMs: Long): String = TimeFormat.format(timeMs)

/**
 * Pravljenje formata vremena je skupo (na TV-u ~0,7 ms), a poziva se za svaki red kanala pri listanju.
 * Format se zato pravi jednom i iznova samo kad se promeni jezik ili vremenska zona uređaja.
 */
private object TimeFormat {
    private var locale: Locale? = null
    private var zone: TimeZone? = null
    private var format: DateFormat? = null

    @Synchronized
    fun format(timeMs: Long): String {
        val currentLocale = Locale.getDefault()
        val currentZone = TimeZone.getDefault()
        val cached = format
        val usable = if (cached != null && currentLocale == locale && currentZone == zone) {
            cached
        } else {
            DateFormat.getTimeInstance(DateFormat.SHORT, currentLocale).also {
                it.timeZone = currentZone
                format = it
                locale = currentLocale
                zone = currentZone
            }
        }
        return usable.format(Date(timeMs))
    }
}

/**
 * Širina kolone sa vremenom u rasporedu (vreme pa naziv emisije): koliko zauzima najšire vreme u formatu
 * uređaja, plus razmak. Sa 12-časovnim satom („10:45 PM”) nepromenljiva širina je odsecala „PM” i
 * lepila vreme uz naziv.
 */
@Composable
fun timeColumnWidth(style: TextStyle, gap: Dp = 8.dp): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // Jezik iz konfiguracije: pri promeni jezika aplikacije širina se meri iznova.
    val locale = LocalConfiguration.current.locales[0]
    return remember(style, gap, locale, density) {
        val widest = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 22)
            set(java.util.Calendar.MINUTE, 58)
        }.timeInMillis
        val width = measurer.measure(formatTime(widest), style).size.width
        with(density) { width.toDp() } + gap
    }
}

/** Dan i vreme, za početak prozora vodiča (npr. ned 20:00). */
fun formatDayTime(timeMs: Long): String {
    val date = Date(timeMs)
    val day = java.text.SimpleDateFormat("EEE", java.util.Locale.getDefault()).format(date)
    return "$day ${formatTime(timeMs)}"
}

fun Program.timeRange(): String = "${formatTime(startMs)} – ${formatTime(stopMs)}"

/** Naziv tekuće emisije i do kada traje (npr. „Dnevnik · do 21:00”), za red kanala u listi. */
@Composable
fun nowUntil(title: String, stopMs: Long?): String =
    if (stopMs == null) title else stringResource(R.string.epg_until, title, formatTime(stopMs))

/** Vreme emisije i koliko je još ostalo (npr. „20:30 – 21:00 · još 18 min”). Bez ostatka kad emisija ne traje. */
@Composable
fun Program.timeRangeLeft(nowMs: Long): String {
    val left = ((stopMs - nowMs + 59_999) / 60_000).toInt()
    return if (nowMs < startMs || left <= 0) timeRange() else stringResource(R.string.epg_time_left, timeRange(), left)
}

/** Red „Sada: …” za plejer, ili null ako nema podataka. */
@Composable
fun NowNext.nowLine(): String? = now?.let { stringResource(R.string.epg_now, it.timeRange(), it.title) }

/** Red „Sledeće: …” za plejer, ili null ako nema podataka. */
@Composable
fun NowNext.nextLine(): String? = next?.let { stringResource(R.string.epg_next, formatTime(it.startMs), it.title) }

/**
 * Koliko je minuta emisije prošlo i koliko još traje, u trenutku [now]. Preostalo se zaokružuje
 * naviše, da pred kraj ne piše „još 0 min”. Null kad emisija u tom trenutku ne traje.
 */
fun programMinutes(startMs: Long, stopMs: Long, now: Long): Pair<Int, Int>? {
    if (now < startMs || now >= stopMs) return null
    val elapsed = ((now - startMs) / 60_000L).toInt()
    val left = ((stopMs - now + 59_999L) / 60_000L).toInt()
    return elapsed to left
}

/**
 * Jedan red ispod trake emisije u plejeru: „još 35 min · Sledeće 12:30: …”. Početak i kraj emisije
 * već stoje na traci, pa se ovde ne ponavlja koliko je prošlo. Null kad nema nijednog podatka.
 */
@Composable
fun NowNext.infoLines(nowMs: Long): String? {
    val left = now?.let { programMinutes(it.startMs, it.stopMs, nowMs) }
        ?.let { (_, minutes) -> stringResource(R.string.home_now_left, minutes) }
    return listOfNotNull(left, nextLine()).takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

/** Poruka o stanju vodiča koja se prikazuje ispod naslova ekrana. */
@Composable
fun EpgStatus.message(): String = when {
    loading -> stringResource(R.string.guide_loading)
    noSource -> stringResource(R.string.guide_no_source)
    error != null -> stringResource(R.string.guide_failed, error)
    refreshedAt != null -> stringResource(
        R.string.guide_refreshed_at,
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(refreshedAt)),
    )
    else -> stringResource(R.string.guide_not_loaded)
}
