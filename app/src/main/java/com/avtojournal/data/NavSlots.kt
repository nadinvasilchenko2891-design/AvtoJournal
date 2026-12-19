package com.avtojournal.data

/**
 * Ячейки нижней панели машины. С 4.21.0 разделов 8 (было 13): Шины и Запчасти — вкладки Паспорта,
 * Итоги месяца — вкладка Статистики, Осмотр/ДТП/Граница — вкладки «На дороге».
 * Сохранённые старые ячейки не сбрасываем: переводим в новый раздел, место ячейки сохраняем.
 */
object NavSlots {
    val CURRENT = listOf("HOME", "JOURNAL", "MAINTENANCE", "DOCUMENTS", "PASSPORT", "STATS", "MAP", "SITUATIONS", "MENU")
    val DEFAULT = listOf("HOME", "JOURNAL", "MAINTENANCE", "MENU")

    /** Старый раздел → (новый раздел, вкладка в нём). */
    val LEGACY = mapOf(
        "TIRES" to ("PASSPORT" to "TIRES"),
        "PARTS" to ("PASSPORT" to "PARTS"),
        "MONTH" to ("STATS" to "MONTH"),
        "INSPECTION" to ("SITUATIONS" to "INSPECTION"),
        "ACCIDENT" to ("SITUATIONS" to "ACCIDENT"),
        "BORDER" to ("SITUATIONS" to "BORDER"),
    )

    fun section(name: String): String? = if (name in CURRENT) name else LEGACY[name]?.first

    /** Ровно 4 разных раздела. Повреждённые настройки — по умолчанию; два старых раздела в один новый — второй заменяем свободным. */
    fun migrate(names: List<String>): List<String> {
        if (names.size != 4) return DEFAULT
        val mapped = names.map { section(it) ?: return DEFAULT }
        val out = ArrayList<String>()
        for (s in mapped) out += if (s in out) "" else s
        val free = (DEFAULT + CURRENT).distinct().filter { it !in out }.iterator()
        return out.map { it.ifEmpty { free.next() } }
    }

    /** С какой вкладки открыть раздел, если в ячейке стоял старый раздел (например «Шины» → Паспорт · Шины). */
    fun startPage(names: List<String>, section: String): String? =
        names.firstNotNullOfOrNull { n -> LEGACY[n]?.takeIf { it.first == section }?.second }
}
