package ru.piano.check

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class ScreenKeyboardTest {
    @Test fun keyLabelsOmitTheOctaveOnWhiteAndBlackKeys() {
        for (octave in 1..6) {
            val first = (octave + 1) * 12
            assertEquals(
                listOf("До", "До♯", "Ре", "Ре♯", "Ми", "Фа", "Фа♯", "Соль", "Соль♯", "Ля", "Ля♯", "Си"),
                (first until first + 12).map(::noteNameWithoutOctave)
            )
        }
    }

    @Test fun labelsFitTheKeyFaceInBothOrientations() {
        val wide = fitKeyLabels(64f, 90f, 3.5f, 14f)
        assertEquals(LabelFit(14f, false), wide)
        val narrow = fitKeyLabels(12f, 90f, 3.5f, 14f)
        assertEquals(LabelFit(12f, true), narrow)
        for (width in listOf(7f, 15f, 28f, 60f)) for (height in listOf(16f, 40f, 100f)) {
            val (size, vertical) = fitKeyLabels(width, height, 3.5f, 14f)
            assertTrue(size > 0 && size <= 14f)
            assertTrue(size * 3.5f <= if (vertical) height else width)
            assertTrue(size <= if (vertical) width else height)
        }
    }

    @Test fun pressedKeysOverrideHintsOnBothWhiteAndBlackKeys() {
        val hints = setOf(60, 61)
        for (key in hints) {
            assertEquals(Beret, keyHighlight(key, emptySet(), hints))
            assertEquals(Beak, keyHighlight(key, setOf(key), hints))
            assertEquals(Beak, keyHighlight(key, setOf(key), emptySet()))
            assertNull(keyHighlight(key, emptySet(), emptySet()))
        }
    }

    @Test fun keysCoverEveryLessonAndDrill() {
        val reachable = PianoKeys.whites.indices.flatMap { i ->
            listOf(i + .5f, i + 1f).mapNotNull { x -> PianoKeys.hit(x, .25f)?.first }
        }.toSet()
        assertEquals((48..72).toSet(), reachable)
        val scores = course.flatMap { it.scores.flatten() } + baseline
        assertTrue(scores.all { it.key in reachable })
        for (kind in Drill.values()) for (level in 0..2) repeat(12) {
            val task = exercise(kind, level, Random(it), listOf(1,1,2))
            assertTrue(task.notes.all { note -> note.key in reachable })
        }
    }

    @Test fun edgesBlackKeysAndVelocity() {
        assertNull(PianoKeys.hit(-.1f, .5f))
        assertNull(PianoKeys.hit(15f, .2f))
        assertNull(PianoKeys.hit(2f, 1f))
        assertNull(PianoKeys.hit(2f, -.1f))
        assertEquals(60, PianoKeys.hit(7.5f, .2f)!!.first)
        assertEquals(63, PianoKeys.hit(8.9f, .2f)!!.first)
        assertEquals(62, PianoKeys.hit(8.9f, .8f)!!.first)
        assertEquals(64, PianoKeys.hit(9.1f, .8f)!!.first)
        assertEquals(65, PianoKeys.hit(10f, .2f)!!.first)
        for (x in listOf(7.5f, 9f))
            assertTrue(PianoKeys.hit(x, .1f)!!.second < PianoKeys.hit(x, .55f)!!.second)
    }

    @Test fun shiftedBlackKeysMatchTheirVisibleEdges() {
        for ((edge, black) in PianoKeys.blacks) {
            val left = black.center - PianoKeys.blackWidth / 2
            val right = black.center + PianoKeys.blackWidth / 2
            val tip = PianoKeys.blackHeight
            assertEquals(black.note, PianoKeys.hit(left + .01f, tip - .01f)!!.first)
            assertEquals(black.note, PianoKeys.hit(right - .01f, tip - .01f)!!.first)
            assertEquals(black.note - 1, PianoKeys.hit(left - .01f, .4f)!!.first)
            assertEquals(black.note + 1, PianoKeys.hit(right + .01f, .4f)!!.first)
            assertEquals(black.note - 1, PianoKeys.hit(edge - .01f, tip)!!.first)
            assertEquals(black.note + 1, PianoKeys.hit(edge + .01f, tip)!!.first)
        }
    }

    @Test fun quickEdgeTapsStayVisibleWithoutHoldingNotes() = runBlocking {
        val frame = CompletableDeferred<Unit>()
        val lights = KeyHighlights(this) { frame.await() }
        val panel = Panel(Link.MISSING)
        for (x in listOf(.01f, 7.5f, 14.99f)) lights.press(PianoKeys.hit(x, .8f)!!.first)
        assertEquals(setOf(48, 60, 72), lights.visible(panel.held))
        assertNull(panel.startProblem)
        frame.complete(Unit)
        yield()
        assertEquals(setOf(60), lights.visible(setOf(60)))
        assertTrue(lights.visible(emptySet()).isEmpty())
    }

    @Test fun repeatingOneKeyRestartsOnlyItsOwnHighlight() = runBlocking {
        val first = CompletableDeferred<Unit>()
        val next = CompletableDeferred<Unit>()
        var frame = first
        val lights = KeyHighlights(this) { frame.await() }
        lights.press(48)
        lights.press(72)
        yield()
        frame = next
        lights.press(48)
        first.complete(Unit)
        yield()
        assertEquals(setOf(48), lights.visible(emptySet()))
        next.complete(Unit)
        yield()
        assertTrue(lights.visible(emptySet()).isEmpty())
    }

    @Test fun onlyAnOpenMidiPortHidesTheKeyboard() {
        for (link in Link.entries) {
            val panel = Panel(link)
            assertEquals(link.name, link != Link.LISTENING, panel.screen)
            assertEquals(link.name, panel.screen, panel.startProblem == null)
        }
        val verified = Panel(Link.LISTENING, input = InputCheck(verified = true))
        assertFalse(verified.screen)
        assertTrue(verified.ready)
    }

    @Test fun switchingInputClearsHeldNotesButRetryingSearchPreservesTouches() {
        val touch = Panel(Link.MISSING, screenHeld = setOf(60))
        val opening = touch.withLink(Link.OPENING)
        assertEquals(touch.held, opening.held)
        assertEquals(touch.held, opening.withLink(Link.ERROR).held)
        val midi = opening.withLink(Link.LISTENING)
        assertTrue(midi.screenHeld.isEmpty())
        assertFalse(midi.ready)
        val lost = midi.copy(input = InputCheck(verified = true, held = setOf(64), pedal = true))
            .withLink(Link.LOST)
        assertTrue(lost.screen)
        assertTrue(lost.held.isEmpty())
        assertFalse(lost.input.verified)
        assertNull(lost.startProblem)
    }

    @Test fun touchDoesNotVerifyMidi() {
        val screen = Panel(Link.MISSING, screenHeld = setOf(60))
        assertTrue(screen.ready)
        assertFalse(screen.input.verified)
        assertFalse(Panel(Link.LISTENING).ready)
        assertTrue(Panel(Link.LISTENING, input = InputCheck(verified = true)).ready)
    }

    @Test fun heldBassSlideAndCancellation() {
        val held = setOf(48, 60)
        assertTrue(PianoKeys.changes(held, mapOf(48 to 67, 60 to 70), 100).isEmpty())
        val slide = PianoKeys.changes(held, mapOf(48 to 80, 62 to 75), 200)
        assertEquals(listOf(Action.UP to 60, Action.DOWN to 62), slide.map { it.action to it.number })
        assertEquals(75, slide.last().value)
        val cancel = PianoKeys.changes(setOf(48, 62), emptyMap(), 300)
        assertEquals(listOf(48, 62), cancel.map { it.number })
        assertTrue(cancel.all { it.action == Action.UP && it.timeNanos == 300L })
    }

    @Test fun chordAndRepeatedLessonNotesReachScoring() {
        val chord = Attempt(exercise(Drill.CHORD, 0), 0)
        val events = PianoKeys.changes(emptySet(), mapOf(60 to 72, 64 to 70, 67 to 88), 1)
        assertTrue(events.map { chord.accept(it) }.last()!!.correct)
        val plan = initialPlan(6).copy(mode = Mode.WAIT)
        val performance = Performance(plan, 0)
        for (note in plan.notes) {
            val time = note.beat * plan.slot
            PianoKeys.changes(emptySet(), mapOf(note.key to 72), time).forEach(performance::accept)
            PianoKeys.changes(setOf(note.key), emptyMap(), time + 100_000_000L).forEach(performance::accept)
        }
        assertTrue(performance.finish()!!.ok)
    }

    private val piano = PianoSamples { java.io.File("src/main/assets", it).inputStream() }

    @Test fun everyKeyAndLayerHasStereoSoundAndFadesOut() {
        piano.preload()
        for (key in 48..72) {
            var previous = 0.0
            for (velocity in listOf(42, 72, 110)) {
                val out = ShortArray(PianoSamples.RATE * 2)
                piano.mix(out, 240, 7200, key, velocity)
                assertTrue(out.take(480).all { it.toInt() == 0 })
                assertTrue((480..6000 step 2).any { out[it] != out[it+1] })
                val energy = out.sumOf { it.toDouble() * it }
                assertTrue("Key $key at $velocity", energy > previous)
                assertTrue(out.takeLast(480).all { it.toInt() == 0 })
                previous = energy
            }
        }
    }

    @Test fun everyRecordingKeepsItsNaturalTailPastEightSeconds() {
        val rate = PianoSamples.RATE
        val block = ShortArray(rate * 2)
        for (key in 48..72 step 3) for (velocity in listOf(42, 72, 110)) {
            val note = piano.voice(key, velocity, rate)
            repeat(13) {
                block.fill(0)
                assertTrue("Early end for $key at $velocity", note.mix(block, 0, rate))
                assertTrue("Silent second $it for $key at $velocity", block.any { it.toInt() != 0 })
            }
            assertFalse(note.mix(ShortArray(4 * rate * 2), 0, 4 * rate))
        }
    }

    @Test fun releaseIsSmoothAtBothPlaybackRates() {
        for (rate in listOf(24000, 48000)) {
            val pcm = ShortArray(rate * 2) { 10000 }
            val note = PianoVoice(pcm, 1.0, 1f, rate)
            val out = ShortArray(rate * 2)
            val up = rate / 10
            note.releaseAfter(up)
            assertFalse(note.mix(out, 0, rate))
            assertEquals(10000, out[up * 2].toInt())
            assertTrue(out[(up + rate * 180 / 1000) * 2].toInt() in 310..320)
            assertTrue(out[(up + rate * 360 / 1000) * 2].toInt() in 9..11)
            assertEquals(0, out[(up + rate / 2) * 2].toInt())
        }
    }

    private fun PianoSampler.renderMs(ms: Int) = ShortArray(ms * 48 * 2).also { render(it) }

    @Test fun fastTapMatchesHalfSecondHoldOnlyOnTheTouchKeyboard() {
        val tap = PianoSampler(piano, touch = true)
        val held = PianoSampler(piano, touch = false)
        val preview = PianoSampler(piano, touch = false)
        val down = PianoKeys.changes(emptySet(), mapOf(60 to 72), 0).single()
        val up = PianoKeys.changes(setOf(60), emptyMap(), 30_000_000L).single()
        for (sampler in listOf(tap, held, preview)) {
            sampler.accept(down)
            sampler.renderMs(30)
        }
        tap.accept(up)
        preview.accept(up)
        val remaining = 500 - 30
        val sustained = tap.renderMs(remaining)
        assertArrayEquals(held.renderMs(remaining), sustained)
        val example = preview.renderMs(remaining)
        assertTrue(sustained.takeLast(960).max() > 10 * example.takeLast(960).max())
        held.accept(PianoKeys.changes(setOf(60), emptyMap(), 500_000_000L).single())
        assertArrayEquals(held.renderMs(500), tap.renderMs(500))
        assertTrue(tap.silent)
    }

    @Test fun nextStrikeDampsOnlyReleasedTapsIncludingRepeatedKeys() {
        for (next in listOf(60, 62)) {
            val touch = PianoSampler(piano, touch = true)
            val reference = PianoSampler(piano, touch = false)
            val chord = mapOf(48 to 60, 60 to 72)
            val bass = mapOf(48 to 60)
            for (sampler in listOf(touch, reference)) {
                PianoKeys.changes(emptySet(), chord, 0).forEach(sampler::accept)
                sampler.renderMs(40)
                val up = PianoKeys.changes(chord.keys, bass, 40_000_000L).single()
                if (sampler === touch) sampler.accept(up)
                sampler.renderMs(80)
                if (sampler === reference) sampler.accept(up)
                PianoKeys.changes(bass.keys, bass + (next to 86), 120_000_000L).forEach(sampler::accept)
            }
            assertArrayEquals(reference.renderMs(600), touch.renderMs(600))
        }
    }

    @Test fun samplerSoundsThenReleasesAllVoices() {
        val sampler = PianoSampler(piano, touch = true)
        val samples = ShortArray(480)
        PianoKeys.changes(emptySet(), mapOf(48 to 45, 60 to 80), 0).forEach(sampler::accept)
        repeat(5) { sampler.render(samples) }
        assertTrue(samples.any { it > 0 })
        PianoKeys.changes(setOf(48, 60), mapOf(48 to 45), 1).forEach(sampler::accept)
        repeat(100) { sampler.render(samples) }
        assertFalse(sampler.silent)
        assertTrue(samples.any { it < 0 })
        PianoKeys.changes(setOf(48), emptyMap(), 2).forEach(sampler::accept)
        repeat(40) { sampler.render(samples) }
        assertTrue(samples.any { it.toInt() != 0 })
        repeat(60) { sampler.render(samples) }
        assertTrue(sampler.silent)
        assertTrue(samples.all { it.toInt() == 0 })
    }
}
