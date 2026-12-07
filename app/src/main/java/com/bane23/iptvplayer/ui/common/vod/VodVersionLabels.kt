package com.bane23.iptvplayer.ui.common.vod

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.data.repo.VodVersion
import com.bane23.iptvplayer.ui.common.versionLanguageName

/**
 * Oznake verzija filma ili serije za izbor na ekranu detalja, istim redom kao [versions]: jezik i kvalitet,
 * kratko („EN · 4K”, za čipove i dugme) ili sa nazivom jezika („Engleski · 4K”, za spisak). Verzije iste
 * oznake dobijaju naziv kategorije (u spisku) ili redni broj (kratko), da se razlikuju.
 */
@Composable
fun versionLabels(versions: List<VodVersion>, long: Boolean): List<String> {
    val ultra = stringResource(R.string.vod_version_quality_4k)
    val hd = stringResource(R.string.vod_version_quality_hd)
    val exYu = stringResource(R.string.vod_version_language_exyu)
    val base = versions.map { version ->
        val language = version.language?.let { code ->
            when {
                long -> versionLanguageName(code)
                code == "EXYU" -> exYu
                else -> code
            }
        }
        listOfNotNull(language, if (version.ultraHd) ultra else hd).joinToString(" · ")
    }
    val counts = base.groupingBy { it }.eachCount()
    val seen = HashMap<String, Int>()
    return base.mapIndexed { index, label ->
        if ((counts[label] ?: 0) < 2) return@mapIndexed label
        val number = (seen[label] ?: 0) + 1
        seen[label] = number
        val category = versions[index].category
        if (long && !category.isNullOrBlank()) "$label · $category" else "$label ($number)"
    }
}
