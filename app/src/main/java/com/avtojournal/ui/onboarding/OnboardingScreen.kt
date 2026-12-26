package com.avtojournal.ui.onboarding

import com.avtojournal.ui.kit.cardShadow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import com.avtojournal.ui.kit.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import com.avtojournal.ui.kit.FilterChip
import androidx.compose.material3.MaterialTheme
import com.avtojournal.ui.kit.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.avtojournal.ui.kit.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avtojournal.data.MaintenanceItem
import com.avtojournal.data.Onboarding
import com.avtojournal.data.Onboarding.Answer
import com.avtojournal.data.Onboarding.Fuel
import com.avtojournal.data.Onboarding.Gearbox
import com.avtojournal.data.now
import com.avtojournal.ui.LocalAppContainer
import kotlinx.coroutines.launch

/**
 * Первый запуск: 3 шага вместо пустого экрана.
 * 1) машина и пробег; 2) «когда меняли?» — недавно / давно / не помню; 3) готовый план.
 * «Пропустить» — обычный пустой гараж (можно добавить машину вручную).
 */
@Composable
fun OnboardingScreen(onDone: (vehicleId: String?) -> Unit) {
    val c = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableStateOf(1) }
    var name by rememberSaveable { mutableStateOf("") }
    var year by rememberSaveable { mutableStateOf("") }
    var odo by rememberSaveable { mutableStateOf("") }
    var fuel by rememberSaveable { mutableStateOf(Fuel.PETROL) }
    var gearbox by rememberSaveable { mutableStateOf(Gearbox.MANUAL) }
    val answers = remember { mutableStateMapOf<String, Answer>() }
    var saving by remember { mutableStateOf(false) }

    val odometer = odo.filter(Char::isDigit).toIntOrNull()
    val vehicle = remember(name, year, odometer, fuel) { Onboarding.vehicle(name, year.toIntOrNull(), odometer ?: 0, fuel) }
    val items = remember(vehicle, fuel, gearbox) { Onboarding.items(vehicle, fuel, gearbox) }
    fun answerOf(t: String) = answers[t] ?: Answer.UNKNOWN
    val nowMs = remember { now() }
    val planned: List<MaintenanceItem> = items.map { Onboarding.apply(it, answerOf(it.title), odometer ?: 0, nowMs) }

    fun skip() { c.settings.setOnboardingDone(); onDone(null) }
    fun finish() {
        if (saving) return
        saving = true
        scope.launch {
            c.repository.saveVehicle(vehicle)
            planned.forEach { c.repository.saveMaintenance(it) }
            c.settings.setOnboardingDone()
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) { onDone(vehicle.id) }
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)) {
                StepDots(step)
                when (step) {
                    1 -> {
                        Title("Привет! Расскажите про машину", "1 минута — и приложение само подскажет, что и когда менять")
                        OutlinedTextField(name, { name = it.take(40) }, label = { Text("Марка и модель") }, placeholder = { Text("Skoda Octavia") },
                            singleLine = true, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(odo, { odo = it.filter(Char::isDigit).take(7) }, label = { Text("Пробег сейчас, км *") },
                                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1.4f))
                            OutlinedTextField(year, { year = it.filter(Char::isDigit).take(4) }, label = { Text("Год") },
                                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                        }
                        Label("Топливо")
                        ChipsRow(Fuel.entries.map { it.title }, fuel.title) { t -> fuel = Fuel.entries.first { it.title == t } }
                        if (fuel != Fuel.ELECTRIC) {
                            Label("Коробка")
                            ChipsRow(Gearbox.entries.map { it.title }, gearbox.title) { t -> gearbox = Gearbox.entries.first { it.title == t } }
                        }
                    }
                    2 -> {
                        Title("Когда меняли?", "Примерно — этого хватит. «Не помню» — тоже ответ: поставим «проверить».")
                        items.forEach { it -> AskCard(it.title, answerOf(it.title)) { a -> answers[it.title] = a } }
                    }
                    else -> {
                        Title("Готово! Вот ваш план", "Напомню заранее. Всё можно поменять в разделе «План».")
                        val (check, ok) = planned.partition { it.notes.isNotBlank() }
                        if (check.isNotEmpty()) PlanCard("Проверить в первую очередь", if (com.avtojournal.ui.kit.isDark()) com.avtojournal.ui.StatusColors.bg(com.avtojournal.data.Health.OVERDUE) else MaterialTheme.colorScheme.errorContainer, com.avtojournal.ui.StatusColors.fg(com.avtojournal.data.Health.OVERDUE),
                            check.map { it.title to (if (it.notes == Onboarding.NOTE_UNKNOWN) "не помните — лучше посмотреть" else "меняли давно") })
                        if (ok.isNotEmpty()) PlanCard("По графику", MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.colorScheme.onSurface,
                            ok.map { it.title to (Onboarding.nextKm(it)?.let { km -> "через ~${km.fmt()} км" } ?: "по сроку") })
                        Text("Напоминание «какой сейчас пробег?» придёт, если 2 недели не будет записей.",
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
            Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                val canNext = step != 1 || (odometer != null && odometer > 0)
                Button(
                    onClick = { if (step < 3) step++ else finish() },
                    enabled = canNext && !saving, modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text(when (step) { 3 -> "Открыть машину"; else -> "Дальше" }, fontSize = 16.sp) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (step > 1) TextButton(onClick = { step-- }) { Text("Назад") } else Spacer(Modifier.width(1.dp))
                    TextButton(onClick = { skip() }) { Text(if (step == 1) "Пропустить" else "Добавлю сам") }
                }
                if (step == 1) Text("Есть резервная копия? Нажмите «Пропустить» и загрузите её в Настройках.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun Int.fmt() = "%,d".format(this).replace(',', ' ')

@Composable
private fun StepDots(step: Int) {
    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalArrangement = Arrangement.Center) {
        (1..3).forEach { i ->
            Box(Modifier.padding(horizontal = 3.dp).size(width = if (i == step) 26.dp else 8.dp, height = 8.dp).clip(RoundedCornerShape(4.dp))
                .background(if (i <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
        }
    }
}

@Composable
private fun Title(t: String, sub: String) {
    Text(t, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
}

@Composable
private fun Label(t: String) = Text(t, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ChipsRow(options: List<String>, selected: String, onPick: (String) -> Unit) {
    // с переносом: на узком экране «Электро» не помещалось и ломалось по буквам (25.12.2026)
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { o -> FilterChip(selected = o == selected, onClick = { onPick(o) }, label = { Text(o) }) }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AskCard(title: String, value: Answer, onPick: (Answer) -> Unit) {
    Card(Modifier.fillMaxWidth().padding(bottom = 8.dp).cardShadow(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(12.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Answer.entries.forEach { a -> FilterChip(selected = a == value, onClick = { onPick(a) }, label = { Text(a.title) }) }
            }
        }
    }
}

@Composable
private fun PlanCard(title: String, bg: Color, titleColor: Color, rows: List<Pair<String, String>>) {
    Card(Modifier.fillMaxWidth().padding(bottom = 10.dp), colors = CardDefaults.cardColors(containerColor = bg)) {
        Column(Modifier.padding(14.dp)) {
            Text(title, fontWeight = FontWeight.Bold, color = titleColor)
            rows.forEach { (a, b) ->
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(a, modifier = Modifier.weight(1f))
                    Text(b, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
