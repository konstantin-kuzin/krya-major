package ru.piano.check

import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

private fun Element.elements(tag: String): List<Element> {
    val nodes = getElementsByTagName(tag)
    return List(nodes.length) { nodes.item(it) as Element }
}

private fun Element.value(tag: String) = getElementsByTagName(tag).item(0)?.textContent
private fun Element.int(tag: String) = requireNotNull(value(tag)) { tag }.toInt()

private val steps = mapOf("C" to 0, "D" to 2, "E" to 4, "F" to 5, "G" to 7, "A" to 9, "B" to 11)
private val names = listOf("До", "Ре", "Ми", "Фа", "Соль", "Ля", "Си")

private fun Element.head(offset: Int, length: Int, firstHand: Hand): Head {
    val step = requireNotNull(value("step"))
    val octave = int("octave")
    val alter = value("alter")?.toInt() ?: 0
    val accidental = when (alter) {
        -1 -> "♭"
        0 -> ""
        1 -> "♯"
        else -> error("Неизвестный знак альтерации")
    }
    val key = 12 * (octave + 1) + steps.getValue(step) + alter
    val label = names[steps.keys.indexOf(step)] + accidental + octave
    val hand = when (int("staff")) {
        1 -> firstHand
        2 -> Hand.LEFT
        else -> error("Неизвестный нотный стан")
    }
    return Head(hand, offset, length, key, label, elements("tie").any { it.getAttribute("type") == "stop" })
}

// Одна фортепианная партия, один или два стана.
// Длительности берём из duration, а не из положения нот на экране.
internal fun readMusicXml(xml: String, units: Int = 2): List<PrintedBar> {
    val document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(xml.byteInputStream()).documentElement
    val part = document.elements("part").single()
    var meter = 0
    var phase = 0
    require(part.int("divisions") == units && part.int("staves") in 1..2)
    val firstHand = if (part.int("staves") == 1 && part.value("sign") == "F") Hand.LEFT else Hand.RIGHT
    return part.elements("measure").mapIndexed { index, measure ->
        measure.value("beats")?.let {
            require(measure.int("beat-type") == 4)
            meter = it.toInt()
            phase = 0
        }
        val heads = mutableListOf<Head>()
        var cursor = 0
        var onset = 0
        var slots = 0
        val children = measure.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i) as? Element ?: continue
            when (node.tagName) {
                "backup" -> cursor -= node.int("duration")
                "forward" -> cursor += node.int("duration")
                "note" -> {
                    val duration = node.int("duration")
                    if (node.getElementsByTagName("chord").length == 0) {
                        onset = cursor
                        cursor += duration
                    }
                    if (node.getElementsByTagName("rest").length == 0) heads += node.head(onset, duration, firstHand)
                }
            }
            require(cursor >= 0)
            slots = maxOf(slots, cursor)
        }
        require(meter > 0 && slots > 0)
        if (measure.getAttribute("implicit") == "yes") phase = meter * units - slots
        val repeats = measure.elements("repeat").map { it.getAttribute("direction") }
        val bar = PrintedBar(index, meter, heads, slots, phase, "forward" in repeats, "backward" in repeats)
        phase = (phase + slots) % (meter * units)
        bar
    }
}
