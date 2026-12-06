package com.avtojournal.report

import com.avtojournal.AppContainer
import com.avtojournal.ui.Fmt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Экспорт журнала в CSV, который сразу открывается в Excel / Google Таблицах:
 * разделитель «;», кодировка UTF-8 с BOM, десятичная запятая.
 */
class CsvExport(private val c: AppContainer) {

    suspend fun write(out: OutputStream, vehicleId: String? = null): Int = withContext(Dispatchers.IO) {
        val repo = c.repository
        val vehicles = repo.getVehicles().filter { vehicleId == null || it.id == vehicleId }
        val dateFmt = SimpleDateFormat("dd.MM.yyyy", Locale.US)
        val timeFmt = SimpleDateFormat("HH:mm", Locale.US)
        val sb = StringBuilder()
        sb.append('﻿')
        row(
            sb, "Автомобиль", "Дата", "Время", "Тип", "Название", "Пробег", "Стоимость", "Литры",
            "Топливо", "Полный бак", "Место", "Запчасти", "Работа", "Валюта", "Сумма в валюте", "Курс", "Коды ошибок", "Пропущена прошлая заправка", "Оплата", "Заметки",
        )
        var count = 0
        for (v in vehicles) {
            val records = repo.getRecords(v.id).sortedBy { it.date }
            for (r in records) {
                val parts = repo.getParts(r.id).joinToString(" | ") { p ->
                    listOfNotNull(
                        p.name,
                        p.brand.ifBlank { null },
                        p.partNumber.ifBlank { null }?.let { "арт. $it" },
                        p.shop.ifBlank { null },
                        p.price?.let { num(it) },
                    ).joinToString(", ")
                }
                val isFuel = r.type == com.avtojournal.data.RecordType.FUEL
                row(
                    sb,
                    v.name,
                    dateFmt.format(Date(r.date)),
                    timeFmt.format(Date(r.date)),
                    r.type.title,
                    r.title,
                    r.odometer?.toString().orEmpty(),
                    num(r.cost),
                    r.liters?.let { num(it) }.orEmpty(),
                    if (isFuel) v.fuelName(r.fuelKind) else "",
                    if (isFuel) (if (r.fullTank) "да" else "нет") else "",
                    r.place,
                    parts,
                    r.laborCost?.let { num(it) }.orEmpty(),
                    r.currency,
                    r.amountOriginal?.let { num(it) }.orEmpty(),
                    r.rate?.let { num(it) }.orEmpty(),
                    repo.getCodes(r.id).joinToString(" ") { it.code },
                    if (r.missedPrevious) "да" else "",
                    r.paymentMethod,
                    r.notes,
                )
                count++
            }
        }
        out.write(sb.toString().toByteArray(Charsets.UTF_8))
        out.flush()
        count
    }

    private fun num(v: Double): String = Fmt.decimal(v)

    private fun row(sb: StringBuilder, vararg cells: String) {
        sb.append(cells.joinToString(";") { esc(it) }).append("\r\n")
    }

    private fun esc(s: String): String {
        val needs = s.contains(';') || s.contains('"') || s.contains('\n') || s.contains('\r')
        return if (needs) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }
}
