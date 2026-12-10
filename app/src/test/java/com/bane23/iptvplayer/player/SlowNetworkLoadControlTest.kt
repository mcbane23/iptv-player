package com.bane23.iptvplayer.player

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.analytics.PlayerId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

@UnstableApi
class SlowNetworkLoadControlTest {
    /** Plejer zove ove metode čim se napravi; podrazumevane metode interfejsa bez prosleđivanja bacaju grešku. */
    @Test
    fun `forwards methods the player calls on creation`() {
        val control = SlowNetworkLoadControl.create(50_000, 50_000, 2_500, 5_000, maxBytes = 48 * 1024 * 1024)
        val id = PlayerId.UNSET
        control.onPrepared(id)
        assertNotNull(control.getAllocator(id))
        assertEquals(0L, control.getBackBufferDurationUs(id))
        assertEquals(false, control.retainBackBufferFromKeyframe(id))
        control.onStopped(id)
        control.onReleased(id)
    }
}
