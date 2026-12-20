package com.avtojournal.ui

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avtojournal.data.Attachment
import com.avtojournal.data.AttachmentStorage
import com.avtojournal.data.Place
import com.avtojournal.data.PlaceKind

/** Текст в одну строку, который уменьшается, если не помещается (вместо обрезки «Стати…»). */
@Composable
fun AutoSizeText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    maxSize: TextUnit = style.fontSize,
    minSize: TextUnit = 8.sp,
    color: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
) {
    var size by remember(text, maxSize) { mutableStateOf(maxSize) }
    var ready by remember(text, maxSize) { mutableStateOf(false) }
    Text(
        text,
        modifier = modifier.drawWithContent { if (ready) drawContent() },
        style = style,
        fontSize = size,
        color = color,
        fontWeight = fontWeight,
        textAlign = textAlign,
        maxLines = 1,
        softWrap = false,
        onTextLayout = { r ->
            if (r.hasVisualOverflow && size.value > minSize.value) size = (size.value * 0.92f).sp
            else ready = true
        },
    )
}

/** Подсказки под полем ввода (название запчасти, производитель): нажал — подставилось. */
@Composable
fun SuggestionList(query: String, all: List<String>, onPick: (String) -> Unit) {
    val q = query.trim().lowercase()
    if (q.length < 2) return
    val list = all.filter { it.lowercase().contains(q) && !it.equals(query.trim(), ignoreCase = true) }.take(4)
    if (list.isEmpty()) return
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer)
    ) {
        list.forEach { s ->
            Text(
                s,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().clickable { onPick(s) }.padding(horizontal = 12.dp, vertical = 9.dp),
            )
        }
    }
}

/** Поле «Место»: показывает выбранное значение, по нажатию открывает список из справочника. */
@Composable
fun PlaceField(
    label: String,
    value: String,
    kind: String,
    places: List<Place>,
    usage: Map<String, Int>,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value, onValueChange = {},
            readOnly = true, singleLine = true,
            label = { Text(label) },
            placeholder = { Text("Выбрать из списка") },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) },
            modifier = Modifier.fillMaxWidth(),
            colors = if (highlight) androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = androidx.compose.ui.graphics.Color(0xFFFFF6D6),
                focusedContainerColor = androidx.compose.ui.graphics.Color(0xFFFFF6D6),
            ) else androidx.compose.material3.OutlinedTextFieldDefaults.colors(),
        )
        Box(
            Modifier
                .matchParentSize()
                .padding(top = 8.dp)
                .clickable(role = Role.Button) { open = true }
                .semantics { contentDescription = label }
        )
    }
    if (open) {
        PlacePickerSheet(
            title = label, initialKind = kind, current = value, places = places, usage = usage,
            onPick = { onChange(it); open = false },
            onDismiss = { open = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlacePickerSheet(
    title: String,
    initialKind: String,
    current: String,
    places: List<Place>,
    usage: Map<String, Int>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf<String?>(initialKind) }
    val q = query.trim().lowercase()
    val list = places
        .filter { (kind == null || it.kind == kind) && (q.isEmpty() || it.name.lowercase().contains(q) || it.address.lowercase().contains(q)) }
        .sortedByDescending { usage[it.name.trim().lowercase()] ?: 0 }
    val exact = places.any { it.name.trim().equals(query.trim(), ignoreCase = true) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.imePadding().padding(bottom = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp))
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                label = { Text("Поиск или новое место") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item { FilterChip(selected = kind == null, onClick = { kind = null }, label = { Text("Все") }) }
                items(PlaceKind.all) { k ->
                    FilterChip(selected = kind == k, onClick = { kind = if (kind == k) null else k }, label = { Text(PlaceKind.plural(k)) })
                }
            }
            LazyColumn(Modifier.heightIn(max = 420.dp).padding(top = 6.dp)) {
                if (query.isNotBlank() && !exact) {
                    item {
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(query.trim()) }.padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.Add, null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                "Добавить «${query.trim()}»",
                                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 12.dp),
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
                if (current.isNotBlank()) {
                    item {
                        TextButton(onClick = { onPick("") }, modifier = Modifier.padding(horizontal = 8.dp)) {
                            Text("Очистить поле", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                items(list, key = { it.id }) { p ->
                    val n = usage[p.name.trim().lowercase()] ?: 0
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(if (p.name.equals(current, true)) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                            .clickable { onPick(p.name) }
                            .padding(horizontal = 20.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                listOfNotNull(
                                    PlaceKind.title(p.kind),
                                    p.phone.ifBlank { null },
                                    p.address.ifBlank { null },
                                    if (n > 0) "записей: $n" else null,
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (list.isEmpty() && query.isBlank()) {
                    item {
                        Text(
                            "Справочник пуст. Введите название — место сохранится и будет предлагаться в следующий раз.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(20.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Позвонить по номеру места. */
@Composable
fun CallButton(phone: String) {
    val ctx = LocalContext.current
    if (phone.isBlank()) return
    IconButton(onClick = {
        runCatching {
            ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + phone.filter { it.isDigit() || it == '+' })))
        }
    }) { Icon(Icons.Filled.Phone, "Позвонить", tint = MaterialTheme.colorScheme.primary) }
}

// ======================= Файлы =======================

@Composable
fun AttachmentRow(a: Attachment, onClick: () -> Unit, onOpen: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(a.extension.ifBlank { "FILE" }, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(a.originalName.ifBlank { a.fileName }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(AttachmentStorage.sizeText(a.size), a.description.ifBlank { null }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onOpen) { Icon(Icons.AutoMirrored.Filled.OpenInNew, "Открыть файл", tint = MaterialTheme.colorScheme.primary) }
    }
}

/** Описание файла + открыть / поделиться / удалить (с подтверждением). */
@Composable
fun AttachmentDialog(
    initial: Attachment,
    storage: AttachmentStorage,
    descriptionLabel: String,
    onSave: (Attachment) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    var description by remember { mutableStateOf(initial.description) }
    var notes by remember { mutableStateOf(initial.notes) }
    var askDelete by remember { mutableStateOf(false) }
    fun launch(intent: android.content.Intent) {
        try {
            ctx.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(ctx, "Нет приложения, которое открывает такой файл", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(ctx, "Не удалось открыть файл: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(initial.originalName.ifBlank { "Файл" }, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(AttachmentStorage.sizeText(initial.size), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    description, { description = it }, label = { Text(descriptionLabel) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                OutlinedTextField(notes, { notes = it }, label = { Text("Заметка") })
                Row {
                    TextButton(onClick = { launch(storage.openIntent(initial)) }) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(18.dp)); Text(" Открыть")
                    }
                    TextButton(onClick = { launch(storage.shareIntent(initial)) }) {
                        Icon(Icons.Filled.Share, null, Modifier.size(18.dp)); Text(" Поделиться")
                    }
                }
                TextButton(onClick = { askDelete = true }) { Text("Удалить файл", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(initial.copy(description = description.trim(), notes = notes.trim())) }) { Text("Готово") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
    if (askDelete) {
        ConfirmDialog(
            title = "Удалить файл?",
            text = "«${initial.originalName}» будет удалён из записи.",
            onConfirm = onDelete,
            onDismiss = { askDelete = false },
        )
    }
}

/** Открыть файл напрямую (кнопка в строке). */
fun openAttachment(ctx: android.content.Context, storage: AttachmentStorage, a: Attachment) {
    try {
        ctx.startActivity(storage.openIntent(a))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(ctx, "Нет приложения, которое открывает такой файл", Toast.LENGTH_LONG).show()
    } catch (e: Exception) {
        Toast.makeText(ctx, "Не удалось открыть файл: ${e.message}", Toast.LENGTH_LONG).show()
    }
}

/** Маленький «бейдж» (общий / VAG / активен…). */
@Composable
fun Badge2(text: String, bg: androidx.compose.ui.graphics.Color, fg: androidx.compose.ui.graphics.Color) {
    Box(Modifier.clip(RoundedCornerShape(6.dp)).background(bg).padding(horizontal = 6.dp, vertical = 2.dp)) {
        Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = fg)
    }
}

@Composable
fun Gap(w: Int = 8) = Spacer(Modifier.width(w.dp))

/** Кнопка «Найти» — поиск запчасти по артикулу в выбранных магазинах (открывается в браузере). */
@Composable
fun PartSearchButton(name: String, brand: String, number: String, compact: Boolean = false) {
    val ctx = LocalContext.current
    val stores = LocalAppContainer.current.settings.partStores.value
    var open by remember { mutableStateOf(false) }
    val q = com.avtojournal.data.PartSearch.query(name, brand, number)
    if (q.isBlank() || stores.isEmpty()) return
    Box {
        if (compact) {
            IconButton(onClick = { open = true }) { Icon(Icons.Filled.Search, "Найти в магазинах", tint = MaterialTheme.colorScheme.primary) }
        } else {
            TextButton(onClick = { open = true }) { Icon(Icons.Filled.Search, null, Modifier.size(18.dp)); Text(" Найти в магазинах") }
        }
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text("Искать «$q»", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
            stores.forEach { st ->
                androidx.compose.material3.DropdownMenuItem(text = { Text(st.name) }, onClick = {
                    open = false
                    runCatching {
                        ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(st.url(q))))
                    }.onFailure { Toast.makeText(ctx, "Не удалось открыть браузер", Toast.LENGTH_LONG).show() }
                })
            }
        }
    }
}


/**
 * Скопировать артикул запчасти (долгое нажатие на строку): «Contitech 6PK1153».
 * Дальше человек вставляет его в любой магазин или приложение. Без артикула — название.
 */
fun copyPartArticle(ctx: android.content.Context, name: String, brand: String, number: String) {
    val text = (if (number.isNotBlank()) listOf(brand, number) else listOf(brand, name))
        .map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(" ")
    if (text.isBlank()) return
    val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    cm.setPrimaryClip(android.content.ClipData.newPlainText("Артикул", text))
    android.widget.Toast.makeText(ctx, if (number.isNotBlank()) "Артикул скопирован: $text" else "Скопировано: $text", android.widget.Toast.LENGTH_SHORT).show()
}
