package com.avtojournal.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.avtojournal.MainActivity
import com.avtojournal.R

object Notifier {
    const val CH_SERVICE = "service"
    const val CH_ODOMETER = "odometer"
    const val EXTRA_VEHICLE_ID = "vehicleId"
    const val KEY_ODOMETER_INPUT = "odometer_input"

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_SERVICE, "Обслуживание и документы", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Регламент ТО, напоминания, сроки документов"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ODOMETER, "Пробег", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Просьба обновить пробег"
            }
        )
    }

    fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun openAppIntent(context: Context, vehicleId: String?, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (vehicleId != null) putExtra(EXTRA_VEHICLE_ID, vehicleId)
        }
        return PendingIntent.getActivity(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** Одно уведомление на машину со списком того, что пора сделать. */
    @SuppressLint("MissingPermission")
    fun showService(context: Context, vehicleId: String, vehicleName: String, lines: List<String>) {
        if (!canNotify(context) || lines.isEmpty()) return
        val id = ("svc_$vehicleId").hashCode()
        val style = NotificationCompat.InboxStyle().setBigContentTitle(vehicleName)
        lines.take(7).forEach { style.addLine(it) }
        if (lines.size > 7) style.setSummaryText("и ещё ${lines.size - 7}")
        val n = NotificationCompat.Builder(context, CH_SERVICE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(vehicleName)
            .setContentText(if (lines.size == 1) lines[0] else "Пора: ${lines.size} пункт(а/ов)")
            .setStyle(style)
            .setContentIntent(openAppIntent(context, vehicleId, id))
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, n)
        } catch (_: SecurityException) {
        }
    }

    fun odometerNotificationId(vehicleId: String) = ("odo_$vehicleId").hashCode()

    /** «Какой сейчас пробег?» с полем ввода прямо в уведомлении. */
    @SuppressLint("MissingPermission")
    fun showOdometerPrompt(context: Context, vehicleId: String, vehicleName: String, info: com.avtojournal.data.OdometerInfo, unit: String, maybe: List<com.avtojournal.data.OdometerAsk.Maybe> = emptyList()) {
        if (!canNotify(context)) return
        val id = odometerNotificationId(vehicleId)
        val remoteInput = RemoteInput.Builder(KEY_ODOMETER_INPUT).setLabel("Пробег, $unit").build()
        val replyIntent = Intent(context, OdometerReceiver::class.java).apply {
            putExtra(EXTRA_VEHICLE_ID, vehicleId)
        }
        val replyPending = PendingIntent.getBroadcast(
            context, id, replyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        val action = NotificationCompat.Action.Builder(R.drawable.ic_notification, "Ввести пробег", replyPending)
            .addRemoteInput(remoteInput)
            .build()
        val text = (if (maybe.isEmpty()) "" else com.avtojournal.data.OdometerAsk.title(maybe) + ". ") +
            if (info.hasData) "Последний вписанный пробег: ${com.avtojournal.ui.Fmt.number(info.lastOdometer)} $unit, ${com.avtojournal.data.OdometerAsk.ago(info.daysAgo())}."
            else "Впишите пробег с приборной панели."
        val n = NotificationCompat.Builder(context, CH_ODOMETER)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("$vehicleName: какой сейчас пробег?")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openAppIntent(context, vehicleId, id))
            .addAction(action)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, n)
        } catch (_: SecurityException) {
        }
    }

    @SuppressLint("MissingPermission")
    fun showSimple(context: Context, id: Int, title: String, text: String, channel: String = CH_ODOMETER, timeoutMs: Long = 5000) {
        if (!canNotify(context)) return
        val b = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
        // короткое «сохранено» само исчезает, напоминание — остаётся, пока не смахнут
        if (timeoutMs > 0) b.setTimeoutAfter(timeoutMs) else b.setStyle(NotificationCompat.BigTextStyle().bigText(text))
        try {
            NotificationManagerCompat.from(context).notify(id, b.build())
        } catch (_: SecurityException) {
        }
    }
}
