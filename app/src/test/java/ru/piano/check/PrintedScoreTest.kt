package ru.piano.check

import java.io.File
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Test

class PrintedScoreTest {
    // Контрольные суммы последовательностей из версии 0.7.17 до перехода на MusicXML.
    @Test fun musicXmlPreservesEveryAttackReleaseHandAndBar() {
        val expected = mapOf(
            128 to "b86555686243bc89d95ce7bab96a5a9f9067f1bc132fdf2f2ce880d0794acef3",
            129 to "bb6bc8d0a35bdb17f4cb46c66ca1dba23617a9573e942dc10646aca7dd6c1fd7",
            130 to "6785d487221e3233bcc55396a3395a975316a71ae0b59c028d6dbd800b2621de",
            131 to "a55257289b9832eb19c241c72ef655ff8f59128b02f56cbefe66eec8a8d06017",
            132 to "13cf74982f58986f6ac0be42c6c6fda54d6edee80be7fe5538632710f8fb7eb3",
            133 to "cb93eae8e902ba7050fce01cb62f47922ce2e4b2445b093f881de992c3f92884",
            134 to "979f9c55307b13b32106bef231cbedf68d7f3434439173e88a88ec3aa8ba634d",
            135 to "8d1e5d60f3f5abeb091f7e5acdf00b12f68531d7bf9db7e45cfa52054144aa10",
        )
        for ((id, hash) in expected) {
            val events = initialPlan(id).notes.joinToString("\n") {
                "${it.beat},${it.key},${it.length},${if (it.bass) 2 else 1},${it.bar}"
            }
            val digest = MessageDigest.getInstance("SHA-256").digest(events.toByteArray())
            assertEquals("Мелодия $id", hash, digest.joinToString("") { "%02x".format(it) })
        }
    }

    @Test fun printedScoresHaveCompleteSystemsAndPlayableKeys() {
        val piano = PianoSamples { File("src/main/assets", it).inputStream() }
        val checked = mutableSetOf<Int>()
        for ((id, barCount, headCount) in listOf(
            Triple(128, 84, 342), Triple(129, 34, 181), Triple(130, 22, 104), Triple(131, 8, 55),
            Triple(132, 64, 424), Triple(133, 92, 686),
            Triple(134, 13, 64), Triple(135, 23, 211)
        )) {
            val p = initialPlan(id)
            val score = requireNotNull(p.item.printed)
            assertEquals(barCount, p.bars)
            assertEquals(headCount, score.sourceBars.sumOf { it.heads.size })
            assertTrue(score.sourceBars.all { bar ->
                bar.heads.all { it.offset >= 0 && it.offset + it.length <= bar.slots }
            })
            for (zoom in listOf(false, true)) for (narrow in listOf(false, true)) {
                val pages = score.pages(zoom, if (narrow) 400 else 1000)
                assertFalse(pages.any { it.isEmpty() })
                assertEquals((1..p.bars).toList(), pages.flatMap { it.toList() })
            }
            val keys = PianoKeys.forScore(score)
            val reachable = keys.whites.indices.flatMap { i ->
                listOf(i + .5f, i + 1f).mapNotNull { keys.hit(it, .25f)?.first }
            }
            for ((key, tones) in p.notes.groupBy { it.key }) {
                assertTrue(key in reachable)
                assertTrue(tones.zipWithNext().all { (a, b) -> a.beat + a.length <= b.beat })
                if (checked.add(key)) {
                    val output = ShortArray(24000)
                    piano.mix(output, 0, 4800, key, 78)
                    assertTrue("MIDI $key", output.any { it.toInt() != 0 })
                }
            }
        }
    }

    @Test fun canonRepeatsTheThemeAnOctaveLowerAndEndsInThreeVoices() {
        val p = initialPlan(134)
        assertEquals(listOf(2, 1, 2, 1), (0..6 step 2).map(p.item::pulseAt))
        val theme = p.notes.filterNot { it.bass }.take(16)
        val answer = p.notes.filter { it.bass }.take(16)
        assertEquals(theme.map { Triple(it.beat + 12, it.key - 12, it.length) },
            answer.map { Triple(it.beat, it.key, it.length) })
        assertEquals(listOf(73, 72), theme.filter { it.bar == 6 }.map { it.key })
        assertTrue("Ми♭3" in p.noteGuide(p.item.startOf(12) + 2))
        assertEquals(listOf(55, 59, 67), p.groups.last().map { it.key })
        assertTrue(p.groups.last().all { it.length == 4 })
    }

    @Test fun minuetPickupKeepsTheMetronomeOnQuarterNotes() {
        val p = initialPlan(135).check()
        assertEquals(listOf(71, 79, 69, 77, 67, 76), p.notes.take(6).map { it.key })
        assertTrue(p.notes.take(6).all { p.short(it) && it.length == 1 })
        assertEquals(5, p.countInSlots)
        assertTrue("полдоли" in p.modeDescription())
        assertTrue("полдоли" in p.copy(mode = Mode.BEAT).modeDescription())
        assertFalse("полдоли" in p.copy(mode = Mode.BEAT, first = 2).modeDescription())
        assertEquals(listOf(3, 1, 2, 3, 1), (1..9 step 2).map(p.item::pulseAt))
        for (bar in 2..p.bars) {
            val excerpt = p.copy(first = bar, last = bar)
            assertEquals(0, (p.countInSlots + excerpt.start) % 2)
            assertEquals(3 * p.pulse, excerpt.countIn)
            assertEquals(1, p.item.pulseAt(excerpt.start))
        }
        assertEquals(listOf(50, 59, 77, 79), p.copy(first = 18).groups.first().map { it.key })
        assertEquals(3, p.end - p.item.startOf(23))
        assertEquals(p.end - 1, p.pauses().last())
    }

    @Test fun jurassicOctaveAndEliseAccidentals() {
        val theme = initialPlan(129)
        assertEquals(listOf(83, 84, 83), theme.notes.filter { it.bar == 24 && !it.bass }.map { it.key })
        assertTrue("Си♭5" in theme.noteGuide(theme.item.startOf(28)))
        assertEquals(listOf(84, 77, 83, 72), theme.notes.filter { it.bar >= 32 && !it.bass }.map { it.key })
        val elise = initialPlan(130)
        assertEquals(4, elise.notes.first().beat)
        assertEquals(listOf(76,75,76,75,76,71,74,72), elise.notes.take(8).map { it.key })
        assertEquals(33, elise.notes.last().key)
        assertTrue(elise.short(elise.notes.last()))
    }

    @Test fun birthdayKeepsThreePulsesAcrossDisplacedFirstBarline() {
        val p = initialPlan(131)
        assertEquals(48, p.end)
        assertEquals(listOf(0,1,2,4,6,8), p.notes.filterNot { it.bass }.take(6).map { it.beat })
        assertEquals(listOf(1,2,3,1,2,3), (0..10 step 2).map(p.item::pulseAt))
        assertTrue("До3" in p.noteGuide(4))
        assertTrue(p.copy(last = 1).notes.all { it.beat + it.length <= 4 })
        assertEquals(listOf(50,53,55,74), p.notes.filter { it.beat == 42 }.map { it.key })
    }

    @Test fun madWorldRepeatsOnlyTheMarkedSectionThenPlaysTheCoda() {
        val p = initialPlan(132)
        fun passage(first: Int) = p.copy(first = first, last = first + 27).notes.map {
            Triple(it.beat - p.item.startOf(first), it.key, it.length)
        }
        assertEquals(passage(5), passage(33))
        assertEquals(512, p.end)
        assertEquals(9, p.notes.single { it.bar == 63 && it.key == 65 && it.beat == 503 }.length)
        assertEquals(listOf(46,58), p.notes.filter { it.bar == 64 }.map { it.key })
        assertEquals(listOf(46,58,62,65), p.copy(first = 64).notes.map { it.key })
    }

    @Test fun thronesTiesRestartOnlyAtExcerptBoundaries() {
        val p = initialPlan(133)
        assertEquals(168, p.bpm)
        assertEquals(552, p.end)
        assertEquals(listOf(36,43,67,60,63,65), p.notes.take(6).map { it.key })
        assertTrue(p.notes.take(2).all { it.length == 12 })
        assertTrue(p.notes.none { it.bar == 2 && it.bass })
        assertEquals(listOf(36,43), p.copy(first = 2, last = 2).notes.filter { it.bass }.map { it.key })
        assertTrue(p.copy(last = 1).notes.take(2).all { it.length == 6 })
        assertEquals(listOf(68,84), p.notes.filter { it.key == 31 }.map { it.bar }.distinct())
        assertEquals(72, p.notes.last().key)
    }
}
