package ru.piano.check

internal data class Head(val hand: Hand, val offset: Int, val length: Int, val key: Int,
                         val label: String, val tied: Boolean)

internal class PrintedBar(val source: Int, val meter: Int, val heads: List<Head>,
                          val slots: Int, val pulseOffset: Int, val repeatStart: Boolean, val repeatEnd: Boolean)

internal class PrintedScore(val units: Int, load: () -> String) {
    constructor(name: String) : this(2, {
        requireNotNull(PrintedScore::class.java.getResourceAsStream("/notation/$name.musicxml"))
            .bufferedReader().use { it.readText() }
    })
    val xml by lazy(load)
    val sourceBars by lazy { readMusicXml(xml, units) }

    // В повторе используем те же объекты и рисунок, но отдельные номера тактов и оценки.
    val bars: List<PrintedBar> by lazy {
        buildList {
            var repeatFrom = 0
            for (bar in sourceBars) {
                if (bar.repeatStart) repeatFrom = bar.source
                add(bar)
                if (bar.repeatEnd) addAll(sourceBars.subList(repeatFrom, bar.source + 1))
            }
        }
    }
    private val starts by lazy { bars.runningFold(0) { beat, bar -> beat + bar.slots } }
    fun start(bar: Int) = starts[bar - 1]
    fun barAt(beat: Int): Int {
        val i = starts.binarySearch(beat)
        return if (i >= 0) i + 1 else -i - 1
    }

    val notes by lazy { passage(1, bars.size) }

    // Start a tie afresh when practising from its second half. A re-strike by
    // either hand must release the old voice before the new attack.
    fun passage(first: Int, last: Int): List<Tone> {
        val result = mutableListOf<Tone>()
        val previous = mutableMapOf<Int, Int>()
        val end = start(last + 1)
        for (number in first..last) {
            val bar = bars[number - 1]
            val heads = bar.heads.groupBy { it.offset to it.key }.values.map { unison -> unison.maxBy { it.length } }
            for (head in heads.sortedWith(compareBy<Head> { it.offset }.thenBy { it.key })) {
                val beat = start(number) + head.offset
                require(head.offset in 0 until bar.slots && head.length > 0 && beat + head.length <= starts.last())
                val length = minOf(head.length, end - beat)
                val index = previous[head.key]
                if (head.tied && beat != start(first)) {
                    val old = result[requireNotNull(index)]
                    require(old.beat + old.length == beat && old.staff == head.hand)
                    result[index] = old.copy(length = old.length + length)
                    continue
                }
                if (index != null) {
                    val old = result[index]
                    if (old.beat + old.length > beat) result[index] = old.copy(length = beat - old.beat)
                }
                previous[head.key] = result.size
                result.add(Tone(beat, head.key, length, bar.slots, head.hand, number))
            }
        }
        return result
    }

    // Границы повтора всегда совпадают с границами страниц. На узком экране
    // показываем один или два такта, на широком учитываем плотность записи.
    fun pages(zoom: Boolean, widthDp: Int): List<IntRange> {
        val maxBars = when {
            widthDp < 700 -> if (zoom) 1 else 2
            else -> (widthDp / if (zoom) 280 else 150).coerceIn(2, 8)
        }
        val pages = mutableListOf<IntRange>()
        var first = 1
        var weight = 0
        for ((i, bar) in bars.withIndex()) {
            val cost = maxOf(5, bar.heads.map { it.offset }.distinct().size + 2)
            if (i >= first && (bar.repeatStart || bars[i - 1].repeatEnd ||
                    i + 1 - first >= maxBars || weight + cost > maxBars * 7)) {
                pages += first..i
                first = i + 1
                weight = 0
            }
            weight += cost
        }
        pages += first..bars.size
        return pages
    }

    fun guide(beat: Int, first: Int = 1): String {
        val bar = barAt(beat)
        val active = (maxOf(first, bar - 1)..bar).flatMap { number ->
            val offset = beat - start(number)
            bars[number - 1].heads.filter { offset in it.offset until it.offset + it.length }
        }
        if (active.isEmpty()) return "Такт $bar · Пауза"
        return "Такт $bar · " + active.groupBy { it.hand }.entries.joinToString("    ") { (hand, heads) ->
            hand.label + " · " + heads.sortedBy { it.key }.joinToString(" + ") { it.label }
        }
    }
}
