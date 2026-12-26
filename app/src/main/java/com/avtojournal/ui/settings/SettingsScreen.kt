package com.avtojournal.ui.settings

import com.avtojournal.ui.kit.cardShadow
import com.avtojournal.ui.kit.softCard
import com.avtojournal.ui.tour.tourTarget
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
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.CarRepair
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import com.avtojournal.ui.kit.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.avtojournal.ui.kit.OutlinedButton
import com.avtojournal.ui.kit.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import com.avtojournal.ui.kit.TextButton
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
import androidx.compose.ui.graphics.Color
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
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Switch
import com.avtojournal.notify.DailyWorker
import com.avtojournal.report.CsvExport
import java.io.File

/** Что именно ждёт выбора режима импорта. */
sealed interface PendingImport {
    data class FromFile(val uri: Uri) : PendingImport
    data object FromCloud : PendingImport
}

/** Копия с паролем: спросить пароль и повторить загрузку. */
data class PasswordAsk(val target: PendingImport, val mode: ImportMode, val wrong: Boolean)

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    var busy by mutableStateOf<String?>(null)
        private set
    var message by mutableStateOf<String?>(null)
    var askPassword by mutableStateOf<PasswordAsk?>(null)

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

    fun importFromUri(context: Context, uri: Uri, mode: ImportMode, pass: String? = null) = launchTask("Загружаю данные…") {
        val res = try {
            context.contentResolver.openInputStream(uri)?.use { c.backup.import(it, mode, pass) }
                ?: error("Не удалось открыть файл")
        } catch (e: com.avtojournal.backup.BackupPasswordException) {
            askPassword = PasswordAsk(PendingImport.FromFile(uri), mode, e.wrong)
            return@launchTask e.message ?: "Нужен пароль"
        }
        c.repository.cleanupOrphanPhotos()
        "Загружено. $res"
    }

    fun cloudUpload() = launchTask("Выгружаю в облако…") {
        "Выгружено в облако. ${c.cloud.upload()}"
    }

    fun cloudDownload(mode: ImportMode, pass: String? = null) = launchTask("Загружаю из облака…") {
        val res = try {
            c.cloud.download(mode, pass) ?: return@launchTask "В облаке пока нет резервной копии"
        } catch (e: com.avtojournal.backup.BackupPasswordException) {
            askPassword = PasswordAsk(PendingImport.FromCloud, mode, e.wrong)
            return@launchTask e.message ?: "Нужен пароль"
        }
        c.repository.cleanupOrphanPhotos()
        "Загружено из облака. $res"
    }

    fun selectProvider(p: CloudProvider?) = c.settings.setCloudProvider(p?.id)
    fun config(p: CloudProvider) = c.settings.cloudConfig(p)
    fun saveConfig(p: CloudProvider, values: Map<String, String>, notify: Boolean = true) {
        c.settings.saveCloudConfig(p, values)
        if (notify) message = "Настройки облака сохранены"
    }

    fun exportCsv(context: Context, uri: Uri) = launchTask("Готовлю таблицу…") {
        val n = context.contentResolver.openOutputStream(uri)?.use { CsvExport(c).write(it) }
            ?: error("Не удалось открыть файл")
        "Выгружено записей: $n"
    }

    fun setBackupFolder(context: Context, uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        c.settings.setAutoBackupUri(uri.toString())
        message = "Папка для автокопий выбрана"
    }

    fun disableAutoBackup(context: Context) {
        c.settings.autoBackupUri.value?.let { old ->
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    Uri.parse(old), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
        }
        c.settings.setAutoBackupUri(null)
    }

    fun autoBackupNow() = launchTask("Делаю автокопию…") {
        "Сохранено: ${c.autoBackup.runNow()}"
    }

    fun checkNow(context: Context) {
        DailyWorker.runNow(context, force = true)
        message = "Проверка запущена — уведомления придут через несколько секунд"
    }

    fun setHour(context: Context, hour: Int) {
        c.settings.setNotificationHour(hour)
        DailyWorker.schedule(context, hour, replace = true)
    }

    companion object {
        fun backupFileName() = "avtojournal_${Fmt.fileStamp(now())}.zip"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onDirectories: () -> Unit = {}, onTelegram: () -> Unit = {}) {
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
    // файл копии открыли из Telegram или «Файлов»
    val opened by c.pendingImport.collectAsStateWithLifecycle()
    LaunchedEffect(opened) {
        opened?.let { pending = PendingImport.FromFile(it); c.pendingImport.value = null }
    }

    val notifEnabled by c.settings.notificationsEnabled.collectAsStateWithLifecycle()
    val notifHour by c.settings.notificationHour.collectAsStateWithLifecycle()
    val backupUri by c.settings.autoBackupUri.collectAsStateWithLifecycle()
    val backupDays by c.settings.autoBackupDays.collectAsStateWithLifecycle()
    val backupKeep by c.settings.autoBackupKeep.collectAsStateWithLifecycle()
    val lastAuto by c.settings.lastAutoBackup.collectAsStateWithLifecycle()
    val pinEnabled by c.settings.pinEnabled.collectAsStateWithLifecycle()
    val bioEnabled by c.settings.biometricEnabled.collectAsStateWithLifecycle()
    var showPinSetup by remember { mutableStateOf(false) }
    var showBackupPass by remember { mutableStateOf(false) }
    var showPinOff by remember { mutableStateOf(false) }

    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) vm.exportCsv(context, uri)
    }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.setBackupFolder(context, uri)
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

            // ======= Копии данных =======
            GroupHeader("Копии данных")
            GroupCard {
                val tgName by c.settings.tgName.collectAsStateWithLifecycle()
                val tgEvery by c.settings.tgEveryDays.collectAsStateWithLifecycle()
                Box(Modifier.tourTarget("set_tg")) { SettingRow(
                    Icons.Filled.Send, "Копия в Telegram",
                    if (tgName == null) "не подключено — подключить" else "подключено · $tgName · " + when (tgEvery) {
                        1 -> "каждый день"; 7 -> "раз в неделю"; 14 -> "раз в 2 недели"; 30 -> "раз в месяц"; else -> "каждые $tgEvery дн."
                    },
                    color = Color(0xFF229ED9),
                    ok = tgName != null, onClick = onTelegram,
                ) }
                Box(Modifier.tourTarget("set_file")) { SettingFold(Icons.Filled.FileDownload, "Файл копии", "выгрузить, отправить, загрузить", Color(0xFFF59E0B)) {
                    Text(
                        "Все автомобили, записи, фото, файлы и справочники — в один .zip-файл. " +
                            "Перенесите его на другой телефон и нажмите «Загрузить из файла».",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                    Spacer(Modifier.height(8.dp))
                    val passOn by c.settings.backupPasswordOn.collectAsStateWithLifecycle()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Lock, null, tint = if (passOn) Color(0xFF1B7F3B) else MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text(if (passOn) "Пароль на копии: включён" else "Пароль на копии: нет", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Защищает все копии: файл, папку, облако и Telegram.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { showBackupPass = true }) { Text(if (passOn) "Изменить" else "Задать") }
                    }
                } }
                val folder = backupUri
                Box(Modifier.tourTarget("set_folder")) { SettingFold(
                    Icons.Filled.FolderOpen, "Автокопия в папку",
                    if (folder == null) "выключена" else "каждые $backupDays дн." + (if (lastAuto > 0) " · последняя ${Fmt.date(lastAuto)}" else ""),
                    Color(0xFF0D9488),
                ) {
                    Text(
                        "Приложение само сохраняет копию в выбранную папку (например, «Загрузки» или папку Google Диска).",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (folder == null) {
                        OutlinedButton(onClick = { folderLauncher.launch(null) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                            Icon(Icons.Filled.FolderOpen, null); Text("  Выбрать папку и включить")
                        }
                    } else {
                        Text("Папка: " + (Uri.parse(folder).lastPathSegment ?: folder), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                            NumberField("Каждые, дней", backupDays, Modifier.weight(1f)) { c.settings.setAutoBackupDays(it.coerceIn(1, 365)) }
                            NumberField("Хранить копий", backupKeep, Modifier.weight(1f)) { c.settings.setAutoBackupKeep(it.coerceIn(1, 100)) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { vm.autoBackupNow() }, enabled = enabled, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Filled.Backup, null); Text(" Сейчас")
                            }
                            OutlinedButton(onClick = { folderLauncher.launch(null) }, modifier = Modifier.weight(1f)) { Text("Другая папка") }
                        }
                        TextButton(onClick = { vm.disableAutoBackup(context) }) { Text("Выключить автокопии", color = MaterialTheme.colorScheme.error) }
                    }
                } }
                val active = c.cloud.providers.firstOrNull { it.id == providerId }
                SettingFold(Icons.Filled.CloudUpload, "Облако", active?.title ?: "отключено", Color(0xFF0EA5E9)) {
                    ProviderOption(title = "Отключено", subtitle = "Данные хранятся только на телефоне", selected = providerId == null) {
                        vm.selectProvider(null)
                    }
                    c.cloud.providers.forEach { p ->
                        ProviderOption(title = p.title, subtitle = p.description, selected = providerId == p.id, enabledOption = true) { vm.selectProvider(p) }
                    }
                    if (active != null) {
                        Spacer(Modifier.height(8.dp))
                        CloudConfigCard(active, vm, enabled, onDownload = { pending = PendingImport.FromCloud })
                        if (lastSync > 0) Text("Последняя синхронизация: ${Fmt.dateTime(lastSync)}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                SettingFold(Icons.Filled.TableChart, "Excel / CSV", "экспорт и импорт из Drivvo, Fuelio", Color(0xFF16A34A)) {
                    OutlinedButton(
                        onClick = { csvLauncher.launch("avtojournal_${Fmt.fileStamp(now())}.csv") },
                        enabled = enabled, modifier = Modifier.fillMaxWidth(),
                    ) { Icon(Icons.Filled.TableChart, null); Text("  Экспорт в Excel (CSV)") }
                    Text(
                        "Все записи всех машин одной таблицей. PDF-отчёт для продажи — в меню карточки автомобиля (⋮).",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    CsvImportSection(enabled)
                }
            }

            // ======= Напоминания =======
            GroupHeader("Напоминания")
            GroupCard {
                SwitchSettingRow(Icons.Filled.NotificationsActive, Color(0xFF2563EB), "Напоминания", "о ТО, документах и пробеге", notifEnabled) { c.settings.setNotificationsEnabled(it) }
                if (notifEnabled) {
                    SettingFold(Icons.Filled.Schedule, "Время проверки", "каждый день в ${"%02d".format(notifHour)}:00", Color(0xFF7C3AED)) {
                        NumberField("Час уведомлений (0–23)", notifHour, Modifier.fillMaxWidth()) { vm.setHour(context, it.coerceIn(0, 23)) }
                        Text(
                            "Раз в день в это время приложение проверяет сроки. Интервал вопроса о пробеге — в карточке каждой машины.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    SettingRow(Icons.Filled.Notifications, "Проверить сейчас", "покажет, есть ли что напомнить", color = Color(0xFFF97316)) { vm.checkNow(context) }
                    SettingRow(
                        Icons.Filled.BatteryAlert, "Не приходят уведомления?",
                        "Xiaomi, Huawei, Samsung: найдите АвтоЖурнал → «Не оптимизировать»",
                        color = Color(0xFF22C55E),
                    ) { runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }
                }
            }

            // ======= Уведомления в Telegram (если подключена «Копия в Telegram») =======
            val tgLinked by c.settings.tgName.collectAsStateWithLifecycle()
            if (tgLinked != null) TelegramNotifyGroup()

            // ======= Защита и общие =======
            GroupHeader("Защита и общие")
            GroupCard {
                SettingRow(Icons.Filled.MenuBook, "Подсказки в разделах", "показать снова · экскурсии — кнопка «?» у машины", color = Color(0xFF0EA5E9)) {
                    c.settings.resetHints()
                    android.widget.Toast.makeText(context, "Подсказки снова покажутся в каждом разделе", android.widget.Toast.LENGTH_SHORT).show()
                }
                SwitchSettingRow(Icons.Filled.Lock, Color(0xFF64748B), "Вход по PIN-коду", if (pinEnabled) "включён" else "выключен", pinEnabled) { on -> if (on) showPinSetup = true else showPinOff = true }
                Column(Modifier.padding(horizontal = 12.dp)) {
                    val canBio = remember {
                        BiometricManager.from(context).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
                            BiometricManager.BIOMETRIC_SUCCESS
                    }
                    if (pinEnabled && canBio) {
                        SwitchRow("Входить по отпечатку / лицу", bioEnabled) { c.settings.setBiometricEnabled(it) }
                    }
                }
                SettingFold(Icons.Filled.CurrencyExchange, "Валюта и пробег", "$currency · $unit", com.avtojournal.ui.theme.Blue) {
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
                }
                SettingRow(Icons.Filled.MenuBook, "Справочники", "Коды ошибок, валюты, оплата", color = Color(0xFFA16207), onClick = onDirectories)
            }
            CrashModeGroup()
            Text(
                "АвтоЖурнал ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 24.dp),
            )
        }
    }

    if (showPinSetup) {
        PinSetupDialog(
            onSave = { c.settings.setPin(it); showPinSetup = false; vm.message = "PIN установлен" },
            onDismiss = { showPinSetup = false },
        )
    }
    if (showPinOff) {
        PinOffDialog(
            check = { c.settings.checkPin(it) },
            onOff = { c.settings.setPin(null); showPinOff = false; vm.message = "Вход по PIN выключен" },
            onDismiss = { showPinOff = false },
        )
    }

    if (showBackupPass) BackupPasswordDialog(
        on = c.settings.backupPasswordOn.collectAsStateWithLifecycle().value,
        onSave = { c.settings.setBackupPassword(it); showBackupPass = false; vm.message = if (it == null) "Пароль на копии убран" else "Пароль задан — новые копии будут с паролем" },
        onClose = { showBackupPass = false },
    )

    vm.askPassword?.let { ask ->
        var pass by remember(ask) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { vm.askPassword = null },
            title = { Text("Копия защищена паролем") },
            text = {
                Column {
                    if (ask.wrong) Text("Пароль не подходит. Попробуйте ещё раз.", color = MaterialTheme.colorScheme.error)
                    OutlinedTextField(
                        value = pass, onValueChange = { pass = it }, label = { Text("Пароль копии") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = pass.isNotEmpty(), onClick = {
                    vm.askPassword = null
                    when (val t = ask.target) {
                        is PendingImport.FromFile -> vm.importFromUri(context, t.uri, ask.mode, pass)
                        PendingImport.FromCloud -> vm.cloudDownload(ask.mode, pass)
                    }
                }) { Text("Открыть") }
            },
            dismissButton = { TextButton(onClick = { vm.askPassword = null }) { Text("Отмена") } },
        )
    }

    pending?.let { p ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Как загрузить данные?") },
            text = {
                Text(
                    "«Объединить» — добавит новые записи и обновит изменённые. То, что вы удалили на этом телефоне, не вернётся.\n\n" +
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
private fun BackupPasswordDialog(on: Boolean, onSave: (String?) -> Unit, onClose: () -> Unit) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    val ok = a.length >= 4 && a == b
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (on) "Пароль на копии" else "Задать пароль на копии") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Без пароля копию не откроет никто — даже мы. Запишите его: если забудете, копию восстановить нельзя.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = a, onValueChange = { a = it }, label = { Text("Новый пароль (от 4 знаков)") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = b, onValueChange = { b = it }, label = { Text("Повторите пароль") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), isError = b.isNotEmpty() && a != b,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth(),
                )
                if (on) TextButton(onClick = { onSave(null) }) { Text("Убрать пароль", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(enabled = ok, onClick = { onSave(a) }) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Отмена") } },
    )
}

@Composable
private fun GroupHeader(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(start = 6.dp, top = 18.dp, bottom = 6.dp),
    )
}

@Composable
private fun GroupCard(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().softCard().padding(vertical = 2.dp)
    ) { content() }
}

/** Строка настроек: иконка, название, короткая подпись, стрелка. */
@Composable
private fun SettingRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String,
    ok: Boolean = false, trailing: String = "›", color: Color = com.avtojournal.ui.theme.Blue, onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.avtojournal.ui.IconTile(icon, color, 38.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(
                subtitle, style = MaterialTheme.typography.bodySmall,
                color = if (ok) com.avtojournal.ui.StatusColors.fg(com.avtojournal.data.Health.OK) else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(if (ok) "✓" else trailing, color = if (ok) com.avtojournal.ui.StatusColors.fg(com.avtojournal.data.Health.OK) else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleMedium)
    }
}

/** Строка, которая раскрывается по нажатию (подробности — внутри, а не абзацами на экране). */
@Composable
private fun SettingFold(
    icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String,
    color: Color = com.avtojournal.ui.theme.Blue,
    content: @Composable () -> Unit,
) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    SettingRow(icon, title, subtitle, trailing = if (open) "▴" else "›", color = color) { open = !open }
    if (open) Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) { content() }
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
    Card(Modifier.fillMaxWidth().cardShadow()) {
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


/** Что присылать в Telegram: настройки хранятся на сервере (он и отправляет). */
@Composable
private fun TelegramNotifyGroup() {
    val c = com.avtojournal.ui.LocalAppContainer.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val api = remember { com.avtojournal.data.MastersApi() }
    var p by remember { mutableStateOf<com.avtojournal.data.NotifyPrefs?>(null) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        p = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { api.prefs(c.settings.tgDeviceId, c.settings.tgSecret) }.getOrNull() }
    }
    fun set(parts: Boolean? = null, masters: Boolean? = null, reminders: Boolean? = null) {
        scope.launch {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { api.setPrefs(parts, masters, reminders, c.settings.tgDeviceId, c.settings.tgSecret) }
            }.onSuccess { p = it }.onFailure { android.widget.Toast.makeText(ctx, it.message, android.widget.Toast.LENGTH_LONG).show() }
        }
    }
    val pp = p ?: return
    GroupHeader("Уведомления в Telegram")
    GroupCard {
        SwitchSettingRow(Icons.Filled.Storefront, Color(0xFF7C3AED), "Ответы магазинов", "предложения и «деталь пришла»", pp.parts) { set(parts = it) }
        SwitchSettingRow(Icons.Filled.CarRepair, Color(0xFFF97316), "Запись к мастеру", "ответы мастера и напоминания", pp.masters) { set(masters = it) }
        SwitchSettingRow(Icons.Filled.EventAvailable, Color(0xFF2563EB), "Напоминания о ТО и документах", "дублем в Telegram — доходят всегда", pp.reminders) { set(reminders = it) }
        SettingRow(
            Icons.Filled.PhoneAndroid, "Номер для мастеров",
            if (pp.phone.isNotBlank()) "${pp.phone} · подтверждён через Telegram" else "подтвердить через Telegram",
            color = Color(0xFF0D9488),
        ) {
            scope.launch {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { api.askPhone(c.settings.tgDeviceId, c.settings.tgSecret) } }
                android.widget.Toast.makeText(ctx, "Откройте Telegram и нажмите «Поделиться номером»", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }
}

/** Строка-переключатель в том же виде, что и остальные: цветной значок, название, подпись. */
@Composable
private fun SwitchSettingRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, title: String, subtitle: String,
    checked: Boolean, onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.avtojournal.ui.IconTile(icon, color, 38.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 4.dp),
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** Числовое поле, которое сохраняет значение при каждом изменении. */
@Composable
private fun NumberField(label: String, value: Int, modifier: Modifier, onChange: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    OutlinedTextField(
        value = text,
        onValueChange = { t ->
            text = t.filter(Char::isDigit).take(3)
            text.toIntOrNull()?.let(onChange)
        },
        label = { Text(label) },
        singleLine = true,
        modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

@Composable
private fun PinSetupDialog(onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    val ok = pin.length in 4..8 && pin == pin2
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Новый PIN-код") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    pin, { pin = it.filter(Char::isDigit).take(8) }, label = { Text("PIN (4–8 цифр)") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
                OutlinedTextField(
                    pin2, { pin2 = it.filter(Char::isDigit).take(8) }, label = { Text("Повторите PIN") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    isError = pin2.isNotEmpty() && pin2 != pin,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
                Text(
                    "Если забудете PIN, данные можно будет вернуть только из резервной копии после переустановки. Запишите его.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(enabled = ok, onClick = { onSave(pin) }) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun PinOffDialog(check: (String) -> Boolean, onOff: () -> Unit, onDismiss: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Выключить PIN") },
        text = {
            OutlinedTextField(
                pin, { pin = it.filter(Char::isDigit).take(8); error = false }, label = { Text("Текущий PIN") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                isError = error,
                supportingText = { if (error) Text("Неверный PIN") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            )
        },
        confirmButton = { TextButton(onClick = { if (check(pin)) onOff() else error = true }) { Text("Выключить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}


/** Отчёты об ошибках: спрашивать / отправлять сами / не отправлять. */
@Composable
private fun CrashModeGroup() {
    val settings = com.avtojournal.ui.LocalAppContainer.current.settings
    val mode by settings.crashMode.collectAsStateWithLifecycle()
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).cardShadow()) {
        Column(Modifier.padding(14.dp)) {
            Text("Отчёты об ошибках", fontWeight = FontWeight.Bold)
            Text("если приложение закрылось само", style = MaterialTheme.typography.bodySmall)
            listOf("ask" to ("Спрашивать каждый раз" to "окно при следующем запуске"),
                "auto" to ("Отправлять сами" to "без вопросов, только текст ошибки"),
                "never" to ("Не отправлять" to "мы не узнаем об ошибке")).forEach { (k, v) ->
                Row(Modifier.fillMaxWidth().clickable { settings.setCrashMode(k) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = mode == k, onClick = { settings.setCrashMode(k) })
                    Column { Text(v.first); Text(v.second, style = MaterialTheme.typography.bodySmall) }
                }
            }
            Text("Отчёт уходит на сервер АвтоЖурнала, не в Google и не другим компаниям.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
