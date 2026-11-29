package com.avtojournal.data

import android.content.Context
import com.avtojournal.sync.CloudProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Простые настройки на SharedPreferences.
 * Примечание: пароли облака хранятся во внутреннем хранилище приложения (недоступно другим приложениям).
 * Для большей защиты можно перейти на EncryptedSharedPreferences / Android Keystore.
 */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _currency = MutableStateFlow(prefs.getString(KEY_CURRENCY, "₴") ?: "₴")
    val currency: StateFlow<String> = _currency.asStateFlow()

    private val _distanceUnit = MutableStateFlow(prefs.getString(KEY_UNIT, "км") ?: "км")
    val distanceUnit: StateFlow<String> = _distanceUnit.asStateFlow()

    private val _cloudProviderId = MutableStateFlow(prefs.getString(KEY_CLOUD, null))
    /** null — облако отключено. */
    val cloudProviderId: StateFlow<String?> = _cloudProviderId.asStateFlow()

    private val _lastSync = MutableStateFlow(prefs.getLong(KEY_LAST_SYNC, 0L))
    val lastSync: StateFlow<Long> = _lastSync.asStateFlow()

    fun setCurrency(v: String) {
        prefs.edit().putString(KEY_CURRENCY, v).apply(); _currency.value = v
    }

    fun setDistanceUnit(v: String) {
        prefs.edit().putString(KEY_UNIT, v).apply(); _distanceUnit.value = v
    }

    fun setCloudProvider(id: String?) {
        prefs.edit().putString(KEY_CLOUD, id).apply(); _cloudProviderId.value = id
    }

    fun setLastSync(t: Long) {
        prefs.edit().putLong(KEY_LAST_SYNC, t).apply(); _lastSync.value = t
    }

    fun cloudConfig(p: CloudProvider): Map<String, String> =
        p.configFields.associate { f -> f.key to (prefs.getString("cloud.${p.id}.${f.key}", null) ?: f.default) }

    fun saveCloudConfig(p: CloudProvider, values: Map<String, String>) {
        val e = prefs.edit()
        values.forEach { (k, v) -> e.putString("cloud.${p.id}.$k", v.trim()) }
        e.apply()
    }

    private companion object {
        const val KEY_CURRENCY = "currency"
        const val KEY_UNIT = "distance_unit"
        const val KEY_CLOUD = "cloud_provider"
        const val KEY_LAST_SYNC = "last_sync"
    }
}
