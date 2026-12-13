package ru.piano.check

/** Stable IDs keep each arrangement's attempts separate from the numbered course. */
internal data class Melody(
    val credit: String,
    val tempo: Int,
    val fingers: String? = null,
    val subdivisions: Int = 1,
    val meter: Int = 4
)

internal const val SLOW_TEMPO = 50
internal const val MIN_LISTEN_BPM = 40
internal const val MAX_LISTEN_BPM = 120
internal const val LISTEN_STEP = 5

internal val Plan.maxListenBpm get() = maxOf(item.target, MAX_LISTEN_BPM)
internal val Plan.listeningToMelody get() = mode == Mode.LISTEN && melody != null

// Older versions saved the fixed 50 BPM in "bpm" for every preview.
internal fun Plan.restoredTempo(savedBpm: Int, listenBpm: Int): Int =
    if (listeningToMelody) listenBpm.coerceIn(MIN_LISTEN_BPM, maxListenBpm) else savedBpm

// Keep the event timeline in the original tempo. Only the rate at which it
// advances changes, so a held note is neither retriggered nor transposed.
internal class ListeningClock(private val initialBpm: Int, private var origin: Long) {
    private var bpm = initialBpm
    private var offset = 0L

    fun elapsed(now: Long) = offset + (now - origin) * bpm / initialBpm

    fun setTempo(now: Long, newBpm: Int) {
        offset = elapsed(now)
        origin = now
        bpm = newBpm
    }
}

// Short right-hand arrangements in C. The last bell in Frère Jacques uses the upper G.
private val firstSongs = listOf(
    Study(101,"Горячие булочки",Hand.RIGHT,
        "Поставь большой палец на До4. Спускайся от ми к до. В третьем такте играй по две ноты на щелчок.",
        listOf("3-2-1--- 3-2-1--- 11112222 3-2-1---"),
        Melody("Hot Cross Buns",80,subdivisions=2)),
    Study(102,"У Мэри был барашек",Hand.RIGHT,
        "Начни с ми. Сыграй ми, ре, до и вернись к ми. В конце второй фразы задержись на до.",
        listOf("3212 333- 222- 355- 3212 3333 2232 1---"),
        Melody("Mary Had a Little Lamb",85)),
    Study(103,"Ода к радости",Hand.RIGHT,
        "Положи пальцы от до до соль. Первые три такта повторятся. Слушай, как меняется конец фразы.",
        listOf("3345 5432 1123 322- 3345 5432 1123 211-"),
        Melody("Л. ван Бетховен",90)),
    Study(104,"Jingle Bells",Hand.RIGHT,
        "Начни с трёх ми. Третья звучит две доли. В третьем такте после соль сыграй до большим пальцем.",
        listOf("333- 333- 3512 3--- 4444 4333 3554 2-1-"),
        Melody("Дж. Пирпонт · Припев",100)),
    Study(105,"Маленькая звёздочка",Hand.RIGHT,
        "Начни с двух до. Сыграй соль безымянным, ля мизинцем. Чтобы спуститься к фа, немного сдвинь кисть влево.",
        listOf("1155 665- 4433 221- 5544 332- 5544 332- 1155 665- 4433 221-"),
        Melody("Twinkle, Twinkle, Little Star",80,"1144 554 4433 221 5544 332 5544 332 1144 554 4433 221")),
    Study(106,"Братец Яков",Hand.RIGHT,
        "Повторяй каждую фразу дважды. В пятом такте считай «раз-и, два-и». В конце сыграй звон колокола.",
        listOf("1-2-3-1- 1-2-3-1- 3-4-5--- 3-4-5--- 56543-1- 56543-1- 1-5-1--- 1-5-1---"),
        Melody("Frère Jacques",90,"1231 1231 345 345 454321 454321 151 151",2))
)

// Short exercises, simplified and transposed to the white keys, not full scores.
private val pop = listOf(
    Study(132, "Mad World", Hand.BOTH,
        "Считай на четыре. После такта 32 повтори такты 5–32. В приложении это такты 33–60.",
        emptyList(), Melody("Роланд Орзабал · 36 тактов с повтором", 80, subdivisions = 2), PrintedScore("madWorld")),
    Study(107,"Golden",Hand.RIGHT,
        "Начни с двух си слева от До4. Сыграй ми мизинцем. Во второй половине играй по две ноты на долю.",
        listOf("bb3-333- bb2-2-a- 2222111b 2222111b"),
        Melody("HUNTR/X · Припев",80,"225555 22441 44443332 44443332",2)),
    Study(108,"As It Was",Hand.RIGHT,
        "Положи большой палец на до, мизинец на соль. Сыграй первые две ноты за одну долю. Сравни окончания фраз.",
        listOf("123-2-2- 221-553- 123-2-2- 221-2-1-"),
        Melody("Harry Styles · Вступление",85,subdivisions=2)),
    Study(109,"Faded",Hand.RIGHT,
        "Сыграй три до и ми. Перенеси кисть вправо к Ля4, потом вернись через ми к Си3 и Ля3.",
        listOf("1113 6665 3333 bbba"),
        Melody("Alan Walker · Вступление",90,"1113 5554 3333 2221")),
    Study(110,"APT.",Hand.RIGHT,
        "Нужны только до и ре. В начале такта сыграй два до за одну долю. В последнем такте чередуй ре и до.",
        listOf("111-1-1- 111-1-1- 111-1-1- 212-1-2-"),
        Melody("ROSÉ и Bruno Mars · Припев",95,subdivisions=2))
)

private val rock = listOf(
    Study(111,"In the End",Hand.RIGHT,
        "Расположи большой палец на ре, мизинец на ля. В конце второго такта быстро сыграй ми и фа.",
        listOf("2-6-6-4- 3-3-3-34 2-6-6-4- 3-------"),
        Melody("Linkin Park · Вступление",90,"1553 22223 1553 2",2)),
    Study(112,"Seven Nation Army",Hand.RIGHT,
        "Первое ми держи полторы доли. Коротко повтори ми на «и» перед третьим щелчком. Заверши на Си3.",
        listOf("3--35-32 1---b--- 3--35-32 1---b---"),
        Melody("The White Stripes · Рифф",90,"44543 21 44543 21",2)),
    Study(113,"Кукушка",Hand.RIGHT,
        "Начни с Ля3, затем сыграй До4 и Ми4. Помоги мизинцу сыграть соль лёгким движением кисти вправо.",
        listOf("a--13-1- 3--23-5- 2--1b--- 1-b-a---"),
        Melody("Кино · Вступление",80,"1353 5345 432 321",2)),
    Study(124,"Звезда по имени Солнце",Hand.RIGHT,
        "Чередуй фа и ми. После второго фа дотянись мизинцем до До5. В последнем такте задержись на ми и ля.",
        listOf("43484348 43484348 43484348 3---6---"),
        Melody("Кино · Вступление",85,"21252125 21252125 21252125 14",2)),
    Study(125,"Группа крови",Hand.RIGHT,
        "Спустись от До4 до Ля3. Трижды сыграй ми мизинцем. Во второй фразе вернись с ми на си.",
        listOf("1-b-a-a- 333-a--- 11b-b-bb 333-b---"),
        Melody("Кино · Припев",90,"3211 5551 332222 5552",2)),
    Study(126,"Пачка сигарет",Hand.RIGHT,
        "Начни с Си4. Спустись через ля и ми к До4. Во втором такте перенеси большой палец на Си3.",
        listOf("7631-531 2-631b-- 7631-531 2-631b--"),
        Melody("Кино · Вступление",80,"5421421 25321 5421421 25321",2)),
    Study(127,"Кончится лето",Hand.RIGHT,
        "Начни с Си3. На повторах слегка отпускай клавишу перед каждым нажатием. В конце восьмого такта вернись к Си3.",
        listOf("b-3-5555 5-5-43b- 2-4-4444 4-4-4-65 b-2-4444 4-4-6-5- b-3-3333 5-4-3-b-"),
        Melody("Кино · Вступление",95,"135555 55431 133333 33354 124444 4454 133333 5431",2)),
    Study(114,"Numb",Hand.RIGHT,
        "Сыграй Ля3, пропусти си и нажми До4. Повтори начало, а в конце спустись от фа через ми к до.",
        listOf("a1a- 243- a1a- 431-"),
        Melody("Linkin Park · Вступление",95,"131 354 131 543")),
    Study(121,"Батарейка",Hand.RIGHT,
        "Поставь мизинец на Ми4. Спустись по белым клавишам до Ля3. В начале второго такта повтори ля большим пальцем.",
        listOf("3-21ba-- a-b1ba-- 3-21ba-- a-b1ba--"),
        Melody("Жуки · Припев",75,"54321 12321 54321 12321",2))
)

private val themes = listOf(
    Study(129, "Мир Юрского периода", Hand.BOTH,
        "Держи первое До4 три доли. В конце такта сыграй до и си за одну долю.",
        emptyList(), Melody("Джон Уильямс · 34 такта", 85, subdivisions = 2), PrintedScore("jurassicWorld")),
    Study(133, "Игра престолов", Hand.BOTH,
        "Считай до трёх. Держи До2 и Соль2 левой рукой два такта. В такте 5 сыграй ми вместо ми-бемоля.",
        emptyList(), Melody("Рамин Джавади · 92 такта", 168, subdivisions = 2, meter = 3), PrintedScore("gameOfThrones")),
    Study(128, "Гарри Поттер", Hand.BOTH,
        "Начни с Си4 на третью долю. С такта 36 играй обеими руками, с такта 68 считай на четыре.",
        emptyList(), Melody("Джон Уильямс · 84 такта", 150, subdivisions = 2, meter = 3), PrintedScore("harryPotter")),
    Study(122,"Ходячий замок · Легко",Hand.RIGHT,
        "Считай «раз, два, три». Начни с Ми3 большим пальцем. Поднимись до Ми4 мизинцем. В конце держи до три доли.",
        listOf("ea1 3-3 21b 1--"),
        Melody("Дзё Хисаиси · Карусель жизни",70,"123 55 432 3",meter=3)),
    Study(123,"Ходячий замок · Сложнее",Hand.RIGHT,
        "Во вступлении играй по две ноты на долю. С пятого такта сыграй знакомую тему от Ми3, а с девятого начни её от Ля3.",
        listOf("343434 232323 121212 b-a-g- e-a-1- 3---3- 2-1-b- 1----- a-1-3- 6---6- 6-5-4- 5-----"),
        Melody("Дзё Хисаиси · Карусель жизни",100,"343434 232323 121212 321 123 55 432 3 123 55 543 4",2,3)),
    Study(115,"Интерстеллар",Hand.RIGHT,
        "Считай до трёх. Возвращайся к ми мизинцем. Каждые два такта нижняя нота поднимается на одну клавишу.",
        listOf("a3- a3- b3- b3- 13- 13- 23- 23-"),
        Melody("Ханс Циммер · Тема",75,"15 15 25 25 35 35 45 45",meter=3)),
    Study(116,"Очень странные дела",Hand.RIGHT,
        "Начни с До4. Поднимись через ми, соль и си к До5, затем вернись. Двигай кисть за пальцами.",
        listOf("13578753 13578753 13578753 13578753"),
        Melody("Кайл Диксон и Майкл Стайн",80,"12345432 12345432 12345432 12345432",2)),
    Study(117,"Коробейники",Hand.RIGHT,
        "Начни с ми. Спустись на Си3 и сыграй си и до за одну долю. В конце держи каждую ля две доли.",
        listOf("3-b12-32 1-aa1321 b-b123-1 a---a---"),
        Melody("Тема из «Тетриса»",90,"523454 3113543 223453 11",2))
)

private val familiar = listOf(
    Study(130, "К Элизе", Hand.BOTH,
        "Пропусти две доли и сыграй Ми5 и Ре♯5. Левая рука вступает в такте 3.",
        emptyList(), Melody("Людвиг ван Бетховен · 22 такта", 90, subdivisions = 2, meter = 3), PrintedScore("furElise")),
    Study(131, "Happy Birthday to You", Hand.BOTH,
        "Начни с двух Соль4 за одну долю. Вместе с Ля4 возьми левой рукой до, ми и соль.",
        emptyList(), Melody("С днём рождения · 8 тактов", 100, subdivisions = 2, meter = 3), PrintedScore("happyBirthday")),
    Study(118,"Чижик-пыжик",Hand.RIGHT,
        "Дважды сыграй ми и до. В третьем такте перенеси большой палец на соль и поднимись к До5.",
        listOf("3131 432- 5556 788-"),
        Melody("Русская народная",85,"3131 432 1112 344")),
    Study(119,"При свете луны",Hand.RIGHT,
        "Поставь три пальца на до, ре и ми. Считай до двух на длинных нотах и до четырёх на последней.",
        listOf("1112 3-2- 1322 1---"),
        Melody("Au clair de la lune",75)),
    Study(120,"Маленький Ганс",Hand.RIGHT,
        "Сыграй соль мизинцем. После двух скачков пройди по белым клавишам вверх от до до соль.",
        listOf("533- 422- 1234 555-"),
        Melody("Hänschen klein",85))
)

private val nikolaev = listOf(
    Study(134, "Канон", Hand.BOTH,
        "Начни с Соль4 и Си4 на вторую долю. В такте 4 повтори начало левой рукой на октаву ниже.",
        emptyList(), Melody("А. Караманов · 13 тактов", 80, subdivisions = 2, meter = 2), PrintedScore("canon")),
    Study(135, "Менуэт", Hand.BOTH,
        "Сыграй три коротких двузвучия правой рукой. На первую долю такта 2 добавь бас.",
        emptyList(), Melody("Б. Барток · 23 такта", 105, subdivisions = 2, meter = 3), PrintedScore("minuet"))
)

internal val melodySections = linkedMapOf(
    "Поп и электроника" to pop,
    "Рок" to rock,
    "Кино, сериалы и игры" to themes,
    "Знакомые мелодии" to familiar + firstSongs,
    "Николаев" to nikolaev
)
internal val melodies = melodySections.values.flatten()

internal val Plan.melody get() = item.melody
internal val Plan.blindCheck get() = melody != null && mode == Mode.TEST
internal val Plan.guided get() = melody != null &&
    (mode == Mode.LISTEN || mode == Mode.WAIT || mode == Mode.BEAT && bpm == SLOW_TEMPO)

internal fun Plan.melodyStages(listenBpm: Int = if (listeningToMelody) bpm else item.target): List<Plan> = listOf(
    copy(mode=Mode.LISTEN, bpm=listenBpm),
    copy(mode=Mode.WAIT, bpm=SLOW_TEMPO),
    copy(mode=Mode.BEAT, bpm=SLOW_TEMPO),
    copy(mode=Mode.BEAT, bpm=item.target),
    check()
)

internal val Plan.stageName: String get() = when (mode) {
    Mode.WAIT -> "Разбор"
    Mode.BEAT -> if (guided) "Медленно" else "Быстрее"
    else -> mode.label
}

internal fun LessonState.nextMelodyStage(): Plan? {
    if (listened) return plan.copy(mode=Mode.WAIT, bpm=SLOW_TEMPO)
    if (result?.ok != true || plan.exam) return null
    if (plan.first != 1 || plan.last != plan.bars) return plan.copy(first=1,last=plan.bars)
    return when (plan.mode) {
        Mode.WAIT -> plan.copy(mode=Mode.BEAT)
        Mode.BEAT -> if (plan.guided) plan.copy(bpm=plan.item.target) else plan.check()
        else -> null
    }
}

private val Plan.clicks get() = when (startMeter) {
    2 -> "двух щелчков"
    3 -> "трёх щелчков"
    else -> "четырёх щелчков"
}

internal fun Plan.melodyHelp() = when (mode) {
    Mode.LISTEN -> "Следи за клавишами. Меняй темп кнопками «−» и «+» даже во время звучания."
    Mode.WAIT -> if (item.printed != null) "Играй подсвеченные ноты вместе. На паузе отпусти клавиши и нажми «Дальше»."
        else "Играй правой рукой без спешки. Подожду каждую ноту. Первый палец — большой, пятый — мизинец."
    Mode.BEAT -> when {
        countInSlots % item.units != 0 -> "После $clicks подожди полдоли и начни на «и». Второе двузвучие совпадёт со щелчком."
        guided -> "После $clicks играй по подсветке. Если ошибёшься, продолжай в такт."
        else -> "После $clicks играй по нотам. Курсор покажет долю, подсветки клавиш уже нет."
    }
    Mode.TEST -> {
        val start = if (countInSlots % item.units != 0) "Начни через полдоли" else "Сыграй всю мелодию"
        "$start после $clicks. Для зачёта нужно 90 % верных нот и 80 % точных вступлений."
    }
    else -> error("Нет такого этапа мелодии")
}

internal fun Plan.noteGuide(beat: Int): String {
    item.printed?.let { return it.guide(beat, first) }
    val notes = this.notes
    val index = notes.indexOfLast { it.beat <= beat }
    val tone = notes[index]
    val previous = notes.getOrNull(index-1)
    val motion = when {
        beat - tone.beat >= item.units -> "Держи"
        previous == null -> "Начни"
        previous.key == tone.key -> "Нажми ещё раз"
        previous.key < tone.key -> "Выше"
        else -> "Ниже"
    }
    val duration = when (tone.length) {
        item.units -> "1 доля"
        2*item.units -> "2 доли"
        3*item.units -> "3 доли"
        4*item.units -> "4 доли"
        3 -> "полторы доли"
        else -> "полдоли"
    }
    val finger = item.fingering[tone] ?: tone.finger
    return "$motion · ${noteName(tone.key)} · палец $finger · $duration"
}
