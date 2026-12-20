package com.avtojournal

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Если приложение «просто закрылось», при следующем запуске покажем, что случилось,
 * чтобы это можно было переслать разработчику. Ничего никуда не отправляется само.
 */
object CrashLog {
    /** Какой экран был открыт — для отчёта (без данных пользователя). */
    @Volatile var screen: String = "запуск"

    private fun file(ctx: Context) = File(ctx.filesDir, "last_crash.txt")
    private fun seenFile(ctx: Context) = File(ctx.filesDir, "last_exit_seen.txt")

    /** Ловим ошибки Kotlin/Java: пишем в файл, затем отдаём системе как обычно. */
    fun install(ctx: Context) {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                file(ctx).writeText(header(ctx) + "Поток: ${t.name}\n\n" + e.stackTraceToString().take(12_000))
            }
            prev?.uncaughtException(t, e)
        }
    }

    private fun header(ctx: Context): String {
        val v = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull()
        val time = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.ROOT).format(Date())
        return "АвтоЖурнал $v · Android ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL}\nЭкран: $screen\n$time\n"
    }

    /** Текст отчёта о последнем падении (и сразу «забываем» его), либо null. */
    /** Отчёт не ушёл (нет интернета) — вернуть его, спросим при следующем запуске. */
    fun putBack(ctx: Context, text: String) { runCatching { file(ctx).writeText(text) } }

    fun takeReport(ctx: Context): String? {
        file(ctx).takeIf { it.exists() }?.let { f ->
            val s = runCatching { f.readText() }.getOrNull()
            f.delete()
            markExitSeen(ctx)
            if (!s.isNullOrBlank()) return s
        }
        // падения внутри карты (нативный код) Kotlin не ловит — спрашиваем у системы (Android 11+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val am = ctx.getSystemService(ActivityManager::class.java) ?: return null
            val info = runCatching { am.getHistoricalProcessExitReasons(ctx.packageName, 0, 1).firstOrNull() }.getOrNull() ?: return null
            val seen = runCatching { seenFile(ctx).readText().toLong() }.getOrDefault(0L)
            seenFile(ctx).writeText(info.timestamp.toString())
            if (info.timestamp <= seen) return null
            if (info.reason != ApplicationExitInfo.REASON_CRASH_NATIVE && info.reason != ApplicationExitInfo.REASON_ANR) return null
            val kind = if (info.reason == ApplicationExitInfo.REASON_ANR) "приложение зависло (ANR)" else "сбой во встроенном коде (карта / камера)"
            val trace = runCatching { info.traceInputStream?.bufferedReader()?.use { it.readText().take(8_000) } }.getOrNull().orEmpty()
            val time = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.ROOT).format(Date(info.timestamp))
            return header(ctx).lineSequence().first() + "\n$time\n$kind\n${info.description.orEmpty()}\n\n$trace"
        }
        return null
    }

    private fun markExitSeen(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) runCatching {
            val am = ctx.getSystemService(ActivityManager::class.java)
            val ts = am.getHistoricalProcessExitReasons(ctx.packageName, 0, 1).firstOrNull()?.timestamp ?: return
            seenFile(ctx).writeText(ts.toString())
        }
    }
}


/** Отчёт об ошибке — на сервер АвтоЖурнала (не в Google и не другим компаниям). Только текст ошибки. */
object CrashSender {
    fun send(text: String): Boolean = runCatching {
        val c = java.net.URL("https://api.avtojournal.shop/v1/crash").openConnection() as java.net.HttpURLConnection
        c.requestMethod = "POST"; c.connectTimeout = 10_000; c.readTimeout = 10_000; c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        val body = kotlinx.serialization.json.buildJsonObject {
            put("text", kotlinx.serialization.json.JsonPrimitive(text.take(12_000)))
            put("version", kotlinx.serialization.json.JsonPrimitive(BuildConfig.VERSION_NAME))
        }.toString()
        c.outputStream.use { it.write(body.toByteArray()) }
        val ok = c.responseCode in 200..299
        c.disconnect(); ok
    }.getOrDefault(false)
}
