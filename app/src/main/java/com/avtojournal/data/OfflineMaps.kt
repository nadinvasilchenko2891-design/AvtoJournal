package com.avtojournal.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.GZIPInputStream
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.cos
import kotlin.math.tan

/** Кусочек карты: масштаб z, столбец x, строка y. */
data class Tile(val z: Int, val x: Int, val y: Int)

/** Какие кусочки нужны для города. Без Android — проверяется обычным тестом. */
object MapTiles {
    const val MAX_ZOOM = 14
    private fun x(lon: Double, z: Int) = ((lon + 180) / 360 * (1 shl z)).toInt().coerceIn(0, (1 shl z) - 1)
    private fun y(lat: Double, z: Int) = ((1 - asinh(tan(lat * PI / 180)) / PI) / 2 * (1 shl z)).toInt().coerceIn(0, (1 shl z) - 1)

    /** Квадрат «центр ± радиус»: сначала мелкие масштабы, затем самый подробный — от центра к краям. */
    fun plan(lat: Double, lon: Double, radiusKm: Double): List<Tile> {
        val dLat = radiusKm / 111.32
        val dLon = radiusKm / (111.32 * cos(lat * PI / 180))
        val out = ArrayList<Tile>()
        for (z in 0..MAX_ZOOM) {
            val cx = x(lon, z); val cy = y(lat, z)
            val level = ArrayList<Tile>()
            for (tx in x(lon - dLon, z)..x(lon + dLon, z)) for (ty in y(lat + dLat, z)..y(lat - dLat, z)) level += Tile(z, tx, ty)
            out += level.sortedBy { maxOf(kotlin.math.abs(it.x - cx), kotlin.math.abs(it.y - cy)) }
        }
        return out
    }
}

/** Город, карта которого лежит в телефоне. [done] = false — скачалось не всё. */
data class SavedCity(
    val id: String, val name: String, val lat: Double, val lon: Double, val radiusKm: Double,
    val savedAt: Long, val bytes: Long, val done: Boolean,
) {
    fun covers(la: Double, lo: Double) = done && MapLogic.distanceM(lat, lon, la, lo) <= radiusKm * 1000
    /** Улицы меняются редко: старше трёх месяцев — предлагаем обновить. */
    fun isOld(nowMs: Long = now()) = done && nowMs - savedAt > 90 * DAY_MS
}

/** Хранилище кусочков: один файл в телефоне, в копии не попадает (карту всегда можно скачать заново). */
class MapStore(context: Context, file: File) : SQLiteOpenHelper(context, file.apply { parentFile?.mkdirs() }.path, null, 1) {
    init { setWriteAheadLoggingEnabled(true) }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE tiles (z INTEGER, x INTEGER, y INTEGER, ver TEXT NOT NULL, data BLOB NOT NULL, PRIMARY KEY (z, x, y)) WITHOUT ROWID")
        db.execSQL("CREATE TABLE assets (path TEXT PRIMARY KEY, data BLOB NOT NULL)")
        db.execSQL("CREATE TABLE cities (id TEXT PRIMARY KEY, name TEXT, lat REAL, lon REAL, radius REAL, savedAt INTEGER, bytes INTEGER, done INTEGER)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun tile(t: Tile): ByteArray? = blob("SELECT data FROM tiles WHERE z=? AND x=? AND y=?", "${t.z}", "${t.x}", "${t.y}")
    fun asset(path: String): ByteArray? = blob("SELECT data FROM assets WHERE path=?", path)
    private fun blob(sql: String, vararg a: String): ByteArray? = readableDatabase.rawQuery(sql, a).use { if (it.moveToFirst()) it.getBlob(0) else null }

    /** Размер, если этот кусочек уже есть и той же версии карты. */
    fun sizeIfSame(t: Tile, ver: String): Int? =
        readableDatabase.rawQuery("SELECT length(data) FROM tiles WHERE z=? AND x=? AND y=? AND ver=?", arrayOf("${t.z}", "${t.x}", "${t.y}", ver)).use { if (it.moveToFirst()) it.getInt(0) else null }

    fun putTile(t: Tile, ver: String, data: ByteArray) {
        writableDatabase.insertWithOnConflict("tiles", null, ContentValues().apply { put("z", t.z); put("x", t.x); put("y", t.y); put("ver", ver); put("data", data) }, SQLiteDatabase.CONFLICT_REPLACE)
    }
    fun putAsset(path: String, data: ByteArray) {
        writableDatabase.insertWithOnConflict("assets", null, ContentValues().apply { put("path", path); put("data", data) }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun cities(): List<SavedCity> = readableDatabase.rawQuery("SELECT id,name,lat,lon,radius,savedAt,bytes,done FROM cities ORDER BY savedAt", null).use { c ->
        buildList { while (c.moveToNext()) add(SavedCity(c.getString(0), c.getString(1), c.getDouble(2), c.getDouble(3), c.getDouble(4), c.getLong(5), c.getLong(6), c.getInt(7) == 1)) }
    }
    fun putCity(s: SavedCity) {
        writableDatabase.insertWithOnConflict("cities", null, ContentValues().apply {
            put("id", s.id); put("name", s.name); put("lat", s.lat); put("lon", s.lon); put("radius", s.radiusKm); put("savedAt", s.savedAt); put("bytes", s.bytes); put("done", if (s.done) 1 else 0)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Удалить город; кусочки, которые нужны соседнему скачанному городу, остаются. */
    fun deleteCity(id: String) {
        val db = writableDatabase
        db.delete("cities", "id=?", arrayOf(id))
        val keep = HashSet<Tile>()
        cities().forEach { keep += MapTiles.plan(it.lat, it.lon, it.radiusKm) }
        val gone = db.rawQuery("SELECT z,x,y FROM tiles", null).use { c -> buildList { while (c.moveToNext()) Tile(c.getInt(0), c.getInt(1), c.getInt(2)).let { if (it !in keep) add(it) } } }
        db.beginTransaction()
        try {
            gone.forEach { db.delete("tiles", "z=? AND x=? AND y=?", arrayOf("${it.z}", "${it.x}", "${it.y}")) }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        runCatching { db.execSQL("VACUUM") }
    }
}

/**
 * Карты городов в телефоне (V36). Скачивает сам человек, один город за раз.
 * Условия OpenFreeMap (tos, 19.12.2026): до 3000 кусочков и 50 МБ за загрузку, не больше 4 запросов сразу, своё имя в User-Agent.
 *
 * Адреса кусочков на сайте меняются каждую неделю (в них дата), поэтому встроенная загрузка MapLibre после обновления
 * искала бы карту по новым адресам и без интернета не нашла. Здесь кусочек находится по номеру (z/x/y) — см. [interceptor].
 */
class OfflineMaps(context: Context, private val scope: CoroutineScope) {
    private val app = context.applicationContext
    val dir = File(app.noBackupFilesDir, "map")
    val store by lazy { MapStore(app, File(dir, "tiles.db")) }
    private val styles = MapStyles(dir)

    private val _cities = MutableStateFlow<List<SavedCity>?>(null)
    /** null — ещё читаем. */
    val cities: StateFlow<List<SavedCity>?> = _cities.asStateFlow()

    data class Progress(val id: String, val name: String, val percent: Int)
    private val _progress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = _progress.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    private var job: Job? = null

    init { scope.launch(Dispatchers.IO) { reload() } }

    internal fun reload() { _cities.value = runCatching { store.cities() }.getOrElse { Log.w(TAG, "карты: $it"); emptyList() } }

    fun download(c: MapCity) {
        if (_progress.value != null) return
        // тот же город второй раз — обновляем, а не заводим новый
        val old = _cities.value.orEmpty().firstOrNull { MapLogic.distanceM(it.lat, it.lon, c.lat, c.lon) < 3000 }
        start(old?.copy(radiusKm = radiusKm) ?: SavedCity(newId(), c.name, c.lat, c.lon, radiusKm, now(), 0, false))
    }

    /** Докачать или обновить. */
    fun refresh(s: SavedCity) { if (_progress.value == null) start(s.copy(radiusKm = radiusKm)) }

    fun cancel() { job?.cancel() }

    /** Описание карты обновилось — значки к нему могли переехать по новому адресу: сохраняем и их. */
    fun keepAssets() {
        if (_cities.value.orEmpty().isEmpty()) return
        scope.launch(Dispatchers.IO) { for (dark in listOf(false, true)) runCatching { styles.saved(dark)?.let { saveAssets(it) } } }
    }

    fun delete(id: String) {
        if (_progress.value?.id == id) job?.cancel()
        val running = job
        scope.launch(Dispatchers.IO) { running?.join(); runCatching { store.deleteCity(id) }; reload() }
    }

    private fun start(s: SavedCity) {
        _error.value = null
        _progress.value = Progress(s.id, s.name, 0)
        job = scope.launch(Dispatchers.IO) {
            try {
                if (dir.apply { mkdirs() }.usableSpace < 120_000_000L) throw IOException("мало места")
                val wasDone = _cities.value.orEmpty().any { it.id == s.id && it.done }
                if (!wasDone) { store.putCity(s.copy(done = false)); reload() }
                run(s)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "загрузка города: $e")
                _error.value = if (e.message == "мало места") "Мало места в телефоне: освободите хотя бы 120 МБ" else "Связь пропала. Скачанное сохранено, можно докачать"
            } finally {
                _progress.value = null
                reload()
            }
        }
    }

    private suspend fun run(s: SavedCity) = coroutineScope {
        for (dark in listOf(false, true)) {
            val json = styles.download(dark) ?: styles.saved(dark) ?: throw IOException("нет описания карты")
            saveAssets(json)
        }
        val tj = get("$SITE/planet")
        store.putAsset("/planet", tj)
        val template = tileTemplate(String(unzip(tj)))
        val ver = template.substringAfter("/planet/").substringBefore('/')
        val plan = MapTiles.plan(s.lat, s.lon, s.radiusKm).take(MAX_TILES)
        val next = AtomicInteger(0)
        val ready = AtomicInteger(0)
        val bytes = AtomicLong(0)
        val full = AtomicInteger(Int.MAX_VALUE)   // на каком кусочке упёрлись в 50 МБ
        coroutineScope { repeat(4) {
            launch {
                while (true) {
                    ensureActive()
                    val i = next.getAndIncrement()
                    if (i >= plan.size) break
                    if (bytes.get() > MAX_BYTES) { full.updateAndGet { f -> minOf(f, i) }; break }
                    val t = plan[i]
                    val size = store.sizeIfSame(t, ver) ?: get(template.replace("{z}", "${t.z}").replace("{x}", "${t.x}").replace("{y}", "${t.y}")).let { store.putTile(t, ver, it); it.size }
                    bytes.addAndGet(size.toLong())
                    _progress.value = Progress(s.id, s.name, (ready.incrementAndGet() * 100L / plan.size).toInt().coerceAtMost(99))
                }
            }
        } }
        ensureActive()
        // упёрлись в предел — честно записываем меньший радиус: подробная карта идёт от центра
        val stop = minOf(full.get(), if (plan.size == MAX_TILES) MAX_TILES else Int.MAX_VALUE)
        val radius = if (stop == Int.MAX_VALUE) s.radiusKm else {
            val detailed = plan.take(stop).count { it.z == MapTiles.MAX_ZOOM }
            val tileKm = 40075.0 / (1 shl MapTiles.MAX_ZOOM) * cos(s.lat * PI / 180)
            (kotlin.math.sqrt(detailed.toDouble()) / 2 * tileKm).coerceIn(1.0, s.radiusKm)
        }
        store.putCity(s.copy(radiusKm = radius, savedAt = now(), bytes = bytes.get(), done = true))
        Log.w(TAG, "${s.name}: кусочков ${ready.get()}, ${bytes.get() / 1000} КБ, радиус $radius км")
    }

    /** Буквы и значки, нужные стилю: без них на карте нет названий улиц. */
    private suspend fun saveAssets(style: String) {
        val o = Json.parseToJsonElement(style) as JsonObject
        val glyphs = (o["glyphs"] as? JsonPrimitive)?.contentOrNull
        val sprite = (o["sprite"] as? JsonPrimitive)?.contentOrNull
        val urls = ArrayList<String>()
        if (glyphs != null) for (f in fonts(o) + "Noto Sans Bold") for (r in GLYPHS) urls += glyphs.replace("{fontstack}", f.replace(" ", "%20")).replace("{range}", r)
        if (sprite != null) for (e in listOf(".json", ".png", "@2x.json", "@2x.png")) urls += sprite + e
        for (u in urls) {
            val path = URL(u).path
            if (store.asset(path) == null) store.putAsset(path, get(u))
        }
    }

    /** Скачать с тремя попытками. */
    private suspend fun get(url: String): ByteArray {
        var last: Exception? = null
        for (k in 0..2) {
            if (k > 0) delay(1500L * k)
            try {
                val c = URL(url).openConnection() as HttpURLConnection
                c.connectTimeout = 10_000
                c.readTimeout = 20_000
                c.setRequestProperty("User-Agent", "AvtoJournal-Android (offline map)")
                c.setRequestProperty("Accept-Encoding", "gzip")
                val code = c.responseCode
                if (code == 200) return c.inputStream.use { it.readBytes() }
                c.errorStream?.close()
                last = IOException("ответ $code")
            } catch (e: IOException) { last = e }
        }
        throw last ?: IOException("не скачалось")
    }

    /** Сколько запросов карты обслужено из телефона (для робота). */
    val served = AtomicInteger(0)

    /** Стоит между картой и интернетом: скачанное отдаёт из телефона, остальное пропускает как раньше. */
    val interceptor = Interceptor { chain ->
        val req = chain.request()
        val path = req.url.encodedPath
        if (req.url.host != HOST) return@Interceptor chain.proceed(req)
        fun local(b: ByteArray?): Response? = b?.let {
            served.incrementAndGet()
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .header("Cache-Control", "max-age=86400").body(unzip(it).toResponseBody(null)).build()
        }
        fun saved(read: () -> ByteArray?) = runCatching(read).getOrNull()
        val tile = parseTile(path)
        when {
            tile != null -> local(saved { store.tile(tile) }) ?: chain.proceed(req)
            path.startsWith("/sprites/") -> local(saved { store.asset(path) }) ?: chain.proceed(req)
            // не загрузился один набор букв (скажем, арабский) — карта ждёт его и прячет ВСЕ подписи.
            // Без связи отвечаем «таких букв нет»: остальные названия видны. Ответ живёт секунду — со связью спросит снова
            path.startsWith("/fonts/") -> local(saved { store.asset(path) }) ?: try { chain.proceed(req) } catch (e: IOException) {
                Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(204).message("No Content")
                    .header("Cache-Control", "max-age=1").body(ByteArray(0).toResponseBody(null)).build()
            }
            // «где сейчас лежат кусочки»: свежий ответ, а без связи — сохранённый
            path == "/planet" -> try {
                val r = chain.withConnectTimeout(5, TimeUnit.SECONDS).withReadTimeout(5, TimeUnit.SECONDS).proceed(req)
                if (r.isSuccessful) r else local(saved { store.asset(path) })?.also { r.close() } ?: r
            } catch (e: IOException) {
                local(saved { store.asset(path) }) ?: throw e
            }
            else -> chain.proceed(req)
        }
    }

    companion object {
        private const val TAG = "MapStyles"
        const val HOST = "tiles.openfreemap.org"
        private const val SITE = "https://$HOST"
        const val MAX_TILES = 2900
        private const val MAX_BYTES = 47_000_000L
        /** Латиница, румынские ș и ț (рядом Румыния), кириллица, тире и кавычки, №. */
        private val GLYPHS = listOf("0-255", "256-511", "512-767", "768-1023", "1024-1279", "8192-8447", "8448-8703")
        /** Город и 30 км вокруг. Меняет только робот, чтобы не качать лишнее. */
        @Volatile var radiusKm = 30.0

        private val TILE = Regex("^/planet/[^/]+/(\\d+)/(\\d+)/(\\d+)\\.pbf$")
        fun parseTile(path: String): Tile? = TILE.find(path)?.destructured?.let { (z, x, y) -> Tile(z.toInt(), x.toInt(), y.toInt()) }

        fun tileTemplate(tileJson: String): String =
            (((Json.parseToJsonElement(tileJson) as JsonObject)["tiles"] as JsonArray).first() as JsonPrimitive).content

        fun unzip(b: ByteArray): ByteArray =
            if (b.size > 2 && b[0] == 0x1f.toByte() && b[1] == 0x8b.toByte()) GZIPInputStream(b.inputStream()).use { it.readBytes() } else b

        /** Названия шрифтов из описания карты. */
        fun fonts(style: JsonObject): Set<String> {
            val out = LinkedHashSet<String>()
            fun walk(e: JsonElement) {
                when (e) {
                    is JsonObject -> e.values.forEach(::walk)
                    is JsonArray -> {
                        val s = e.map { (it as? JsonPrimitive)?.contentOrNull }
                        if (s.isNotEmpty() && s.all { it != null && it.startsWith("Noto Sans") }) out += s.joinToString(",")
                        e.forEach(::walk)
                    }
                    else -> Unit
                }
            }
            style["layers"]?.let(::walk)
            return out
        }
    }
}
