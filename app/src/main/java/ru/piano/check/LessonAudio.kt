package ru.piano.check

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.media.midi.MidiDevice
import android.media.midi.MidiInputPort
import kotlin.math.*

// Нулевая метка означает, что вывод ещё не начался. Счётчик прочитанных
// кадров используем только при отсутствии временных меток на устройстве.
internal fun AudioTrack.presentedFrames(stamp: AudioTimestamp, rate: Int): Long {
    if (!getTimestamp(stamp)) return playbackHeadPosition.toLong()
    if (stamp.framePosition == 0L) return 0L
    return stamp.framePosition + (System.nanoTime() - stamp.nanoTime) * rate / 1_000_000_000L
}

/** Render one continuous buffer so the beat does not depend on UI frame timing. */
internal class LessonAudio(private val piano: PianoSamples) {
    private val rate = PianoSamples.RATE
    private var track: AudioTrack? = null
    private var port: MidiInputPort? = null
    private var localPreview: KeyboardAudio? = null
    private var queuedBeat: Int? = null
    private val sounding = mutableSetOf<Int>()
    private data class Event(val time:Long,val key:Int,val velocity:Int)
    private var events = ArrayDeque<Event>()
    private val stamp = AudioTimestamp()
    val onTablet get() = track != null || localPreview != null

    fun prepare(plan: Plan, device: MidiDevice?) {
        stop()
        if (plan.mode == Mode.LISTEN) {
            port = runCatching { device?.openInputPort(0) }.getOrNull()
            if (port == null && plan.listeningToMelody) {
                piano.preload()
                localPreview = KeyboardAudio(piano, touch = false)
            }
            if (port != null || localPreview != null) {
                events = ArrayDeque(plan.notes.flatMap {
                    val start = (it.beat - plan.start) * plan.slot
                    val duration = it.length * plan.slot
                    val release = if (plan.short(it)) duration/3 else duration-15_000_000L
                    listOf(Event(start,it.key,plan.velocity(it)),Event(start+release,-it.key,0))
                }.sortedBy { it.time })
                return
            }
        } else if (!plan.timed) return
        val count = if (plan.timed) plan.countInSlots else 0
        fun frame(beat: Int) = (beat * rate * 60.0 / plan.bpm / plan.item.units).roundToInt()
        val size = plan.end - plan.start + count
        val tail = if (plan.timed) 0 else PianoSamples.RELEASE_FRAMES
        val samples = ShortArray((frame(size) + tail) * 2)
        if (plan.timed) {
            for (beat in 0 until size step plan.item.units) {
                val position = plan.start + beat - count
                val strong = beat == 0 || (beat >= count && !plan.mode.independent &&
                    plan.item.pulseAt(position) == 1)
                click(samples,frame(beat),if (strong) 1440.0 else 960.0,if (strong) 10000 else 8000)
            }
        } else for (n in plan.notes) {
            val q = n.beat - plan.start
            val length=frame(q+n.length)-frame(q)
            piano.mix(samples,frame(q),if(plan.short(n)) length/3 else length-360,n.key,plan.velocity(n))
        }
        play(samples)
    }

    // Render the count-in, clicks and other part against one audio clock.
    fun train(task:Exercise, notes:List<Tone>, timed:Boolean, count:Int) {
        stop()
        fun frame(q:Int)=(q*rate*60.0/task.bpm).roundToInt()
        val tail = if (timed) 0 else PianoSamples.RELEASE_FRAMES
        val samples=ShortArray((frame(task.beats+count) + tail) * 2)
        if(timed) for(q in -count until task.beats) {
            if(q in task.silent || (q>=0 && task.kind==Drill.START)) continue
            click(samples,frame(q+count),if(q%4==0) 1440.0 else 960.0,6500)
        }
        for(n in notes) {
            val q=n.beat+count
            val velocity=when(task.kind) {
                Drill.LOUD -> 32+whiteKeys.indexOf(n.key)*20
                Drill.BALANCE -> if(n.bass) 35 else 85
                else -> 72
            }
            piano.mix(samples,frame(q),frame(q+n.length)-frame(q)-380,n.key,velocity)
        }
        play(samples)
    }

    private fun click(samples: ShortArray, start: Int, hz: Double, level: Int) {
        val step = 2 * PI * hz / rate
        for (i in 0 until 900) {
            val envelope = min(1.0, min(i, 900-i) / 110.0) * (1.0 - 0.6*i/900)
            val sample = (level * envelope * (sin(step*i) + .25*sin(2*step*i))).toInt().toShort()
            samples[(start+i)*2] = sample
            samples[(start+i)*2+1] = sample
        }
    }

    private fun play(samples:ShortArray) {
        // Fade the last 15 ms without extending the beat clock.
        val fade = rate * 15 / 1000
        for (i in 0 until fade * 2) {
            val index = samples.lastIndex - i
            samples[index] = (samples[index] * (i / 2) / fade).toShort()
        }
        val output = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(samples.size*2).build()
        track = output
        check(output.write(samples,0,samples.size) == samples.size)
        output.play()
    }

    fun estimatedStart(): Long? {
        val output = track ?: return null
        if (!output.getTimestamp(stamp) || stamp.framePosition <= 0) return null
        return stamp.nanoTime - stamp.framePosition * 1_000_000_000L / rate
    }

    fun playedNanos(): Long = (track?.presentedFrames(stamp, rate) ?: 0L) * 1_000_000_000L / rate

    private fun send(key: Int,velocity:Int=0) {
        port?.send(byteArrayOf((if (key > 0) 0x90 else 0x80).toByte(),abs(key).toByte(),velocity.toByte()),0,3)
        if (key > 0) sounding.add(key) else sounding.remove(-key)
    }

    // Отправляем все голоса одного шага и его метку одним блоком. Темп может
    // меняться во время прослушивания, поэтому сохраняем именно номер шага.
    fun previewBeat(plan: Plan, elapsed: Long, now: Long): Int? {
        if (track != null) {
            val played = playedNanos()
            if (played <= 0L) return null
            return plan.start + (played / plan.slot).toInt()
        }
        val preview = localPreview
        val step = (plan.start + (elapsed / plan.slot).toInt()).coerceAtMost(plan.end)
        if (queuedBeat != step || (events.isNotEmpty() && events.first().time <= elapsed)) {
            val notes = mutableListOf<MidiEvent>()
            while (events.isNotEmpty() && events.first().time <= elapsed) {
                val e = events.removeFirst()
                if (preview == null) send(e.key, e.velocity)
                else notes.add(MidiEvent(if (e.key > 0) Action.DOWN else Action.UP,
                    1, abs(e.key), e.velocity, now, now, true))
            }
            preview?.preview(notes, step.takeUnless { it == queuedBeat })
            queuedBeat = step
        }
        return if (preview == null) step else preview.audibleBeat
    }

    fun stop() {
        queuedBeat = null
        events.clear()
        sounding.toList().forEach { runCatching { send(-it) } }
        sounding.clear()
        runCatching { port?.close() }
        port = null
        localPreview?.close()
        localPreview = null
        runCatching { track?.stop() }
        runCatching { track?.release() }
        track = null
    }
}
