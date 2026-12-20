package com.avtojournal.ui.lock

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.avtojournal.ui.LocalAppContainer

/** Экран ввода PIN. Перекрывает всё приложение. */
@Composable
fun LockScreen(onUnlocked: () -> Unit, onBiometric: (() -> Unit)?) {
    val settings = LocalAppContainer.current.settings
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var lockedUntil by remember { mutableStateOf(settings.pinLockedUntil()) }
    var secondsLeft by remember { mutableStateOf(0L) }
    // обратный отсчёт паузы после неверных попыток
    LaunchedEffect(lockedUntil) {
        while (lockedUntil > System.currentTimeMillis()) {
            secondsLeft = (lockedUntil - System.currentTimeMillis() + 999) / 1000
            kotlinx.coroutines.delay(500)
        }
        secondsLeft = 0; lockedUntil = 0
    }

    fun attempt() {
        when (val r = settings.tryPin(pin)) {
            com.avtojournal.data.PinResult.Ok -> onUnlocked()
            is com.avtojournal.data.PinResult.Wrong -> {
                error = true; pin = ""
                message = if (r.triesLeft <= 2) "Неверный PIN. Осталось попыток до паузы: ${r.triesLeft}" else "Неверный PIN"
            }
            is com.avtojournal.data.PinResult.Locked -> { error = true; pin = ""; lockedUntil = r.untilMs; message = "" }
        }
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(400)
        onBiometric?.invoke()
    }

    fun press(d: String) {
        if (secondsLeft > 0 || pin.length >= 8) return
        pin += d
        error = false
        // известна длина PIN — проверяем, как только введено столько цифр (каждая проверка — попытка);
        // старый PIN без сохранённой длины — как раньше, тихо, без подсчёта (неверные считает кнопка «Войти»)
        val len = settings.pinLength()
        if (len != null) { if (pin.length == len) attempt() }
        else if (pin.length >= 4 && settings.checkPin(pin)) attempt()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            // перехватываем все нажатия, чтобы не проходили к приложению
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.Lock, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(12.dp))
            Text("Введите PIN", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(maxOf(4, pin.length)) { i ->
                    Box(
                        Modifier
                            .size(14.dp)
                            .background(
                                if (i < pin.length) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant,
                                CircleShape,
                            )
                    )
                }
            }
            Text(
                when {
                    secondsLeft > 0 -> "Слишком много попыток. Подождите $secondsLeft с"
                    error && message.isNotBlank() -> message
                    error -> "Неверный PIN"
                    else -> " "
                },
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(8.dp),
            )
            val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"))
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(6.dp)) {
                    row.forEach { d -> Key(d) { press(d) } }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(6.dp),
            ) {
                Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                    if (onBiometric != null) {
                        IconButton(onClick = onBiometric) { Icon(Icons.Filled.Fingerprint, "Отпечаток", Modifier.size(36.dp)) }
                    }
                }
                Key("0") { press("0") }
                Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                    IconButton(onClick = {
                        if (pin.isNotEmpty()) pin = pin.dropLast(1)
                    }) { Icon(Icons.AutoMirrored.Filled.Backspace, "Стереть") }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (pin.length >= 4 && secondsLeft == 0L) {
                FilledTonalButton(onClick = { attempt() }) { Text("Войти") }
            }
        }
    }
}

@Composable
private fun Key(label: String, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, modifier = Modifier.size(72.dp), shape = CircleShape) {
        Text(label, style = MaterialTheme.typography.headlineSmall)
    }
}
