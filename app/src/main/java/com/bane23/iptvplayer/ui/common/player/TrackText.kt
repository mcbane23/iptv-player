package com.bane23.iptvplayer.ui.common.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import com.bane23.iptvplayer.player.TrackOption
import java.util.Locale

/**
 * Naziv zvuka ili titla za meni: kod jezika iz strima („en”, „hbs-srp”) se prikazuje kao naziv jezika
 * („English”, „Srpski”) na jeziku aplikacije. Sam [TrackOption.label] ostaje isti, jer se po njemu pamti izbor.
 */
fun TrackOption.displayLabel(locale: Locale = Locale.getDefault()): String {
    val code = language ?: return label
    val name = languageDisplayName(code, locale) ?: return label
    return label.split(" · ").map { if (it == code) name else it }.distinct().joinToString(" · ")
}

/**
 * Jezik aplikacije za nazive traka. Uzima se iz konfiguracije, a ne iz [Locale.getDefault], jer posle promene
 * jezika u aplikaciji podrazumevani jezik procesa na telefonu ume da ostane jezik uređaja.
 */
@Composable
@ReadOnlyComposable
fun appLocale(): Locale = LocalConfiguration.current.locales[0]

/** Naziv jezika za kod iz strima (ISO 639-1, 639-2 ili BCP 47), ili null kad jezik nije poznat. */
fun languageDisplayName(code: String, locale: Locale): String? {
    // Media3 srpski, hrvatski i bosanski zapisuje pod zajedničkim „hbs” (npr. „hbs-srp”).
    val tag = code.trim().removePrefix("hbs-").replace('_', '-')
    if (tag.isEmpty()) return null
    val parts = tag.split('-')
    val primary = parts.first().lowercase(Locale.ROOT)
    val language = if (primary.length == 3) ISO3_TO_ISO2[primary] ?: primary else primary
    val target = Locale.Builder().runCatching {
        setLanguage(language)
        parts.getOrNull(1)?.takeIf { it.length == 2 || it.length == 3 && it.all(Char::isDigit) }?.let { setRegion(it) }
        build()
    }.getOrNull() ?: return null
    // Srpski interfejs je na latinici, a podrazumevano pismo za „sr” je ćirilica.
    val shownIn = if (locale.language == "sr" && locale.script.isEmpty()) Locale.forLanguageTag("sr-Latn") else locale
    val name = target.getDisplayName(shownIn)
    if (name.isBlank() || name.equals(language, ignoreCase = true)) return null
    return name.replaceFirstChar { it.titlecase(shownIn) }
}

/** Troslovni kodovi jezika (ISO 639-2, i bibliografski oblici) u dvoslovne. */
private val ISO3_TO_ISO2: Map<String, String> by lazy {
    val map = HashMap<String, String>()
    for (two in Locale.getISOLanguages()) {
        runCatching { map[Locale.forLanguageTag(two).isO3Language] = two }
    }
    // Bibliografski kodovi koje Locale ne zna.
    mapOf(
        "alb" to "sq", "arm" to "hy", "baq" to "eu", "bur" to "my", "chi" to "zh", "cze" to "cs", "dut" to "nl",
        "fre" to "fr", "geo" to "ka", "ger" to "de", "gre" to "el", "ice" to "is", "mac" to "mk", "mao" to "mi",
        "may" to "ms", "per" to "fa", "rum" to "ro", "slo" to "sk", "tib" to "bo", "wel" to "cy", "scc" to "sr",
        "scr" to "hr",
    ).forEach { (k, v) -> map.putIfAbsent(k, v) }
    map
}
