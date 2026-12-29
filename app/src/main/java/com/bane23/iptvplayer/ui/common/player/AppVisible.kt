package com.bane23.iptvplayer.ui.common.player

import android.app.Activity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner

/**
 * Da li je aplikacija i dalje na ekranu kad ekran plejera dobije ON_STOP: tada se zatvara samo taj ekran
 * (npr. Nazad u spisak), a ne cela aplikacija. Kad aplikacija ode u pozadinu, aktivnost je tada već zaustavljena.
 */
fun Activity?.appVisible(): Boolean =
    (this as? LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) == true
