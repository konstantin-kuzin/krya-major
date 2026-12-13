package ru.piano.check

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow

/** Stereo PCM shared by the live keyboard, examples and accompaniment. */
internal class PianoSamples(private val open: (String) -> InputStream) {
    companion object {
        const val RATE = 24000
        const val RELEASE_MS = 360 // Time from key-up to -60 dB, independent of sample rate.
        const val RELEASE_FRAMES = RATE * RELEASE_MS / 1000
        private val layers = intArrayOf(5, 9, 13)
    }

    private val bank = Array(9) { i ->
        Array(layers.size) { layer ->
            lazy {
                val path = "piano/${48 + i * 3}-${layers[layer]}.pcm"
                val bytes = open(path).use { it.readBytes() }
                val data = ShortArray(bytes.size / 2)
                ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(data)
                data
            }
        }
    }

    // Run before streaming so a finger press never waits for asset I/O.
    fun preload() = bank.forEach { row -> row.forEach { it.value } }

    fun voice(key: Int, velocity: Int, rate: Int): PianoVoice {
        require(key in 21..108)
        val root = ((key - 48 + 1) / 3).coerceIn(0, bank.lastIndex)
        val layer = when {
            velocity < 56 -> 0
            velocity < 90 -> 1
            else -> 2
        }
        // The recordings are three semitones apart. Outside C3–C5, transpose the nearest end of the bank.
        val step = RATE.toDouble() / rate * 2.0.pow((key - 48 - root * 3) / 12.0)
        return PianoVoice(bank[root][layer].value, step, velocity / 120f, rate)
    }

    fun mix(output: ShortArray, start: Int, duration: Int, key: Int, velocity: Int) {
        val note = voice(key, velocity, RATE)
        val frames = output.size / 2 - start
        note.releaseAfter(minOf(duration, frames - RATE / 20))
        note.mix(output, start, frames)
    }
}

internal class PianoVoice(
    private val pcm: ShortArray, private val step: Double, private var gain: Float, rate: Int
) {
    private var position = 0.0
    private var age = 0
    private var release = Int.MAX_VALUE
    private val minimum = rate * 60 / 1000
    private val decay = .001.pow(1000.0 / (PianoSamples.RELEASE_MS * rate)).toFloat()

    fun releaseAfter(frame: Int = age) {
        release = maxOf(minimum, age, frame)
    }

    fun dampReleasedTap() {
        if (release != Int.MAX_VALUE && release > age) releaseAfter()
    }

    /** Offsets and lengths are stereo frames. Return true while the note still sounds. */
    fun mix(output: ShortArray, start: Int, frames: Int): Boolean {
        var index = start * 2
        repeat(frames) {
            val frame = position.toInt()
            if (frame + 1 >= pcm.size / 2 || gain < .0001f) return false
            val frac = (position - frame).toFloat()
            for (channel in 0..1) {
                val source = frame * 2 + channel
                val sample = pcm[source] + (pcm[source + 2] - pcm[source]) * frac
                val sum = output[index] + (sample * gain).toInt()
                // Keep headroom for chords without hard clipping a loud attack.
                output[index++] = when {
                    sum > 24576 -> 32767 - 8191 * 8191 / (sum - 16385)
                    sum < -24576 -> -32767 + 8191 * 8191 / (-sum - 16385)
                    else -> sum
                }.toShort()
            }
            if (age++ >= release) gain *= decay
            position += step
        }
        return true
    }
}
