package com.avtojournal.data

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Когда снято фото из галереи — чтобы запись встала на свой день, а не на сегодня (V37). */
object PhotoDate {
    private val exif = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")

    /** Дата из снимка («2026:12:21 18:40:05»). Пустая, нулевая или из будущего (сбитые часы камеры) — null. */
    fun parse(text: String?, now: Long = now(), zone: ZoneId = ZoneId.systemDefault()): Long? {
        val t = text?.trim()?.take(19) ?: return null
        val at = runCatching { LocalDateTime.parse(t, exif) }.getOrNull() ?: return null
        if (at.year < 2000) return null
        val ms = at.atZone(zone).toInstant().toEpochMilli()
        return ms.takeIf { it <= now + 5 * 60_000L }
    }

    /** Старое фото: примерный пробег «на сейчас» к нему уже не подходит. */
    fun isOld(taken: Long, now: Long = now()): Boolean = now - taken > 12 * 3_600_000L

    /** Снято уже не здесь и не сейчас: заправка рядом с телефоном — не та, что на фото. */
    fun isElsewhere(taken: Long, now: Long = now()): Boolean = now - taken > 30 * 60_000L

    /** Последний пробег, известный к этому дню (0 — неизвестен). */
    fun odometerBefore(records: List<CarRecord>, date: Long): Int =
        records.filter { it.date <= date }.mapNotNull { it.odometer }.maxOrNull() ?: 0
}
