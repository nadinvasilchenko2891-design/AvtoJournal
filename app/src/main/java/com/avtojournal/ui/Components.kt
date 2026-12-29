package com.avtojournal.ui

import com.avtojournal.ui.kit.pressScale
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.avtojournal.ui.kit.OutlinedButton
import androidx.compose.material3.Text
import com.avtojournal.ui.kit.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import com.avtojournal.ui.kit.Button
import androidx.compose.material3.Surface
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import java.io.File
import java.util.Calendar
import java.util.TimeZone

@Composable
fun PhotoThumb(
    file: File,
    size: Dp,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    label: String? = null,
) {
    Box(modifier.size(size)) {
        AsyncImage(
            model = file,
            contentDescription = label,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .let { if (onClick != null) it.clickable(onClick = onClick) else it },
        )
        if (onRemove != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Close, "Удалить", tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** Полноэкранный просмотр фото: листание, двойной тап — увеличение, перетаскивание при увеличении. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PhotoViewerDialog(files: List<File>, startIndex: Int, action: (@Composable (page: Int) -> Unit)? = null, onDismiss: () -> Unit) {
    if (files.isEmpty()) return
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, files.lastIndex)) { files.size }
        var zoomed by remember { mutableStateOf(false) }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(state = pager, userScrollEnabled = !zoomed, modifier = Modifier.fillMaxSize()) { page ->
                var scale by remember { mutableFloatStateOf(1f) }
                var offset by remember { mutableStateOf(Offset.Zero) }
                AsyncImage(
                    model = files[page],
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = {
                                if (scale > 1f) {
                                    scale = 1f; offset = Offset.Zero; zoomed = false
                                } else {
                                    scale = 2.5f; zoomed = true
                                }
                            })
                        }
                        .pointerInput(scale > 1f) {
                            if (scale > 1f) {
                                detectDragGestures { change, drag ->
                                    change.consume()
                                    offset += drag
                                }
                            }
                        }
                        .graphicsLayer(
                            scaleX = scale, scaleY = scale,
                            translationX = offset.x, translationY = offset.y,
                        ),
                )
            }
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, "Закрыть", tint = Color.White)
                }
                Text(
                    "${pager.currentPage + 1} / ${files.size}",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (action != null) Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp)) { action(pager.currentPage) }
        }
    }
}

/** Две кнопки: дата и время. Значение — миллисекунды (локальное время). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateTimeRow(value: Long, onChange: (Long) -> Unit, modifier: Modifier = Modifier, showTime: Boolean = true) {
    var showDate by remember { mutableStateOf(false) }
    var showTimeDlg by remember { mutableStateOf(false) }

    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { showDate = true }, modifier = Modifier.weight(1f)) {
            Icon(Icons.Filled.CalendarMonth, null, Modifier.size(18.dp))
            Text("  " + Fmt.date(value))
        }
        if (showTime) {
            OutlinedButton(onClick = { showTimeDlg = true }, modifier = Modifier.weight(0.7f)) {
                Icon(Icons.Filled.Schedule, null, Modifier.size(18.dp))
                Text("  " + Fmt.time(value))
            }
        }
    }

    if (showDate) {
        // DatePicker работает в UTC — переводим локальную дату туда и обратно.
        val local = Calendar.getInstance().apply { timeInMillis = value }
        val utcStart = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH))
        }.timeInMillis
        val state = rememberDatePickerState(initialSelectedDateMillis = utcStart)
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { sel ->
                        val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = sel }
                        val res = Calendar.getInstance().apply {
                            timeInMillis = value
                            set(utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH))
                        }
                        onChange(res.timeInMillis)
                    }
                    showDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text("Отмена") } },
        ) {
            DatePicker(state = state)
        }
    }

    if (showTimeDlg) {
        val cal = Calendar.getInstance().apply { timeInMillis = value }
        val state = rememberTimePickerState(
            initialHour = cal.get(Calendar.HOUR_OF_DAY),
            initialMinute = cal.get(Calendar.MINUTE),
            is24Hour = true,
        )
        AlertDialog(
            onDismissRequest = { showTimeDlg = false },
            confirmButton = {
                TextButton(onClick = {
                    cal.set(Calendar.HOUR_OF_DAY, state.hour)
                    cal.set(Calendar.MINUTE, state.minute)
                    cal.set(Calendar.SECOND, 0)
                    onChange(cal.timeInMillis)
                    showTimeDlg = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showTimeDlg = false }) { Text("Отмена") } },
            text = { TimePicker(state = state) },
        )
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmText: String = "Удалить",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(); onDismiss() },
                colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                    containerColor = StatusColors.bg(com.avtojournal.data.Health.OVERDUE),
                    contentColor = StatusColors.fg(com.avtojournal.data.Health.OVERDUE),
                ),
            ) { Text(confirmText, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** Название в списках (V31): чуть плотнее обычного текста, но не жирное — жирным выделяем одно главное (сумму, срок). */
@Composable
fun nameStyle(): androidx.compose.ui.text.TextStyle =
    MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp)

/**
 * Серая строка без «…»: варианты от полного к короткому, показываем первый, который помещается целиком.
 * softWrap = false обязателен: с многоточием Compose переполнение не сообщает (проверено 26.12).
 */
@Composable
fun FitText(variants: List<String>, modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    var i by androidx.compose.runtime.remember(variants) { androidx.compose.runtime.mutableIntStateOf(0) }
    Text(
        variants.getOrElse(i) { "" }, modifier = modifier,
        style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1, softWrap = false,
        onTextLayout = { if (it.hasVisualOverflow && i < variants.lastIndex) i++ },
    )
}

/** До двух строк; при крупном шрифте телефона — до трёх. */
@Composable
fun nameLines(): Int = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) 3 else 2

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.padding(top = 16.dp, bottom = 8.dp),
    )
}

/**
 * Кнопка «+ Действие» внизу экрана. Подпись продублирована в contentDescription:
 * внутри ExtendedFloatingActionButton текст скрыт от служб доступности (TalkBack) и автотестов.
 */
@Composable
fun AppFab(label: String, icon: ImageVector, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    ExtendedFloatingActionButton(
        onClick = onClick,
        icon = { Icon(icon, null) },
        text = { Text(label, fontWeight = FontWeight.Bold) },
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        interactionSource = source,
        modifier = Modifier.pressScale(source).semantics { contentDescription = label },
    )
}

/** Большая кнопка «Сохранить» внизу формы — под большим пальцем. Поднимается над клавиатурой. */
@Composable
fun SaveBar(text: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Box(Modifier.navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Button(
                onClick = onClick,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(18.dp),
            ) { Text(text, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
        }
    }
}

/** «Назад» с несохранённым (V41). Нажатие мимо окна = «Продолжить ввод»: случайно ничего не теряется. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LeaveDialog(title: String, what: String, canSave: Boolean, onSave: () -> Unit, onStay: () -> Unit, onDiscard: () -> Unit) {
    androidx.compose.material3.BasicAlertDialog(onDismissRequest = onStay) {
        Surface(shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            androidx.compose.foundation.layout.Column(Modifier.padding(horizontal = 22.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (what.isNotBlank()) Text(what, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 4, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Button(onClick = onSave, enabled = canSave, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("Сохранить", fontWeight = FontWeight.Bold) }
                OutlinedButton(onClick = onStay, modifier = Modifier.fillMaxWidth()) { Text("Продолжить ввод") }
                TextButton(onClick = onDiscard, modifier = Modifier.fillMaxWidth()) { Text("Не сохранять", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
