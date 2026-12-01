package com.bane23.iptvplayer.ui.tv

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

/**
 * Da li se vidi okvir margina ekrana. Pali ga Podešavanja dok je fokus na stavci „Margine ekrana”,
 * a crta ga koren TV-a ([TvScreenMarginFrame]), da okvir pokrije tačno ono što margine ostavljaju.
 */
object ScreenMarginPreview {
    var visible by mutableStateOf(false)
}

/**
 * Ostavlja [percent] procenata širine i visine prazno uz svaku ivicu, a sadržaj crta u ostatku.
 * Ništa se ne crta van tog dela: inače redovi koji idu do desne ivice, i sadržaj koji raširen bočni
 * meni gura udesno, izlaze preko margine (Bane). Za 0% ili kad veličina nije ograničena, ne menja ništa.
 */
fun Modifier.screenMargin(percent: Int): Modifier = if (percent <= 0) {
    this
} else {
    layout { measurable, constraints ->
        if (!constraints.hasBoundedWidth || !constraints.hasBoundedHeight) {
            val placeable = measurable.measure(constraints)
            return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        }
        val dx = constraints.maxWidth * percent / 100
        val dy = constraints.maxHeight * percent / 100
        val inner = Constraints.fixed(
            (constraints.maxWidth - 2 * dx).coerceAtLeast(0),
            (constraints.maxHeight - 2 * dy).coerceAtLeast(0),
        )
        val placeable = measurable.measure(inner)
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(dx, dy) }
    }.clipToBounds()
}

/**
 * Okvir u boji teme na ivici dela ekrana koji ostaje posle margina, sa debljim uglovima. Kad se
 * sva četiri ugla vide cela, TV ništa ne odseca.
 */
@Composable
fun TvScreenMarginFrame(percent: Int) {
    if (!ScreenMarginPreview.visible) return
    val accent = MaterialTheme.colorScheme.primary
    Spacer(
        modifier = Modifier
            .fillMaxSize()
            .screenMargin(percent)
            .drawBehind {
                val line = 3.dp.toPx()
                val thick = 8.dp.toPx()
                val arm = 36.dp.toPx()
                drawRect(accent, topLeft = Offset(line / 2, line / 2), size = size.copy(size.width - line, size.height - line), style = Stroke(line))
                val w = size.width
                val h = size.height
                val half = thick / 2
                // Uglovi: po dve debele crte uz svaki ugao.
                listOf(Offset(half, half) to Pair(1f, 1f), Offset(w - half, half) to Pair(-1f, 1f),
                    Offset(half, h - half) to Pair(1f, -1f), Offset(w - half, h - half) to Pair(-1f, -1f),
                ).forEach { (corner, dir) ->
                    drawLine(accent, corner, Offset(corner.x + dir.first * arm, corner.y), strokeWidth = thick)
                    drawLine(accent, corner, Offset(corner.x, corner.y + dir.second * arm), strokeWidth = thick)
                }
            },
    )
}
