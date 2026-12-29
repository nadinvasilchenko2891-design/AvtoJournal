package com.avtojournal.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Черновик незаконченной записи (V41): приложение закрыли на середине. Лежит отдельным файлом, а не в базе —
 * поэтому в Журнал, суммы и копию не попадает, пока человек не нажмёт «Сохранить».
 */
@Serializable
data class Draft(
    /** id будущей (или правимой) записи. */
    val id: String,
    val vehicleId: String,
    /** Правили готовую запись; null — новая. */
    val recordId: String? = null,
    val savedAt: Long = now(),
    // ---- для карточки на Главной ----
    val type: String = "",
    val title: String = "",
    val amount: Double = 0.0,
    val currency: String = "",
    val photos: Int = 0,
    /** Снятое для черновика: этих файлов ещё нет ни в одной записи. Уборка мусора их не трогает. */
    val newPhotos: List<String> = emptyList(),
    val newFiles: List<String> = emptyList(),
    /** Всё, что вписано в форму. */
    val state: String = "",
)

class DraftStore(private val dir: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val list = MutableStateFlow(read())
    /** Новые сверху. */
    val all: StateFlow<List<Draft>> = list

    private fun read(): List<Draft> = dir.listFiles { f -> f.extension == "json" }.orEmpty()
        .mapNotNull { f -> runCatching { json.decodeFromString(Draft.serializer(), f.readText()) }.getOrNull() }
        .sortedByDescending { it.savedAt }

    private fun file(id: String) = File(dir, "${File(id).name}.json")

    fun get(id: String): Draft? = list.value.firstOrNull { it.id == id }

    @Synchronized
    fun save(d: Draft) {
        val old = get(d.id)
        if (old != null && old.copy(savedAt = d.savedAt) == d) return
        dir.mkdirs()
        // сначала рядом, потом подменяем: телефон может выключиться посреди записи
        val tmp = File(dir, "${file(d.id).name}.tmp")
        tmp.writeText(json.encodeToString(Draft.serializer(), d))
        if (!tmp.renameTo(file(d.id))) { file(d.id).delete(); tmp.renameTo(file(d.id)) }
        list.value = (listOf(d) + list.value.filter { it.id != d.id }).sortedByDescending { it.savedAt }
    }

    @Synchronized
    fun remove(id: String) {
        if (get(id) == null) return
        file(id).delete()
        list.value = list.value.filter { it.id != id }
    }

    fun clear() = list.value.forEach { remove(it.id) }
}
