package com.avtojournal.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.avtojournal.AppContainer
import com.avtojournal.BuildConfig
import com.avtojournal.backup.ImportMode
import com.avtojournal.data.now
import com.avtojournal.sync.CloudProvider
import com.avtojournal.ui.Fmt
import com.avtojournal.ui.SectionTitle
import com.avtojournal.ui.appViewModel
import kotlinx.coroutines.launch
import java.io.File

/** Что именно ждёт выбора режима импорта. */
sealed interface PendingImport {
    data class FromFile(val uri: Uri) : PendingImport
    data object FromCloud : PendingImport
}

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    var busy by mutableStateOf<String?>(null)
        private set
    var message by mutableStateOf<String?>(null)

    private fun launchTask(label: String, block: suspend () -> String) {
        if (busy != null) return
        busy = label
        viewModelScope.launch {
            message = try {
                block()
            } catch (e: Exception) {
                "Ошибка: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                busy = null
            }
        }
    }

    fun exportToUri(context: Context, uri: Uri) = launchTask("Сохраняю копию…") {
        val res = context.contentResolver.openOutputStream(uri)?.use { c.backup.export(it) }
            ?: error("Не удалось открыть файл")
        "Сохранено. $res"
    }

    fun share(context: Context) = launchTask("Готовлю файл…") {
        val dir = File(context.cacheDir, "share").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val file = File(dir, backupFileName())
        c.backup.exportToFile(file)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Отправить резервную копию").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        "Файл готов к отправке"
    }

    fun importFromUri(context: Context, uri: Uri, mode: ImportMode) = launchTask("Загружаю данные…") {
        val res = context.contentResolver.openInputStream(uri)?.use { c.backup.import(it, mode) }
            ?: error("Не удалось открыть файл")
        c.repository.cleanupOrphanPhotos()
        "Загружено. $res"
    }

    fun cloudUpload() = launchTask("Выгружаю в облако…") {
        "Выгружено в облако. ${c.cloud.upload()}"
    }

    fun cloudDownload(mode: ImportMode) = launchTask("Загружаю из облака…") {
        val res = c.cloud.download(mode) ?: return@launchTask "В облаке пока нет резервной копии"
        c.repository.cleanupOrphanPhotos()
        "Загружено из облака. $res"
    }

    fun selectProvider(p: CloudProvider?) = c.settings.setCloudProvider(p?.id)
    fun config(p: CloudProvider) = c.settings.cloudConfig(p)
    fun saveConfig(p: CloudProvider, values: Map<String, String>, notify: Boolean = true) {
        c.settings.saveCloudConfig(p, values)
        if (notify) message = "Настройки облака сохранены"
    }

    companion object {
        fun backupFileName() = "avtojournal_${Fmt.fileStamp(now())}.zip"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val vm = appViewModel { SettingsViewModel(it) }
    val c = com.avtojournal.ui.LocalAppContainer.current
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    val currency by c.settings.currency.collectAsStateWithLifecycle()
    val unit by c.settings.distanceUnit.collectAsStateWithLifecycle()
    val providerId by c.settings.cloudProviderId.collectAsStateWithLifecycle()
    val lastSync by c.settings.lastSync.collectAsStateWithLifecycle()

    var pending by remember { mutableStateOf<PendingImport?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) vm.exportToUri(context, uri)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pending = PendingImport.FromFile(uri)
    }

    LaunchedEffect(vm.message) {
        vm.message?.let { snackbar.showSnackbar(it); vm.message = null }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Настройки") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            vm.busy?.let {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
            val enabled = vm.busy == null

            // ---------- Файл ----------
            SectionTitle("Резервная копия в файл")
            Text(
                "Все автомобили, записи, напоминания и фотографии сохраняются в один .zip-файл. " +
                    "Перенесите его на другой телефон и нажмите «Загрузить из файла».",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { exportLauncher.launch(SettingsViewModel.backupFileName()) },
                enabled = enabled, modifier = Modifier.fillMaxWidth(),
            ) { Icon(Icons.Filled.FileDownload, null); Text("  Выгрузить в файл") }
            OutlinedButton(onClick = { vm.share(context) }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Share, null); Text("  Отправить файл (Telegram, почта…)")
            }
            OutlinedButton(
                onClick = { importLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
                enabled = enabled, modifier = Modifier.fillMaxWidth(),
            ) { Icon(Icons.Filled.FileUpload, null); Text("  Загрузить из файла") }

            HorizontalDivider(Modifier.padding(top = 16.dp))

            // ---------- Облако ----------
            SectionTitle("Облако")
            ProviderOption(title = "Отключено", subtitle = "Данные хранятся только на телефоне", selected = providerId == null) {
                vm.selectProvider(null)
            }
            c.cloud.providers.forEach { p ->
                ProviderOption(
                    title = p.title,
                    subtitle = p.description,
                    selected = providerId == p.id,
                    enabledOption = true,
                ) { vm.selectProvider(p) }
            }
            val active = c.cloud.providers.firstOrNull { it.id == providerId }
            if (active != null) {
                Spacer(Modifier.height(8.dp))
                CloudConfigCard(active, vm, enabled, onDownload = { pending = PendingImport.FromCloud })
                if (lastSync > 0) {
                    Text(
                        "Последняя синхронизация: ${Fmt.dateTime(lastSync)}",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            HorizontalDivider(Modifier.padding(top = 16.dp))

            // ---------- Общие ----------
            SectionTitle("Общие")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = currency, onValueChange = { c.settings.setCurrency(it.take(5)) },
                    label = { Text("Валюта") }, singleLine = true, modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = unit, onValueChange = { c.settings.setDistanceUnit(it.take(5)) },
                    label = { Text("Единица пробега") }, singleLine = true, modifier = Modifier.weight(1f),
                )
            }
            Text(
                "АвтоЖурнал ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 24.dp),
            )
        }
    }

    pending?.let { p ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Как загрузить данные?") },
            text = {
                Text(
                    "«Объединить» — добавит новые записи и обновит изменённые, ничего не удаляя.\n\n" +
                        "«Заменить всё» — удалит текущие данные на этом телефоне и загрузит данные из копии."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    when (p) {
                        is PendingImport.FromFile -> vm.importFromUri(context, p.uri, ImportMode.MERGE)
                        PendingImport.FromCloud -> vm.cloudDownload(ImportMode.MERGE)
                    }
                    pending = null
                }) { Text("Объединить") }
            },
            dismissButton = {
                TextButton(onClick = {
                    when (p) {
                        is PendingImport.FromFile -> vm.importFromUri(context, p.uri, ImportMode.REPLACE)
                        PendingImport.FromCloud -> vm.cloudDownload(ImportMode.REPLACE)
                    }
                    pending = null
                }) { Text("Заменить всё", color = MaterialTheme.colorScheme.error) }
            },
        )
    }
}

@Composable
private fun ProviderOption(
    title: String,
    subtitle: String,
    selected: Boolean,
    enabledOption: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabledOption, onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick, enabled = enabledOption)
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CloudConfigCard(p: CloudProvider, vm: SettingsViewModel, enabled: Boolean, onDownload: () -> Unit) {
    val values = remember(p.id) { mutableStateMapOf<String, String>().apply { putAll(vm.config(p)) } }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!p.implemented) {
                Text(
                    "Этот способ ещё не подключён. Основа готова: реализуйте класс ${p.javaClass.simpleName} " +
                        "(файл sync/Providers.kt) — и кнопки ниже заработают.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (p.configFields.isNotEmpty()) {
                p.configFields.forEach { f ->
                    OutlinedTextField(
                        value = values[f.key].orEmpty(),
                        onValueChange = { values[f.key] = it },
                        label = { Text(f.label) },
                        placeholder = { if (f.hint.isNotBlank()) Text(f.hint) },
                        singleLine = true,
                        visualTransformation = if (f.secret) PasswordVisualTransformation() else VisualTransformation.None,
                        keyboardOptions = if (f.secret) KeyboardOptions(keyboardType = KeyboardType.Password) else KeyboardOptions.Default,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                TextButton(onClick = { vm.saveConfig(p, values.toMap()) }) { Text("Сохранить настройки облака") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { vm.saveConfig(p, values.toMap(), notify = false); vm.cloudUpload() },
                    enabled = enabled && p.implemented,
                    modifier = Modifier.weight(1f),
                ) { Icon(Icons.Filled.CloudUpload, null, Modifier.size(18.dp)); Text(" Выгрузить") }
                OutlinedButton(
                    onClick = { vm.saveConfig(p, values.toMap(), notify = false); onDownload() },
                    enabled = enabled && p.implemented,
                    modifier = Modifier.weight(1f),
                ) { Icon(Icons.Filled.CloudDownload, null, Modifier.size(18.dp)); Text(" Загрузить") }
            }
        }
    }
}
