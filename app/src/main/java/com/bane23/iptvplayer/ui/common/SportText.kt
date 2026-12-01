package com.bane23.iptvplayer.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.data.epg.SportEvent
import com.bane23.iptvplayer.data.epg.SportKind
import java.util.Calendar

/** Naziv vrste sporta za čip i red utakmice. */
@Composable
fun SportKind.label(): String = stringResource(
    when (this) {
        SportKind.FOOTBALL -> R.string.sport_kind_football
        SportKind.BASKETBALL -> R.string.sport_kind_basketball
        SportKind.TENNIS -> R.string.sport_kind_tennis
        SportKind.VOLLEYBALL -> R.string.sport_kind_volleyball
        SportKind.HANDBALL -> R.string.sport_kind_handball
        SportKind.WATER_POLO -> R.string.sport_kind_water_polo
        SportKind.HOCKEY -> R.string.sport_kind_hockey
        SportKind.OTHER -> R.string.sport_kind_other
    },
)

/** Početak dana (ponoć po vremenu uređaja) u kom je trenutak [timeMs]. */
fun dayStart(timeMs: Long): Long = Calendar.getInstance().apply {
    timeInMillis = timeMs
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

/** „Danas”, „Sutra”, pa „sre 3. 12.” (početnim velikim slovom). */
@Composable
fun sportDayLabel(day: Long, now: Long): String {
    val today = dayStart(now)
    val tomorrow = dayStart(today + DAY_MS + DAY_MS / 2)
    return when (day) {
        today -> stringResource(R.string.sport_today)
        tomorrow -> stringResource(R.string.sport_tomorrow)
        else -> formatShortDay(day).replaceFirstChar { it.titlecase() }
    }
}

/** Izbor u odeljku Sport: dani sa utakmicama, sportovi tog dana i utakmice koje se vide. */
data class SportView(
    val days: List<Long>,
    val day: Long?,
    val kinds: List<SportKind>,
    val kind: SportKind?,
    val shown: List<SportEvent>,
)

/**
 * Utakmice koje se još nisu završile, za izabrani dan ([day], ili prvi dan sa utakmicama) i sport ([kind],
 * null = svi). Sport koji tog dana nema utakmica se ne nudi.
 */
fun sportView(events: List<SportEvent>, now: Long, day: Long?, kind: SportKind?): SportView {
    val upcoming = events.filter { it.stopMs > now }
    val days = upcoming.map { dayStart(maxOf(it.startMs, now)) }.distinct().sorted()
    val chosenDay = day?.takeIf { it in days } ?: days.firstOrNull()
    val ofDay = upcoming.filter { dayStart(maxOf(it.startMs, now)) == chosenDay }
    val kinds = ofDay.map { it.info.kind }.distinct().sortedBy { it.ordinal }
    val chosenKind = kind?.takeIf { it in kinds }
    val shown = if (chosenKind == null) ofDay else ofDay.filter { it.info.kind == chosenKind }
    return SportView(days, chosenDay, kinds, chosenKind, shown)
}

private const val DAY_MS = 24 * 60 * 60_000L
