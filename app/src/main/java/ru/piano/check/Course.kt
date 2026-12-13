package ru.piano.check

/** Each slot is a quarter (an eighth for subdivided beats). 1–8 are scale degrees, lowercase letters are notes in octave 3, - extends, . rests, / separates hands. */
internal data class Study(
    val id: Int, val title: String, val hand: Hand, val goal: String, val patterns: List<String>,
    val melody: Melody? = null, val printed: PrintedScore? = null
) {
    val number = id.toString().padStart(2,'0')
    val meter = melody?.meter ?: if (id==16 || id==19) 3 else 4
    val units = melody?.subdivisions ?: if (id==9 || id==10) 2 else 1
    val width = meter*units
    val target = melody?.tempo ?: if (id in listOf(9,11,12,14,17)) 50 else 60
    fun startOf(bar: Int) = printed?.start(bar) ?: (bar - 1) * width
    fun barAt(beat: Int) = printed?.barAt(beat) ?: (beat / width + 1)
    fun pulseAt(beat: Int): Int {
        val bar = barAt(beat)
        val offset = beat - startOf(bar) + pulseOffsetAt(bar)
        return offset / units % meterAt(bar) + 1
    }
    fun pulseOffsetAt(bar: Int) = printed?.bars?.get(bar - 1)?.pulseOffset ?: 0
    fun meterAt(bar: Int) = printed?.bars?.get(bar - 1)?.meter ?: meter
    val bars get() = printed?.bars?.size ?: patterns.first().substringBefore('/').split(' ').size
    val scores by lazy { printed?.let { listOf(it.notes) } ?: patterns.mapIndexed { index, text ->
        val parts = text.split('/')
        require(parts.size == if (hand==Hand.BOTH) 2 else 1)
        val count = if(index==0) bars else 4
        parts.flatMapIndexed { part, line ->
            val base = if (part==1 || hand==Hand.LEFT) 48 else 60
            val measures=line.split(' ')
            require(measures.size==count)
            buildList {
                measures.forEachIndexed { bar, token ->
                    require(token.length==width && token.first()!='-') { "Урок $id, такт $token" }
                    token.forEachIndexed { offset, c ->
                        if (c!='-' && c!='.') {
                            val length=1+token.drop(offset+1).takeWhile { it=='-' }.length
                            require(length in listOf(1,units,2*units,width) || melody!=null && units==2 && length==3)
                            val degrees=when(c) { 'A' -> "13"; 'B' -> "24"; 'C' -> "35"; else -> c.toString() }
                            for (degree in degrees) {
                                val interval = when (degree) {
                                    'e' -> -8
                                    'g' -> -5
                                    'a' -> -3
                                    'b' -> -1
                                    else -> listOf(0,2,4,5,7,9,11,12)[degree.digitToInt()-1]
                                }
                                val key = base + interval
                                // A melody can cross middle C without switching hands or clefs.
                                add(Tone(bar*width+offset,key,length,width,if (melody!=null && key<60) Hand.RIGHT else null))
                            }
                        }
                    }
                }
            }
        }.sortedWith(compareBy<Tone> { it.beat }.thenBy { it.key })
    }
    }
    val fingering = melody?.fingers?.let { pattern ->
        val fingers = pattern.filterNot { it == ' ' }
        require(fingers.length == scores.single().size && fingers.all { it in '1'..'5' })
        scores.single().zip(fingers.map { it.digitToInt() }).toMap()
    }.orEmpty()
}

internal val course = listOf(
    Study(1,"Опорные ноты",Hand.RIGHT,
        "Найди среднее до большим пальцем. Сыграй ми третьим, соль пятым. Повтори в другом порядке.",
        listOf("1353 1531 3135 5311","3153 1351 5351 3131","5135 3135 1513 5311","3513 5153 1351 3531")),
    Study(2,"Вверх и вниз",Hand.RIGHT,
        "Поставь пальцы на пять белых клавиш от до до соль. Следи за повторами и скачками через клавишу.",
        listOf("1234 5432 1135 4321","1233 5432 1354 3321","5432 1132 3453 4321","1355 4321 2342 3211")),
    Study(3,"Басовый ключ",Hand.LEFT,
        "Начни на октаву ниже среднего до. Сыграй до мизинцем, соль большим пальцем, ми третьим.",
        listOf("1515 5511 1353 5311","1535 1315 5313 5151","5153 1351 3513 5311","3515 3151 5315 3131")),
    Study(4,"Левая рука",Hand.LEFT,
        "Найди до малой октавы. Положи на него мизинец и сыграй пять соседних клавиш до соль и обратно.",
        listOf("1234 5432 1354 3211","3212 3454 3213 4321","5432 1235 4323 2111","2345 4321 3543 2321")),
    Study(5,"Вопрос и ответ",Hand.BOTH,
        "Сыграй вопрос правой рукой. С третьего такта ответь левой, сохраняя тот же пульс.",
        listOf("1235 432- .... ..../.... .... 5432 131-","1324 535- .... ..../.... .... 5342 321-","3212 345- .... ..../.... .... 5431 231-","1234 525- .... ..../.... .... 5312 321-")),
    Study(6,"Ровные четверти",Hand.RIGHT,
        "Считай до четырёх. Начни с одной клавиши, затем чередуй до, ре и ми на каждый щелчок.",
        listOf("1111 1232 3333 3211","2222 2321 1111 1231","3333 3212 2222 3211","1111 3123 2222 1321")),
    Study(7,"Длинные звуки",Hand.RIGHT,
        "Половинная длится две доли, целая — четыре. Считай вслух до следующего нажатия.",
        listOf("1-3- 5--- 3-2- 1---","3-5- 2--- 3-1- 5---","5--- 4-2- 3--- 2-1-","1--- 2-3- 5-2- 1---")),
    Study(8,"Четвертная пауза",Hand.RIGHT,
        "На знаке паузы отпусти клавишу и продолжай считать. Следующую ноту сыграй точно в долю.",
        listOf("12.3 5.32 1.23 32.1","1.32 34.5 4.32 3.21","12.3 .543 2.12 32.1","3.45 43.2 1.32 .321")),
    Study(9,"Пары восьмых",Hand.RIGHT,
        "На одну долю сыграй две ноты под общей чертой. Считай «раз-и, два-и», не ускоряя четверти.",
        listOf("1-2-343- 5-434-3- 23453-2- 3-2-1---","123-4-5- 4-3-212- 1-233-2- 432-1---","3-454-3- 212-3-4- 5-4-323- 2-321---","1-234-5- 543-2-1- 2-3-454- 323-1---")),
    Study(10,"Шаги",Hand.RIGHT,
        "Пройди восемь тактов без остановки. Во время пауз продолжай считать, даже если ошибёшься.",
        listOf("1-2-343- 5---..3- 4-3-212- 3---2--- 1-234-5- 4-..323- 2-3-432- 1-------",
            "123-..5- 4---3-2- 1-2-343- 2-..1---","3-4-545- ..4-3--- 212-3-4- 3-2-1---","1-234-.. 5-4-3--- 432-..2- 3-2-1---")),
    Study(11,"Общее начало",Hand.BOTH,
        "Нажми обе клавиши вместе и отпусти на паузе. Каждый раз начинай оба звука заново.",
        listOf("1.1. 3.3. 5.5. 3.1./1.1. 1.1. 5.5. 5.1.","3.3. 5.5. 2.2. 3.1./1.1. 1.1. 5.5. 5.1.","5.5. 3.3. 4.4. 2.1./5.5. 1.1. 5.5. 5.1.","1.1. 2.2. 4.4. 3.1./1.1. 5.5. 5.5. 1.1.")),
    Study(12,"Перекличка",Hand.BOTH,
        "Слушай, как руки отвечают друг другу. Последнюю ноту сыграй обеими руками вместе.",
        listOf("123- .... 543- ..1-/.... 321- .... 321-","135- .... 432- ..1-/.... 531- .... 231-","345- .... 321- ..1-/.... 543- .... 321-","234- .... 532- ..1-/.... 432- .... 521-")),
    Study(13,"Длинный бас",Hand.BOTH,
        "Держи бас левой рукой, пока правая играет мелодию.",
        listOf("1235 321- 345- 321-/1--- 5--- 1--- 1---","1353 432- 234- 321-/1--- 5--- 1--- 1---","3213 452- 543- 231-/1--- 5--- 1--- 1---","1323 542- 353- 321-/1--- 5--- 1--- 1---")),
    Study(14,"Смена баса",Hand.BOTH,
        "Меняй бас на «раз» и «три». Правая рука играет четыре ровные четверти.",
        listOf("1234 5432 1354 3211/1-5- 1-5- 1-5- 5-1-","3454 3212 1353 2321/1-5- 1-5- 1-5- 5-1-","1324 5342 3123 4321/1-5- 5-1- 1-5- 5-1-","1232 3453 4543 2321/1-5- 1-5- 5-1- 5-1-")),
    Study(15,"Тихая река",Hand.BOTH,
        "Сначала сыграй с пятого такта. Затем начни с первого и плавно меняй до и соль в басу.",
        listOf("135- 432- 1234 5--- 535- 4323 2-3- 1---/1--- 5--- 1--- 5--- 1--- 5--- 5--- 1---",
        "153- 432- 1235 1---/1--- 5--- 1--- 1---","345- 4321 2-3- 1---/1--- 5--- 5--- 1---","1354 322- 234- 1---/1--- 5--- 5--- 1---")),
    Study(16,"Три доли",Hand.BOTH,
        "Скажи «РАЗ, два, три». Начни новый такт сразу после трёх. Бас звучит на «раз».",
        listOf("123 543 232 1--/1-- 5-- 5-- 1--","135 432 321 1--/1-- 5-- 5-- 1--","321 234 532 1--/1-- 5-- 5-- 1--","345 432 123 1--/1-- 5-- 5-- 1--")),
    Study(17,"Двузвучия",Hand.BOTH,
        "Правая рука играет две ноты одновременно. Добавь один бас и прислушайся ко всем трём звукам.",
        listOf("A-B- C-B- A-C- A---/1-5- 1-5- 1-5- 1---","C-B- A-B- C-B- A---/1-5- 1-5- 1-5- 1---","A-C- B-A- B-C- A---/1-5- 5-1- 5-1- 1---","B-A- C-A- C-B- A---/5-1- 1-1- 1-5- 1---")),
    Study(18,"Связно и отрывисто",Hand.RIGHT,
        "Первые два такта сыграй плавно, следующие два — коротко. Послушай, как меняется та же мелодия.",
        listOf("1235 4321 1235 4321","1354 3231 1354 3231","3453 2321 3453 2321","1234 5321 1234 5321")),
    Study(19,"Дальний свет",Hand.BOTH,
        "Считай на три. Сыграй первую фразу тихо, вторую громче. Сравните их звучание вместе со взрослым.",
        listOf("123 5-- 432 3-- 345 432 321 1--/1-- 1-- 5-- 1-- 1-- 5-- 5-- 1--",
        "135 3-- 432 1--/1-- 1-- 5-- 1--","321 2-- 345 1--/1-- 5-- 1-- 1--","345 2-- 321 1--/1-- 5-- 5-- 1--")),
    Study(20,"Утро",Hand.BOTH,
        "Собери обе партии. После проверки сыграй новую фразу с листа при 50 ударах в минуту.",
        listOf("1235 43.2 135- 2--- 3453 2.34 532- 1---/1--- 5--- 1-5- 5--- 1--- 5--- 1-5- 1---",
        "1323 54.2 3212 1---/1--- 5--- 5--- 1---","3453 21.2 5432 1---/1--- 5--- 5--- 1---","1234 53.2 4352 1---/1--- 5--- 5--- 1---"))
)
private val studies = (course + melodies).associateBy { it.id }
internal fun study(id:Int) = studies.getValue(id)
internal fun initialPlan(id:Int): Plan {
    val item = study(id)
    return Plan(hand=if (id==13) Hand.LEFT else item.hand, lesson=id, last=item.bars,
        bpm=item.melody?.tempo ?: 50)
}

// A separate baseline, never reused as one of the three sight-reading examples.
internal val baseline by lazy {
    Study(20,"Проба Г",Hand.BOTH,"",listOf("123- 342- 5312 1---/1--- 5--- 1--- 1---")).scores.single()
}
