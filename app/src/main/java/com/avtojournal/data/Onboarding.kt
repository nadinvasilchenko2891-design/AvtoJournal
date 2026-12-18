package com.avtojournal.data

/**
 * Первый запуск: машина → «когда меняли?» (недавно / давно / не помню) → готовый регламент.
 * Пункты берём из типового регламента (Maintenance.template), ответы превращаем в «когда меняли последний раз».
 */
object Onboarding {
    enum class Answer(val title: String) { RECENT("недавно"), LONG("давно"), UNKNOWN("не помню") }
    enum class Fuel(val title: String) { PETROL("Бензин"), DIESEL("Дизель"), LPG("Бензин + газ"), ELECTRIC("Электро") }
    enum class Gearbox(val title: String) { MANUAL("Механика"), AUTO("Автомат") }

    /** Машина из ответов первого шага. «Skoda Octavia» → марка Skoda, модель Octavia. */
    fun vehicle(name: String, year: Int?, odometer: Int, fuel: Fuel): Vehicle {
        val clean = name.trim().ifBlank { "Моя машина" }
        val brand = clean.substringBefore(" ")
        val model = clean.substringAfter(" ", "")
        return Vehicle(
            name = clean, brand = brand, model = model, year = year, initialOdometer = odometer,
            fuelType = when (fuel) { Fuel.DIESEL -> "Дизель"; Fuel.ELECTRIC -> "Электро"; else -> "Бензин" },
            secondFuel = if (fuel == Fuel.LPG) "Газ" else "",
        )
    }

    private val ELECTRIC_SKIP = listOf("масло", "воздушн", "топливн", "свеч", "грм", "кпп", "гбо")

    /** Пункты регламента для этой машины (без отметок «когда меняли»). */
    fun items(v: Vehicle, fuel: Fuel, gearbox: Gearbox): List<MaintenanceItem> =
        Maintenance.template(v)
            .filter { fuel != Fuel.ELECTRIC || ELECTRIC_SKIP.none { s -> it.title.lowercase().contains(s) } }
            .map { if (it.title == "Масло в КПП") it.copy(title = if (gearbox == Gearbox.AUTO) "Масло в АКПП" else "Масло в МКПП") else it }

    const val NOTE_UNKNOWN = "Не помните, когда меняли, — лучше проверить"
    const val NOTE_LONG = "Меняли давно — пора проверить"

    /** Ответ → когда меняли. «Давно» и «не помню» = срок уже подошёл: пункт сразу в «Сделайте в первую очередь». */
    fun apply(item: MaintenanceItem, answer: Answer, odometer: Int, nowMs: Long): MaintenanceItem = when (answer) {
        Answer.RECENT -> item.copy(lastDoneOdometer = odometer, lastDoneDate = nowMs)
        Answer.LONG, Answer.UNKNOWN -> item.copy(
            lastDoneOdometer = item.intervalKm?.let { (odometer - it).coerceAtLeast(0) },
            lastDoneDate = item.intervalMonths?.let { Maintenance.addMonths(nowMs, -it) - DAY_MS },
            notes = if (answer == Answer.UNKNOWN) NOTE_UNKNOWN else NOTE_LONG,
        )
    }

    /** Через сколько км следующий раз (для экрана «Готово»). */
    fun nextKm(item: MaintenanceItem): Int? = item.intervalKm
}
