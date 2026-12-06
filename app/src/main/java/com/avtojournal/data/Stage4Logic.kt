package com.avtojournal.data

import java.security.MessageDigest

// ======================= Этап 4: ситуации и продажа =======================

/** Пункт осмотра перед дорогой. */
data class CheckItem(val key: String, val title: String, val hint: String = "")

/** 8. Осмотр перед дальней дорогой — 2–3 минуты вокруг машины. */
object Inspection {
    val items = listOf(
        CheckItem("oil", "Уровень масла", "между MIN и MAX на щупе"),
        CheckItem("coolant", "Охлаждающая жидкость", "уровень в бачке на холодном моторе"),
        CheckItem("brake", "Тормозная жидкость", "не ниже MIN"),
        CheckItem("washer", "Омывайка", "бачок полный, зимой — незамерзайка"),
        CheckItem("tires", "Давление в шинах", "все 4 колеса и запаска"),
        CheckItem("tread", "Протектор и боковины", "без шишек, порезов и гвоздей"),
        CheckItem("lights", "Фары, стопы, поворотники", "включить и обойти машину"),
        CheckItem("wipers", "Дворники", "чистят без полос"),
        CheckItem("leaks", "Подтёков под машиной нет", "посмотреть место стоянки"),
        CheckItem("dash", "На приборке нет ошибок", "после запуска все лампы погасли"),
        CheckItem("kit", "Аптечка, огнетушитель, знак", "сроки годности, огнетушитель заряжен"),
        CheckItem("docs", "Документы с собой", "права, техпаспорт, страховка"),
    )

    /** Текст записи в журнал. */
    fun notes(checked: Int, problems: List<String>, comment: String): String = buildString {
        append("Проверено пунктов: $checked из ${items.size}.")
        if (problems.isEmpty()) append(" Замечаний нет.")
        else append(" Замечания: ").append(problems.joinToString("; ")).append('.')
        if (comment.isNotBlank()) append("\n").append(comment.trim())
    }

    fun title(problems: Int) = if (problems == 0) "Осмотр перед дорогой — всё в порядке" else "Осмотр перед дорогой — замечаний: $problems"
}

/** Данные второго участника и обстоятельства ДТП. */
data class AccidentForm(
    val where: String = "",
    val what: String = "",
    val otherName: String = "",
    val otherPhone: String = "",
    val otherPlate: String = "",
    val otherCar: String = "",
    val otherInsurer: String = "",
    val otherPolicy: String = "",
    val witnesses: String = "",
    val police: Boolean = false,
    val europrotocol: Boolean = false,
)

/** 28. Помощник при ДТП. Порядок действий — по ПДД Украины и правилам МТСБУ (проверено в декабре 2026). */
object Accident {
    val steps = listOf(
        "Остановитесь, включите аварийку. Если есть пострадавшие — звоните 103 (скорая) или 112.",
        "Выставьте знак аварийной остановки: в городе — не ближе 20 м, за городом — не ближе 40 м. Наденьте жилет.",
        "Не двигайте машины, пока всё не сфотографировали (если не мешаете движению и нет угрозы).",
        "Сфотографируйте: общий вид с 4 сторон, повреждения обеих машин, номера, разметку и знаки, следы на дороге.",
        "Запишите данные второго водителя: имя, телефон, номер машины, страховую и номер полиса.",
        "Решите, как оформлять: европротокол (без полиции) или вызов полиции 102.",
        "Сообщите своей страховой не позже чем через 3 рабочих дня.",
    )

    /** Когда можно оформить европротокол без полиции. */
    val europrotocolRules = listOf(
        "участвуют ровно две машины и повреждены только они",
        "никто не пострадал",
        "у обоих водителей действующая автоцивилка (ОСЦПВ)",
        "оба трезвые",
        "оба согласны, как всё произошло и кто виноват",
    )

    const val europrotocolHow = "Оформить можно в «Дии» (Услуги → Водителям → Европротокол) или на бумажном бланке. " +
        "Если хоть одно условие не выполняется или вы не договорились — звоните 102."

    fun title(f: AccidentForm) = buildString {
        append("ДТП")
        if (f.otherPlate.isNotBlank()) append(" с ").append(f.otherPlate.trim())
        if (f.where.isNotBlank()) append(", ").append(f.where.trim())
    }

    fun notes(f: AccidentForm): String = buildList {
        if (f.what.isNotBlank()) add("Что случилось: ${f.what.trim()}")
        val other = listOf(f.otherName, f.otherPhone, f.otherPlate, f.otherCar).map { it.trim() }.filter { it.isNotEmpty() }
        if (other.isNotEmpty()) add("Второй участник: ${other.joinToString(", ")}")
        val ins = listOf(f.otherInsurer, f.otherPolicy.takeIf { it.isNotBlank() }?.let { "полис $it" } ?: "")
            .map { it.trim() }.filter { it.isNotEmpty() }
        if (ins.isNotEmpty()) add("Его страховка: ${ins.joinToString(", ")}")
        if (f.witnesses.isNotBlank()) add("Свидетели: ${f.witnesses.trim()}")
        val how = listOfNotNull("европротокол".takeIf { f.europrotocol }, "вызвана полиция".takeIf { f.police })
        if (how.isNotEmpty()) add("Оформление: ${how.joinToString(", ")}")
    }.joinToString("\n")

    /** Ваш полис из «Документов»: автоцивилка, при поездке за границу — зелёная карта. */
    fun ownPolicies(docs: List<CarDocument>): List<CarDocument> =
        docs.filter { d -> listOf("осаго", "осцпв", "автоцив", "страхов", "зелён", "зелен", "каско").any { d.type.lowercase().contains(it) || d.title.lowercase().contains(it) } }
}

/** Пункт подготовки к границе. docType — тип документа в приложении, по которому проверяем срок. */
data class BorderItem(val key: String, val title: String, val hint: String = "", val docType: String? = null)

enum class DocState { OK, EXPIRES, EXPIRED, MISSING, NONE }

data class BorderStatus(val item: BorderItem, val state: DocState, val expiry: Long?)

/** 29. Подготовка к поездке за границу. */
object Border {
    val items = listOf(
        BorderItem("passport", "Загранпаспорт", "или ID-карта, если для вашей страны этого достаточно"),
        BorderItem("license", "Водительское удостоверение", "нового образца; для некоторых стран — международное", "Водительские права"),
        BorderItem("techpass", "Техпаспорт", "данные должны совпадать с машиной", "Техпаспорт"),
        BorderItem("green", "Зелёная карта", "должна действовать все дни поездки, включая возврат", "Зелёная карта"),
        BorderItem("proxy", "Доверенность", "только если машина не на вас: нотариальная, с правом выезда за границу", "Доверенность"),
        BorderItem("medical", "Медицинская страховка", "для поездки в Шенген"),
        BorderItem("plates", "Номера и знак UA", "«именные» номера действуют только в Украине"),
        BorderItem("kit", "Аптечка, огнетушитель, знак, жилет", "требования в разных странах отличаются — уточните"),
        BorderItem("vignette", "Виньетка или оплата дорог", "в Румынии, Молдове, Венгрии и др. — заранее онлайн"),
        BorderItem("inspection", "Осмотр машины", "масло, шины, свет — раздел «Осмотр перед дорогой»"),
    )

    /** Статус каждого пункта: для документов — сверяем со сроками в разделе «Документы». */
    fun status(docs: List<CarDocument>, returnDate: Long, nowMs: Long = now()): List<BorderStatus> = items.map { item ->
        val type = item.docType ?: return@map BorderStatus(item, DocState.NONE, null)
        val found = docs.filter { it.type == type }
        if (found.isEmpty()) return@map BorderStatus(item, DocState.MISSING, null)
        val exp = found.mapNotNull { it.expiryDate }.maxOrNull()
            ?: return@map BorderStatus(item, DocState.OK, null)
        val st = when {
            exp < nowMs -> DocState.EXPIRED
            exp < returnDate -> DocState.EXPIRES
            else -> DocState.OK
        }
        BorderStatus(item, st, exp)
    }

    // состояние галочек хранится строкой: "дата|ключ,ключ"
    fun parse(s: String?): Pair<Long?, Set<String>> {
        if (s.isNullOrBlank()) return null to emptySet()
        val d = s.substringBefore('|').toLongOrNull()
        val keys = s.substringAfter('|', "").split(',').filter { it.isNotBlank() }.toSet()
        return d to keys
    }

    fun format(date: Long?, keys: Set<String>) = "${date ?: ""}|${keys.sorted().joinToString(",")}"
}

/** Насколько можно доверять истории — считается по самим записям. */
data class TrustReport(
    val total: Int,
    /** Внесены в течение 7 дней после события. */
    val onTime: Int,
    /** Внесены позже (в том числе перенесённые из других программ). */
    val late: Int,
    /** Исправлены спустя 7+ дней после внесения. */
    val editedLater: Int,
    /** Записей с фото чеков/деталей. */
    val withPhotos: Int,
    /** Места, где пробег меньше, чем в более ранней записи. */
    val odometerDrops: List<OdometerDrop>,
    /** Короткий код истории — меняется при любом изменении записей. */
    val code: String,
)

data class OdometerDrop(val date: Long, val odometer: Int, val before: Int)

/** 30. Проверяемая история. */
object HistoryCheck {
    private const val WEEK = 7 * DAY_MS

    /**
     * Отпечаток истории: SHA-256 от ключевых полей всех записей машины.
     * Если продавец после выдачи отчёта что-то поменяет, удалит или добавит задним числом — код станет другим.
     * Покупатель, получивший историю файлом, увидит у себя тот же код, если ничего не менялось.
     */
    fun code(records: List<CarRecord>): String {
        if (records.isEmpty()) return "—"
        val text = records.sortedBy { it.id }.joinToString("\n") { r ->
            listOf(
                r.id, r.type.name, r.title.trim(), r.date, r.odometer ?: "", Math.round(r.cost * 100), r.liters ?: "",
                r.place.trim(), r.createdAt,
            ).joinToString("|")
        }
        val hash = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        val hex = hash.take(6).joinToString("") { "%02X".format(it) }
        return hex.chunked(4).joinToString("-")
    }

    fun odometerDrops(records: List<CarRecord>): List<OdometerDrop> {
        var max = 0
        val out = ArrayList<OdometerDrop>()
        records.filter { it.odometer != null && it.odometer > 0 }.sortedBy { it.date }.forEach { r ->
            val o = r.odometer!!
            // мелкие расхождения (опечатка, разные одометры) не считаем
            if (max > 0 && o < max - 100) out += OdometerDrop(r.date, o, max)
            if (o > max) max = o
        }
        return out
    }

    fun build(records: List<CarRecord>, photoCounts: Map<String, Int>): TrustReport {
        val onTime = records.count { it.createdAt - it.date <= WEEK }
        return TrustReport(
            total = records.size,
            onTime = onTime,
            late = records.size - onTime,
            editedLater = records.count { it.updatedAt - it.createdAt > WEEK },
            withPhotos = records.count { (photoCounts[it.id] ?: 0) > 0 },
            odometerDrops = odometerDrops(records),
            code = code(records),
        )
    }

    /** Строки для отчёта — понятным языком. */
    fun lines(t: TrustReport, unit: String, fmtDate: (Long) -> String, fmtNum: (Int) -> String): List<String> {
        if (t.total == 0) return emptyList()
        fun pct(n: Int) = Math.round(n * 100.0 / t.total)
        return buildList {
            add("Записано вовремя (в течение недели после работ): ${t.onTime} из ${t.total} (${pct(t.onTime)}%).")
            if (t.late > 0) add("Внесено позже или перенесено из других программ: ${t.late}.")
            add("С фото чеков или деталей: ${t.withPhotos} из ${t.total}.")
            if (t.editedLater > 0) add("Исправлено спустя неделю и больше: ${t.editedLater}.")
            if (t.odometerDrops.isEmpty()) add("Пробег по записям ни разу не уменьшался.")
            else t.odometerDrops.take(3).forEach {
                add("Внимание: ${fmtDate(it.date)} пробег ${fmtNum(it.odometer)} $unit — меньше, чем раньше (${fmtNum(it.before)} $unit).")
            }
        }
    }
}
