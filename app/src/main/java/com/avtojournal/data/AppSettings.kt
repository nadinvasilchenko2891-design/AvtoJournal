package com.avtojournal.data

import android.content.Context
import com.avtojournal.sync.CloudProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest

/**
 * Простые настройки на SharedPreferences.
 * Пароли облака и пароль копий хранятся зашифрованными ключом телефона (SecretBox / Android Keystore).
 */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private fun str(key: String, def: String) = MutableStateFlow(prefs.getString(key, def) ?: def)
    private fun bool(key: String, def: Boolean) = MutableStateFlow(prefs.getBoolean(key, def))
    private fun int(key: String, def: Int) = MutableStateFlow(prefs.getInt(key, def))

    // ---------- Общие ----------
    private val _currency = str(KEY_CURRENCY, "₴")
    val currency: StateFlow<String> = _currency.asStateFlow()

    private val _distanceUnit = str(KEY_UNIT, "км")
    val distanceUnit: StateFlow<String> = _distanceUnit.asStateFlow()

    fun setCurrency(v: String) { prefs.edit().putString(KEY_CURRENCY, v).apply(); _currency.value = v }
    fun setDistanceUnit(v: String) { prefs.edit().putString(KEY_UNIT, v).apply(); _distanceUnit.value = v }

    // ---------- Облако ----------
    private val _cloudProviderId = MutableStateFlow(prefs.getString(KEY_CLOUD, null))
    /** null — облако отключено. */
    val cloudProviderId: StateFlow<String?> = _cloudProviderId.asStateFlow()

    private val _lastSync = MutableStateFlow(prefs.getLong(KEY_LAST_SYNC, 0L))
    val lastSync: StateFlow<Long> = _lastSync.asStateFlow()

    fun setCloudProvider(id: String?) { prefs.edit().putString(KEY_CLOUD, id).apply(); _cloudProviderId.value = id }
    fun setLastSync(t: Long) { prefs.edit().putLong(KEY_LAST_SYNC, t).apply(); _lastSync.value = t }

    /** Секретные поля облака (пароли, токены) хранятся зашифрованными ключом телефона ([SecretBox]). */
    fun cloudConfig(p: CloudProvider): Map<String, String> {
        val out = p.configFields.associate { f ->
            val raw = prefs.getString("cloud.${p.id}.${f.key}", null)
            f.key to ((if (f.secret) SecretBox.open(raw) else raw) ?: f.default)
        }
        // старые открытые пароли — перешифровать один раз
        val plainSecrets = p.configFields.filter { f ->
            f.secret && prefs.getString("cloud.${p.id}.${f.key}", null)?.let { it.isNotEmpty() && !it.startsWith(SecretBox.PREFIX) } == true
        }
        if (plainSecrets.isNotEmpty()) {
            val e = prefs.edit()
            plainSecrets.forEach { f -> e.putString("cloud.${p.id}.${f.key}", SecretBox.seal(out[f.key].orEmpty())) }
            e.apply()
        }
        return out
    }

    fun saveCloudConfig(p: CloudProvider, values: Map<String, String>) {
        val secret = p.configFields.filter { it.secret }.map { it.key }.toSet()
        val e = prefs.edit()
        values.forEach { (k, v) -> e.putString("cloud.${p.id}.$k", if (k in secret) SecretBox.seal(v.trim()) else v.trim()) }
        e.apply()
    }

    // ---------- Пароль на копии ----------
    private val _backupPasswordOn = MutableStateFlow(prefs.getString("backup.password", null) != null)
    /** Копии шифруются паролем. */
    val backupPasswordOn: StateFlow<Boolean> = _backupPasswordOn.asStateFlow()
    fun backupPassword(): String? = SecretBox.open(prefs.getString("backup.password", null))?.takeIf { it.isNotEmpty() }
    fun setBackupPassword(v: String?) {
        val e = prefs.edit()
        if (v.isNullOrEmpty()) e.remove("backup.password") else e.putString("backup.password", SecretBox.seal(v))
        e.apply()
        _backupPasswordOn.value = !v.isNullOrEmpty()
    }

    // ---------- Копия в Telegram ----------
    /** Ключ этого телефона для сервера (создаётся один раз, никому не показывается). */
    /** Первый запуск пройден или пропущен — больше не показываем. */
    val onboardingDone: Boolean get() = prefs.getBoolean("onboarding.done", false)
    fun setOnboardingDone(v: Boolean = true) { prefs.edit().putBoolean("onboarding.done", v).apply() }


    /** Пройденные темы обучения (V28): «fuel», «plan»… — галочки в списке «Что умеет АвтоЖурнал». */
    val guideDone: Set<String> get() = prefs.getStringSet("guide.done", emptySet())!!.toSet()
    fun setGuideDone(id: String) { prefs.edit().putStringSet("guide.done", guideDone + id).apply() }
    fun clearGuideDone() { prefs.edit().remove("guide.done").commit() }

    /** С 4.34.0 машины-примера нет: её и её отметки один раз убираем у тех, кто её открывал. */
    val oldDemoRemoved: Boolean get() = prefs.getBoolean("demo.removed", false)
    fun setOldDemoRemoved() {
        prefs.edit().putBoolean("demo.removed", true).remove("tour.pending").remove("demo.asked")
            .putStringSet("guide.done", guideDone - "intro").apply()
    }

    /** Подсказки разделов на своей машине (V28-9): какие разделы человек уже видел (имена CarSection). */
    private val _hintsSeen = MutableStateFlow(prefs.getStringSet("hints.seen", emptySet())!!.toSet())
    val hintsSeen: StateFlow<Set<String>> = _hintsSeen.asStateFlow()
    fun setHintSeen(section: String) = saveHints(_hintsSeen.value + section)
    fun setHintsSeen(sections: Collection<String>) = saveHints(_hintsSeen.value + sections)
    fun resetHints() = saveHints(emptySet())
    private fun saveHints(v: Set<String>) { _hintsSeen.value = v; prefs.edit().putStringSet("hints.seen", v).commit() }


    /** «Скачать карту?» уже спросили (V36): второй раз сами не предлагаем, кнопка на карте остаётся. */
    private val _mapOfferClosed = MutableStateFlow(prefs.getBoolean("map.offer.closed", false))
    val mapOfferClosed: StateFlow<Boolean> = _mapOfferClosed.asStateFlow()
    fun setMapOfferClosed(v: Boolean = true) { prefs.edit().putBoolean("map.offer.closed", v).apply(); _mapOfferClosed.value = v }

    /** Карточка «Первые шаги» на Главной скрыта. */
    private val _firstStepsHidden = MutableStateFlow(prefs.getBoolean("firststeps.hidden", false))
    val firstStepsHidden: StateFlow<Boolean> = _firstStepsHidden.asStateFlow()
    fun setFirstStepsHidden(v: Boolean = true) { prefs.edit().putBoolean("firststeps.hidden", v).apply(); _firstStepsHidden.value = v }

    /** Отчёты об ошибках: ask — спрашивать, auto — отправлять сами, never — не отправлять. */
    private val _crashMode = str("crash.mode", "ask")
    val crashMode: StateFlow<String> = _crashMode.asStateFlow()
    fun setCrashMode(v: String) { prefs.edit().putString("crash.mode", v).apply(); _crashMode.value = v }

    val tgDeviceId: String get() = prefs.getString("tg.device", null) ?: randomKey(24).also { prefs.edit().putString("tg.device", it).apply() }
    val tgSecret: String get() = prefs.getString("tg.secret", null) ?: randomKey(32).also { prefs.edit().putString("tg.secret", it).apply() }

    private val _tgName = MutableStateFlow(prefs.getString("tg.name", null))
    /** null — не подключено; иначе имя в Telegram (@ivan). */
    val tgName: StateFlow<String?> = _tgName.asStateFlow()
    fun setTgName(v: String?) { prefs.edit().putString("tg.name", v).apply(); _tgName.value = v }

    private val _tgEveryDays = int("tg.every", 7)
    /** 0 — только вручную; 1 — каждый день; 7 — раз в неделю; 30 — раз в месяц. */
    val tgEveryDays: StateFlow<Int> = _tgEveryDays.asStateFlow()
    fun setTgEveryDays(v: Int) { prefs.edit().putInt("tg.every", v).apply(); _tgEveryDays.value = v }

    private val _tgWithPhotos = bool("tg.photos", true)
    val tgWithPhotos: StateFlow<Boolean> = _tgWithPhotos.asStateFlow()
    fun setTgWithPhotos(v: Boolean) { prefs.edit().putBoolean("tg.photos", v).apply(); _tgWithPhotos.value = v }

    private val _tgLastSent = MutableStateFlow(prefs.getLong("tg.last", 0L))
    val tgLastSent: StateFlow<Long> = _tgLastSent.asStateFlow()
    fun setTgLastSent(v: Long) { prefs.edit().putLong("tg.last", v).apply(); _tgLastSent.value = v }

    // ---------- запросы запчастей в магазины ----------
    private val _partsEnabled = bool("parts.enabled", false)
    /** Включено ли на сервере (запоминаем последний ответ, чтобы кнопка не мигала). */
    val partsEnabled: StateFlow<Boolean> = _partsEnabled.asStateFlow()
    private val _partsPilot = bool("parts.pilot", true)
    val partsPilot: StateFlow<Boolean> = _partsPilot.asStateFlow()
    var partsCity: String
        get() = prefs.getString("parts.city", "Измаил") ?: "Измаил"
        set(v) { prefs.edit().putString("parts.city", v).apply() }
    var partsShops: Int
        get() = prefs.getInt("parts.shops", 0)
        set(v) { prefs.edit().putInt("parts.shops", v).apply() }
    fun setPartsFeature(f: com.avtojournal.data.PartsFeature) {
        prefs.edit().putBoolean("parts.enabled", f.enabled).putBoolean("parts.pilot", f.pilot).apply()
        _partsEnabled.value = f.enabled; _partsPilot.value = f.pilot
        partsCity = f.city.ifBlank { partsCity }; partsShops = f.shops
    }
    // ---------- запись к мастеру ----------
    private val _mastersEnabled = bool("masters.enabled", false)
    val mastersEnabled: StateFlow<Boolean> = _mastersEnabled.asStateFlow()
    private val _mastersPilot = bool("masters.pilot", true)
    val mastersPilot: StateFlow<Boolean> = _mastersPilot.asStateFlow()
    fun setMastersFeature(f: com.avtojournal.data.MastersFeature) {
        prefs.edit().putBoolean("masters.enabled", f.enabled).putBoolean("masters.pilot", f.pilot).apply()
        _mastersEnabled.value = f.enabled; _mastersPilot.value = f.pilot
    }

    /** Имя и телефон для «Беру — отложите» (магазин видит только выбранный). */
    var partsName: String
        get() = prefs.getString("parts.name", "") ?: ""
        set(v) { prefs.edit().putString("parts.name", v).apply() }
    var partsPhone: String
        get() = prefs.getString("parts.phone", "") ?: ""
        set(v) { prefs.edit().putString("parts.phone", v).apply() }

    // ---------- мои правки мест на проверке ----------
    private val editsJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    private val _mapEdits = MutableStateFlow(
        runCatching { editsJson.decodeFromString(kotlinx.serialization.builtins.ListSerializer(PlaceEdit.serializer()), prefs.getString("map.edits", "[]")!!) }
            .getOrDefault(emptyList())
    )
    val mapEdits: StateFlow<List<PlaceEdit>> = _mapEdits.asStateFlow()
    fun setMapEdits(v: List<PlaceEdit>) {
        val keep = v.takeLast(100)
        prefs.edit().putString("map.edits", editsJson.encodeToString(kotlinx.serialization.builtins.ListSerializer(PlaceEdit.serializer()), keep)).apply()
        _mapEdits.value = keep
    }

    private fun randomKey(n: Int): String {
        val abc = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        val r = java.security.SecureRandom()
        return (1..n).map { abc[r.nextInt(abc.length)] }.joinToString("")
    }

    // ---------- Нижняя панель карточки машины ----------
    private val _navSlots = MutableStateFlow(parseSlots(prefs.getString(KEY_NAV, null)))
    /** 4 раздела на нижней панели (имена CarSection). Остальные — в меню ☰. */
    val navSlots: StateFlow<List<String>> = _navSlots.asStateFlow()
    fun setNavSlots(v: List<String>) {
        prefs.edit().putString(KEY_NAV, v.joinToString(",")).apply(); _navSlots.value = v
    }
    fun resetNavSlots() = setNavSlots(DEFAULT_NAV)

    private fun parseSlots(s: String?): List<String> {
        var list = s?.split(',')?.filter { it.isNotBlank() }.orEmpty()
        if (list.size != 4 || list == OLD_DEFAULT_NAV || list == V3_DEFAULT_NAV) return DEFAULT_NAV
        // «Напоминания» в версии 3 вошли в «Регламент»
        if ("REMINDERS" in list) {
            val replacement = listOf("MENU", "STATS", "PARTS", "TIRES", "PASSPORT").first { it !in list }
            list = list.map { if (it == "REMINDERS") replacement else it }
        }
        return list
    }

    // ---------- Валюты ----------
    private val _foreign = MutableStateFlow(
        prefs.getString(KEY_FOREIGN, null)?.let { Currencies.parse(it) } ?: Currencies.defaults
    )
    /** Иностранные валюты для записей (основная — [currency]). */
    val foreignCurrencies: StateFlow<List<Currency>> = _foreign.asStateFlow()
    fun setForeignCurrencies(v: List<Currency>) {
        prefs.edit().putString(KEY_FOREIGN, Currencies.format(v)).apply(); _foreign.value = v
    }

    /** Последний использованный курс валюты (сколько основной валюты за 1 единицу). */
    fun lastRate(code: String): Double? = prefs.getFloat("rate.$code", 0f).takeIf { it > 0f }?.toDouble()
        ?: prefs.getString("rate_s.$code", null)?.toDoubleOrNull()
    fun setLastRate(code: String, rate: Double) { prefs.edit().putString("rate_s.$code", rate.toString()).apply() }

    // ---------- Способы оплаты ----------
    private val _pay = MutableStateFlow(prefs.getString("pay_methods", null)?.let { PayMethods.parse(it) } ?: PayMethods.defaults)
    val payMethods: StateFlow<List<String>> = _pay.asStateFlow()
    fun setPayMethods(v: List<String>) { prefs.edit().putString("pay_methods", PayMethods.format(v)).apply(); _pay.value = v }

    // ---------- Магазины для поиска запчастей ----------
    private val _stores = MutableStateFlow(prefs.getString("part_stores", null)?.let { PartSearch.parse(it) } ?: PartSearch.defaults)
    val partStores: StateFlow<List<PartStore>> = _stores.asStateFlow()
    fun setPartStores(v: List<PartStore>) { prefs.edit().putString("part_stores", PartSearch.format(v)).apply(); _stores.value = v }

    /** Подготовка к границе: дата возвращения и отмеченные пункты (по машине). */
    fun borderState(vehicleId: String): String? = prefs.getString("border.$vehicleId", null)
    fun setBorderState(vehicleId: String, v: String?) { prefs.edit().putString("border.$vehicleId", v).apply() }

    /** Отметки мастеров «Готово», уже перенесённые в журнал (booking:ID). */
    val importedBookings: Set<String> get() = prefs.getStringSet("masters.imported", emptySet()) ?: emptySet()
    fun markImported(key: String) { prefs.edit().putStringSet("masters.imported", importedBookings + key).apply() }

    /** Последняя открытая машина — для виджета и ярлыков. */
    var lastVehicleId: String?
        get() = prefs.getString("last_vehicle", null)
        set(v) { prefs.edit().putString("last_vehicle", v).apply() }

    fun symbolOf(code: String): String = _foreign.value.firstOrNull { it.code == code }?.symbol ?: code

    // ---------- Уведомления ----------
    private val _notifications = bool(KEY_NOTIF, true)
    val notificationsEnabled: StateFlow<Boolean> = _notifications.asStateFlow()
    fun setNotificationsEnabled(v: Boolean) { prefs.edit().putBoolean(KEY_NOTIF, v).apply(); _notifications.value = v }

    /** Час, в который приходят ежедневные уведомления. */
    private val _notifHour = int(KEY_NOTIF_HOUR, 9)
    val notificationHour: StateFlow<Int> = _notifHour.asStateFlow()
    fun setNotificationHour(v: Int) { prefs.edit().putInt(KEY_NOTIF_HOUR, v).apply(); _notifHour.value = v }

    /** Когда последний раз уведомляли по ключу (чтобы не спамить). */
    fun lastNotified(key: String): Long = prefs.getLong("notified.$key", 0L)
    fun setNotified(key: String, t: Long = now()) { prefs.edit().putLong("notified.$key", t).apply() }

    // ---------- Автобэкап ----------
    private val _autoBackupUri = MutableStateFlow(prefs.getString(KEY_AB_URI, null))
    /** Папка (SAF tree URI), куда складываются автокопии. null — автобэкап выключен. */
    val autoBackupUri: StateFlow<String?> = _autoBackupUri.asStateFlow()
    fun setAutoBackupUri(v: String?) { prefs.edit().putString(KEY_AB_URI, v).apply(); _autoBackupUri.value = v }

    private val _autoBackupDays = int(KEY_AB_DAYS, 7)
    val autoBackupDays: StateFlow<Int> = _autoBackupDays.asStateFlow()
    fun setAutoBackupDays(v: Int) { prefs.edit().putInt(KEY_AB_DAYS, v).apply(); _autoBackupDays.value = v }

    private val _autoBackupKeep = int(KEY_AB_KEEP, 5)
    val autoBackupKeep: StateFlow<Int> = _autoBackupKeep.asStateFlow()
    fun setAutoBackupKeep(v: Int) { prefs.edit().putInt(KEY_AB_KEEP, v).apply(); _autoBackupKeep.value = v }

    private val _lastAutoBackup = MutableStateFlow(prefs.getLong(KEY_AB_LAST, 0L))
    val lastAutoBackup: StateFlow<Long> = _lastAutoBackup.asStateFlow()
    fun setLastAutoBackup(t: Long) { prefs.edit().putLong(KEY_AB_LAST, t).apply(); _lastAutoBackup.value = t }

    // ---------- Блокировка ----------
    private val _pinEnabled = MutableStateFlow(prefs.getString(KEY_PIN_HASH, null) != null)
    val pinEnabled: StateFlow<Boolean> = _pinEnabled.asStateFlow()

    private val _biometric = bool(KEY_BIO, false)
    val biometricEnabled: StateFlow<Boolean> = _biometric.asStateFlow()
    fun setBiometricEnabled(v: Boolean) { prefs.edit().putBoolean(KEY_BIO, v).apply(); _biometric.value = v }

    fun setPin(pin: String?) {
        if (pin == null) {
            prefs.edit().remove(KEY_PIN_HASH).remove(KEY_PIN_SALT).remove(KEY_PIN_LEN).remove(KEY_PIN_FAILS).remove(KEY_PIN_LOCK)
                .putBoolean(KEY_BIO, false).apply()
            _pinEnabled.value = false
            _biometric.value = false
        } else {
            val salt = newId()
            prefs.edit().putString(KEY_PIN_SALT, salt).putString(KEY_PIN_HASH, hash(salt + pin))
                .putInt(KEY_PIN_LEN, pin.length).remove(KEY_PIN_FAILS).remove(KEY_PIN_LOCK).apply()
            _pinEnabled.value = true
        }
    }

    fun checkPin(pin: String): Boolean {
        val salt = prefs.getString(KEY_PIN_SALT, null) ?: return false
        return prefs.getString(KEY_PIN_HASH, null) == hash(salt + pin)
    }

    /** Длина PIN (сохраняется с 4.24.0; у старых PIN узнаём при первом верном вводе). */
    fun pinLength(): Int? = prefs.getInt(KEY_PIN_LEN, 0).takeIf { it > 0 }

    /** До какого времени ввод PIN заблокирован после неверных попыток (0 — не заблокирован). */
    fun pinLockedUntil(nowMs: Long = System.currentTimeMillis()): Long =
        prefs.getLong(KEY_PIN_LOCK, 0L).takeIf { it > nowMs } ?: 0L

    /** Попытка входа на экране блокировки: с подсчётом ошибок и паузой (см. [PinPolicy]). */
    fun tryPin(pin: String, nowMs: Long = System.currentTimeMillis()): PinResult {
        pinLockedUntil(nowMs).takeIf { it > 0 }?.let { return PinResult.Locked(it) }
        if (checkPin(pin)) {
            prefs.edit().putInt(KEY_PIN_LEN, pin.length).remove(KEY_PIN_FAILS).remove(KEY_PIN_LOCK).apply()
            return PinResult.Ok
        }
        val fails = prefs.getInt(KEY_PIN_FAILS, 0) + 1
        val lock = PinPolicy.lockMs(fails)
        val e = prefs.edit().putInt(KEY_PIN_FAILS, fails)
        if (lock > 0) e.putLong(KEY_PIN_LOCK, nowMs + lock)
        e.apply()
        return if (lock > 0) PinResult.Locked(nowMs + lock) else PinResult.Wrong(PinPolicy.triesLeft(fails))
    }

    private fun hash(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        val DEFAULT_NAV = listOf("HOME", "JOURNAL", "MAINTENANCE", "MENU")
        private val V3_DEFAULT_NAV = listOf("JOURNAL", "MAINTENANCE", "DOCUMENTS", "MENU")
        private val OLD_DEFAULT_NAV = listOf("JOURNAL", "MAINTENANCE", "DOCUMENTS", "STATS")
        private const val KEY_FOREIGN = "foreign_currencies"
        private const val KEY_NAV = "nav_slots"
        private const val KEY_CURRENCY = "currency"
        private const val KEY_UNIT = "distance_unit"
        private const val KEY_CLOUD = "cloud_provider"
        private const val KEY_LAST_SYNC = "last_sync"
        private const val KEY_NOTIF = "notifications"
        private const val KEY_NOTIF_HOUR = "notifications_hour"
        private const val KEY_AB_URI = "auto_backup_uri"
        private const val KEY_AB_DAYS = "auto_backup_days"
        private const val KEY_AB_KEEP = "auto_backup_keep"
        private const val KEY_AB_LAST = "auto_backup_last"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_PIN_LEN = "pin_len"
        private const val KEY_PIN_FAILS = "pin_fails"
        private const val KEY_PIN_LOCK = "pin_lock_until"
        private const val KEY_BIO = "biometric"
    }
}
