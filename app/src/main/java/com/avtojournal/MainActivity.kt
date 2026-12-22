package com.avtojournal

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import kotlinx.coroutines.launch
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.avtojournal.notify.Notifier
import com.avtojournal.ui.AppNavHost
import com.avtojournal.ui.LocalAppContainer
import com.avtojournal.ui.lock.LockActivity
import com.avtojournal.ui.theme.AvtoTheme

class MainActivity : FragmentActivity() {

    private var openVehicleId by mutableStateOf<String?>(null)
    /** Быстрое действие из виджета или ярлыка: FUEL — заправка, ADD — новая запись. */
    private var openAction by mutableStateOf<String?>(null)

    private fun readAction(i: Intent?) {
        if (i?.action == Intent.ACTION_VIEW && i.data != null && i.data?.scheme in setOf("content", "file")) {
            container.pendingImport.value = i.data
            return
        }
        openAction = when (i?.action) {
            ACTION_FUEL -> "FUEL"
            ACTION_ADD -> "ADD"
            else -> i?.getStringExtra(EXTRA_ACTION)
        }
    }
    private val container get() = (application as AvtoApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        container.lock.onCreate(fresh = savedInstanceState == null)
        openVehicleId = intent?.getStringExtra(Notifier.EXTRA_VEHICLE_ID)
        readAction(intent)

        setContent {
            CompositionLocalProvider(LocalAppContainer provides container) {
                AvtoTheme {
                    NotificationPermissionRequest()
                    Box(Modifier.fillMaxSize()) {
                        AppNavHost(
                            openVehicleId = openVehicleId,
                            onOpenVehicleConsumed = { openVehicleId = null },
                            openAction = openAction,
                            onActionConsumed = { openAction = null },
                        )
                        CrashPrompt()
                        // пока заперто, под экраном PIN (LockActivity) — пустой фон: журнал не мелькнёт при входе
                        val locked by container.lock.locked.collectAsState()
                        if (locked) androidx.compose.material3.Surface(Modifier.fillMaxSize()) {}
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(Notifier.EXTRA_VEHICLE_ID)?.let { openVehicleId = it }
        readAction(intent)
    }

    override fun onStart() {
        super.onStart()
        container.lock.onStart()
        if (container.lock.locked.value) startActivity(LockActivity.intent(this))
    }

    override fun onStop() {
        super.onStop()
        com.avtojournal.widget.CarWidget.updateAll(this)
        container.lock.onStop()
    }

    companion object {
        const val ACTION_FUEL = "com.avtojournal.ADD_FUEL"
        const val ACTION_ADD = "com.avtojournal.ADD_RECORD"
        const val EXTRA_ACTION = "quick_action"
    }
}

@androidx.compose.runtime.Composable
private fun NotificationPermissionRequest() {
    if (Build.VERSION.SDK_INT < 33) return
    val context = androidx.compose.ui.platform.LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}


/** После вылета: по настройке — спросить, отправить само или забыть. */
@androidx.compose.runtime.Composable
private fun CrashPrompt() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val container = com.avtojournal.ui.LocalAppContainer.current
    val mode by container.settings.crashMode.collectAsState()
    var report by androidx.compose.runtime.remember { mutableStateOf(CrashLog.takeReport(ctx)) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // сообщаем «отправлен» только после ответа сервера; не ушёл — отчёт вернётся при следующем запуске
    fun send(t: String, tell: Boolean = false) = scope.launch(kotlinx.coroutines.Dispatchers.IO) {
        val ok = CrashSender.send(t)
        if (!ok) CrashLog.putBack(ctx, t)
        if (tell) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
            android.widget.Toast.makeText(
                ctx, if (ok) "Спасибо! Отчёт отправлен" else "Не удалось отправить — нет связи. Спросим при следующем запуске",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
    }
    val text = report ?: return
    when (mode) {
        "never" -> { report = null; return }
        "auto" -> { LaunchedEffect(text) { send(text); report = null }; return }
    }
    var showText by androidx.compose.runtime.remember { mutableStateOf(false) }
    var always by androidx.compose.runtime.remember { mutableStateOf(false) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { report = null },
        title = { androidx.compose.material3.Text("Приложение закрылось с ошибкой") },
        text = {
            androidx.compose.foundation.layout.Column {
                androidx.compose.material3.Text("Извините. Отправьте нам отчёт — так мы быстрее найдём и исправим ошибку. Ваших записей, фото и номера машины в отчёте нет. Отчёт уйдёт на сервер АвтоЖурнала (api.avtojournal.shop) и хранится 90 дней.")
                androidx.compose.material3.TextButton(onClick = { showText = !showText }) {
                    androidx.compose.material3.Text(if (showText) "Скрыть отчёт" else "Что именно отправится ›")
                }
                if (showText) androidx.compose.foundation.text.selection.SelectionContainer {
                    androidx.compose.material3.Text(
                        text.take(3000), style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        modifier = Modifier.heightIn(max = 220.dp).verticalScroll(androidx.compose.foundation.rememberScrollState()),
                    )
                }
                androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(checked = always, onCheckedChange = { always = it })
                    androidx.compose.material3.Text("Отправлять дальше без вопроса")
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.Button(onClick = {
                if (always) container.settings.setCrashMode("auto")
                send(text, tell = true); report = null
            }) { androidx.compose.material3.Text("Отправить") }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { report = null }) { androidx.compose.material3.Text("Не надо") } },
    )
}
