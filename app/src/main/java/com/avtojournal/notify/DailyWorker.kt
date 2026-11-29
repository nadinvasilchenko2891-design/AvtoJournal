package com.avtojournal.notify

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.avtojournal.AvtoApp
import com.avtojournal.data.DAY_MS
import com.avtojournal.data.DueStatus
import com.avtojournal.data.Maintenance
import com.avtojournal.data.now
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * Раз в день: проверяет регламент, напоминания, документы, просит обновить пробег
 * и делает автобэкап. Работает без интернета.
 */
class DailyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as AvtoApp
        val c = app.container
        val force = inputData.getBoolean(KEY_FORCE, false)

        runCatching { c.autoBackup.runIfDue() }

        if (!c.settings.notificationsEnabled.value) return Result.success()
        runCatching { checkAll(app, force) }
        return Result.success()
    }

    private suspend fun checkAll(app: AvtoApp, force: Boolean) {
        val c = app.container
        val repo = c.repository
        val s = c.settings
        val unit = s.distanceUnit.value
        val t = now()
        val repeatMs = 3 * DAY_MS

        fun shouldNotify(key: String) = force || t - s.lastNotified(key) >= repeatMs

        val reminders = repo.getAllReminders()
        val documents = repo.getAllDocuments()
        val maintenance = repo.getAllMaintenance()

        for (v in repo.getVehicles()) {
            val info = repo.odometerInfo(v.id)
            val est = info.estimate(t)
            val approx = if (info.kmPerDay != null && est != info.lastOdometer) "~" else ""
            val lines = ArrayList<String>()
            val keys = ArrayList<String>()

            // --- регламент ---
            for (item in maintenance.filter { it.vehicleId == v.id && it.enabled }) {
                val due = Maintenance.due(item, est, t)
                if (due.status != DueStatus.SOON && due.status != DueStatus.OVERDUE) continue
                val key = "m_${item.id}_${item.lastDoneDate}"
                if (!shouldNotify(key)) continue
                val parts = ArrayList<String>()
                due.kmLeft?.let { parts += if (it > 0) "осталось $approx$it $unit" else "просрочено на $approx${-it} $unit" }
                due.daysLeft?.let { parts += if (it >= 0) "через $it дн." else "просрочено на ${-it} дн." }
                lines += "${item.title}: ${parts.joinToString(", ")}"
                keys += key
            }

            // --- разовые напоминания ---
            for (r in reminders.filter { it.vehicleId == v.id && !it.done }) {
                val byDate = r.dueDate?.let { it - t <= 3 * DAY_MS } ?: false
                val byKm = r.dueOdometer?.let { it - est <= 500 } ?: false
                if (!byDate && !byKm) continue
                val key = "r_${r.id}"
                if (!shouldNotify(key)) continue
                val parts = ArrayList<String>()
                r.dueOdometer?.let { val left = it - est; parts += if (left > 0) "осталось $approx$left $unit" else "пробег достигнут" }
                r.dueDate?.let { val d = ((it - t) / DAY_MS).toInt(); parts += if (d >= 0) "через $d дн." else "просрочено" }
                lines += "${r.title}: ${parts.joinToString(", ")}"
                keys += key
            }

            // --- документы ---
            for (d in documents.filter { it.vehicleId == v.id && it.expiryDate != null }) {
                val exp = d.expiryDate ?: continue
                val days = Math.floorDiv(exp - t, DAY_MS).toInt()
                if (days > d.notifyDays) continue
                if (days < -30) continue // давно просрочен — не напоминаем бесконечно
                val key = "d_${d.id}_$exp"
                if (!shouldNotify(key)) continue
                val name = d.title.ifBlank { d.type }
                lines += if (days >= 0) "$name: заканчивается через $days дн." else "$name: срок истёк!"
                keys += key
            }

            if (lines.isNotEmpty()) {
                Notifier.showService(app, v.id, v.name, lines)
                keys.forEach { s.setNotified(it, t) }
            }

            // --- просьба обновить пробег ---
            val promptDays = v.odometerPromptDays
            if (promptDays > 0) {
                val key = "o_${v.id}"
                val stale = t - info.lastEntryDate >= promptDays * DAY_MS
                val notAsked = t - s.lastNotified(key) >= promptDays * DAY_MS
                if (stale && (notAsked || force)) {
                    Notifier.showOdometerPrompt(app, v.id, v.name, info.lastOdometer, unit)
                    s.setNotified(key, t)
                }
            }
        }
    }

    companion object {
        private const val WORK_DAILY = "daily_check"
        private const val WORK_NOW = "check_now"
        const val KEY_FORCE = "force"

        private fun delayUntil(hour: Int): Long {
            val nowCal = Calendar.getInstance()
            val next = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                if (!after(nowCal)) add(Calendar.DAY_OF_MONTH, 1)
            }
            return next.timeInMillis - nowCal.timeInMillis
        }

        /** Запланировать ежедневную проверку. replace = true — пересоздать (например, сменили час). */
        fun schedule(context: Context, hour: Int, replace: Boolean = false) {
            val req = PeriodicWorkRequestBuilder<DailyWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(delayUntil(hour), TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_DAILY,
                if (replace) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP,
                req,
            )
        }

        /** Проверить прямо сейчас. force = true — показать всё, даже если уже напоминали. */
        fun runNow(context: Context, force: Boolean) {
            val req = OneTimeWorkRequestBuilder<DailyWorker>()
                .setInputData(workDataOf(KEY_FORCE to force))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK_NOW, ExistingWorkPolicy.REPLACE, req)
        }
    }
}
