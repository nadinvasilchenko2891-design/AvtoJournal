package com.avtojournal.sync

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Общие HTTP-помощники для простых провайдеров «положить файл / взять файл». */
internal object Http {
    suspend fun put(url: String, file: File, headers: Map<String, String>) = withContext(Dispatchers.IO) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            doOutput = true
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("Content-Type", "application/zip")
            setFixedLengthStreamingMode(file.length())
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        try {
            conn.outputStream.use { out -> file.inputStream().use { it.copyTo(out) } }
            val code = conn.responseCode
            if (code !in 200..299) throw CloudException(errorText(code))
        } catch (e: CloudException) {
            throw e
        } catch (e: Exception) {
            throw CloudException("Нет связи с сервером: ${e.message}", e)
        } finally {
            conn.disconnect()
        }
    }

    suspend fun get(url: String, target: File, headers: Map<String, String>): Boolean = withContext(Dispatchers.IO) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20_000
            readTimeout = 60_000
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        try {
            val code = conn.responseCode
            if (code == 404) return@withContext false
            if (code !in 200..299) throw CloudException(errorText(code))
            conn.inputStream.use { input -> target.outputStream().use { input.copyTo(it) } }
            true
        } catch (e: CloudException) {
            throw e
        } catch (e: Exception) {
            throw CloudException("Нет связи с сервером: ${e.message}", e)
        } finally {
            conn.disconnect()
        }
    }

    fun basicAuth(user: String, pass: String): String =
        "Basic " + Base64.encodeToString("$user:$pass".toByteArray(), Base64.NO_WRAP)

    private fun errorText(code: Int) = when (code) {
        401, 403 -> "Неверный логин/пароль или нет доступа (код $code)"
        404 -> "Адрес не найден (код 404)"
        409 -> "Папка не найдена — создайте её в облаке или оставьте поле «Папка» пустым"
        in 500..599 -> "Ошибка сервера (код $code)"
        else -> "Ошибка HTTP $code"
    }
}

private fun String.trimSlash() = trim().trimEnd('/')

/**
 * WebDAV — работает с Nextcloud, ownCloud, Яндекс.Диском (https://webdav.yandex.ru,
 * пароль приложения), Synology/QNAP NAS, Box и т.д.
 */
class WebDavProvider : CloudProvider {
    override val id = "webdav"
    override val title = "WebDAV (Яндекс.Диск, Nextcloud, NAS)"
    override val description = "Файл копии хранится в выбранной папке вашего облака."
    override val implemented = true
    override val configFields = listOf(
        ConfigField("url", "Адрес сервера", "https://webdav.yandex.ru", default = "https://webdav.yandex.ru"),
        ConfigField("folder", "Папка (должна существовать, пусто = корень)", "AvtoJournal"),
        ConfigField("user", "Логин"),
        ConfigField("password", "Пароль (пароль приложения)", secret = true),
    )

    private fun folderUrl(c: Map<String, String>): String {
        val base = c["url"].orEmpty().trimSlash()
        if (base.isBlank()) throw CloudException("Укажите адрес сервера")
        val folder = c["folder"].orEmpty().trim('/', ' ')
        return if (folder.isBlank()) base else "$base/$folder"
    }

    private fun headers(c: Map<String, String>) =
        mapOf("Authorization" to Http.basicAuth(c["user"].orEmpty(), c["password"].orEmpty()))

    override suspend fun upload(archive: File, config: Map<String, String>) {
        Http.put("${folderUrl(config)}/$FILE_NAME", archive, headers(config))
    }

    override suspend fun download(target: File, config: Map<String, String>): Boolean =
        Http.get("${folderUrl(config)}/$FILE_NAME", target, headers(config))

    companion object {
        const val FILE_NAME = "avtojournal_backup.zip"
    }
}

/**
 * Свой сервер. Простейший REST-контракт (легко сделать на любом языке):
 *   PUT  {url}/backup   — тело: zip-архив; заголовок Authorization: Bearer {token}
 *   GET  {url}/backup   — вернуть последний архив, 404 если его нет
 */
class CustomServerProvider : CloudProvider {
    override val id = "custom_server"
    override val title = "Свой сервер (REST API)"
    override val description = "PUT/GET {адрес}/backup с токеном Bearer."
    override val implemented = true
    override val configFields = listOf(
        ConfigField("url", "Адрес API", "https://example.com/api"),
        ConfigField("token", "Токен доступа", secret = true),
    )

    private fun url(c: Map<String, String>): String {
        val base = c["url"].orEmpty().trimSlash()
        if (base.isBlank()) throw CloudException("Укажите адрес API")
        return "$base/backup"
    }

    private fun headers(c: Map<String, String>) =
        c["token"].orEmpty().takeIf { it.isNotBlank() }?.let { mapOf("Authorization" to "Bearer $it") } ?: emptyMap()

    override suspend fun upload(archive: File, config: Map<String, String>) =
        Http.put(url(config), archive, headers(config))

    override suspend fun download(target: File, config: Map<String, String>): Boolean =
        Http.get(url(config), target, headers(config))
}

/**
 * Заготовка под Google Drive.
 * Для реализации понадобится: проект в Google Cloud Console, OAuth-клиент Android,
 * библиотека Credential Manager / Google Identity и Drive REST API (папка appDataFolder).
 */
class GoogleDriveProvider : CloudProvider {
    override val id = "google_drive"
    override val title = "Google Drive"
    override val description = "В разработке — заготовка для подключения."
    override val implemented = false
    override val configFields = emptyList<ConfigField>()

    override suspend fun upload(archive: File, config: Map<String, String>) {
        throw CloudException("Google Drive пока не подключён")
    }

    override suspend fun download(target: File, config: Map<String, String>): Boolean {
        throw CloudException("Google Drive пока не подключён")
    }
}
