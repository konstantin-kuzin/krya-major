package ru.piano.check

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.midi.MidiDevice
import android.media.midi.MidiInputPort
import android.os.Handler

internal enum class Sound {
    IDLE, INSTRUMENT, TABLET, QUESTION, HEARD, SILENT, LOCAL_END, FAILED;

    val playing get() = this == INSTRUMENT || this == TABLET
}

private val phrase = intArrayOf(60, 64, 67, 72)
private const val STEP_MS = 370
private const val NOTE_MS = 300

/** Only this class can write MIDI. Incoming key events are never routed here. */
internal class SoundCheck(private val handler: Handler, private val piano: PianoSamples, private val report: (Sound) -> Unit) {
    private var port: MidiInputPort? = null
    private var track: AudioTrack? = null
    private var key: Int? = null
    private var index = 0

    private val advance = object : Runnable {
        override fun run() {
            try {
                when {
                    track != null -> finish(Sound.LOCAL_END)
                    key != null -> {
                        releaseKey()
                        handler.postDelayed(this, (STEP_MS - NOTE_MS).toLong())
                    }
                    index == phrase.size -> finish(Sound.QUESTION)
                    else -> {
                        val note = phrase[index++]
                        key = note
                        port!!.send(byteArrayOf(0x90.toByte(), note.toByte(), 70), 0, 3)
                        handler.postDelayed(this, NOTE_MS.toLong())
                    }
                }
            } catch (_: Exception) {
                finish(Sound.FAILED)
            }
        }
    }

    fun play(device: MidiDevice) {
        stop()
        port = runCatching {
            if (device.info.inputPortCount > 0) device.openInputPort(0) else null
        }.getOrNull()
        if (port != null) {
            index = 0
            report(Sound.INSTRUMENT)
            advance.run()
        } else {
            // The local example checks only the tablet. Never mark the MIDI output as verified.
            try {
                val rate = PianoSamples.RATE
                val samples = localExample(rate)
                val player = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(rate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                    .setBufferSizeInBytes(samples.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track = player
                check(player.write(samples, 0, samples.size) == samples.size)
                player.play()
                report(Sound.TABLET)
                handler.postDelayed(advance, STEP_MS * phrase.size + PianoSamples.RELEASE_MS + 100L)
            } catch (_: Exception) {
                finish(Sound.FAILED)
            }
        }
    }

    private fun releaseKey() {
        key?.let { port?.send(byteArrayOf(0x80.toByte(), it.toByte(), 0), 0, 3) }
        key = null
    }

    private fun finish(result: Sound) {
        stop()
        report(result)
    }

    fun stop() {
        handler.removeCallbacks(advance)
        runCatching { releaseKey() }
        key = null
        runCatching { port?.close() }
        port = null
        runCatching { track?.stop() }
        runCatching { track?.release() }
        track = null
    }

    private fun localExample(rate: Int): ShortArray {
        val step = rate * STEP_MS / 1000
        val duration = rate * NOTE_MS / 1000
        val samples = ShortArray((step * phrase.size + PianoSamples.RELEASE_FRAMES) * 2)
        phrase.forEachIndexed { index, note ->
            piano.mix(samples, index * step, duration, note, 70)
        }
        return samples
    }
}
