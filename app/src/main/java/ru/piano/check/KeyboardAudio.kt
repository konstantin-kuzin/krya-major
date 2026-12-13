package ru.piano.check

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.os.Process
import android.util.Log
import java.util.concurrent.LinkedBlockingQueue

private const val RATE = 48000
private const val BLOCK = RATE / 200
private const val TAP_FRAMES = RATE * 500 / 1000

internal class PianoSampler(private val piano: PianoSamples, private val touch: Boolean) {
    private val held = mutableMapOf<Int, PianoVoice>()
    private val voices = mutableListOf<PianoVoice>()
    val silent get() = voices.isEmpty()

    fun accept(event: MidiEvent) {
        val previous = held.remove(event.number)
        if (touch && event.action == Action.UP) previous?.releaseAfter(TAP_FRAMES)
        else previous?.releaseAfter()
        if (event.action == Action.DOWN) {
            // End the extra sustain on the next strike, leaving held fingers alone.
            if (touch) voices.forEach { it.dampReleasedTap() }
            val note = piano.voice(event.number, event.value, RATE)
            held[event.number] = note
            voices.add(note)
        }
    }

    fun render(output: ShortArray) {
        output.fill(0)
        // Let the previous strike decay through a repeated note.
        voices.removeAll { !it.mix(output, 0, output.size / 2) }
    }
}

/** Blocking audio writes must never stall note scoring or the metronome. */
internal class KeyboardAudio(piano: PianoSamples, touch: Boolean) {
    private data class Batch(val events: List<MidiEvent>, val beat: Int?)
    private val events = LinkedBlockingQueue<Batch>()
    private val cursor = PreviewCursor()
    val audibleBeat get() = cursor.beat
    private val thread = Thread({
        var track: AudioTrack? = null
        try {
            piano.preload()
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val sampler = PianoSampler(piano, touch)
            val samples = ShortArray(BLOCK * 2)
            val output = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .setBufferSizeInBytes(maxOf(BLOCK * 8, AudioTrack.getMinBufferSize(RATE,
                    AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT))).build()
            track = output
            val stamp = AudioTimestamp()
            var written = 0L
            fun applyBatch(batch: Batch) {
                batch.beat?.let { cursor.mark(written, it) }
                batch.events.forEach(sampler::accept)
            }
            while (!Thread.currentThread().isInterrupted) {
                if (written == 0L || touch && sampler.silent) {
                    applyBatch(events.take())
                    output.play()
                }
                while (true) applyBatch(events.poll() ?: break)
                sampler.render(samples)
                check(output.write(samples, 0, samples.size) == samples.size)
                written += BLOCK
                // В примере не останавливаем счётчик кадров на паузах между нотами.
                if (touch && sampler.silent) output.stop()
                if (cursor.waiting) {
                    cursor.presented(output.presentedFrames(stamp, RATE).coerceAtMost(written))
                }
            }
        } catch (_: InterruptedException) {
            // Keyboard closed while waiting for the next press.
        } catch (e: Exception) {
            Log.w("Piano", "Keyboard audio unavailable", e)
        } finally {
            track?.release()
        }
    }, "Piano audio").apply { start() }

    fun accept(event: MidiEvent) {
        if (thread.isAlive) events.offer(Batch(listOf(event), null))
    }

    fun preview(notes: List<MidiEvent>, beat: Int?) {
        check(thread.isAlive)
        events.offer(Batch(notes, beat))
    }

    fun close() = thread.interrupt()
}
