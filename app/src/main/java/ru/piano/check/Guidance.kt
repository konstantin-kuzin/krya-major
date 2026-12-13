package ru.piano.check

internal fun instruction(panel: Panel): Pair<String, String> = when (panel.link) {
    Link.SEARCHING, Link.OPENING -> "Ищу фортепиано" to
        "Если Android запросит доступ, разреши приложению получать ноты по USB."
    Link.UNSUPPORTED -> "MIDI недоступен" to
        "Android не сообщает о поддержке MIDI. Проверь системные настройки или попробуй другой планшет."
    Link.MISSING -> "Подключи фортепиано" to
        "Включи инструмент и соедини его с планшетом USB-кабелем для передачи данных. Поиск начнётся автоматически."
    Link.CHOOSE -> "Выбери инструмент" to "На каком фортепиано будешь играть?"
    Link.LOST -> "Проверь кабель" to
        "Соединение прервалось. Подключи фортепиано ещё раз и снова сыграй среднее до."
    Link.ERROR -> "Не удалось открыть MIDI" to
        "Закрой другие музыкальные приложения. Если Android запросит доступ, разреши получать ноты и повтори поиск."
    Link.LISTENING -> nextStep(panel.input)
}

private fun nextStep(input: InputCheck): Pair<String, String> = when {
    input.verified && input.extraNotes < 2 -> "Сыграй ещё ${if (input.extraNotes == 0) "две ноты" else "одну ноту"}" to
        "Среднее до получено. Нажми и отпусти одну клавишу за раз. Затем проверим аккорд."
    input.pendingChord.isNotEmpty() -> "Отпусти все клавиши" to
        "Планшет получил аккорд. Теперь проверим отпускание клавиш."
    input.verified && input.chord.isEmpty() -> "Сыграй аккорд" to
        "Нажми три клавиши вместе и отпусти их. Я покажу, какие ноты получил планшет."
    input.verified -> "Фортепиано подключено" to
        ("Аккорд " + input.chord.joinToString(" · ") { noteName(it) } + " получен. " + when {
            input.pedalChecked -> "Педаль тоже работает."
            input.pedal == true -> "Теперь отпусти педаль."
            else -> "Если есть педаль, нажми и отпусти её."
        })
    MIDDLE_C in input.held -> "Отпусти среднее до" to
        "Планшет получил до первой октавы, MIDI 60. Осталось проверить отпускание клавиши."
    input.changedChannel -> "Канал изменился" to
        "Сейчас выбран канал ${input.channel}. Нажми и отпусти среднее до для повторной проверки."
    input.lastNote != null -> "Попробуй среднее до" to
        "Получена нота ${noteName(input.lastNote)}, MIDI ${input.lastNote}. Нужна MIDI 60. Проверь октаву и выключи транспонирование."
    else -> "Нажми и отпусти среднее до" to
        "Найди в середине клавиатуры белую клавишу слева от двух чёрных. Если сигнала нет, проверь настройки MIDI на инструменте."
}
