package com.bane23.iptvplayer.ui.mobile

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** Koliko prst mora da pređe da bi prevlačenje promenilo sekciju. */
private val SwipeDistance = 56.dp

/** Trajanje klizanja nove sekcije (Bane: kratko klizanje). */
private const val SLIDE_MS = 200

/**
 * Za pređeni put prsta vraća korak: 1 = sledeća sekcija (prevlačenje levo ili gore),
 * -1 = prethodna (desno ili dole), 0 = premalo za promenu.
 */
internal fun swipeStep(distance: Float, threshold: Float): Int = when {
    distance <= -threshold -> 1
    distance >= threshold -> -1
    else -> 0
}

/** Indeks susedne sekcije za korak [step]; na krajevima ostaje ista (ne ide ukrug). */
internal fun neighborIndex(current: Int, size: Int, step: Int): Int =
    if (current < 0 || size == 0) current else (current + step).coerceIn(0, size - 1)

/**
 * Prevlačenje prsta menja sekciju: vodoravno (uspravan telefon) ili uspravno (bočna traka u
 * položenom). Dodir bez prevlačenja i dalje stiže do dugmadi ispod, a vodoravni redovi u sadržaju
 * sami troše svoje prevlačenje pre ovog.
 */
internal fun Modifier.swipeToSwitch(vertical: Boolean, onStep: (Int) -> Unit): Modifier = composed {
    val step by rememberUpdatedState(onStep)
    val threshold = with(LocalDensity.current) { SwipeDistance.toPx() }
    pointerInput(vertical, threshold) {
        var total = 0f
        val finish = {
            swipeStep(total, threshold).takeIf { it != 0 }?.let { step(it) }
            total = 0f
        }
        if (vertical) {
            detectVerticalDragGestures(
                onDragStart = { total = 0f },
                onDragEnd = finish,
                onDragCancel = { total = 0f },
            ) { change, amount ->
                change.consume()
                total += amount
            }
        } else {
            detectHorizontalDragGestures(
                onDragStart = { total = 0f },
                onDragEnd = finish,
                onDragCancel = { total = 0f },
            ) { change, amount ->
                change.consume()
                total += amount
            }
        }
    }
}

/**
 * Nova sekcija kratko uklizi u smeru kretanja: uspravno sa strane, položeno odozgo ili odozdo
 * (kao bočna traka). [indexOf] daje mesto sekcije u traci.
 */
internal fun <T> AnimatedContentTransitionScope<T>.tabSlide(vertical: Boolean, indexOf: (T) -> Int): ContentTransform {
    val forward = indexOf(targetState) >= indexOf(initialState)
    val sign = if (forward) 1 else -1
    val spec = tween<androidx.compose.ui.unit.IntOffset>(SLIDE_MS)
    val fade = tween<Float>(SLIDE_MS)
    return if (vertical) {
        (slideInVertically(spec) { sign * it / 4 } + fadeIn(fade)) togetherWith
            (slideOutVertically(spec) { -sign * it / 4 } + fadeOut(fade))
    } else {
        (slideInHorizontally(spec) { sign * it / 4 } + fadeIn(fade)) togetherWith
            (slideOutHorizontally(spec) { -sign * it / 4 } + fadeOut(fade))
    }
}
