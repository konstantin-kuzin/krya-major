package ru.piano.check

/** Один поток записывает звук и метки, сессия читает только уже прозвучавший шаг. */
internal class PreviewCursor {
    private data class Marker(val frame: Long, val beat: Int)
    private val pending = ArrayDeque<Marker>()
    val waiting get() = pending.isNotEmpty()

    @Volatile var beat: Int? = null
        private set

    fun mark(frame: Long, beat: Int) {
        pending.addLast(Marker(frame, beat))
    }

    fun presented(frames: Long) {
        while (pending.isNotEmpty() && pending.first().frame < frames) {
            beat = pending.removeFirst().beat
        }
    }
}
