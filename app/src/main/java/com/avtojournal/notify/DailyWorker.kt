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
import kotlinx.coroutines.flow.first
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * Раз в день: проверяет регламент (включая разовые пункты), гарантии, документы, просит обновить пробег
 * и делает автобэкап. Работает без интернета.
 */
class DailyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as AvtoApp
        val c = app.container
        val force = inputData.getBoolean(KEY_FORCE, false)

        runCatching { c.autoBackup.runIfDue() }
        runCatching { c.telegram.runIfDue() }
        runCatching { com.avtojournal.widget.CarWidget.updateAll(applicationContext) }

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

        val documents = repo.getAllDocuments()
        val maintenance = repo.getAllMaintenance()

        // --- гараж: скоро нельзя будет вернуть деталь в магазин (за 3 дня, один раз) ---
        runCatching {
            val g = repo.observeGarage().first()
            val lines = g.lying.mapNotNull { i ->
                val until = i.returnUntil ?: return@mapNotNull null
                val days = Math.floorDiv(until - t, DAY_MS).toInt()
                val key = "sr_${i.id}_$until"
                if (days !in 0..3 || (!force && s.lastNotified(key) > 0)) return@mapNotNull null
                s.setNotified(key, t)
                "${i.name}: вернуть можно до ${com.avtojournal.ui.Fmt.date(until)}" + (i.shop.ifBlank { null }?.let { " ($it)" } ?: "")
            }
            if (lines.isNotEmpty()) Notifier.showSimple(app, "garage".hashCode(), "Мой гараж", lines.joinToString("; "), channel = Notifier.CH_SERVICE, timeoutMs = 0)
        }

        for (v in repo.getVehicles()) {
            val info = repo.odometerInfo(v.id)
            val est = info.estimate(t)
            val approx = if (info.kmPerDay != null && est != info.lastOdometer) "~" else ""
            val lines = ArrayList<String>()
            val keys = ArrayList<String>()
            var monthLine: String? = null
            var digest: String? = null
            var digestKey: String? = null

            // --- регламент ---
            for (item in maintenance.filter { it.vehicleId == v.id && it.enabled && !(it.oneTime && it.done) }) {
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

            // --- гарантия на запчасти: за 14 дней до окончания ---
            for (pw in repo.getPartsByVehicle(v.id)) {
                val until = pw.part.warrantyUntil ?: continue
                val days = Math.floorDiv(until - t, DAY_MS).toInt()
                if (days < 0 || days > 14) continue
                val key = "w_${pw.part.id}_$until"
                if (!force && s.lastNotified(key) > 0) continue
                lines += "Гарантия на «${pw.part.name}» заканчивается через $days дн. (${pw.part.shop.ifBlank { "куплено " + com.avtojournal.ui.Fmt.date(pw.recordDate) }})"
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

            // --- сигналы: рост расхода, масло, частая замена, мало топлива ---
            runCatching {
                val records = repo.getRecords(v.id)
                val parts = repo.getPartsByVehicle(v.id)
                val range = com.avtojournal.data.Range.estimate(v, records, info, t)
                com.avtojournal.data.Signals.build(v, records, parts, info, range, unit, { com.avtojournal.ui.Fmt.decimal(it) }, t)
                    .filter { it.warn }
                    .forEach { sig ->
                        if (!force && s.lastNotified(sig.key) > 0) return@forEach
                        lines += "${sig.title}. ${sig.text}"
                        keys += sig.key
                    }
                // --- итоги прошлого месяца: 1–3 числа ---
                val day = Calendar.getInstance().apply { timeInMillis = t }.get(Calendar.DAY_OF_MONTH)
                if (day <= 3) {
                    val m = com.avtojournal.data.MonthSummaries.build(records, repo.getReadings(v.id), -1, t)
                    val key = "month_${v.id}_${m.start}"
                    val cur = s.currency.value
                    if (m.count > 0 && (force || s.lastNotified(key) == 0L)) {
                        monthLine = "Итоги: ${com.avtojournal.ui.Fmt.month(m.start)} — потрачено ${com.avtojournal.ui.Fmt.money(m.total, cur)}" +
                            (m.km?.let { ", пробег ${com.avtojournal.ui.Fmt.number(it)} $unit" } ?: "") + ". Подробно — в «Статистике»."
                        lines += monthLine!!
                        keys += key
                    }
                    // подробная сводка — отдельным сообщением в Telegram, раз в месяц
                    val dKey = com.avtojournal.data.MonthDigest.key(v.id, m.start)
                    if (m.count > 0 && s.tgName.value != null && (force || s.lastNotified(dKey) == 0L)) {
                        val up = com.avtojournal.data.MonthDigest.upcoming(
                            maintenance.filter { it.vehicleId == v.id }, documents.filter { it.vehicleId == v.id },
                            info, unit, t, { com.avtojournal.ui.Fmt.number(it) },
                        )
                        digest = com.avtojournal.data.MonthDigest.text(
                            v.name, m, up, unit,
                            money = { com.avtojournal.ui.Fmt.money(Math.round(it).toDouble(), cur) },
                            money2 = { com.avtojournal.ui.Fmt.money2(it, cur) },
                            number = { com.avtojournal.ui.Fmt.number(it) },
                            date = { com.avtojournal.ui.Fmt.date(it).substring(0, 5) },
                        ).ifBlank { null }
                        digestKey = dKey
                    }
                }
            }

            digest?.let { text ->
                val ok = runCatching { com.avtojournal.data.MastersApi().forwardDigest(text, s.tgDeviceId, s.tgSecret) }.isSuccess
                if (ok) digestKey?.let { s.setNotified(it, t) }
            }

            if (lines.isNotEmpty()) {
                Notifier.showService(app, v.id, v.name, lines)
                keys.forEach { s.setNotified(it, t) }
                // дублем в Telegram — доходит, даже если телефон «усыпил» приложение (если подключено и включено)
                if (s.tgName.value != null) runCatching {
                    // итоги месяца в Telegram уходят подробной сводкой — здесь их не дублируем
                    val tg = if (digest != null) lines.filter { it != monthLine } else lines
                    if (tg.isNotEmpty()) com.avtojournal.data.MastersApi().forwardReminder("${v.name}: " + tg.joinToString("; "), s.tgDeviceId, s.tgSecret)
                }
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
