package com.avtojournal.ui.vehicle

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.avtojournal.data.CarModels
import com.avtojournal.ui.kit.OutlinedTextField
import com.avtojournal.ui.nameStyle
import java.util.Calendar

private enum class Pick(val title: String, val search: String) {
    BRAND("Марка", "Поиск марки"), MODEL("Модель", "Поиск модели"), YEAR("Год", "Год цифрами")
}

/**
 * Марка → модель → год: выбор из списка, как на сайтах с машинами. Выбрали марку — сразу открываются её модели, потом годы.
 * Нет в списке — вписать своё. Остальное (объём, комплектация) человек пишет сам в «Характеристиках».
 */
@Composable
fun CarPicker(brand: String, model: String, year: String, onChange: (brand: String, model: String, year: String) -> Unit) {
    var openName by rememberSaveable { mutableStateOf<String?>(null) }
    val open = openName?.let { Pick.valueOf(it) }
    fun show(p: Pick?) { openName = p?.name }
    Column(Modifier.fillMaxWidth()) {
        PickField("Марка", brand, Modifier.fillMaxWidth()) { show(Pick.BRAND) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // без марки моделей не показать — сначала спросим её
            PickField("Модель", model, Modifier.weight(1.6f)) { show(if (brand.isBlank()) Pick.BRAND else Pick.MODEL) }
            PickField("Год", year, Modifier.weight(1f)) { show(Pick.YEAR) }
        }
    }
    if (open != null) key(open) {
        PickSheet(
            open, brand, current = when (open) { Pick.BRAND -> brand; Pick.MODEL -> model; Pick.YEAR -> year },
            onPick = { v ->
                when (open) {
                    Pick.BRAND -> {
                        val same = v.equals(brand, ignoreCase = true)
                        onChange(v, if (same) model else "", year)
                        show(if (same && model.isNotBlank()) null else Pick.MODEL)
                    }
                    Pick.MODEL -> { onChange(brand, v, year); show(if (year.isBlank()) Pick.YEAR else null) }
                    Pick.YEAR -> { onChange(brand, model, v); show(null) }
                }
            },
            onDismiss = { show(null) },
        )
    }
}

@Composable
private fun PickField(label: String, value: String, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier) {
        OutlinedTextField(
            value = value, onValueChange = {}, readOnly = true, singleLine = true, label = { Text(label) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) }, modifier = Modifier.fillMaxWidth(),
        )
        Box(
            Modifier.matchParentSize().padding(top = 8.dp).clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = "Выбрать: $label" }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickSheet(what: Pick, brand: String, current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val q = query.trim()
    val years = remember { CarModels.years(Calendar.getInstance().get(Calendar.YEAR)) }
    val list = remember(q, what, brand) {
        when (what) {
            Pick.BRAND -> if (q.isEmpty()) CarModels.brands else CarModels.searchBrands(q)
            Pick.MODEL -> CarModels.searchModels(brand, q)
            Pick.YEAR -> years.filter { it.startsWith(q) }
        }
    }
    val exact = list.any { it.equals(q, ignoreCase = true) }
    val canType = if (what == Pick.YEAR) q.length == 4 && q.toInt() in 1885..years.first().toInt() else q.isNotEmpty()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.imePadding().padding(bottom = 12.dp)) {
            Text(
                if (what == Pick.MODEL) "Модель $brand" else what.title,
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp),
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = if (what == Pick.YEAR) it.filter(Char::isDigit).take(4) else it.take(40) },
                label = { Text(what.search) }, leadingIcon = { Icon(Icons.Filled.Search, null) }, singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    keyboardType = if (what == Pick.YEAR) KeyboardType.Number else KeyboardType.Text,
                ),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyColumn(Modifier.heightIn(max = 440.dp)) {
                if (what == Pick.BRAND && q.isEmpty()) {
                    item { Head("Частые") }
                    items(CarModels.popular, key = { "top_$it" }) { v -> Line(v, v.equals(current, true)) { onPick(v) } }
                    item { Head("Все марки") }
                }
                items(list, key = { it }) { v -> Line(v, v.equals(current, true)) { onPick(v) } }
                if (canType && !exact) item {
                    Row(Modifier.fillMaxWidth().clickable { onPick(q) }.padding(horizontal = 20.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Add, null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text("Вписать «$q»", style = nameStyle(), color = MaterialTheme.colorScheme.primary)
                            if (list.isNotEmpty() && what != Pick.YEAR) Text("если выше нет вашей", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (q.isEmpty()) item {
                    Text(
                        when {
                            what == Pick.YEAR -> "Старше — напишите год в поиске."
                            list.isEmpty() -> "Напишите модель сверху."
                            else -> "Нет в списке? Напишите в поиске сверху."
                        },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Head(t: String) = Text(
    t, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(start = 20.dp, top = 10.dp, bottom = 2.dp),
)

@Composable
private fun Line(t: String, on: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(t, style = nameStyle(), color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        if (on) Icon(Icons.Filled.Check, "Выбрано", tint = MaterialTheme.colorScheme.primary)
    }
}
