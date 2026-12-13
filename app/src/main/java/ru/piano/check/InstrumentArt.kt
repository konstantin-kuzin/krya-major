package ru.piano.check

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

private fun DrawScope.box(color: Color, x: Float, y: Float, width: Float, height: Float, radius: Float) {
    drawRoundRect(color, Offset(x, y), Size(width, height), CornerRadius(radius))
}

internal fun DrawScope.sparkle(x: Float, y: Float, r: Float, color: Color) {
    drawPath(Path().apply {
        moveTo(x, y - r)
        quadraticBezierTo(x, y, x + r, y)
        quadraticBezierTo(x, y, x, y + r)
        quadraticBezierTo(x, y, x - r, y)
        quadraticBezierTo(x, y, x, y - r)
    }, color)
}

internal fun DrawScope.music(x: Float, y: Float, r: Float, color: Color) {
    rotate(11f, Offset(x, y)) {
        drawOval(color, Offset(x - r, y - r * .8f), Size(2 * r, 1.6f * r))
        drawLine(color, Offset(x + .8f * r, y), Offset(x + .8f * r, y - r * 3.7f), r * .4f)
        drawLine(color, Offset(x + .6f * r, y - r * 3.5f), Offset(x + 2.5f * r, y - r * 4), r * .75f)
    }
}

@Composable
internal fun CableDiagram() {
    Canvas(Modifier.fillMaxWidth().aspectRatio(600f / 310).semantics {
        contentDescription = "Пример подключения. USB-кабель для передачи данных соединяет планшет с MIDI-разъёмом USB на фортепиано."
    }) {
        scale(size.width / 600, size.height / 310, Offset.Zero) {
            drawCircle(LilacStrong, 123f, Offset(151f, 148f))
            drawCircle(Apricot, 118f, Offset(448f, 155f))
            sparkle(48f, 54f, 14f, Beak)
            sparkle(250f, 218f, 10f, Accent)
            sparkle(551f, 234f, 13f, Beak)
            sparkle(503f, 34f, 10f, Accent)
            music(288f, 93f, 9f, Accent)
            music(363f, 59f, 6f, Beak)
            val cable = Path().apply {
                moveTo(145f, 194f)
                cubicTo(152f, 341f, 284f, 266f, 300f, 209f)
                cubicTo(319f, 139f, 435f, 56f, 456f, 110f)
            }
            drawPath(cable, Ink, style = Stroke(9f, cap = StrokeCap.Round))
            drawPath(cable, KeyBlack, style = Stroke(3f))
            // USB-C plug, tablet and waveform.
            box(KeyBlack, 134f, 199f, 23f, 34f, 5f)
            box(Ink, 139f, 231f, 13f, 10f, 3f)
            rotate(-7f, Offset(145f, 139f)) {
                box(Ink.copy(alpha = .09f), 48f, 79f, 210f, 146f, 19f)
                box(Ink, 39f, 68f, 210f, 146f, 19f)
                box(KeyBlack, 39f, 64f, 210f, 146f, 19f)
                drawRoundRect(
                    Brush.linearGradient(listOf(Beret, Accent), Offset(51f, 75f), Offset(237f, 199f)),
                    Offset(51f, 75f), Size(186f, 124f), CornerRadius(10f)
                )
                drawCircle(LilacStrong, 2f, Offset(145f, 70f))
                val heights = listOf(12, 21, 33, 18, 45, 70, 31, 16, 36, 57, 34, 20, 12)
                heights.forEachIndexed { index, h ->
                    box(Color.White, 81f + index * 10, 137 - h / 2f, 6f, h.toFloat(), 3f)
                }
            }
            // USB-B socket, rear panel and two octaves.
            box(KeyBlack, 443f, 88f, 25f, 34f, 5f)
            rotate(7f, Offset(440f, 163f)) {
                box(Ink.copy(alpha = .1f), 322f, 119f, 250f, 123f, 15f)
                box(Ink, 314f, 108f, 250f, 123f, 15f)
                box(KeyBlack, 314f, 102f, 250f, 120f, 15f)
                for (i in 0..6) {
                    for (j in 0..2) {
                        drawCircle(Ink, 1.8f, Offset(330 + i * 6f, 117 + j * 6f))
                        drawCircle(Ink, 1.8f, Offset(512 + i * 6f, 117 + j * 6f))
                    }
                }
                box(Ink, 416f, 113f, 44f, 19f, 3f)
                box(LilacStrong, 424f, 120f, 28f, 4f, 2f)
                drawCircle(Beak, 4f, Offset(394f, 122f))
                drawCircle(LilacStrong, 4f, Offset(477f, 122f))
                drawCircle(LilacStrong, 4f, Offset(490f, 122f))
                box(Ink, 324f, 142f, 230f, 76f, 5f)
                repeat(14) { i ->
                    box(LilacStrong, 327f + i * 16, 145f, 15f, 70f, 2f)
                    box(Color.White, 327f + i * 16, 145f, 15f, 65f, 2f)
                }
                repeat(13) { i ->
                    if ((i % 7) !in listOf(2, 6)) {
                        box(Ink, 337f + i * 16, 144f, 11f, 43f, 2f)
                        box(KeyBlack, 338f + i * 16, 145f, 9f, 37f, 1f)
                    }
                }
            }
        }
    }
}

internal val blackKeys = setOf(1, 3, 6, 8, 10)

internal fun displayedWhiteKeys(input: InputCheck): List<Int> {
    val first = input.held.minOrNull() ?: input.lastNote ?: MIDDLE_C
    val last = input.held.maxOrNull() ?: first
    // Keep the target and a wrong-octave key visible together while checking middle C.
    val start = if (first in 48..72) 48 else (first / 12 * 12 - 12).coerceIn(21, 84)
    val low = if (input.verified) start else minOf(start, 48)
    val end = if (last % 12 in blackKeys) last + 1 else last
    val high = maxOf(low + 24, end, if (input.verified) 0 else 72)
    return (low..high).filterNot { it % 12 in blackKeys }
}

@Composable
internal fun KeyStrip(input: InputCheck, hints: Set<Int> = emptySet()) {
    val pressed = input.held
    val checkC = hints.isEmpty() && !input.verified
    val targets = if (checkC) setOf(MIDDLE_C) else hints
    val whites = displayedWhiteKeys(if (hints.isEmpty()) input else input.copy(held = pressed + hints))
    val description = when {
        hints.isNotEmpty() -> "Подсказка. " + hints.sorted().joinToString { noteName(it) }
        pressed.isEmpty() -> "Клавиши отпущены"
        else -> "Нажаты " + pressed.sorted().joinToString { noteName(it) }
    }
    Canvas(Modifier.fillMaxWidth().aspectRatio(3.35f).semantics { contentDescription = description }) {
        val width = size.width / whites.size
        val h = size.height
        val gap = width * .06f
        val r = width * .14f
        box(Ink, 0f, 0f, size.width, h, r)
        whites.forEachIndexed { i, key ->
            val x = i * width + gap
            val color = keyHighlight(key, pressed, targets) ?: Color.White
            box(color, x, gap, width - gap * 2, h - gap * 2, r)
            if (key == MIDDLE_C && checkC) {
                drawCircle(Ink, width * .18f,
                    Offset((i + .5f) * width, h * .82f))
            }
        }
        whites.zipWithNext().forEachIndexed { i, (key, next) ->
            if (next - key == 2) {
                val x = (i + .68f) * width
                val color = keyHighlight(key + 1, pressed, targets)
                box(color ?: Ink, x, 0f, width * .64f, h * .6f, r)
                if (color == null) box(KeyBlack, x + gap, gap, width * .52f, h * .54f, r * .7f)
            }
        }
    }
}
