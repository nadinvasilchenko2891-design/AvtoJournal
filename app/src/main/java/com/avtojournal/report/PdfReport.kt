package com.avtojournal.report

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.avtojournal.AppContainer
import com.avtojournal.data.CarRecord
import com.avtojournal.data.DueStatus
import com.avtojournal.data.HistoryCheck
import com.avtojournal.data.Maintenance
import com.avtojournal.data.RecordType
import com.avtojournal.data.Vehicle
import com.avtojournal.ui.Fmt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream

data class ReportOptions(
    val withPrices: Boolean = true,
    val withPhotos: Boolean = true,
    val withFuel: Boolean = false,
    val withParts: Boolean = true,
    val withMaintenance: Boolean = true,
)

/**
 * PDF «История обслуживания автомобиля» — для себя или для покупателя при продаже.
 * Рисуется стандартным Android PdfDocument, без сторонних библиотек.
 */
class PdfReport(private val c: AppContainer) {

    private val pageW = 595 // A4, 1/72 дюйма
    private val pageH = 842
    private val margin = 40f
    private val contentW get() = (pageW - 2 * margin).toInt()

    private val title = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f; typeface = Typeface.DEFAULT_BOLD; color = Color.BLACK }
    private val h2 = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13f; typeface = Typeface.DEFAULT_BOLD; color = Color.BLACK }
    private val body = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f; color = Color.BLACK }
    private val small = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 8.5f; color = Color.DKGRAY }
    private val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(21, 101, 192) }
    private val line = Paint().apply { color = Color.LTGRAY; strokeWidth = 0.7f }

    private lateinit var doc: PdfDocument
    private var page: PdfDocument.Page? = null
    private var canvas: Canvas? = null
    private var pageNo = 0
    private var y = 0f
    private lateinit var footer: String

    suspend fun write(vehicle: Vehicle, opt: ReportOptions, out: OutputStream) = withContext(Dispatchers.IO) {
        val repo = c.repository
        val currency = c.settings.currency.value
        val unit = c.settings.distanceUnit.value
        val records = repo.getRecords(vehicle.id)
            .filter { opt.withFuel || it.type != RecordType.FUEL }
            .sortedByDescending { it.date }
        val odo = repo.odometerInfo(vehicle.id)
        val maintenance = repo.getMaintenance(vehicle.id)

        doc = PdfDocument()
        pageNo = 0
        footer = "${vehicle.name} · история обслуживания · ${Fmt.date(System.currentTimeMillis())} · АвтоЖурнал"
        newPage()

        // ---------- Шапка ----------
        canvas!!.drawRect(margin, y, margin + 6f, y + 26f, accent)
        text("История обслуживания автомобиля", title, margin + 14f)
        y += 6f
        val name = listOf(vehicle.brand, vehicle.model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { vehicle.name }
        text(name + (vehicle.year?.let { ", $it г." } ?: ""), h2)
        val facts = listOfNotNull(
            vehicle.plate.ifBlank { null }?.let { "Гос. номер: $it" },
            vehicle.vin.ifBlank { null }?.let { "VIN: $it" },
            listOf(vehicle.fuelType, vehicle.secondFuel).filter { it.isNotBlank() }.joinToString(" + ").ifBlank { null }?.let { "Топливо: $it" },
            if (odo.hasData) "Пробег: ${Fmt.number(odo.lastOdometer)} $unit (на ${Fmt.date(odo.lastDate)})" else null,
        )
        facts.forEach { text(it, body) }
        y += 4f

        val period = if (records.isNotEmpty()) "${Fmt.date(records.last().date)} — ${Fmt.date(records.first().date)}" else "—"
        val summary = buildString {
            append("Записей: ${records.size} · период: $period")
            if (opt.withPrices) append(" · затраты: ${Fmt.money(records.sumOf { it.cost }, currency)}")
        }
        text(summary, body)
        y += 6f
        divider()

        // ---------- Насколько можно доверять ----------
        val all = repo.getRecords(vehicle.id)
        if (all.isNotEmpty()) {
            val photoCounts = all.associate { it.id to repo.getPhotos(it.id).size }
            val trust = HistoryCheck.build(all, photoCounts)
            text("Насколько можно доверять этой истории", h2)
            HistoryCheck.lines(trust, unit, { Fmt.date(it) }, { Fmt.number(it) }).forEach { text("• $it", body) }
            y += 2f
            text("Код истории: ${trust.code}", h2)
            text(
                "Код считается по всем записям. Если историю передали файлом АвтоЖурнала, у нового владельца в отчёте будет тот же код — " +
                    "значит, после выдачи отчёта записи не меняли, не удаляли и не добавляли задним числом.",
                small,
            )
            y += 4f
            divider()
        }

        // ---------- Регламент ----------
        if (opt.withMaintenance && maintenance.any { it.enabled && (it.lastDoneDate != null || it.lastDoneOdometer != null) }) {
            text("Регламентное обслуживание", h2)
            maintenance.filter { it.enabled && (it.lastDoneDate != null || it.lastDoneOdometer != null) }.forEach { m ->
                val due = Maintenance.due(m, odo.lastOdometer)
                val last = listOfNotNull(
                    m.lastDoneDate?.let { Fmt.date(it) },
                    m.lastDoneOdometer?.let { "${Fmt.number(it)} $unit" },
                ).joinToString(", ")
                val next = listOfNotNull(
                    due.dueOdometer?.let { "${Fmt.number(it)} $unit" },
                    due.dueDate?.let { Fmt.date(it) },
                ).joinToString(" / ")
                val mark = if (due.status == DueStatus.OVERDUE) " (просрочено)" else ""
                text("• ${m.title}: последний раз $last; следующее $next$mark", body)
            }
            y += 4f
            divider()
        }

        // ---------- Записи ----------
        text("Журнал работ", h2)
        y += 2f
        for (r in records) record(r, opt, currency, unit)

        if (records.isEmpty()) text("Записей нет.", body)

        finishPage()
        doc.writeTo(out)
        doc.close()
    }

    suspend fun writeToFile(vehicle: Vehicle, opt: ReportOptions, file: File) =
        file.outputStream().use { write(vehicle, opt, it) }

    // ---------------------------------------------------------------------

    private suspend fun record(r: CarRecord, opt: ReportOptions, currency: String, unit: String) {
        val head = listOfNotNull(
            Fmt.date(r.date),
            r.odometer?.let { "${Fmt.number(it)} $unit" },
            r.type.title,
        ).joinToString("  ·  ")
        val price = if (opt.withPrices && r.cost > 0) Fmt.money(r.cost, currency) else null

        val lines = ArrayList<Pair<String, TextPaint>>()
        lines += r.title.ifBlank { r.type.title } to h2
        val sub = listOfNotNull(
            r.place.ifBlank { null },
            r.liters?.takeIf { r.type == RecordType.FUEL }?.let { "${Fmt.decimal(it)} л" },
        ).joinToString(" · ")
        if (sub.isNotBlank()) lines += sub to body

        if (opt.withParts) {
            c.repository.getParts(r.id).forEach { p ->
                val s = buildString {
                    append("• ${p.name}")
                    val det = listOfNotNull(
                        p.brand.ifBlank { null },
                        p.partNumber.ifBlank { null }?.let { "арт. $it" },
                        p.quantity?.let { "${Fmt.decimal(it)} шт." },
                    ).joinToString(", ")
                    if (det.isNotBlank()) append(" ($det)")
                    if (p.shop.isNotBlank()) append(" — ${p.shop}")
                    if (opt.withPrices) p.price?.let { append(" — ${Fmt.money(it, currency)}") }
                    p.warrantyUntil?.let { append(", гарантия до ${Fmt.date(it)}") }
                }
                lines += s to body
            }
        }
        if (r.notes.isNotBlank()) lines += r.notes to small

        val layouts = lines.map { (t, p) -> layout(t, p, contentW) }
        val photos = if (opt.withPhotos) c.repository.getPhotos(r.id).take(4) else emptyList()
        val photoH = if (photos.isNotEmpty()) 96f else 0f
        val needed = 16f + layouts.sumOf { it.height.toDouble() }.toFloat() + photoH + 12f

        ensure(needed.coerceAtMost(pageH - 2 * margin - 40f))
        // заголовок записи
        canvas!!.drawText(head, margin, y + 10f, small)
        if (price != null) {
            val w = h2.measureText(price)
            canvas!!.drawText(price, pageW - margin - w, y + 11f, h2)
        }
        y += 16f
        layouts.forEach { l ->
            ensure(l.height.toFloat())
            draw(l, margin)
        }
        if (photos.isNotEmpty()) {
            ensure(photoH + 4f)
            var x = margin
            val boxW = (contentW - 3 * 8f) / 4f
            for (ph in photos) {
                val bmp = loadThumb(c.photos.file(ph.fileName), 400)
                if (bmp != null) {
                    val scale = minOf(boxW / bmp.width, photoH / bmp.height)
                    val w = bmp.width * scale
                    val h = bmp.height * scale
                    canvas!!.drawBitmap(bmp, null, RectF(x, y, x + w, y + h), null)
                    bmp.recycle()
                }
                x += boxW + 8f
            }
            y += photoH + 4f
        }
        y += 6f
        canvas!!.drawLine(margin, y, pageW - margin, y, line)
        y += 8f
    }

    private fun loadThumb(file: File, max: Int): Bitmap? = runCatching {
        if (!file.exists()) return null
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, b)
        var s = 1
        while (b.outWidth / (s * 2) >= max || b.outHeight / (s * 2) >= max) s *= 2
        BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = s })
    }.getOrNull()

    private fun layout(t: String, p: TextPaint, width: Int): StaticLayout =
        StaticLayout.Builder.obtain(t, 0, t.length, p, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(1f, 1f)
            .build()

    private fun draw(l: StaticLayout, x: Float) {
        val cv = canvas!!
        cv.save()
        cv.translate(x, y)
        l.draw(cv)
        cv.restore()
        y += l.height
    }

    private fun text(t: String, p: TextPaint, x: Float = margin) {
        val l = layout(t, p, (pageW - margin - x).toInt())
        ensure(l.height.toFloat())
        draw(l, x)
        y += 2f
    }

    private fun divider() {
        ensure(10f)
        canvas!!.drawLine(margin, y, pageW - margin, y, line)
        y += 10f
    }

    private fun ensure(h: Float) {
        if (y + h > pageH - margin - 20f) {
            finishPage()
            newPage()
        }
    }

    private fun newPage() {
        pageNo++
        val info = PdfDocument.PageInfo.Builder(pageW, pageH, pageNo).create()
        val p = doc.startPage(info)
        page = p
        canvas = p.canvas
        y = margin
    }

    private fun finishPage() {
        val p = page ?: return
        val cv = p.canvas
        cv.drawText(footer, margin, pageH - margin + 10f, small)
        val num = "стр. $pageNo"
        cv.drawText(num, pageW - margin - small.measureText(num), pageH - margin + 10f, small)
        doc.finishPage(p)
        page = null
        canvas = null
    }
}
