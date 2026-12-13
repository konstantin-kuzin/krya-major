package ru.piano.check

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class PracticeScoreTest {
    private fun checkScore(score: PrintedScore, tones: List<Tone>, beats: Int, name: String) {
        val notes = tones.sortedWith(compareBy<Tone> { it.beat }.thenBy { it.key })
        fun signature(list: List<Tone>) = list.map { listOf(it.beat, it.key, it.length, it.bar, it.bass) }
        assertEquals(name, signature(notes), signature(score.notes))
        assertEquals(name, beats, score.start(score.bars.size + 1))
    }

    @Test fun allLessonsReadingsAndMelodiesPreserveThePlayableScore() {
        for (study in course + melodies) {
            val main = initialPlan(study.id)
            val variants = if (study.melody != null) 0 else if (study.id == 20) 4 else 3
            for (variant in 0..variants) {
                val plan = if (variant == 0) main else main.check(variant)
                val score = plan.notation()
                assertEquals(plan.bars, score.bars.size)
                assertEquals(study.units, score.units)
                checkScore(score, plan.material, plan.end, "study-${study.id}-$variant")
            }
        }
    }

    @Test fun allDrillsCanShowSingleNotesChordsRestsAndShortMeasures() {
        for (kind in Drill.values()) for (level in 0..2) {
            val t = exercise(kind, level, Random(level), listOf(1,2,1))
            val score = practiceScore(t.notes, t.hand, t.beats)
            checkScore(score, t.notes, t.beats, "drill-$kind-$level")
        }
        val incomplete = listOf(Tone(0,60), Tone(3,62), Tone(5,64))
        checkScore(practiceScore(incomplete, Hand.RIGHT, 8), incomplete, 8, "recording")
        val minor = listOf(60,63,67).map { Tone(0,it) }
        val chord = practiceScore(minor, Hand.RIGHT, 1)
        checkScore(chord, minor, 1, "minor")
        assertTrue(chord.xml.contains("<step>E</step><alter>-1</alter>"))
        assertTrue(practiceScore(listOf(Tone(0,48)), Hand.LEFT, 1).xml.contains("<sign>F</sign>"))
    }

    @Test fun expressionAndRhythmAreEngraved() {
        assertTrue(initialPlan(9).notation().xml.contains("<beam number=\"1\">begin"))
        val phrasing = initialPlan(18).notation().xml
        assertTrue(phrasing.contains("<slur"))
        assertTrue(phrasing.contains("<staccato/>"))
        val dynamics = initialPlan(19).notation().xml
        assertTrue(dynamics.contains("<dynamics><p/>"))
        assertTrue(dynamics.contains("<dynamics><f/>"))
        assertTrue(initialPlan(16).notation().xml.contains("<type>half</type><dot/>"))
    }

    @Test fun horizontalSwipeTurnsOnePageAndStopsAtTheEnds() {
        val layout = StaffLayout(listOf(1..4, 5..6, 7..7))
        assertEquals(2, layout.swipePage(1, -320f, 20f))
        assertEquals(0, layout.swipePage(1, 48f, -10f))
        assertNull(layout.swipePage(0, 100f, 0f))
        assertNull(layout.swipePage(2, -100f, 0f))
        assertNull(layout.swipePage(1, 47f, 0f))
        assertNull(layout.swipePage(1, -100f, 100f))
        assertNull(layout.swipePage(1, 0f, -100f))
    }

    @Test fun pagesCoverEachMeasureAndUntimedSightReadingNeverNeedsATurn() {
        for (item in course + melodies) for (zoom in listOf(false, true)) {
            for ((width, height) in listOf(390 to 800, 900 to 450, 1200 to 850)) {
                val plan = initialPlan(item.id)
                val layout = plan.staffLayout(width, height, zoom)
                assertEquals((1..plan.bars).toList(), layout.pages.flatMap { it.toList() })
                if (plan.beginner) {
                    assertEquals(listOf(1..4), plan.check(1).staffLayout(width, height, zoom).pages)
                }
            }
        }
        assertEquals(2, initialPlan(17).staffLayout(1200, 850, true).rowSize)
        assertEquals(listOf(1..4, 5..8), initialPlan(102).staffLayout(800, 1200, false).pages)
    }
}
