package com.avtojournal.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.avtojournal.AvtoApp
import com.avtojournal.MainActivity
import com.avtojournal.R
import com.avtojournal.data.DueStatus
import com.avtojournal.data.Maintenance
import com.avtojournal.data.Range
import com.avtojournal.data.now
import com.avtojournal.notify.Notifier
import com.avtojournal.ui.Fmt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Виджет на рабочий стол: машина, пробег, запас хода/ближайшее дело и кнопки «Заправка» и «Запись». */
class CarWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                render(context, manager, ids)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        fun updateAll(context: Context) {
            val m = AppWidgetManager.getInstance(context)
            val ids = m.getAppWidgetIds(ComponentName(context, CarWidget::class.java))
            if (ids.isEmpty()) return
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { runCatching { render(context, m, ids) } }
        }

        private suspend fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val c = (context.applicationContext as AvtoApp).container
            val repo = c.repository
            val unit = c.settings.distanceUnit.value
            val v = c.settings.lastVehicleId?.let { repo.getVehicle(it) } ?: repo.getVehicles().firstOrNull()
            val views = RemoteViews(context.packageName, R.layout.widget_car)
            if (v == null) {
                views.setTextViewText(R.id.w_name, "АвтоЖурнал")
                views.setTextViewText(R.id.w_odo, "Добавьте автомобиль")
                views.setTextViewText(R.id.w_line, "")
            } else {
                val records = repo.getRecords(v.id)
                val info = repo.odometerInfo(v.id)
                views.setTextViewText(R.id.w_name, v.name)
                views.setTextViewText(R.id.w_odo, if (info.hasData) "${Fmt.number(info.lastOdometer)} $unit" else "Пробег не указан")
                val range = Range.estimate(v, records, info)
                val soon = repo.getMaintenance(v.id).map { it to Maintenance.due(it, info.lastOdometer, now()) }
                    .filter { it.second.status == DueStatus.SOON || it.second.status == DueStatus.OVERDUE }
                    .minByOrNull { it.second.kmLeft ?: Int.MAX_VALUE }
                val stale = com.avtojournal.data.OdometerAsk.isStale(v.odometerPromptDays, info)
                val line = listOfNotNull(
                    if (stale) "вписан ${com.avtojournal.data.OdometerAsk.ago(info.daysAgo())}" else null,
                    range.rangeKm?.let { "Запас хода ~${Fmt.number(it)} $unit" },
                    soon?.let { (m, d) -> m.title + (d.kmLeft?.let { if (it > 0) ": ${Fmt.number(it)} $unit" else ": просрочено ${com.avtojournal.data.HomeLogic.overdueText(it, null, unit)}".removeSuffix(" пора") } ?: "") },
                ).joinToString(" · ")
                views.setTextViewText(R.id.w_line, line)
            }
            views.setOnClickPendingIntent(R.id.w_root, intent(context, v?.id, null, 1))
            views.setOnClickPendingIntent(R.id.w_fuel, intent(context, v?.id, "FUEL", 2))
            views.setOnClickPendingIntent(R.id.w_add, intent(context, v?.id, "ADD", 3))
            manager.updateAppWidget(ids, views)
        }

        private fun intent(context: Context, vehicleId: String?, action: String?, code: Int): PendingIntent {
            val i = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            vehicleId?.let { i.putExtra(Notifier.EXTRA_VEHICLE_ID, it) }
            action?.let { i.putExtra(MainActivity.EXTRA_ACTION, it) }
            return PendingIntent.getActivity(context, 7000 + code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}
