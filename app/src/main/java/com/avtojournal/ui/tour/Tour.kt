package com.avtojournal.ui.tour

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

/**
 * Экскурсия по примеру (V27): затемнение, «светлое окно» над нужным местом и подпись рядом.
 * Места помечаются [tourTarget] — где бы они ни были на экране; без экскурсии метки ничего не делают.
 */
/** Где на экране сейчас помеченные места (координаты корня окна). Меток мало — держим всегда. */
object TourRects {
    val rects = mutableStateMapOf<String, Rect>()
}

class TourState {
    val rects get() = TourRects.rects
    /** Номер шага, -1 — экскурсии нет. */
    var step by mutableStateOf(-1)
    val active get() = step >= 0
}

/** Пометить место на экране для экскурсии. */
fun Modifier.tourTarget(key: String): Modifier = composed {
    DisposableEffect(key) { onDispose { TourRects.rects.remove(key) } }
    this.onGloballyPositioned { TourRects.rects[key] = it.boundsInRoot() }
}

data class TourStep(val key: String?, val title: String, val text: String)

/** Шаги экскурсии по примеру — что показываем и в каком порядке. */
object DemoTour {
    val steps = listOf(
        TourStep("attention", "Главное — сверху", "Что просрочено и что скоро. Нажмите на строку — откроется, что делать."),
        TourStep("plus", "＋ — добавить запись", "Заправка, ТО, ремонт, мойка. Можно голосом или сфотографировать чек."),
        TourStep("nav_MAINTENANCE", "План", "Когда менять масло, ремень, антифриз. Считает по пробегу и сам напомнит."),
        TourStep("doc_first", "Документы", "Страховка, техосмотр, права. Предупредим заранее, когда срок подходит к концу."),
        TourStep("part_first", "Подержите палец на запчасти", "Артикул скопируется — вставьте его в сообщение магазину."),
        TourStep("demo_plaque", "Это был пример", "Добавьте свою машину — 3 шага. Пример уберёте кнопкой «Удалить» на жёлтой плашке."),
    )
}

@Composable
fun TourOverlay(
    state: TourState,
    steps: List<TourStep>,
    onSkip: () -> Unit,
    onFinish: () -> Unit,
    finishLabel: String,
) {
    val i = state.step
    if (i !in steps.indices) return
    val step = steps[i]
    var origin by remember { mutableStateOf(Offset.Zero) }
    val hole = step.key?.let { state.rects[it] }?.translate(-origin)
    val pad = with(androidx.compose.ui.platform.LocalDensity.current) { 6.dp.toPx() }
    val yellow = Color(0xFFFBBF24)
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .pointerInput(Unit) { detectTapGestures { } } // пока идёт экскурсия, нажатия под затемнением не проходят
    ) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            drawRect(Color(0xFF0F172A).copy(alpha = 0.62f))
            if (hole != null) {
                val r = Rect(hole.left - pad, hole.top - pad, hole.right + pad, hole.bottom + pad)
                val c = CornerRadius(16.dp.toPx())
                drawRoundRect(Color.Black, r.topLeft, Size(r.width, r.height), c, blendMode = BlendMode.Clear)
                drawRoundRect(yellow, r.topLeft, Size(r.width, r.height), c, style = Stroke(3.dp.toPx()))
            }
        }
        // пузырь: под окном, если окно в верхней половине экрана, иначе над ним
        Layout(content = {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Text("Шаг ${i + 1} из ${steps.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(step.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
                    Text(step.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp))
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            steps.indices.forEach { k ->
                                Box(Modifier.size(7.dp).clip(CircleShape).background(if (k == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
                            }
                        }
                        val last = i == steps.lastIndex
                        if (!last) TextButton(onClick = onSkip) { Text("Пропустить") }
                        Spacer(Modifier.width(4.dp))
                        Button(onClick = { if (last) onFinish() else state.step = i + 1 }) { Text(if (last) finishLabel else "Дальше") }
                    }
                }
            }
        }) { measurables, cs ->
            val side = 16.dp.roundToPx()
            val p = measurables.first().measure(Constraints(maxWidth = (cs.maxWidth - 2 * side).coerceAtLeast(0), maxHeight = cs.maxHeight))
            layout(cs.maxWidth, cs.maxHeight) {
                val gap = 14.dp.roundToPx()
                val y = when {
                    hole == null -> (cs.maxHeight - p.height) / 2
                    hole.center.y < cs.maxHeight / 2f -> (hole.bottom + pad).toInt() + gap
                    else -> (hole.top - pad).toInt() - gap - p.height
                }.coerceIn(side, (cs.maxHeight - p.height - side).coerceAtLeast(side))
                p.place(side, y)
            }
        }
    }
}

/** Жёлтая плашка над экраном примера (V27-2). */
@Composable
fun DemoPlaque(onDelete: () -> Unit) {
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .tourTarget("demo_plaque")
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFFFEF3C7))
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Это пример — данные ненастоящие", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Color(0xFF3F2E00))
            Text("Напоминаний о нём не будет", style = MaterialTheme.typography.bodySmall, color = Color(0xFF7A5A00))
        }
        TextButton(onClick = onDelete) { Text("Удалить", color = Color(0xFFB42318), fontWeight = FontWeight.Bold) }
    }
}
