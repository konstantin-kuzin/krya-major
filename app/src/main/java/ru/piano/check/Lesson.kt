package ru.piano.check

import kotlin.math.abs

internal enum class Hand(val label: String) { BOTH("Обе руки"), LEFT("Левая"), RIGHT("Правая") }
internal enum class Mode(val label: String) {
    LISTEN("Слушать"), WAIT("По нотам"), FREE("В своём темпе"), BEAT("С метрономом"), TEST("Проверка"), SIGHT("С листа");
    val free get() = this == FREE || this == SIGHT
    val independent get() = this == TEST || this == SIGHT
    val timed get() = this == BEAT || this == TEST
}

internal data class Tone(val beat: Int, val key: Int, val length: Int = 1, val width:Int = 4,
                         val staff: Hand? = null, private val measure: Int? = null) {
    val bar get() = measure ?: (beat / width + 1)
    val bass get() = if (staff == null) key < 60 else staff == Hand.LEFT
    val finger get() = when (key) {
        48, 67 -> 5
        50 -> 4
        52 -> 3
        53 -> 2
        55, 60 -> 1
        62 -> 2
        64 -> 3
        else -> 4
    }
}

internal val score get() = study(13).scores.first()

internal data class Plan(
    val mode: Mode = Mode.LISTEN, val hand: Hand = Hand.LEFT,
    val first: Int = 1, val last: Int = 4, val bpm: Int = 50,
    val lesson: Int = 13, val variant: Int = 0
) {
    val item get() = study(lesson)
    val width get() = item.width
    val bars get() = if (variant==0) item.bars else 4
    val beginner get() = lesson <= 4
    val timed get() = mode.timed || (mode==Mode.SIGHT && !beginner)
    val start get() = item.startOf(first)
    val end get() = item.startOf(last + 1)
    val startMeter get() = item.meterAt(first)
    val pulse get() = 60_000_000_000L / bpm
    val slot get() = pulse / item.units
    // Если затакт начинается между щелчками, последний интервал отсчёта короче доли.
    val countInSlots get() = startMeter * item.units - Math.floorMod(-item.pulseOffsetAt(first), item.units)
    val countIn get() = countInSlots * pulse / item.units
    val range get() = if (first == last) "Такт $first" else "Такты $first–$last"
    val single get() = item.hand != Hand.BOTH
    val probe get() = lesson==20 && variant==4
    val material get() = if (probe) baseline else item.scores[variant]
    val notes by lazy {
        val phrase = if (first == 1 && last == bars) material else
            item.printed?.passage(first, last) ?: material.filter { it.bar in first..last }
        if (hand == Hand.BOTH) phrase else phrase.filter { it.bass == (hand == Hand.LEFT) }
    }
    val groups get() = notes.groupBy { it.beat }.values.toList()
    val exam get() = first==1 && last==bars && hand==item.hand &&
        (if (beginner) mode==Mode.SIGHT else mode==Mode.TEST && bpm==item.target && variant==0)
    fun check(reading:Int=0) = Plan(if(reading==0) Mode.TEST else Mode.SIGHT,item.hand,1,
        if(reading==0) item.bars else 4,if(lesson==20 && reading>0) 50 else item.target,lesson,reading)
    fun short(n: Tone): Boolean {
        val offset = n.beat - item.startOf(n.bar)
        return when (lesson) {
            18 -> n.bar > 2
            128 -> n.bar == 84
            130 -> n.bar == 22 && n.bass && offset == 4
            133 -> if (n.bass) when (n.bar) {
                in 24..40, in 57..66, in 69..82, in 85..88 -> offset >= 4
                56 -> offset == 4
                67, 68, 83, 84 -> true
                else -> false
            } else when (n.bar) {
                16, 24, 32, 40, 48, 67, 68, 76, 80, 83, 84 -> offset >= 2
                56 -> offset == 4
                else -> false
            }
            135 -> if (n.bass) when (n.bar) {
                17, 19 -> offset >= 3
                18, 20 -> true
                else -> offset > 0
            } else when (n.bar) {
                3, 5, 9, 11, 13, 15, 17, 19, 21 -> offset >= 3
                23 -> false
                else -> true
            }
            else -> false
        }
    }
    fun velocity(n: Tone) = when (lesson) {
        19 -> if (n.bar <= bars / 2) 46 else 90
        128 -> if (n.bar < 35) 48 else 78
        130 -> when (n.bar) {
            in 10..12, in 17..21 -> 78
            13 -> 48
            else -> 64
        }
        133 -> when (n.bar) {
            in 1..24 -> 64
            in 25..40 -> 78
            in 41..55, in 73..84 -> 94
            in 85..88 -> 105
            in 89..92 -> 64 - (n.bar - 89) * 7
            else -> 55
        }
        134 -> when {
            n.beat >= item.startOf(10) + 2 -> 48
            n.beat >= item.startOf(7) + 2 -> 90
            else -> 72
        }
        135 -> {
            val base = if (n.beat < item.startOf(13) + 3) 48 else 72
            val accent = n.beat == item.startOf(n.bar) && when (n.bar) {
                2, 4, 6, 10, 12, 16, 22 -> true
                3, 5, 11, 18, 20 -> n.bass
                14 -> !n.bass
                else -> false
            }
            if (accent) base + 14 else base
        }
        else -> 72
    }
    fun pauses(): List<Int> {
        val part = notes
        if (item.printed == null) return (start until end step item.units).filter { q ->
            part.none { it.beat < q + item.units && it.beat + it.length > q }
        }
        // In the full score one tap advances a whole silent interval, including eighth rests.
        var next = start
        return buildList {
            for (tone in part) {
                if (tone.beat > next) add(next)
                next = maxOf(next, tone.beat + tone.length)
            }
            if (next < end) add(next)
        }
    }
}

internal fun Plan.modeDescription(): String = if (melody != null) melodyHelp() else when (mode) {
    Mode.LISTEN -> "Послушай, как звучит мелодия, и следи за подсветкой нот. Играть пока не нужно."
    Mode.WAIT -> "Играй подсвеченные ноты. Приложение подождёт, пока ты нажмёшь нужные клавиши."
    Mode.FREE -> "Играй с любой скоростью. Проверим только ноты. В конце нажми «Завершить»."
    Mode.BEAT -> "После отсчёта играй под щелчки. Если ошибёшься, продолжай в том же темпе."
    Mode.TEST -> "Сыграй всю пьесу без подсказок под щелчки. В конце проверим ноты и ритм."
    Mode.SIGHT -> when {
        probe -> "Сыграй без подсказок. Потом сравним эту попытку с чтением с листа."
        timed -> "Сыграй другой отрывок сразу по нотам, без прослушивания. Начни после отсчёта."
        else -> "Сыграй другой отрывок по нотам без подсказок и спешки. В конце нажми «Завершить»."
    }
}

internal val examPlan = Plan(Mode.TEST, Hand.BOTH, bpm = 60)
internal data class Hit(val key: Int, val at: Long, var up: Long? = null, var broken: Boolean = false)
internal data class Issue(val bar: Int, val priority: Int, val tip: String)
internal data class Outcome(
    val right: Int, val total: Int, val rhythm: Int?, val together: Int, val chords: Int,
    val issues: List<Issue>, val holds: List<Double> = emptyList()
) {
    val ok get() = right * 10 >= total * 9 && (rhythm == null || rhythm * 5 >= right * 4) &&
        together * 5 >= chords * 4 && issues.none { it.priority == 2 }
    val summary get() = buildList {
        add("Ноты $right/$total")
        if (rhythm != null && right > 0) add("Ритм $rhythm/$right")
        if (chords > 0) add("Вместе $together/$chords")
    }.joinToString("    ·    ")

    fun advice(previous: List<Issue>): Issue? {
        val repeated = issues.filter { issue -> previous.any { it.bar == issue.bar && it.priority == issue.priority } }
        return repeated.ifEmpty { issues }.groupBy { it.bar }.toSortedMap()
            .maxByOrNull { it.value.size }?.value?.minByOrNull { it.priority }
    }
}

internal enum class NoteMark { CORRECT, WRONG, TIMING }
internal data class Feedback(
    val marks: Map<Tone, NoteMark> = emptyMap(),
    val extraBars: Set<Int> = emptySet()
)
internal data class Assessment(val outcome: Outcome, val feedback: Feedback)

internal fun evaluate(
    notes: List<Tone>, hits: List<Hit>, start: Int, end: Int, pulse: Long,
    pedalBar: Int? = null, free: Boolean = false, lesson:Int = 13
): Outcome = assess(notes,hits,start,end,pulse,pedalBar,free,lesson).outcome

// A live assessment leaves future notes and unfinished chords unmarked.
internal fun assess(
    notes: List<Tone>, hits: List<Hit>, start: Int, end: Int, pulse: Long,
    pedalBar: Int?, free: Boolean, lesson: Int, elapsed: Long? = null,
    alignment: List<Pair<Int?,List<Hit>>>? = null
): Assessment {
    val marks = mutableMapOf<Tone,NoteMark>()
    val extras = mutableSetOf<Int>()
    val item = study(lesson)
    val units = item.units
    val step = pulse/units
    val groups = notes.groupBy { it.beat }.toSortedMap()
    val beats = groups.keys.toList()
    val slots = beats.associateWith { mutableListOf<Hit>() }
    val issues = mutableListOf<Issue>()
    val holds = mutableListOf<Double>()
    var extra = 0
    var right = 0
    var rhythm = 0
    var chords = 0
    var together = 0
    fun target(q: Int) = (q - start) * step
    fun extraKey(hit: Hit, bar: Int) {
        extras += bar
        extra++
        issues += Issue(bar, 0, "Лишняя нота ${noteName(hit.key)}. Сыграй такт медленнее.")
    }
    var lastPlayed = -1
    if (free) {
        val path = alignment ?: align(groups.values.toList(), hits, elapsed != null)
        var bar = notes.first().bar
        path.forEach { (i, played) ->
            if (i == null) {
                val next = beats.getOrNull(lastPlayed+1)
                if (elapsed != null && next != null && played.lastOrNull() === hits.lastOrNull()) {
                    groups.getValue(next).forEach { marks[it] = NoteMark.WRONG }
                    bar = item.barAt(next)
                }
                played.forEach { extraKey(it,bar) }
            }
            else {
                lastPlayed = i
                bar = item.barAt(beats[i])
                slots.getValue(beats[i]).addAll(played)
            }
        }
    } else for (hit in hits) {
        if (hit.at < -400_000_000L || hit.at >= target(end)) continue
        val q = beats.minBy { abs(target(it) - hit.at) }
        val position = start + (hit.at.coerceAtLeast(0) / step).toInt()
        val inRest = hit.at >= 0 && notes.none { position in it.beat until (it.beat+it.length) }
        val window = if (inRest) minOf(150_000_000L,pulse/5,step*2/5) else 400_000_000L
        if (abs(target(q)-hit.at) <= window) slots.getValue(q).add(hit)
        else extraKey(hit,item.barAt(position))
    }
    for ((i, q) in beats.withIndex()) {
        val group = groups.getValue(q)
        if (elapsed != null && free && i > lastPlayed) break
        val closed = elapsed == null || if (free) i < lastPlayed else elapsed >= target(q)+400_000_000L
        val bar = item.barAt(q)
        val pending = slots.getValue(q)
        val missing = mutableListOf<Tone>()
        val matched = mutableListOf<Long>()
        val neighbour = if (beats.size == 1) 1 else minOf(
            if (i > 0) q - beats[i - 1] else Int.MAX_VALUE,
            if (i < beats.lastIndex) beats[i + 1] - q else Int.MAX_VALUE
        )
        val tolerance = minOf(150_000_000L, pulse / 5, neighbour * step * 2 / 5)
        for (tone in group.sortedBy { it.key }) {
            val hit = pending.filter { it.key == tone.key }.minWithOrNull(
                compareBy<Hit> { abs(it.at - target(q)) }.thenBy { it.at })
            if (hit == null) {
                missing += tone
                if (!free && lesson==13 && tone.bass) issues += Issue(bar, 2, "Нажми бас ${noteName(tone.key)} на первую долю.")
                continue
            }
            pending.remove(hit)
            marks[tone] = NoteMark.CORRECT
            right++
            matched += hit.at
            if (free) continue
            val delta = hit.at - target(q)
            if (abs(delta) <= tolerance) rhythm++
            else {
                marks[tone] = NoteMark.TIMING
                issues += Issue(bar, 3, "${noteName(hit.key)} прозвучала ${if (delta < 0) "раньше" else "позже"}. Слушай пульс.")
            }
            if (lesson==7 || (lesson==13 && tone.bass)) {
                val duration = (minOf(hit.up ?: target(end), target(end)) - hit.at).toDouble() / pulse
                holds += if (hit.broken) -1.0 else duration
                if (lesson==13 && (hit.broken || duration < 3.5)) {
                    val name = noteName(hit.key).dropLast(1)
                    val tip = when {
                        hit.broken -> "Не удалось проверить бас. Отпусти клавишу перед повтором."
                        duration in 1.75..2.25 -> "$name нужно держать ещё две доли, до следующего «раз»."
                        else -> "Держи $name все четыре доли, до следующего «раз»."
                    }
                    issues += Issue(bar, 2, tip)
                }
            }
        }
        pending.sortBy { it.key }
        for (tone in missing) {
            val wrong = pending.removeFirstOrNull()
            if (closed || wrong != null) marks[tone] = NoteMark.WRONG
            val name = noteName(tone.key)
            val tip = when {
                wrong == null -> "Пропущена $name. Найди её и сыграй такт ещё раз."
                (wrong.key - tone.key) % 12 == 0 -> "Проверь октаву. Нужна $name, прозвучала ${noteName(wrong.key)}."
                else -> "Вместо ${noteName(wrong.key)} сыграй $name."
            }
            issues += Issue(bar, 0, tip)
        }
        pending.forEach { extraKey(it, bar) }
        if (!free && group.size > 1) {
            chords++
            if (matched.size == group.size && matched.max() - matched.min() <= 100_000_000L) together++
            else {
                if (matched.size == group.size) group.forEach { marks[it] = NoteMark.TIMING }
                issues += Issue(bar, 1, "Нажми все клавиши созвучия одновременно.")
            }
        }
    }
    if (lesson==13 && !free && pedalBar != null) issues += Issue(pedalBar, 2, "Попробуй без педали. Удерживай бас пальцем.")
    val outcome = Outcome(right, notes.size + extra, if (free) null else rhythm, together, chords, issues, holds)
    return Assessment(outcome, Feedback(marks,extras))
}

// Edit distance over groups. A chord substitution costs the larger unmatched note count.
internal fun align(expected: List<List<Tone>>, hits: List<Hit>, prefix: Boolean): List<Pair<Int?,List<Hit>>> {
    val played = mutableListOf<MutableList<Hit>>()
    for (h in hits) {
        val last = played.lastOrNull()
        if (last == null || h.at - last.first().at > 100_000_000L || last.any { it.key == h.key })
            played.add(mutableListOf(h))
        else last.add(h)
    }
    data class Cell(val cost: Int, val correct: Int, val prev: Cell?, val index: Int?, val keys: List<Hit>)
    val rank = compareBy<Cell> { it.cost }.thenByDescending { it.correct }
    val dp = Array(expected.size + 1) { arrayOfNulls<Cell>(played.size + 1) }
    dp[0][0] = Cell(0,0,null,null,emptyList())
    for (i in dp.indices) for (j in dp[i].indices) {
        if (i + j == 0) continue
        val choices = mutableListOf<Cell>()
        if (i > 0) dp[i-1][j]!!.let { choices += Cell(it.cost + expected[i-1].size,it.correct,it,i-1,emptyList()) }
        if (j > 0) dp[i][j-1]!!.let { choices += Cell(it.cost + played[j-1].size,it.correct,it,null,played[j-1]) }
        if (i > 0 && j > 0) {
            val a = expected[i-1]
            val b = played[j-1]
            val same = a.count { n -> b.any { it.key == n.key } }
            val prev = dp[i-1][j-1]!!
            choices += Cell(prev.cost + maxOf(a.size,b.size) - same, prev.correct + same,prev,i-1,b)
        }
        dp[i][j] = choices.minWith(rank)
    }
    val last = if (prefix) dp.map { it.last()!! }.minWith(rank) else dp.last().last()!!
    return generateSequence(last) { it.prev }.takeWhile { it.prev != null }.map { it.index to it.keys }.toList().asReversed()
}
