package com.bane23.iptvplayer.data.text

import java.text.Normalizer

/**
 * Poređenje naziva u pretrazi: mala slova, bez kvačica, „đ” kao „dj”, i nalaženje naziva kad je u
 * upitu jedno slovo pogrešno, ispušteno ili suvišno.
 */
object SearchText {
    /** Kraći upiti traže tačno poklapanje: sa jednom greškom bi odgovarali skoro svakom nazivu. */
    const val MIN_NEAR_LENGTH = 5

    private val marks = Regex("\\p{Mn}+")

    fun normalize(text: String): String =
        Normalizer.normalize(text.trim().lowercase().replace("đ", "dj"), Normalizer.Form.NFD).replace(marks, "")

    /**
     * Vrednost kolone `searchName`: [normalize] naziva, a za naziv bez ijednog slova razmak, jer prazna
     * vrednost znači da kolona još nije popunjena (kanali upisani pre nje).
     */
    fun searchColumn(name: String): String = normalize(name).ifEmpty { " " }

    /**
     * Dva dela sređenog [needle] (prva i druga polovina). Naziv koji sadrži [needle] uz jednu grešku
     * sigurno sadrži bar jedan deo bez greške, jer greška pogađa samo jednu polovinu: baza zato prvo
     * izdvoji samo takve nazive, a [near] proverava samo njih. Za upit kraći od [MIN_NEAR_LENGTH] oba
     * dela su ceo upit (tada se traži samo poklapanje bez kvačica).
     */
    fun nearParts(needle: String): Pair<String, String> {
        if (needle.length < MIN_NEAR_LENGTH) return needle to needle
        val half = needle.length / 2
        return needle.substring(0, half) to needle.substring(half)
    }

    /**
     * Da li se [needle] nalazi negde u [text] uz najviše jednu grešku (zamenjeno, ispušteno ili
     * suvišno slovo). Oba teksta treba da su već prošla kroz [normalize].
     */
    fun near(text: String, needle: String): Boolean {
        val n = needle.length
        if (n < MIN_NEAR_LENGTH || text.length < n - 1) return false
        // Približno traženje podniza: red tabele rastojanja po slovu teksta, početak može biti bilo gde.
        var previous = IntArray(n + 1) { it }
        var current = IntArray(n + 1)
        for (c in text) {
            current[0] = 0
            for (j in 1..n) {
                val swap = previous[j - 1] + if (needle[j - 1] == c) 0 else 1
                current[j] = minOf(swap, previous[j] + 1, current[j - 1] + 1)
            }
            if (current[n] <= 1) return true
            val spare = previous
            previous = current
            current = spare
        }
        return false
    }

    /**
     * Koliko je [text] blizu traženog [needle] kad ga sadrži uz jednu grešku (vidi [near]); manji broj je
     * bliži pogodak, a [NO_MATCH] znači da ga ne sadrži ni uz grešku. Bliži su delovi naziva koji imaju
     * bar onoliko slova koliko upit (u upitu fali ili je pogrešno slovo, „spidr” u „spider”) od kraćih (u
     * upitu je slovo viška, „spidr” u „spir”), a u svakoj od tih grupa oni na početku reči od onih unutar
     * reči. Oba teksta treba da su već prošla kroz [normalize].
     */
    fun nearRank(text: String, needle: String): Int {
        val n = needle.length
        if (n < MIN_NEAR_LENGTH) return NO_MATCH
        var best = NO_MATCH
        for ((tier, length) in intArrayOf(n + 1, n, n - 1).withIndex()) {
            val group = if (tier < 2) 0 else 1
            if (group * 2 >= best) break
            for (start in 0..text.length - length) {
                if (!withinOneEdit(text, start, length, needle)) continue
                val wordStart = start == 0 || !text[start - 1].isLetterOrDigit()
                best = minOf(best, group * 2 + if (wordStart) 0 else 1)
                if (best == group * 2) break
            }
        }
        return best
    }

    /** Vrednost [nearRank] kad naziv ne sadrži upit ni uz jednu grešku. */
    const val NO_MATCH = Int.MAX_VALUE

    /** Da li se deo [text] od [start] dužine [length] razlikuje od [needle] najviše za jedno slovo. */
    private fun withinOneEdit(text: String, start: Int, length: Int, needle: String): Boolean {
        val n = needle.length
        var i = 0
        var j = 0
        var edits = 0
        while (i < length && j < n) {
            if (text[start + i] == needle[j]) {
                i++
                j++
                continue
            }
            if (++edits > 1) return false
            when {
                length > n -> i++
                length < n -> j++
                else -> {
                    i++
                    j++
                }
            }
        }
        return edits + (length - i) + (n - j) <= 1
    }

    /**
     * Rezultati pretrage: prvo stavke čiji naziv sadrži [needle], a iza njih one koje ga sadrže uz
     * jednu grešku; najviše [limit]. [items] su parovi (normalizovan naziv, stavka). Stavke za koje
     * [favorite] kaže da su omiljene idu ispred svih ostalih (prvo tačni, pa približni pogoci), i
     * uzimaju se pre ograničenja broja rezultata. [exactMatch] kaže šta je tačan pogodak (podrazumevano:
     * naziv sadrži [needle]; za pretragu po rečima [wordsMatch]).
     */
    fun <T> search(
        items: List<Pair<String, T>>,
        needle: String,
        limit: Int,
        exactMatch: (name: String) -> Boolean = { needle in it },
        favorite: (T) -> Boolean = { false },
    ): List<T> {
        val favoriteExact = ArrayList<T>()
        val favoriteClose = ArrayList<Pair<Int, T>>()
        val exact = ArrayList<T>()
        val close = ArrayList<Pair<Int, T>>()
        for ((name, item) in items) {
            if (favorite(item)) {
                if (exactMatch(name)) {
                    favoriteExact += item
                    if (favoriteExact.size >= limit) return favoriteExact
                } else {
                    val rank = nearRank(name, needle)
                    if (rank != NO_MATCH) favoriteClose += rank to item
                }
                continue
            }
            // Ostali dolaze tek iza omiljenih, pa se ne traže kad je mesta već popunjeno.
            val taken = favoriteExact.size + favoriteClose.size
            if (exactMatch(name)) {
                if (taken + exact.size < limit) exact += item
            } else if (taken + exact.size < limit) {
                // Približni se skupljaju svi (ne samo prvih [limit]), da bi bliži pogoci mogli da idu napred.
                val rank = nearRank(name, needle)
                if (rank != NO_MATCH) close += rank to item
            }
        }
        // Bliži pogoci prvi (Bane, 11. 12. 2026); među jednako bliskim ostaje redosled iz spiska.
        fun List<Pair<Int, T>>.ranked() = sortedBy { it.first }.map { it.second }
        return (favoriteExact + favoriteClose.ranked() + exact + close.ranked()).take(limit)
    }

    /**
     * Reči teksta onako kako ih deli indeks reči u bazi (FTS4, tokenizer „simple”): delovi između znakova
     * koji su ASCII, a nisu slovo ni cifra. Tekst treba da je već prošao kroz [normalize].
     */
    fun words(text: String): List<String> {
        val result = ArrayList<String>()
        var start = -1
        for (i in text.indices) {
            val c = text[i]
            val separator = c.code < 128 && !c.isLetterOrDigit()
            if (separator) {
                if (start >= 0) result += text.substring(start, i)
                start = -1
            } else if (start < 0) {
                start = i
            }
        }
        if (start >= 0) result += text.substring(start)
        return result
    }

    /** Da li je svaka reč [needle] početak neke reči [name] (pogodak pretrage po rečima). */
    fun wordsMatch(name: String, needle: String): Boolean {
        val wanted = words(needle)
        if (wanted.isEmpty()) return false
        val have = words(name)
        return wanted.all { w -> have.any { it.startsWith(w) } }
    }

    /**
     * FTS4 upit za reči [needle]: svaka reč kao početak reči (`spider* man*`). Uz [prefixLength] se od
     * svake reči uzima samo toliko prvih slova (kandidati za poklapanje uz grešku). Prazno kad upit nema reči.
     */
    fun wordsQuery(needle: String, prefixLength: Int = Int.MAX_VALUE): String =
        words(needle).joinToString(" ") { "${it.take(prefixLength)}*" }

    /**
     * Spaja tačne ([exact]) i približne ([close]) pogotke tako da omiljeni idu prvi: omiljeni tačni,
     * omiljeni približni, pa ostali tačni i ostali približni. Redosled unutar grupe ostaje isti.
     */
    fun <T> favoritesFirst(exact: List<T>, close: List<T>, favorite: (T) -> Boolean): List<T> =
        exact.filter(favorite) + close.filter(favorite) + exact.filterNot(favorite) + close.filterNot(favorite)
}
