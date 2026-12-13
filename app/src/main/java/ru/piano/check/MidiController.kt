package ru.piano.check

import android.content.Context
import android.content.pm.PackageManager
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiManager
import android.media.midi.MidiOutputPort
import android.media.midi.MidiReceiver
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class Link { SEARCHING, UNSUPPORTED, MISSING, CHOOSE, OPENING, ERROR, LISTENING, LOST }
internal data class Instrument(val id: Int, val name: String)
internal data class Panel(
    val link: Link = Link.SEARCHING,
    val devices: List<Instrument> = emptyList(),
    val selected: Instrument? = null,
    val input: InputCheck = InputCheck(),
    val sound: Sound = Sound.IDLE,
    val screenHeld: Set<Int> = emptySet(),
) {
    val screen get() = link != Link.LISTENING
    fun withLink(link: Link, devices: List<Instrument> = emptyList(), selected: Instrument? = null) =
        Panel(link, devices, selected, screenHeld = if (link == Link.LISTENING) emptySet() else screenHeld)

    val ready get() = screen || input.verified
    val held get() = if (screen) screenHeld else input.held
    val startProblem: String? get() = when {
        !ready -> "Для проверки сигнала нажми и отпусти среднее до на фортепиано."
        screen && held.isNotEmpty() -> "Сначала отпусти все клавиши."
        held.isNotEmpty() || input.pedal == true -> "Сначала отпусти клавиши и педаль."
        else -> null
    }
}

/** All mutable session state and sound scheduling live on the MIDI thread. */
internal class MidiController(context: Context) {
    private val manager = if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_MIDI))
        context.getSystemService(MidiManager::class.java) else null
    private val thread = HandlerThread("Piano MIDI").apply { start() }
    private val worker = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    private var keyboardAudio: KeyboardAudio? = null
    private val mutable = MutableStateFlow(Panel())
    val state = mutable.asStateFlow()
    private var panel: Panel
        get() = mutable.value
        set(value) { mutable.value = value }
    private val piano = PianoSamples { context.assets.open(it) }
    private val sound = SoundCheck(worker, piano) { panel = panel.copy(sound = it) }
    private var device: MidiDevice? = null
    val lesson = LessonSession(context, worker, piano, { device }, { panel }) {
        sound.stop()
        panel = panel.copy(sound = Sound.IDLE)
    }
    val trainer = TrainerSession(context,worker,piano) { panel }
    private var source: MidiOutputPort? = null
    private var receiver: MidiReceiver? = null
    private var generation = 0L
    private var registered = false
    private var active = false
    private var preferred: Int? = null
    private val timeout = Runnable { fail() }
    private val rescan = Runnable { if (active) scan() }

    // При подключении Android может сразу заменить только что объявленный порт.
    private fun scheduleScan() {
        worker.removeCallbacks(rescan)
        worker.postDelayed(rescan, 120)
    }

    private val callback = object : MidiManager.DeviceCallback() {
        override fun onDeviceAdded(info: MidiDeviceInfo) {
            if (active && info.type == MidiDeviceInfo.TYPE_USB) scheduleScan()
        }

        override fun onDeviceRemoved(info: MidiDeviceInfo) {
            if (!active || info.type != MidiDeviceInfo.TYPE_USB) return
            if (panel.selected?.id == info.id) {
                release()
                preferred = null
                setLink(Link.LOST)
            }
            scheduleScan()
        }
    }

    fun start() = worker.post { connect() }

    private fun setLink(link: Link, devices: List<Instrument> = emptyList(), selected: Instrument? = null) {
        val next = panel.withLink(link, devices, selected)
        if (next.screen) {
            if (keyboardAudio == null) keyboardAudio = KeyboardAudio(piano, touch = true)
        } else {
            lesson.interrupt()
            trainer.interrupt()
            keyboardAudio?.close()
            keyboardAudio = null
        }
        panel = next
    }

    fun touch(touches: Map<Int, Int>, time: Long = System.nanoTime()) = worker.post {
        val audio = keyboardAudio ?: return@post
        val changes = PianoKeys.changes(panel.held, touches, time)
        panel = panel.copy(screenHeld = touches.keys)
        for (event in changes) {
            audio.accept(event)
            lesson.accept(event)
            trainer.accept(event)
        }
    }

    fun retry() = worker.post {
        if (active && !lesson.state.value.playing && !trainer.state.value.busy) connect()
    }

    fun select(id: Int) = worker.post {
        if (active && panel.devices.any { it.id == id }) {
            preferred = id
            scan(force = true)
        }
    }

    fun testSound() = worker.post {
        val current = device
        if (current != null && panel.input.verified && !panel.sound.playing) sound.play(current)
    }

    fun heard(yes: Boolean) = worker.post {
        if (panel.sound == Sound.QUESTION) {
            panel = panel.copy(sound = if (yes) Sound.HEARD else Sound.SILENT)
        }
    }

    fun stopSound() = worker.post {
        if (panel.sound.playing) {
            sound.stop()
            panel = panel.copy(sound = Sound.IDLE)
        }
    }

    fun stop() = worker.post { disconnect() }

    fun destroy() {
        worker.post {
            disconnect()
            thread.quitSafely()
        }
    }

    @Suppress("DEPRECATION")
    private fun connect() {
        active = true
        val midi = manager
        if (midi == null) {
            setLink(Link.UNSUPPORTED)
            return
        }
        try {
            if (!registered) {
                if (Build.VERSION.SDK_INT >= 33) {
                    midi.registerDeviceCallback(MidiManager.TRANSPORT_MIDI_BYTE_STREAM, { worker.post(it) }, callback)
                } else {
                    midi.registerDeviceCallback(callback, worker)
                }
                registered = true
            }
            scan(force = true)
        } catch (_: RuntimeException) {
            fail()
        }
    }

    @Suppress("DEPRECATION")
    private fun scan(force: Boolean = false) {
        val midi = manager ?: return
        try {
            val all = if (Build.VERSION.SDK_INT >= 33)
                midi.getDevicesForTransport(MidiManager.TRANSPORT_MIDI_BYTE_STREAM)
            else midi.devices.toList()
            val usb = all.filter { it.type == MidiDeviceInfo.TYPE_USB }.sortedBy { it.id }
            val list = usb.map { info ->
                val props = info.properties
                val name = props.getString(MidiDeviceInfo.PROPERTY_NAME)?.takeIf { it.isNotBlank() }
                    ?: props.getString(MidiDeviceInfo.PROPERTY_PRODUCT)?.takeIf { it.isNotBlank() }
                    ?: "USB MIDI"
                Instrument(info.id, name)
            }
            val selected = panel.selected
            if (!force && selected != null && selected in list) {
                panel = panel.copy(devices = list)
                return
            }
            val lost = !force && (panel.link == Link.LOST || selected != null)
            release()
            if (usb.isEmpty()) {
                preferred = null
                setLink(if (lost) Link.LOST else Link.MISSING)
                return
            }
            val chosen = list.find { it.id == preferred } ?: list.singleOrNull()
            if (chosen == null) {
                setLink(Link.CHOOSE, list)
                return
            }
            preferred = chosen.id
            setLink(Link.OPENING, list, chosen)
            val info = usb.first { it.id == chosen.id }
            val token = generation
            worker.postDelayed(timeout, 7000)
            // The main looper can still receive late opens after the worker has been shut down.
            midi.openDevice(info, { opened ->
                if (!worker.post { attach(token, opened) }) runCatching { opened?.close() }
            }, main)
        } catch (_: RuntimeException) {
            fail()
        }
    }

    private fun attach(token: Long, opened: MidiDevice?) {
        if (token != generation || !active) {
            runCatching { opened?.close() }
            return
        }
        worker.removeCallbacks(timeout)
        device = opened
        val port = runCatching {
            if (opened != null && opened.info.outputPortCount > 0) opened.openOutputPort(0) else null
        }.getOrNull()
        if (port == null) {
            fail()
            return
        }
        source = port
        val stream = MidiStream()
        val listener = object : MidiReceiver() {
            override fun onSend(data: ByteArray, offset: Int, count: Int, timestamp: Long) {
                val arrival = System.nanoTime()
                val packet = data.copyOfRange(offset, offset + count)
                worker.post {
                    if (generation != token) return@post
                    val events = stream.read(packet, 0, packet.size, timestamp, arrival)
                    if (events.isEmpty()) return@post
                    var input = panel.input
                    for (event in events) {
                        val next = input.accept(event)
                        if (next === input) continue
                        if (input.channel != null && next.channel != input.channel) {
                            trainer.interrupt()
                            lesson.interrupt("Канал изменился. Проверь среднее до.")
                        } else {
                            lesson.accept(event)
                            trainer.accept(event)
                        }
                        input = next
                    }
                    if (input.channel != panel.input.channel && panel.input.channel != null) {
                        sound.stop()
                        panel = panel.copy(input = input, sound = Sound.IDLE)
                    } else {
                        panel = panel.copy(input = input)
                    }
                }
            }
        }
        receiver = listener
        try {
            port.connect(listener)
            setLink(Link.LISTENING, panel.devices, panel.selected)
        } catch (_: RuntimeException) {
            fail()
        }
    }

    private fun fail() {
        release()
        setLink(Link.ERROR, panel.devices, panel.selected)
    }

    private fun release(stopping: Boolean = false) {
        // Останавливаем пример до закрытия порта, чтобы успеть отправить отпускания нот.
        if (stopping || !panel.screen) {
            lesson.interrupt()
            trainer.interrupt()
        }
        generation++
        worker.removeCallbacks(timeout)
        sound.stop()
        receiver?.let { runCatching { source?.disconnect(it) } }
        receiver = null
        runCatching { source?.close() }
        source = null
        runCatching { device?.close() }
        device = null
    }

    private fun disconnect() {
        keyboardAudio?.close()
        keyboardAudio = null
        active = false
        worker.removeCallbacks(rescan)
        if (registered) runCatching { manager?.unregisterDeviceCallback(callback) }
        registered = false
        release(stopping = true)
        panel = Panel()
    }
}
