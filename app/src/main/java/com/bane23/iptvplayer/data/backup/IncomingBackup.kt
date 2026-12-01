package com.bane23.iptvplayer.data.backup

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * TV: fajl izvoza koji je telefon poslao preko kućne mreže, dok ga ekran za uvoz ne preuzme. Tako TV
 * uvozi i fajl sa drugog uređaja, bez dozvole za čitanje tuđih fajlova.
 */
@Singleton
class IncomingBackup @Inject constructor() {
    private val _text = MutableStateFlow<String?>(null)

    /** Tekst primljenog fajla koji još niko nije preuzeo, ili null. */
    val text: StateFlow<String?> = _text.asStateFlow()

    fun offer(text: String) {
        _text.value = text
    }

    /** Preuzima primljeni fajl; posle toga ga nema. */
    fun take(): String? = _text.getAndSet(null)
}

private fun <T> MutableStateFlow<T>.getAndSet(value: T): T {
    while (true) {
        val current = this.value
        if (compareAndSet(current, value)) return current
    }
}
