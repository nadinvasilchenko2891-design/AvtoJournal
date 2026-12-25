package com.avtojournal.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import com.avtojournal.ui.kit.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import com.avtojournal.ui.kit.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.avtojournal.ui.kit.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import com.avtojournal.ui.kit.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.avtojournal.ui.Fmt
import com.avtojournal.ui.LocalAppContainer
import kotlinx.coroutines.launch

/** Копия данных в Telegram через бота @AvtoJournal_bot. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TelegramScreen(onBack: () -> Unit) {
    val c = LocalAppContainer.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val name by c.settings.tgName.collectAsStateWithLifecycle()
    val every by c.settings.tgEveryDays.collectAsStateWithLifecycle()
    val withPhotos by c.settings.tgWithPhotos.collectAsStateWithLifecycle()
    val last by c.settings.tgLastSent.collectAsStateWithLifecycle()
    var busy by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var waiting by remember { mutableStateOf(false) }

    fun task(label: String, block: suspend () -> String?) {
        busy = label
        message = null
        scope.launch {
            message = try { block() } catch (e: Exception) { e.message ?: "Ошибка" }
            busy = null
        }
    }

    // Вернулись из Telegram после «Старт» — сразу проверяем подключение
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME && waiting) {
                task("Проверяю подключение…") {
                    val n = c.telegram.refreshStatus()
                    if (n != null) { waiting = false; "Подключено: $n" } else "Ещё не подключено — нажмите «Старт» в Telegram"
                }
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Копия в Telegram") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            busy?.let {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
            message?.let {
                Text(
                    it, modifier = Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(10.dp),
                )
            }

            if (name == null) {
                Text(
                    "Бот @AvtoJournal_bot будет присылать вам в Telegram файл с копией всех данных: записи, фото, документы. " +
                        "Потеряли или сменили телефон — открыли файл, и всё вернулось.",
                    modifier = Modifier.padding(top = 14.dp),
                )
                Text(
                    "Файл проходит через наш сервер транзитом и там не хранится. Видите его только вы.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Button(
                    enabled = busy == null,
                    onClick = {
                        task("Готовлю ссылку…") {
                            val url = c.telegram.linkUrl()
                            waiting = true
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            "В Telegram нажмите «Старт», затем вернитесь сюда"
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                ) { Text("Подключить Telegram") }
                TextButton(
                    enabled = busy == null,
                    onClick = { task("Проверяю…") { c.telegram.refreshStatus()?.let { "Подключено: $it" } ?: "Пока не подключено" } },
                ) { Text("Я уже нажал «Старт» — проверить") }
            } else {
                Row(
                    Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(com.avtojournal.ui.StatusColors.bg(com.avtojournal.data.Health.OK)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Подключено", fontWeight = FontWeight.Bold, color = Color(0xFF1B7F3B))
                        Text("Копии приходят в чат с ботом: $name", style = MaterialTheme.typography.bodySmall, color = Color(0xFF14532D))
                    }
                }

                Text("Как часто", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1 to "Каждый день", 7 to "Раз в неделю", 30 to "Раз в месяц", 0 to "Только вручную").forEach { (d, t) ->
                        FilterChip(selected = every == d, onClick = { c.settings.setTgEveryDays(d) }, label = { Text(t) })
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp).clickable { c.settings.setTgWithPhotos(!withPhotos) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(withPhotos, { c.settings.setTgWithPhotos(it) })
                    Column {
                        Text("С фото и файлами")
                        Text(
                            "Без них копия весит в десятки раз меньше, но фото не восстановятся",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    if (last > 0) "Последняя копия: ${Fmt.dateTime(last)}" else "Копий ещё не было",
                    modifier = Modifier.padding(top = 12.dp),
                )
                Button(
                    enabled = busy == null,
                    onClick = {
                        task("Собираю и отправляю копию…") {
                            val size = c.telegram.sendNow()
                            "Отправлено в Telegram (${String.format("%.1f", size / 1024.0 / 1024.0)} МБ)"
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                ) { Text("Отправить сейчас") }
                OutlinedButton(
                    enabled = busy == null,
                    onClick = { task("Отключаю…") { c.telegram.unlink(); "Отключено" } },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) { Text("Отключить") }

                Text("Как восстановить", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 20.dp))
                Text(
                    "Новый телефон → установите АвтоЖурнал → в Telegram нажмите на файл копии → «Открыть в АвтоЖурнале» → «Заменить». " +
                        "Или сохраните файл и выберите его в Настройках → «Загрузить из файла».",
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp, bottom = 24.dp),
                )
            }
        }
    }
}
