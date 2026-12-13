package ru.piano.check

import kotlin.math.abs

/** Уроки, варианты чтения, короткие мелодии и задания используют ту же сетку, что и проверка. */
internal fun Plan.notation(): PrintedScore = item.printed ?: practiceScore(
    material, item.hand, item.startOf(bars + 1), item.meter, item.units, lesson
)

internal data class StaffLayout(val pages: List<IntRange>, val rowSize: Int? = null)

internal fun StaffLayout.swipePage(page: Int, dxDp: Float, dyDp: Float): Int? {
    if (abs(dxDp) < 48f || abs(dxDp) < 1.5f * abs(dyDp)) return null
    val target = if (dxDp < 0) page + 1 else page - 1
    return target.takeIf { it in pages.indices }
}

internal fun Plan.staffLayout(widthDp: Int, heightDp: Int, zoom: Boolean): StaffLayout {
    item.printed?.let { return StaffLayout(it.pages(zoom, widthDp)) }
    val portrait = heightDp > widthDp
    val perRow = when {
        portrait || widthDp < 700 -> if (zoom) 1 else 2
        zoom -> 2
        else -> 4
    }
    // При чтении без метронома нет курсора, который мог бы перелистнуть страницу.
    val perPage = when {
        mode == Mode.SIGHT && !timed -> bars
        portrait || single && !zoom && heightDp >= 700 -> perRow * 2
        else -> perRow
    }
    val pages = (1..bars step perPage).map { it..minOf(it + perPage - 1, bars) }
    return StaffLayout(pages, perRow)
}

internal fun practiceScore(
    notes: List<Tone>, hand: Hand, beats: Int, meter: Int = 4, units: Int = 1, lesson: Int? = null
): PrintedScore = PrintedScore(units) {
    val width = meter * units
    val staves = if (hand == Hand.BOTH) listOf(Hand.RIGHT, Hand.LEFT) else listOf(hand)
    val bars = (beats + width - 1) / width
    val byBeat = notes.groupBy { it.beat }
    buildString {
        append("""<score-partwise version="4.0"><part-list><score-part id="P1"><part-name>Фортепиано</part-name></score-part></part-list><part id="P1">""")
        for (bar in 1..bars) {
            val start = (bar - 1) * width
            val length = minOf(width, beats - start)
            append("<measure number=\"$bar\">")
            if (bar == 1) {
                append("<attributes><divisions>$units</divisions><key><fifths>0</fifths></key>")
                append("<time><beats>$meter</beats><beat-type>4</beat-type></time><staves>${staves.size}</staves>")
                for ((i, part) in staves.withIndex()) {
                    val clef = if (part == Hand.LEFT) "<sign>F</sign><line>4</line>" else "<sign>G</sign><line>2</line>"
                    append("<clef number=\"${i + 1}\">$clef</clef>")
                }
                append("</attributes>")
            }
            if (lesson == 19 && (bar == 1 || bar == bars / 2 + 1)) {
                val dynamic = if (bar == 1) "p" else "f"
                append("""<direction placement="below"><direction-type><dynamics><$dynamic/></dynamics></direction-type><staff>1</staff></direction>""")
            }
            for ((i, part) in staves.withIndex()) {
                if (i > 0) append("<backup><duration>$length</duration></backup>")
                val staff = i + 1
                val groups = (start until start + length).map { q ->
                    byBeat[q].orEmpty().filter { it.bass == (part == Hand.LEFT) }.sortedBy { it.key }
                }
                val emptyBar = length == width && groups.all { it.isEmpty() }
                var pos = 0
                while (pos < length) {
                    val group = groups[pos]
                    val duration = when {
                        emptyBar -> length
                        group.isNotEmpty() -> group.first().length
                        units == 2 && pos % 2 == 0 && groups.getOrNull(pos + 1)?.isEmpty() == true -> 2
                        else -> 1
                    }
                    val eighths = duration * 2 / units
                    if (group.isEmpty()) {
                        append("<note>")
                        append(if (emptyBar) """<rest measure="yes"/>""" else "<rest/>")
                        append("<duration>$duration</duration><voice>$staff</voice>")
                        if (!emptyBar) appendType(eighths)
                        append("<staff>$staff</staff></note>")
                    }
                    for ((j, tone) in group.withIndex()) {
                        require(tone.length == duration && pos + duration <= length)
                        append("<note>")
                        if (j > 0) append("<chord/>")
                        // Упражнения в до мажоре. В минорном трезвучии нужна ми-бемоль.
                        val step = pitchSteps.getValue(tone.key % 12)
                        val flat = tone.key % 12 == 3
                        append("<pitch><step>$step</step>")
                        if (flat) append("<alter>-1</alter>")
                        append("<octave>${tone.key / 12 - 1}</octave></pitch>")
                        append("<duration>$duration</duration><voice>$staff</voice>")
                        appendType(eighths)
                        if (flat) append("<accidental>flat</accidental>")
                        append("<staff>$staff</staff>")
                        if (eighths == 1 && j == 0 && groups.getOrNull(pos xor 1)?.firstOrNull()?.length == 1) {
                            val beam = if (pos % 2 == 0) "begin" else "end"
                            append("<beam number=\"1\">$beam</beam>")
                        }
                        if (lesson == 18) when {
                            bar > 2 -> append("<notations><articulations><staccato/></articulations></notations>")
                            pos == 0 -> append("""<notations><slur type="start" number="1"/></notations>""")
                            pos + duration == length -> append("""<notations><slur type="stop" number="1"/></notations>""")
                        }
                        append("</note>")
                    }
                    pos += duration
                }
            }
            if (bar == bars) append("""<barline location="right"><bar-style>light-heavy</bar-style></barline>""")
            append("</measure>")
        }
        append("</part></score-partwise>")
    }
}

private val pitchSteps = mapOf(0 to "C", 2 to "D", 3 to "E", 4 to "E", 5 to "F", 7 to "G", 9 to "A", 11 to "B")

private fun StringBuilder.appendType(eighths: Int) {
    val type = when (eighths) {
        1 -> "eighth"
        2, 3 -> "quarter"
        4, 6 -> "half"
        8 -> "whole"
        else -> error("Неизвестная длительность в восьмых: $eighths")
    }
    append("<type>$type</type>")
    if (eighths == 3 || eighths == 6) append("<dot/>")
}
