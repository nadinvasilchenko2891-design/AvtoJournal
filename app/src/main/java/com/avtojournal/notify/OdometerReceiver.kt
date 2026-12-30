package com.avtojournal.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.avtojournal.AvtoApp
import kotlinx.coroutines.launch

/** Принимает пробег, введённый прямо в уведомлении. */
class OdometerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val vehicleId = intent.getStringExtra(Notifier.EXTRA_VEHICLE_ID) ?: return
        val text = RemoteInput.getResultsFromIntent(intent)
            ?.getCharSequence(Notifier.KEY_ODOMETER_INPUT)?.toString().orEmpty()
        val odometer = text.filter { it.isDigit() }.toIntOrNull()
        val app = context.applicationContext as AvtoApp
        val id = Notifier.odometerNotificationId(vehicleId)
        val pending = goAsync()
        app.appScope.launch {
            try {
                if (odometer == null || odometer <= 0) {
                    Notifier.showSimple(context, id, "Пробег не сохранён", "Введите только цифры, например 187500")
                    return@launch
                }
                val repo = app.container.repository
                val info = repo.odometerInfo(vehicleId)
                if (info.lastOdometer > 0 && odometer < info.lastOdometer) {
                    Notifier.showSimple(
                        context, id, "Пробег не сохранён",
                        "Он меньше последнего известного (${info.lastOdometer}). Если неверно то число — в приложении «Обновить», там его можно исправить.",
                    )
                    return@launch
                }
                if (info.tooFar(odometer)) {
                    Notifier.showSimple(
                        context, id, "Пробег не сохранён",
                        "Намного больше последнего (${info.lastOdometer}). Если лишней цифры нет — впишите в приложении.",
                    )
                    return@launch
                }
                repo.addReading(vehicleId, odometer)
                app.container.settings.setNotified("o_$vehicleId")
                NotificationManagerCompat.from(context).cancel(id)
                Notifier.showSimple(context, id, "Пробег сохранён", "$odometer ${app.container.settings.distanceUnit.value}")
                // сразу пересчитать напоминания с новым пробегом
                DailyWorker.runNow(context, force = false)
            } finally {
                pending.finish()
            }
        }
    }
}
