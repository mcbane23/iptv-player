package com.bane23.iptvplayer.ui.common.guide

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bane23.iptvplayer.domain.Channel

/**
 * „Poveži vodič” kanal po kanal: spisak kanala bez programa uzet u trenutku pokretanja i koji je od
 * njih sada otvoren. Spisak se ne menja dok traje, da se redni broj ne pomera posle svakog povezivanja.
 */
@Stable
class GuideLinkFlowState(
    /** Posle završetka (Nazad ili poslednji kanal): broj kanala bez programa se računa iznova. */
    private val onFinish: () -> Unit,
    /** Prošli su svi kanali. */
    private val onDone: () -> Unit,
) {
    private var channels by mutableStateOf<List<Channel>>(emptyList())
    private var index by mutableIntStateOf(0)

    val current: Channel? get() = channels.getOrNull(index)

    fun start(list: List<Channel>) {
        if (list.isEmpty()) return
        channels = list
        index = 0
    }

    fun next() {
        if (index + 1 < channels.size) {
            index++
        } else {
            finish()
            onDone()
        }
    }

    fun finish() {
        channels = emptyList()
        index = 0
        onFinish()
    }

    /** Podaci za prozor povezivanja; [markNoGuide] skida kanal sa spiska bez programa. */
    fun flow(markNoGuide: (Channel) -> Unit): EpgLinkFlow? {
        val channel = current ?: return null
        return EpgLinkFlow(
            position = index + 1,
            total = channels.size,
            onNext = ::next,
            onNoGuide = {
                markNoGuide(channel)
                next()
            },
        )
    }
}
