package com.avtojournal.sync

import java.io.File

/**
 * Основа для облачной синхронизации.
 *
 * Любое облако (Google Drive, Яндекс.Диск, Dropbox, свой сервер...) подключается так:
 *  1. Создать класс, реализующий CloudProvider.
 *  2. Добавить его в список [CloudProviders.all].
 * Всё. Он появится в Настройках, и переключиться на него можно одним нажатием.
 *
 * Провайдеру не нужно знать ничего о базе данных: он хранит и отдаёт
 * ОДИН файл — тот же zip-архив, что создаётся при выгрузке в файл.
 */
interface CloudProvider {
    /** Уникальный ключ (сохраняется в настройках). Не меняйте после выпуска. */
    val id: String
    val title: String
    val description: String

    /** false — провайдер-заготовка, кнопки будут неактивны. */
    val implemented: Boolean

    /** Поля, которые пользователь заполняет в Настройках (адрес, логин, токен...). */
    val configFields: List<ConfigField>

    /** Загрузить архив в облако (перезаписав предыдущий). */
    suspend fun upload(archive: File, config: Map<String, String>)

    /**
     * Скачать архив из облака в [target].
     * @return false — если в облаке ещё нет резервной копии.
     */
    suspend fun download(target: File, config: Map<String, String>): Boolean
}

data class ConfigField(
    val key: String,
    val label: String,
    val hint: String = "",
    val secret: Boolean = false,
    val default: String = "",
)

class CloudException(message: String, cause: Throwable? = null) : Exception(message, cause)

object CloudProviders {
    /** Порядок = порядок в Настройках. */
    val all: List<CloudProvider> = listOf(
        WebDavProvider(),
        CustomServerProvider(),
        GoogleDriveProvider(),
    )

    fun byId(id: String?): CloudProvider? = all.firstOrNull { it.id == id }
}
