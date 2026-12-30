package com.avtojournal.data

import java.util.Calendar

/**
 * V42 (владелец, 30.12.2026): пробег в приложении — только вписанный человеком. Прикидка ([OdometerInfo.estimate])
 * живёт в двух местах: здесь — чтобы понять, пора ли СПРОСИТЬ пробег, и в запасе хода (там всегда с «~»).
 * Показывать её как пробег, считать от неё сроки или сохранять в запись нельзя.
 */
object OdometerAsk {
    /** Готовые сроки вопроса в Настройках; любое другое число — «Своё», 0 — не спрашивать. */
    val PRESETS = listOf(7, 14, 30)
    const val DEFAULT_DAYS = 14
    /** Ранний вопрос (по расчёту подходит работа) — не чаще раза в неделю и не сразу после ввода пробега. */
    const val EARLY_EVERY = 7
    const val EARLY_AFTER = 3

    /** Работа, которая по вписанному пробегу ещё терпит, а по расчёту — уже скоро или пора. */
    data class Maybe(val title: String, val kmLeft: Int, val overdue: Boolean)

    private fun level(kmLeft: Int, notifyKm: Int) = if (kmLeft <= 0) 2 else if (kmLeft <= notifyKm) 1 else 0

    fun maybe(items: List<MaintenanceItem>, info: OdometerInfo, at: Long = now()): List<Maybe> {
        if (!info.hasData || info.daysSinceEntry(at) < EARLY_AFTER) return emptyList()
        val added = info.estimate(at) - info.lastOdometer
        if (added <= 0) return emptyList()
        return items.mapNotNull { m ->
            val left = Maintenance.due(m, info.lastOdometer, at).kmLeft ?: return@mapNotNull null
            val now = level(left, m.notifyKm)
            val guess = level(left - added, m.notifyKm)
            if (now < 2 && guess > now) Maybe(m.title, left, guess == 2) else null
        }.sortedWith(compareByDescending<Maybe> { it.overdue }.thenBy { it.kmLeft })
    }

    /** «Возможно, скоро менять масло», «Возможно, пора: ремень ГРМ и ещё 2». */
    fun title(list: List<Maybe>): String {
        val m = list.first()
        val t = m.title.trim()
        val what = if (t == Maintenance.OIL_TITLE) " менять масло"
        else ": " + if (t.length > 1 && t[1].isUpperCase()) t else t.replaceFirstChar { it.lowercase() }
        return "Возможно, " + (if (m.overdue) "пора" else "скоро") + what + if (list.size > 1) " и ещё ${list.size - 1}" else ""
    }

    /** Спрашивать ли пробег уведомлением. [every] — срок из Настроек, 0 — не спрашивать никогда. */
    fun shouldAsk(every: Int, info: OdometerInfo, hasMaybe: Boolean, lastAsked: Long, at: Long = now(), force: Boolean = false): Boolean {
        if (every <= 0) return false
        fun quiet(days: Int) = force || at - lastAsked >= days * DAY_MS
        val stale = at - info.lastEntryDate >= every * DAY_MS
        return (stale && quiet(every)) || (hasMaybe && quiet(EARLY_EVERY))
    }

    /** Давно не вписывали — рядом с пробегом просим обновить. */
    fun isStale(every: Int, info: OdometerInfo, at: Long = now()): Boolean =
        info.hasData && info.daysAgo(at) >= (if (every > 0) every else 30)

    /** «сегодня», «вчера», «33 дня назад». */
    fun ago(days: Int): String = when {
        days <= 0 -> "сегодня"
        days == 1 -> "вчера"
        else -> HomeLogic.daysText(days) + " назад"
    }

    /** Подпись в Настройках. */
    fun everyText(days: Int): String = when {
        days <= 0 -> "не спрашивать"
        days == 1 -> "каждый день"
        else -> "раз в " + HomeLogic.daysText(days)
    }

    /** Сколько полуночей прошло между датами: вписали вчера вечером — это «вчера», а не «сегодня». */
    internal fun nights(from: Long, to: Long): Int {
        fun midnight(t: Long) = Calendar.getInstance().apply {
            timeInMillis = t; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        // +полдня: в ночь перевода часов сутки длятся 23 или 25 часов
        return if (to <= from) 0 else ((midnight(to) - midnight(from) + DAY_MS / 2) / DAY_MS).toInt()
    }
}
