package com.avtojournal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.avtojournal.data.Health

/**
 * Единое правило цвета во всём приложении:
 * красный — только просрочено, оранжевый — скоро, зелёный — всё в порядке, синий — действия и заметки.
 */
object StatusColors {
    @Composable
    fun dark() = MaterialTheme.colorScheme.background.luminance() < 0.5f

    @Composable
    fun fg(level: Health): Color = if (dark()) when (level) {
        Health.OVERDUE -> Color(0xFFF87171)
        Health.SOON -> Color(0xFFFBBF24)
        Health.OK -> Color(0xFF4ADE80)
        Health.EMPTY -> MaterialTheme.colorScheme.onSurfaceVariant
    } else when (level) {
        Health.OVERDUE -> Color(0xFFB42318)
        Health.SOON -> Color(0xFFB45309)
        Health.OK -> Color(0xFF1B7F3B)
        Health.EMPTY -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    /** Мягкий фон под цвет статуса — одинаково читается в светлой и тёмной теме. */
    @Composable
    fun bg(level: Health): Color = if (level == Health.EMPTY) MaterialTheme.colorScheme.surfaceContainerHigh
    else fg(level).copy(alpha = if (dark()) 0.16f else 0.11f)

    /** Сплошной цвет (кружок, полоска слева). */
    @Composable
    fun solid(level: Health): Color = when (level) {
        Health.OVERDUE -> Color(0xFFDC2626)
        Health.SOON -> Color(0xFFD97706)
        Health.OK -> Color(0xFF16A34A)
        Health.EMPTY -> MaterialTheme.colorScheme.outline
    }

    /** Синий действий и заметок; в тёмной теме — светлее, чтобы читался. */
    val info: Color
        @Composable get() = MaterialTheme.colorScheme.primary
}

/** Небольшая цветная метка: «● 3 просрочено», «✓ Всё в порядке». */
@Composable
fun StatusChip(text: String, level: Health, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
        color = StatusColors.fg(level), maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = modifier.clip(RoundedCornerShape(8.dp)).background(StatusColors.bg(level)).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** «в декабре», «в мае» — для подписей сумм. */
fun monthIn(t: Long): String {
    val c = java.util.Calendar.getInstance().apply { timeInMillis = t }
    return "в " + listOf("январе", "феврале", "марте", "апреле", "мае", "июне", "июле", "августе", "сентябре", "октябре", "ноябре", "декабре")[c.get(java.util.Calendar.MONTH)]
}
