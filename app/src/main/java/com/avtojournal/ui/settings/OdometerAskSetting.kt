package com.avtojournal.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.avtojournal.data.OdometerAsk
import com.avtojournal.data.Vehicle
import com.avtojournal.ui.LocalAppContainer
import com.avtojournal.ui.kit.FilterChip
import com.avtojournal.ui.kit.OutlinedTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.launch

/** Настройки → Напоминания → «Спрашивать пробег»: у каждой машины свой срок (V42). */
@Composable
internal fun OdometerAskSetting() {
    val repo = LocalAppContainer.current.repository
    val scope = rememberCoroutineScope()
    val cars by remember { repo.observeVehicles() }.collectAsStateWithLifecycle(emptyList())
    if (cars.isEmpty()) return
    val same = cars.map { it.odometerPromptDays }.distinct().singleOrNull()
    SettingFold(Icons.Filled.Speed, "Спрашивать пробег", same?.let { OdometerAsk.everyText(it) } ?: "у каждой машины свой срок", Color(0xFF0D9488)) {
        cars.forEach { v ->
            CarAsk(v) { days -> scope.launch { repo.getVehicle(v.id)?.let { repo.saveVehicle(it.copy(odometerPromptDays = days)) } } }
        }
        Text(
            "Если столько дней не было записей с пробегом, придёт вопрос. Ответить можно прямо в уведомлении. " +
                "Подходит работа из Плана — спросим раньше, не чаще раза в неделю.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CarAsk(v: Vehicle, onDays: (Int) -> Unit) {
    val days = v.odometerPromptDays
    // «Своё» открыто, если число не из готовых или человек сам нажал на него
    var own by remember(v.id) { mutableStateOf(days > 0 && days !in OdometerAsk.PRESETS) }
    Text(v.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OdometerAsk.PRESETS.forEach { d ->
            FilterChip(selected = !own && days == d, onClick = { own = false; onDays(d) }, label = { Text("$d дней") })
        }
        FilterChip(selected = own, onClick = { own = true; if (days <= 0) onDays(OdometerAsk.DEFAULT_DAYS) }, label = { Text("Своё") })
        FilterChip(selected = !own && days <= 0, onClick = { own = false; onDays(0) }, label = { Text("Не спрашивать") })
    }
    // текст поля — свой: сохранённое число приходит из базы с опозданием и сбивало бы набор
    var text by remember(v.id, own) { mutableStateOf((if (days > 0) days else OdometerAsk.DEFAULT_DAYS).toString()) }
    if (own) OutlinedTextField(
        text,
        { t -> text = t.filter(Char::isDigit).take(3); text.toIntOrNull()?.let { onDays(it.coerceIn(1, 365)) } },
        label = { Text("Через сколько дней") }, suffix = { Text("дней") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}
