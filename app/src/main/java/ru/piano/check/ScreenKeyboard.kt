package ru.piano.check

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

// X is measured in white-key widths, Y as a fraction of the full keyboard height.
internal open class KeyboardLayout(val whites: List<Int>) {
    data class BlackKey(val note: Int, val center: Float)

    val blackWidth = .64f
    val blackHeight = .67f
    val blacks = whites.zipWithNext().mapIndexedNotNull { i, (key, next) ->
        if (next - key != 2) return@mapIndexedNotNull null
        // Смещаем крайние клавиши в парах и тройках, выравнивая просветы между ними.
        val shift = when ((key + 1) % 12) {
            1 -> -.085f
            3 -> .085f
            6 -> -.15f
            10 -> .15f
            else -> 0f
        }
        val edge = i + 1
        edge to BlackKey(key + 1, edge + shift)
    }.toMap()

    fun hit(x: Float, y: Float): Pair<Int, Int>? {
        if (x < 0 || x >= whites.size || y < 0 || y >= 1) return null
        val black = blacks[x.roundToInt()]?.takeIf {
            y < blackHeight && abs(x - it.center) <= blackWidth / 2
        }
        val depth = if (black == null) y else y / blackHeight
        return (black?.note ?: whites[x.toInt()]) to (28 + depth * 92).roundToInt()
    }

}

internal object PianoKeys : KeyboardLayout(displayedWhiteKeys(InputCheck())) {
    fun forScore(score: PrintedScore): KeyboardLayout {
        val low = minOf(whites.first(), score.notes.minOf { it.key })
        val high = maxOf(whites.last(), score.notes.maxOf { it.key })
        val first = if (low % 12 in blackKeys) low - 1 else low
        val last = if (high % 12 in blackKeys) high + 1 else high
        return KeyboardLayout((first..last).filterNot { it % 12 in blackKeys })
    }

    // One transition per key even when multiple fingers overlap. Moving a finger
    // releases the previous key before attacking its neighbour.
    fun changes(held: Set<Int>, touches: Map<Int, Int>, time: Long): List<MidiEvent> = buildList {
        for (key in held) if (key !in touches)
            add(MidiEvent(Action.UP, 1, key, 0, time, time, true))
        for ((key, velocity) in touches) if (key !in held)
            add(MidiEvent(Action.DOWN, 1, key, velocity, time, time, true))
    }
}

// A down/up pair can reach the MIDI worker between two UI frames. Keep a
// separate visual pulse for each attack without delaying the actual note-off.
internal class KeyHighlights(
    private val scope: CoroutineScope,
    private val waitForDisplay: suspend () -> Unit = {
        withFrameNanos { }
        delay(110)
    }
) {
    private val pulses = mutableStateMapOf<Int, Job>()

    fun press(key: Int) {
        pulses[key]?.cancel()
        pulses[key] = scope.launch {
            waitForDisplay()
            pulses.remove(key)
        }
    }

    fun visible(held: Set<Int>): Set<Int> = held + pulses.keys
}

@Composable
internal fun ScreenKeyboard(panel: Panel, midi: MidiController, modifier: Modifier, hints: Set<Int> = emptySet(),
                            keys: KeyboardLayout = PianoKeys) {
    val held = panel.held
    val scope = rememberCoroutineScope()
    val highlights = remember(scope, midi) { KeyHighlights(scope) }
    val whiteLabels = remember(keys) { KeyLabels(keys.whites) }
    val blackLabels = remember(keys) { KeyLabels(keys.blacks.values.map { it.note }) }
    Canvas(modifier.fillMaxWidth().semantics {
        contentDescription = "Фортепиано от ${noteName(keys.whites.first())} до ${noteName(keys.whites.last())}" +
            if (held.isEmpty()) "" else ". Нажаты " + held.joinToString { noteName(it) }
    }.pointerInput(midi, keys) {
        try {
            awaitPointerEventScope {
                var previous = emptySet<Int>()
                while (true) {
                    val event = awaitPointerEvent()
                    val touches = mutableMapOf<Int, Int>()
                    for (change in event.changes) {
                        if (change.pressed) {
                            val pos = change.position
                            keys.hit(pos.x / size.width * keys.whites.size, pos.y / size.height)
                                ?.let { (key, velocity) -> touches[key] = velocity }
                        }
                        change.consume()
                    }
                    if (touches.keys != previous) {
                        midi.touch(touches, event.changes.first().uptimeMillis * 1_000_000L)
                        for (key in touches.keys) if (key !in previous) highlights.press(key)
                        previous = touches.keys
                    }
                }
            }
        } finally {
            midi.touch(emptyMap())
        }
    }) {
        clipRect { drawKeyboard(keys, highlights.visible(held), hints, whiteLabels, blackLabels) }
    }
}

internal fun keyHighlight(key: Int, pressed: Set<Int>, hints: Set<Int>): Color? = when (key) {
    in pressed -> Beak
    in hints -> Beret
    else -> null
}

internal data class LabelFit(val size: Float, val vertical: Boolean)

// На узких клавишах длинные названия легче прочесть вдоль клавиши.
internal fun fitKeyLabels(width: Float, height: Float, ems: Float, maxSize: Float): LabelFit {
    val across = minOf(maxSize, width / ems, height)
    val along = minOf(maxSize, height / ems, width)
    return if (across < maxSize * .7f && along > across * 1.15f) LabelFit(along, true)
    else LabelFit(across, false)
}

private class KeyLabels(notes: List<Int>) {
    val names = notes.associateWith(::noteNameWithoutOctave)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 100f }
    private val ems = (names.values.maxOfOrNull { paint.measureText(it) } ?: 100f) / paint.textSize
    var vertical = false
        private set

    fun fit(width: Float, height: Float, maxSize: Float) {
        val fit = fitKeyLabels(width, height, ems, maxSize)
        vertical = fit.vertical
        paint.textSize = fit.size
        paint.textAlign = if (vertical) Paint.Align.LEFT else Paint.Align.CENTER
    }
}

private fun DrawScope.drawLabel(labels: KeyLabels, key: Int, x: Float, bottom: Float, color: Color) {
    val paint = labels.paint
    paint.color = color.copy(alpha = .45f).toArgb()
    val text = labels.names.getValue(key)
    if (labels.vertical) {
        rotate(-90f, Offset(x, bottom)) {
            drawContext.canvas.nativeCanvas.drawText(text, x, bottom + paint.textSize * .35f, paint)
        }
    } else {
        drawContext.canvas.nativeCanvas.drawText(text, x, bottom - paint.textSize * .2f, paint)
    }
}

private fun DrawScope.drawKeyboard(
    keys: KeyboardLayout, lit: Set<Int>, hints: Set<Int>, whiteLabels: KeyLabels, blackLabels: KeyLabels
) {
    val width = size.width / keys.whites.size
    val h = size.height
    val gap = minOf(width * .035f, 1.6.dp.toPx())
    val travel = minOf(width * .05f, h * .015f)
    val radius = CornerRadius(minOf(width * .14f, h * .032f))
    val railHeight = minOf(2.25.dp.toPx(), h * .011f)
    val feltHeight = minOf(2.5.dp.toPx(), h * .012f)
    fun highlight(key: Int) = keyHighlight(key, lit, hints)

    drawRect(Color.Black)
    val shading = Brush.horizontalGradient(
        0f to Color(0x66000000), .12f to Color.Transparent,
        .96f to Color.Transparent, 1f to Color(0x33000000), endX = width
    )
    val margin = minOf(8.dp.toPx(), h * .045f)
    whiteLabels.fit(width * .89f, h * (1f - keys.blackHeight) - travel - 2 * margin, 16.dp.toPx())
    keys.whites.forEachIndexed { index, key ->
        val color = highlight(key)
        val bottom = h - if (key in lit) 0f else travel
        translate(left = index * width) {
            val top = Offset(gap / 2, -radius.y)
            val face = Size(width - gap, bottom + radius.y)
            drawRoundRect(color ?: Ivory, top, face, radius)
            if (color != null) drawRoundRect(shading, top, face, radius)
            drawLabel(whiteLabels, key, width / 2, bottom - margin, if (color == null) Muted else Ink)
        }
    }

    val blackWidth = keys.blackWidth * width
    val bottom = keys.blackHeight * h
    val lip = minOf(blackWidth * .66f, bottom * .105f)
    val shadowWidth = minOf(width * .2f, h * .055f)
    // Несколько полупрозрачных слоёв смягчают и боковую тень, и её нижний край.
    for (black in keys.blacks.values) {
        val right = black.center * width + blackWidth / 2
        val spread = if (black.note in lit) shadowWidth * .45f else shadowWidth
        for (layer in 1..8) {
            val blur = spread * layer / 8
            drawRoundRect(Color(0x0F000000), Offset(right - spread, 0f),
                Size(spread + blur, bottom - lip * .8f + blur), CornerRadius(spread * .8f))
        }
    }

    drawRect(Brush.verticalGradient(
        0f to Color(0xFF202020), .14f to Color(0xFF666666), 1f to Color(0xFF303030), endY = railHeight
    ), size = Size(size.width, railHeight))
    drawRect(Color(0xFFA02020), Offset(0f, railHeight), Size(size.width, feltHeight))

    val blackTop = railHeight + feltHeight / 2
    drawBlackKeys(keys, width, blackTop, bottom, lip, lit, hints, blackLabels)

    if (lit.isEmpty() && hints.isEmpty()) return
    val reach = minOf(width, h * .26f)
    val glow = Brush.radialGradient(
        0f to Color.White.copy(alpha = .24f), .45f to Color.White.copy(alpha = .08f),
        1f to Color.White.copy(alpha = 0f),
        center = Offset.Zero, radius = reach
    )
    fun light(center: Float) = translate(left = center * width, top = railHeight) {
        drawCircle(glow, radius = reach, center = Offset.Zero)
    }
    keys.whites.forEachIndexed { index, key -> if (highlight(key) != null) light(index + .5f) }
    for (black in keys.blacks.values) if (highlight(black.note) != null) light(black.center)
}

private class KeyFinish(val sides: Brush?, val rim: Color, val face: Brush, val bevel: Brush)

private fun DrawScope.drawBlackKeys(
    keys: KeyboardLayout, width: Float, blackTop: Float, bottom: Float, lip: Float,
    lit: Set<Int>, hints: Set<Int>, labels: KeyLabels
) {
    val blackWidth = keys.blackWidth * width
    val tip = bottom - lip * 1.23f
    // Утопленная клавиша открывает меньшую часть передней грани.
    val pressedDepth = .62f
    val pressedTip = bottom - lip * (pressedDepth + .23f)
    val gloss = Brush.verticalGradient(
        0f to Color(0xFF141414), .45f to Color(0xFF141414), .84f to Color(0xFF1E1E1E),
        .97f to Color(0xFF292929), .99f to Color(0xFF404040), 1f to Color(0xFF939393),
        startY = blackTop, endY = tip
    )
    val bevel = Brush.verticalGradient(listOf(Color(0xFF454545), Color(0xFF373737)), endY = lip)
    val plain = KeyFinish(null, Color(0xFF515151), gloss, bevel)
    fun highlighted(edge: Float, base: Color, shadow: Color, rim: Color, sheen: Color,
                    glint: Color, frontTop: Color, frontBottom: Color) = KeyFinish(
        sides = Brush.horizontalGradient(
            0f to shadow.copy(alpha = .65f), .08f to shadow.copy(alpha = .32f),
            .18f to shadow.copy(alpha = .55f), .88f to shadow.copy(alpha = .55f),
            1f to shadow.copy(alpha = .86f), endX = blackWidth
        ),
        rim = rim,
        face = Brush.verticalGradient(
            0f to base, .7f to base, .95f to sheen, .99f to rim, 1f to glint,
            startY = blackTop, endY = edge
        ),
        bevel = Brush.verticalGradient(0f to frontTop, 1f to frontBottom, endY = lip)
    )
    val down = if (lit.isEmpty()) plain else highlighted(
        pressedTip, Beak, shadow = Color(0xFF923400), rim = Color(0xFFFFAF40),
        sheen = Color(0xFFFF951D), glint = Color(0xFFFFD18B),
        frontTop = Color(0xFFF97800), frontBottom = Color(0xFFCA5000)
    )
    val hint = if (hints.isEmpty()) plain else highlighted(
        tip, Beret, shadow = Color(0xFF681451), rim = Color(0xFFEC8FD9),
        sheen = Color(0xFFD566BE), glint = Color(0xFFFFC7EF),
        frontTop = Color(0xFFB3439E), frontBottom = Color(0xFF86216F)
    )
    val inset = blackWidth * .12f
    val margin = minOf(10.dp.toPx(), tip * .12f)
    labels.fit(blackWidth - 2 * inset, tip - blackTop - 2 * margin, 14.dp.toPx())
    val corner = CornerRadius(minOf(inset, lip * .3f))
    val front = Path().apply {
        moveTo(inset * 2, 0f)
        lineTo(blackWidth - inset * 2, 0f)
        quadraticBezierTo(blackWidth - inset, 0f, blackWidth - inset, lip)
        lineTo(inset, lip)
        quadraticBezierTo(inset, 0f, inset * 2, 0f)
        close()
    }
    for (black in keys.blacks.values) {
        val color = keyHighlight(black.note, lit, hints)
        val pressed = black.note in lit
        val finish = when {
            pressed -> down
            color != null -> hint
            else -> plain
        }
        translate(left = black.center * width - blackWidth / 2) {
            val origin = Offset(0f, blackTop)
            val bounds = Size(blackWidth, bottom - blackTop)
            val outerCorner = CornerRadius(inset * .35f)
            drawRoundRect(color ?: Color.Black, origin, bounds, outerCorner)
            finish.sides?.let { drawRoundRect(it, origin, bounds, outerCorner) }
            val edge = if (pressed) pressedTip else tip
            drawRoundRect(finish.rim,
                Offset(inset * .65f, blackTop), Size(blackWidth - inset * 1.3f, edge - blackTop), corner)
            drawRoundRect(finish.face, Offset(inset, blackTop),
                Size(blackWidth - inset * 2, edge - blackTop), corner)
            drawLabel(labels, black.note, blackWidth / 2, edge - margin, if (color == null) Ivory else Ink)
            translate(top = edge + lip * .04f) {
                if (pressed) scale(1f, pressedDepth, Offset.Zero) { drawPath(front, finish.bevel) }
                else drawPath(front, finish.bevel)
            }
        }
    }
}
