package com.avtojournal.ui.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.PathParser
import com.avtojournal.data.MapKinds

/**
 * Значки мест на карте: цветной круг с белой картинкой (колонка, ключ, колесо…).
 * Рисуются кодом — без файлов-картинок, чётко на любом экране. «Мои места» — со звёздочкой.
 */
object MapIcons {
    private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"

    /** Картинки в квадрате 24×24, линии белым. */
    private val glyphs: Map<String, List<String>> = mapOf(
        "fuel" to listOf("M6 20V5.5A1.5 1.5 0 0 1 7.5 4h5A1.5 1.5 0 0 1 14 5.5V20M4.5 20h11M6 10h8M14 8.5l3 3V17a1.5 1.5 0 0 0 3 0v-7l-2.5-2.5"),
        "car_repair" to listOf("M14.7 6.3a4 4 0 0 0-5.2 5.2L4 17l3 3 5.5-5.5a4 4 0 0 0 5.2-5.2l-2.4 2.4-2.3-.6-.6-2.3z"),
        "tyres" to listOf(circle(12f, 12f, 8f), circle(12f, 12f, 3f), "M12 4v5M12 15v5M4 12h5M15 12h5"),
        "car_wash" to listOf("M12 3.5s5.5 6 5.5 10a5.5 5.5 0 0 1-11 0c0-4 5.5-10 5.5-10z"),
        "car_parts" to listOf(circle(12f, 12f, 3f), "M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M5.6 18.4l2.1-2.1M16.3 7.7l2.1-2.1"),
        "charging" to listOf("M13 3L5 13.5h6L10 21l8-10.5h-6z"),
        "inspection" to listOf("M8 4h8v3H8zM6 5.5H5v15h14v-15h-1M9 14l2 2 4-4"),
        "car_dealer" to listOf("M4 16v-3l2-5h12l2 5v3zM4 16v2M20 16v2M4 13h16", circle(8f, 16f, 1f), circle(16f, 16f, 1f)),
        "border" to listOf("M3 9.5h18v4H3zM6 13.5V20M18 13.5V20M7 9.5l3 4M13 9.5l3 4"),
    )
    // мои точки: звезда — просто место, человек — там работает мастер
        .plus(mapOf(
            "my" to listOf("M12 4l2.5 5.2 5.7.7-4.200 3.900 1.100 5.600-5.100-2.800-5.100 2.800 1.100-5.600L3.800 9.900l5.700-.7z"),
            "my_man" to listOf(circle(12f, 8f, 3.6f), "M5 19.500c0-3.600 3.100-5.800 7-5.800s7 2.200 7 5.800"),
        ))
    private val fallback = listOf(circle(12f, 12f, 4f))

    fun color(kind: String): Int = if (kind.startsWith("my")) 0xFFDB2777.toInt() else (MapKinds.of(kind).color and 0xFFFFFFFF).toInt()

    /** id картинки в стиле карты: «fuel», «fuel-s» (моё место). */
    // своя приставка: у подложки карты есть свои картинки «fuel» и т.п., и они перекрывали наши значки
    fun imageId(kind: String, mine: Boolean) = if (mine) "aj-$kind-s" else "aj-$kind"

    /**
     * Значок: круг [sizeDp] с белой обводкой. Сверху-справа оставлен запас под звёздочку,
     * чтобы оба варианта были одного размера и не смещались на карте.
     */
    fun bitmap(ctx: Context, kind: String, mine: Boolean, sizeDp: Float = 30f, badge: Int = 0): Bitmap {
        val d = ctx.resources.displayMetrics.density
        val s = sizeDp * d
        val pad = 6f * d
        val bmp = Bitmap.createBitmap((s + 2 * pad).toInt(), (s + 2 * pad).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val cx = pad + s / 2
        val cy = pad + s / 2
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        // тень
        fill.color = 0x55000000
        c.drawCircle(cx, cy + 1.5f * d, s / 2, fill)
        // белая обводка и цвет вида
        fill.color = 0xFFFFFFFF.toInt()
        c.drawCircle(cx, cy, s / 2, fill)
        fill.color = color(kind)
        c.drawCircle(cx, cy, s / 2 - 2f * d, fill)
        // картинка
        val g = s * 0.56f
        val m = Matrix().apply { setScale(g / 24f, g / 24f); postTranslate(cx - g / 2, cy - g / 2) }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; color = 0xFFFFFFFF.toInt()
            strokeWidth = 2.2f * g / 24f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        (glyphs[kind] ?: fallback).forEach { data ->
            val p = runCatching { PathParser.createPathFromPathData(data) }.getOrNull() ?: Path()
            p.transform(m)
            c.drawPath(p, stroke)
        }
        if (mine) {
            val r = 7f * d
            val sx = pad + s - 2f * d
            val sy = pad + 2f * d
            fill.color = 0xFF1B1F26.toInt(); c.drawCircle(sx, sy, r + 1.5f * d, fill)
            fill.color = 0xFFFACC15.toInt(); c.drawCircle(sx, sy, r, fill)
            val star = PathParser.createPathFromPathData("M12 2l3 7 7 .6-5.3 4.7L18.3 22 12 18l-6.3 4 1.6-7.7L2 9.6 9 9z")
            val k = r * 1.3f / 24f
            star.transform(Matrix().apply { setScale(k, k); postTranslate(sx - 12f * k, sy - 12f * k) })
            fill.color = 0xFF1B1F26.toInt(); c.drawPath(star, fill)
        }
        if (badge > 1) {
            // сколько мастеров в этой точке
            val r = 8f * d
            val sx = pad + s - 3f * d
            val sy = pad + 3f * d
            fill.color = 0xFFFFFFFF.toInt(); c.drawCircle(sx, sy, r + 1.5f * d, fill)
            fill.color = 0xFF14213D.toInt(); c.drawCircle(sx, sy, r, fill)
            val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 11f * d; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
            c.drawText(badge.toString(), sx, sy - (t.ascent() + t.descent()) / 2, t)
        }
        return bmp
    }

    /** Все значки для стиля карты. */
    fun all(ctx: Context): Map<String, Bitmap> =
        (MapKinds.all.map { it.id }).flatMap { k -> listOf(imageId(k, false) to bitmap(ctx, k, false), imageId(k, true) to bitmap(ctx, k, true)) }.toMap() +
            mapOf(myImage(0) to bitmap(ctx, "my", false, 34f), myImage(1) to bitmap(ctx, "my_man", false, 34f)) +
            (2..9).associate { myImage(it) to bitmap(ctx, "my_man", false, 34f, it) }

    /** Картинка моей точки по числу мастеров в ней. */
    fun myImage(masters: Int) = "aj-my-${masters.coerceIn(0, 9)}"
}
