package com.avtojournal.ui.map

import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Download
import com.avtojournal.ui.tour.tourTarget
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AColor
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.AlertDialog
import com.avtojournal.ui.kit.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import com.avtojournal.ui.kit.FilledTonalButton
import com.avtojournal.ui.kit.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.avtojournal.ui.kit.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.avtojournal.ui.kit.OutlinedTextField
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.avtojournal.data.CarRecord
import com.avtojournal.data.DEFAULT_MAP_LAT
import com.avtojournal.data.DEFAULT_MAP_LON
import com.avtojournal.data.MapApi
import com.avtojournal.data.MapException
import com.avtojournal.data.MapKinds
import com.avtojournal.data.MapLogic
import com.avtojournal.data.MapPlace
import com.avtojournal.data.Place
import com.avtojournal.data.PlaceEdit
import com.avtojournal.data.Vehicle
import com.avtojournal.ui.Fmt
import com.avtojournal.ui.LocalAppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

// Бесплатные карты OpenFreeMap на данных OpenStreetMap — без ключей и оплаты за просмотры (data/MapStyles.kt)
private const val SRC_PLACES = "aj-places"
/** Те же точки, но для подписей: им нужен шрифт из интернета, и в одном источнике значки ждали бы его загрузки. */
private const val SRC_LABELS = "aj-labels-src"
private const val SRC_ME = "aj-me"
private const val LAYER_ICONS = "aj-icons"
private const val LAYER_CLUSTERS = "aj-clusters"

/**
 * Общая карта: всё для машины рядом. Точки — с нашего сервера, поверх — мои цены и визиты.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MapTab(vehicle: Vehicle?, records: List<CarRecord>, myPlaces: List<Place>, currency: String, onOpenMaster: (Long) -> Unit = {}, onOpenPlace: (String) -> Unit = {}, onOpenMaps: (pick: Boolean) -> Unit = {}) {
    val ctx = LocalContext.current
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val api = remember { MapApi() }

    var kind by rememberSaveable { mutableStateOf<String?>(MINE) }       // null = все; карта нужна прежде всего ради «Моих точек» (владелец, 27.12)
    var listMode by rememberSaveable { mutableStateOf(false) }
    var fuelFilter by rememberSaveable { mutableStateOf<String?>(MapLogic.myFuel(vehicle)?.takeIf { MapLogic.isDiesel(vehicle) }) }
    var serviceFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var items by remember { mutableStateOf<List<MapPlace>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<MapPlace?>(null) }
    var me by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var center by remember { mutableStateOf(DEFAULT_MAP_LAT to DEFAULT_MAP_LON) }
    var bounds by remember { mutableStateOf<DoubleArray?>(null) }   // s, w, n, e
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var styleNo by remember { mutableStateOf(0) }                      // фон сменился на карту — слои новые, точки ставим заново
    var mapNote by remember { mutableStateOf<String?>(null) }          // карта ещё не загрузилась
    var loadJob by remember { mutableStateOf<Job?>(null) }
    var loaded by remember { mutableStateOf<DoubleArray?>(null) }   // область, которая уже загружена (с запасом)

    // ---------- геолокация ----------
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.any { it }) lastLocation(ctx)?.let { me = it.latitude to it.longitude }
    }
    LaunchedEffect(Unit) {
        if (hasLocation(ctx)) lastLocation(ctx)?.let { me = it.latitude to it.longitude }
        else askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    fun goTo(p: Pair<Double, Double>) { map?.cameraPosition = CameraPosition.Builder().target(LatLng(p.first, p.second)).zoom(13.5).build() }
    LaunchedEffect(me, map, styleNo) { val m = map; val p = me; if (m != null && p != null) showMe(m, p.first, p.second) }

    // ---------- загрузка точек ----------
    fun reload() {
        // в «Моих» места с сервера не нужны (кроме подробностей мест, взятых с общей карты)
        if (kind == MINE && myPlaces.none { it.mapId.isNotBlank() }) return
        val b = bounds
        // карту чуть подвинули, а места этой области уже загружены (с запасом) — сервер не трогаем
        if (!listMode && b != null && error == null && loaded?.let { l -> b[0] >= l[0] && b[1] >= l[1] && b[2] <= l[2] && b[3] <= l[3] } == true) return
        loadJob?.cancel()
        val job = scope.launch {
            delay(300)
            error = null
            // плашку «Обновляю…» показываем, только если ответа нет дольше полсекунды
            val spinner = launch { delay(500); loading = true }
            try {
                // грузим все виды сразу: фильтр «АЗС / СТО…» потом работает мгновенно, без запроса и мигания
                val res = withContext(Dispatchers.IO) {
                    if (listMode || b == null) {
                        val (la, lo) = me ?: center
                        api.nearby(la, lo, 15.0, null) to null
                    } else {
                        if (MapApi.bboxTooBig(b[0], b[1], b[2], b[3])) throw MapException("Приблизьте карту, чтобы увидеть места")
                        // берём область в 2 раза шире видимой: небольшие сдвиги карты — без новых запросов
                        val dLat = (b[2] - b[0]) / 2
                        val dLon = (b[3] - b[1]) / 2
                        var area = doubleArrayOf(b[0] - dLat, b[1] - dLon, b[2] + dLat, b[3] + dLon)
                        if (MapApi.bboxTooBig(area[0], area[1], area[2], area[3])) area = b
                        api.bbox(area[0], area[1], area[2], area[3], null) to area
                    }
                }
                items = res.first
                loaded = res.second
            } catch (e: MapException) {
                error = e.message
            } finally {
                spinner.cancel()
                if (loadJob == coroutineContext[Job]) loading = false
            }
        }
        loadJob = job
    }
    LaunchedEffect(listMode, bounds, me, kind == MINE) { reload() }
    // мои правки на проверке видны мне сразу
    val pending by container.settings.mapEdits.collectAsState()
    val all = remember(items, pending) { MapLogic.applyPending(items, pending) }
    // мои точки: только в телефоне, на сервер не уходят
    val pointsOrNull by remember { container.repository.observePoints() }.collectAsState(initial = null)   // null — ещё читаем
    val allPoints = pointsOrNull.orEmpty()
    val vehicles by remember { container.repository.observeVehicles() }.collectAsState(initial = emptyList())
    val points = remember(allPoints, vehicle?.id) { allPoints.filter { it.visibleFor(vehicle?.id) } }
    val linked = remember(myPlaces, all) { MapLogic.myLinked(myPlaces, all) }
    val mineOnly = kind == MINE
    val shown = remember(all, kind, linked) { if (kind == null) all else if (kind == MINE) linked else all.filter { it.kind == kind } }

    // ---------- карта в телефоне (V36) ----------
    val offline = container.offlineMaps
    val cities by offline.cities.collectAsState()
    val downloading by offline.progress.collectAsState()
    val downloadError by offline.error.collectAsState()
    val offerClosed by container.settings.mapOfferClosed.collectAsState()
    val online by rememberOnline()
    val covered = cities.orEmpty().any { it.covers(center.first, center.second) }

    val spots = points.map { it.lat to it.lon } + linked.map { it.lat to it.lon }

    /** Все мои точки на экран. */
    fun showSpots(animate: Boolean) {
        val target = if (spots.size == 1) CameraUpdateFactory.newLatLngZoom(LatLng(spots[0].first, spots[0].second), 14.0)
        else runCatching {
            // справа — кнопки карты, сверху и снизу — плашки: точка не должна оказаться под ними
            val d = ctx.resources.displayMetrics.density
            CameraUpdateFactory.newLatLngBounds(
                org.maplibre.android.geometry.LatLngBounds.Builder().includes(spots.map { LatLng(it.first, it.second) }).build(),
                (48 * d).toInt(), (84 * d).toInt(), (92 * d).toInt(), (76 * d).toInt(),
            )
        }.getOrNull() ?: return
        if (animate) map?.animateCamera(target) else map?.moveCamera(target)
    }
    /** Нажали «Мои», а на экране ни одной моей точки. */
    fun showMine() {
        val b = bounds
        if (spots.isNotEmpty() && b != null && spots.none { (la, lo) -> la in b[0]..b[2] && lo in b[1]..b[3] }) showSpots(animate = true)
    }
    // открыли карту: один раз решаем, куда смотреть; потом карту двигает только сам человек
    var placed by remember(map) { mutableStateOf(false) }
    LaunchedEffect(me, map, pointsOrNull != null) {
        if (placed || map == null || pointsOrNull == null) return@LaunchedEffect
        when (MapLogic.start(me, spots, mine = kind == MINE)) {
            MapLogic.Start.MY_POINTS -> showSpots(animate = false)
            MapLogic.Start.ME -> me?.let { goTo(it) }
            MapLogic.Start.STAY -> Unit
        }
        placed = me != null   // место узнали позже — решим ещё раз
    }
    var openPoint by remember { mutableStateOf<String?>(null) }
    var newPoint by remember { mutableStateOf<com.avtojournal.data.MyPoint?>(null) }
    var chooseFor by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var editing by remember { mutableStateOf<MapPlace?>(null) }
    var adding by remember { mutableStateOf<Pair<Double, Double>?>(null) }   // точка нового места
    fun startAdding(lat: Double, lon: Double) {
        if (!hasLocation(ctx)) {
            askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            Toast.makeText(ctx, "Добавлять можно только места рядом с вами — разрешите геолокацию", Toast.LENGTH_LONG).show()
            return
        }
        lastLocation(ctx)?.let { me = it.latitude to it.longitude }
        adding = lat to lon
    }

    /** Подержали палец или «+»: в «Мои» — сразу своя точка, иначе спрашиваем, для кого она. */
    fun startPoint(lat: Double, lon: Double) {
        if (mineOnly) newPoint = com.avtojournal.data.MyPoint(name = "", lat = lat, lon = lon) else chooseFor = lat to lon
    }

    // что с моими правками: принятые теперь приходят с сервера, отклонённые — убираем
    LaunchedEffect(Unit) {
        val mine = container.settings.mapEdits.value
        if (mine.isEmpty()) return@LaunchedEffect
        val states = runCatching {
            withContext(Dispatchers.IO) { api.myEdits(container.settings.tgDeviceId, container.settings.tgSecret) }
        }.getOrNull() ?: return@LaunchedEffect
        val done = states.filter { it.state != "pending" }.associateBy { it.id }
        if (done.isEmpty()) return@LaunchedEffect
        val accepted = mine.count { done[it.id]?.state == "accepted" }
        container.settings.setMapEdits(container.settings.mapEdits.value.filter { it.id !in done })
        if (accepted > 0) {
            Toast.makeText(ctx, "Спасибо! Принято ваших правок: $accepted — их видят все водители", Toast.LENGTH_LONG).show()
            loaded = null
            reload()
        }
    }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    // мастера с записью онлайн — значком СТО, нажатие открывает запись к мастеру
    val mastersOn by container.settings.mastersEnabled.collectAsState()
    val tgLinked by container.settings.tgName.collectAsState()
    var masters by remember { mutableStateOf<List<com.avtojournal.data.Master>>(emptyList()) }
    LaunchedEffect(mastersOn, tgLinked) {
        if (!mastersOn || tgLinked == null) return@LaunchedEffect
        masters = withContext(Dispatchers.IO) {
            runCatching { com.avtojournal.data.MastersApi().masters(container.settings.tgDeviceId, container.settings.tgSecret) }.getOrDefault(emptyList())
        }.filter { it.lat != null && it.lon != null }
    }
    val showMasters = kind == null || kind == "car_repair"

    // точки на карту
    LaunchedEffect(shown, map, styleNo, myPlaces, records, vehicle, masters, showMasters, points) {
        val m = map ?: return@LaunchedEffect
        val style = m.style ?: return@LaunchedEffect
        val src = style.getSourceAs<GeoJsonSource>(SRC_PLACES) ?: return@LaunchedEffect
        val mf = if (showMasters) masters.map { masterFeature(it) } else emptyList()
        val data = FeatureCollection.fromFeatures(shown.map { p -> feature(p, myPlaces, records, vehicle, currency) } + mf +
            (if (kind == null || mineOnly) points.map { p -> pointFeature(p, myPlaces.count { it.pointId == p.id }) } else emptyList()))
        src.setGeoJson(data)
        style.getSourceAs<GeoJsonSource>(SRC_LABELS)?.setGeoJson(data)
    }

    Column(Modifier.fillMaxSize()) {
        // ---------- фильтры по видам ----------
        Row(
            Modifier.fillMaxWidth().tourTarget("map_kinds").horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilterChip(
                selected = mineOnly, label = { Text("Мои") }, leadingIcon = { Icon(Icons.Filled.Star, null, Modifier.size(16.dp)) },
                onClick = {
                    kind = if (mineOnly) null else MINE
                    if (kind == MINE) showMine()
                },
            )
            FilterChip(selected = kind == null, onClick = { kind = null }, label = { Text("Все") })
            MapKinds.all.take(7).forEach { k ->
                FilterChip(selected = kind == k.id, onClick = { kind = if (kind == k.id) null else k.id }, label = { Text(k.title) })
            }
            FilterChip(selected = kind == "border", onClick = { kind = if (kind == "border") null else "border" }, label = { Text("Граница") })
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (listMode && mineOnly) {
                MyPointList(points, myPlaces, linked, me ?: center, onPoint = { openPoint = it.id }, onPlace = { selected = it })
            } else if (listMode) {
                PlaceList(
                    shown, kind, vehicle, me ?: center, myPlaces, records, fuelFilter, serviceFilter, error, currency,
                    onFuel = { fuelFilter = if (fuelFilter == it) null else it },
                    onService = { serviceFilter = if (serviceFilter == it) null else it },
                    onOpen = { selected = it },
                )
            } else {
                MapLibreBox(
                    dark = dark, online = online,
                    onReady = { m -> map = m; styleNo++ },
                    onNote = { mapNote = it },
                    onGone = { map = null; loaded = null; mapNote = null },
                    onLong = { la, lo -> startPoint(la, lo) },
                    onCamera = { s, w, n, e, la, lo -> bounds = doubleArrayOf(s, w, n, e); center = la to lo },
                    onPick = { id ->
                        if (id.startsWith("master:")) id.removePrefix("master:").toLongOrNull()?.let(onOpenMaster)
                        else if (id.startsWith("my:")) openPoint = id.removePrefix("my:")
                        else selected = all.firstOrNull { it.id == id } ?: linked.firstOrNull { it.id == id }
                    },
                )
                error?.takeIf { !mineOnly }?.let {
                    Surface(
                        Modifier.align(Alignment.TopCenter).padding(12.dp), shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.inverseSurface,
                    ) { Text(it, Modifier.padding(horizontal = 14.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.inverseOnSurface) }
                }
                // одна строка состояния слева вверху: что с картой прямо сейчас
                val unfinished = cities.orEmpty().firstOrNull { !it.done }
                val state = mapNote ?: when {
                    downloading != null -> null
                    downloadError != null -> downloadError
                    !online && covered -> "Без интернета"
                    !online -> "Без интернета. Этого места в телефоне нет"
                    unfinished != null -> "${unfinished.name}: карта скачана не вся"
                    else -> null
                }
                if (mineOnly || error == null) Box(Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 10.dp, end = 104.dp)) {
                    downloading?.let { p ->
                        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp, modifier = Modifier.clickable { onOpenMaps(false) }) {
                            Column(Modifier.padding(horizontal = 14.dp, vertical = 9.dp)) {
                                Text("Скачиваю: ${p.name} · ${p.percent}%", style = MaterialTheme.typography.labelLarge)
                                androidx.compose.material3.LinearProgressIndicator(progress = { p.percent / 100f }, modifier = Modifier.padding(top = 6.dp).width(190.dp))
                            }
                        }
                    } ?: state?.let {
                        Surface(
                            shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.inverseSurface,
                            modifier = if (mapNote == null) Modifier.clickable { onOpenMaps(false) } else Modifier,
                        ) { Text(it, Modifier.padding(horizontal = 14.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
                SmallFloatingActionButton(
                    onClick = { onOpenMaps(false) },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 124.dp),
                ) { Icon(Icons.Filled.Download, "Карты в телефоне") }
                SmallFloatingActionButton(
                    onClick = {
                        if (!hasLocation(ctx)) askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                        else lastLocation(ctx)?.let { l -> (l.latitude to l.longitude).let { me = it; placed = true; goTo(it) } }
                            ?: Toast.makeText(ctx, "Местоположение пока неизвестно", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp),
                ) { Icon(Icons.Filled.MyLocation, "Я здесь") }
                // добавить место там, где я стою (точнее — долгим нажатием на карту)
                SmallFloatingActionButton(
                    onClick = {
                        val here = if (hasLocation(ctx)) lastLocation(ctx)?.let { it.latitude to it.longitude } ?: me else null
                        when {
                            here != null -> startPoint(here.first, here.second)
                            !hasLocation(ctx) -> startAdding(0.0, 0.0) // попросит разрешение и ничего не откроет
                            else -> Toast.makeText(ctx, "Местоположение пока неизвестно — подержите палец на нужной точке карты", Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 68.dp).tourTarget("map_add"),
                ) { Icon(Icons.Filled.Add, "Добавить место") }
                Surface(
                    Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 12.dp, end = 72.dp), shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp,
                ) {
                    Text(
                        if (mineOnly) (if (points.size + linked.size == 0) "Подержите палец на карте — появится ваша точка" else "Моих точек: ${points.size + linked.size} · подержите палец — добавить")
                        else if (shown.isEmpty()) "Мест не найдено · подержите палец на карте, чтобы добавить"
                        else "Мест: ${shown.size} · подержите палец — добавить место",
                        Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium,
                    )
                }
                // первый раз — предложение скачать (V36, экран 1); город — где человек или где его точки
                if (cities?.isEmpty() == true && !offerClosed && downloading == null && online && mapNote == null && map != null) {
                    val spot = when (MapLogic.start(me, spots, mine = true, nearKm = 30.0)) {
                        MapLogic.Start.MY_POINTS -> spots.first(); MapLogic.Start.ME -> me ?: center; MapLogic.Start.STAY -> center
                    }
                    val city = com.avtojournal.data.MapCities.near(spot.first, spot.second)
                    Surface(
                        Modifier.align(Alignment.BottomCenter).padding(12.dp).fillMaxWidth(), shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp,
                    ) {
                        Column(Modifier.padding(18.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                com.avtojournal.ui.IconTile(Icons.Filled.Map, Color(0xFF2563EB), 44.dp)
                                Text("Скачать карту?", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                "${city.name} и 30 км вокруг, обычно 10–35 МБ. Ваши точки будут на карте сразу и без интернета. Скачать нужно один раз.",
                                Modifier.padding(top = 10.dp, bottom = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                com.avtojournal.ui.kit.Button(onClick = { container.settings.setMapOfferClosed(); offline.download(city) }, modifier = Modifier.weight(1.1f)) { Text("Скачать") }
                                com.avtojournal.ui.kit.OutlinedButton(
                                    onClick = { container.settings.setMapOfferClosed() }, modifier = Modifier.weight(1f),
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp),
                                ) { Text("Не сейчас") }
                            }
                            TextButton(onClick = { container.settings.setMapOfferClosed(); onOpenMaps(true) }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Другой город") }
                        }
                    }
                }
            }
            // загрузка — плашкой поверх, ничего не сдвигает
            if (loading && error == null && !mineOnly) Surface(
                Modifier.align(Alignment.TopCenter).padding(top = 10.dp), shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp,
            ) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    Text("Обновляю…", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelMedium)
                }
            }
            Surface(
                Modifier.align(Alignment.TopEnd).padding(10.dp).tourTarget("map_list").clip(RoundedCornerShape(10.dp)).clickable { listMode = !listMode },
                shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp,
            ) {
                Text(
                    if (listMode) "Карта" else "Список",
                    Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }

    selected?.let { p ->
        ModalBottomSheet(onDismissRequest = { selected = null }) {
            PlaceCard(
                p, me, myPlaces, records, currency,
                pending = pending.filter { it.placeId == p.id },
                onOpenPlace = { selected = null; onOpenPlace(it) },
                onEdit = { editing = p; selected = null },
                onLink = { existing ->
                    scope.launch {
                        val saved = container.repository.linkMapPlace(p, existing)
                        Toast.makeText(ctx, "«${saved.name}» — в моих местах", Toast.LENGTH_SHORT).show()
                    }
                },
            )
        }
    }

    allPoints.firstOrNull { it.id == openPoint }?.let { pt ->
        ModalBottomSheet(onDismissRequest = { openPoint = null }, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            PointCard(pt, me, vehicles, onOpenPlace = { openPoint = null; onOpenPlace(it) }, onClosed = { openPoint = null })
        }
    }
    newPoint?.let { d ->
        PointDialog(
            d, vehicles, exists = false,
            onSave = { p -> newPoint = null; scope.launch { container.repository.savePoint(p); openPoint = p.id } },
            onDelete = {}, onDismiss = { newPoint = null },
        )
    }
    chooseFor?.let { (la, lo) ->
        AlertDialog(
            onDismissRequest = { chooseFor = null },
            title = { Text("Новая точка") },
            text = {
                Column {
                    ChoiceRow(Icons.Filled.Star, MyPointColor, "Только для меня", "мастер, гараж, мойка — видна только вам") {
                        chooseFor = null; newPoint = com.avtojournal.data.MyPoint(name = "", lat = la, lon = lo)
                    }
                    ChoiceRow(Icons.Filled.Groups, MaterialTheme.colorScheme.primary, "Для всех водителей", "СТО или АЗС — увидят все после проверки") {
                        chooseFor = null; startAdding(la, lo)
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { chooseFor = null }) { Text("Отмена") } },
        )
    }

    adding?.let { (la, lo) ->
        AddPlaceDialog(
            lat = la, lon = lo, kind0 = kind?.takeIf { it != MINE }, items = all,
            onDismiss = { adding = null },
            onEditExisting = { p -> adding = null; editing = p },
            onSend = { edit ->
                val here = me ?: throw MapException("Не удалось определить, где вы. Включите геолокацию")
                if (MapLogic.distanceM(here.first, here.second, la, lo) > 2000)
                    throw MapException("Добавлять можно только места рядом с вами (до 2 км)")
                val (id, placeId) = withContext(Dispatchers.IO) {
                    api.submitNew(edit, here.first, here.second, container.settings.tgDeviceId, container.settings.tgSecret)
                }
                container.settings.setMapEdits(container.settings.mapEdits.value + edit.copy(id = id, placeId = placeId))
                adding = null
                Toast.makeText(ctx, "Спасибо! Место на проверке — вы его уже видите на карте", Toast.LENGTH_LONG).show()
            },
        )
    }

    editing?.let { p ->
        EditPlaceDialog(
            p = items.firstOrNull { it.id == p.id } ?: p,
            onDismiss = { editing = null },
            onSend = { edit ->
                val id = withContext(Dispatchers.IO) { api.submitEdit(edit, container.settings.tgDeviceId, container.settings.tgSecret) }
                container.settings.setMapEdits(container.settings.mapEdits.value + edit.copy(id = id))
                editing = null
                Toast.makeText(ctx, "Спасибо! Правка на проверке — вы её уже видите на карте", Toast.LENGTH_LONG).show()
            },
        )
    }
}

// ======================= Карта (MapLibre) =======================

@Composable
private fun MapLibreBox(dark: Boolean, online: Boolean, onReady: (MapLibreMap) -> Unit, onNote: (String?) -> Unit, onGone: () -> Unit, onLong: (Double, Double) -> Unit, onCamera: (Double, Double, Double, Double, Double, Double) -> Unit, onPick: (String) -> Unit) {
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // карта создаётся один раз, а список мест меняется — поэтому берём всегда свежие обработчики
    val pick by androidx.compose.runtime.rememberUpdatedState(onPick)
    val camera by androidx.compose.runtime.rememberUpdatedState(onCamera)
    val ready by androidx.compose.runtime.rememberUpdatedState(onReady)
    val long by androidx.compose.runtime.rememberUpdatedState(onLong)
    val note by androidx.compose.runtime.rememberUpdatedState(onNote)
    val offline = LocalAppContainer.current.offlineMaps
    var ml by remember(dark) { mutableStateOf<MapLibreMap?>(null) }
    val view = remember(dark) {
        MapLibre.getInstance(ctx)
        // скачанные города карта берёт из телефона, остальное — из интернета, как раньше
        org.maplibre.android.module.http.HttpRequestUtil.setOkHttpClient(
            okhttp3.OkHttpClient.Builder().addInterceptor(offline.interceptor).dispatcher(okhttp3.Dispatcher().apply { maxRequestsPerHost = 20 }).build(),
        )
        // без сети MapLibre сам перестаёт спрашивать кусочки, и скачанное не показывалось бы (нашёл робот, 27.12)
        MapLibre.setConnected(true)
        MapView(ctx).apply {
            onCreate(Bundle())
            getMapAsync { m ->
                m.uiSettings.isRotateGesturesEnabled = false
                m.uiSettings.isTiltGesturesEnabled = false
                m.cameraPosition = CameraPosition.Builder().target(LatLng(DEFAULT_MAP_LAT, DEFAULT_MAP_LON)).zoom(12.5).build()
                m.addOnMapLongClickListener { ll -> long(ll.latitude, ll.longitude); true }
                m.addOnMapClickListener { ll ->
                    val pt = m.projection.toScreenLocation(ll)
                    val box = android.graphics.RectF(pt.x - 28, pt.y - 28, pt.x + 28, pt.y + 28)
                    // кружок с цифрой — приближаем к нему
                    val cl = m.queryRenderedFeatures(box, LAYER_CLUSTERS).firstOrNull()
                    if (cl != null) {
                        val g = cl.geometry() as? Point
                        if (g != null) m.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(g.latitude(), g.longitude()), m.cameraPosition.zoom + 2))
                        return@addOnMapClickListener true
                    }
                    val f = m.queryRenderedFeatures(box, LAYER_ICONS).firstOrNull()
                    val id = f?.getStringProperty("id")
                    if (id != null) {
                        pick(id)
                        true
                    } else false
                }
                ml = m
            }
        }
    }
    // сеть появилась — пусть сразу повторит то, что не загрузилось
    LaunchedEffect(online, view) { if (online) MapLibre.setConnected(true) }
    // Карта: сохранённое описание — сразу; нет его — точки на пустом фоне, а карту догружаем и подставляем
    // (после загрузки — обратно в главный поток: карта трогать себя из другого не даёт)
    LaunchedEffect(view, ml) { withContext(Dispatchers.Main.immediate) {
        val m = ml ?: return@withContext
        fun report() {
            val b = m.projection.visibleRegion.latLngBounds
            val t = m.cameraPosition.target ?: return
            camera(b.latitudeSouth, b.longitudeWest, b.latitudeNorth, b.longitudeEast, t.latitude, t.longitude)
        }
        m.addOnCameraIdleListener { if (m.style != null) report() }
        // только для робота: сколько подписей карта считает нарисованными (на его снимках их не видно)
        if (com.avtojournal.BuildConfig.DEBUG) view.addOnDidBecomeIdleListener {
            if (m.style != null) {
                val all = m.queryRenderedFeatures(android.graphics.RectF(0f, 0f, m.width, m.height))
                android.util.Log.w("MapStyles", "на экране: наших подписей ${m.queryRenderedFeatures(android.graphics.RectF(0f, 0f, m.width, m.height), "aj-labels").size}, всего объектов ${all.size}, с названием ${all.count { it.hasProperty("name") }}")
            }
        }
        fun show(json: String) = m.setStyle(Style.Builder().fromJson(json)) { style ->
            MapIcons.all(ctx).forEach { (id, b) -> style.addImage(id, b) }
            // значки самой подложки (АЗС, магазины…) не нажимаются и дублируют наши — прячем; остановки оставляем
            style.layers.filter { it.id.startsWith("poi") && !it.id.contains("transit") }.forEach {
                it.setProperties(PropertyFactory.visibility(Property.NONE))
            }
            addLayers(style, dark)
            ready(m)
            report()
        }
        val styles = com.avtojournal.data.MapStyles(java.io.File(ctx.noBackupFilesDir, "map"))
        val saved = withContext(Dispatchers.IO) { styles.saved(dark) }
        if (saved != null) {
            show(saved)
            if (styles.isOld(dark) && withContext(Dispatchers.IO) { styles.download(dark) } != null) offline.keepAssets()   // пригодится в следующий раз
            return@withContext
        }
        val first = async(Dispatchers.IO) { styles.download(dark) }
        var json = withTimeoutOrNull(2_000) { first.await() }
        if (json == null) {
            show(com.avtojournal.data.MapStyles.blank(dark))
            if (!first.isCompleted) { note("Загружаю карту…"); json = first.await() }
            var pause = 5_000L
            while (json == null) {
                note("Карта не загрузилась, проверьте интернет. Точки видны и без неё.")
                delay(pause)
                pause = (pause * 2).coerceAtMost(30_000)
                json = withContext(Dispatchers.IO) { styles.download(dark) }
            }
        }
        json?.let { show(it) }
        note(null)
    } }
    DisposableEffect(lifecycle, view) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> view.onStart()
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_STOP -> view.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) view.onStart()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) view.onResume()
        onDispose {
            lifecycle.removeObserver(obs)
            // сначала «забываем» карту, чтобы к уничтоженной карте никто не обратился (иначе — вылет)
            onGone()
            view.onPause(); view.onStop(); view.onDestroy()
        }
    }
    AndroidView({ view }, Modifier.fillMaxSize())
}

private fun addLayers(style: Style, dark: Boolean) {
    // точки рядом при отдалении собираются в кружок с цифрой
    style.addSource(
        GeoJsonSource(
            SRC_PLACES,
            org.maplibre.android.style.sources.GeoJsonOptions().withCluster(true).withClusterRadius(42).withClusterMaxZoom(13),
        )
    )
    style.addSource(
        GeoJsonSource(
            SRC_LABELS,
            org.maplibre.android.style.sources.GeoJsonOptions().withCluster(true).withClusterRadius(42).withClusterMaxZoom(13),
        )
    )
    style.addSource(GeoJsonSource(SRC_ME))
    val hasCount = Expression.has("point_count")
    style.addLayer(
        CircleLayer(LAYER_CLUSTERS, SRC_PLACES).withProperties(
            PropertyFactory.circleColor(AColor.parseColor("#2563EB")),
            PropertyFactory.circleOpacity(0.92f),
            PropertyFactory.circleRadius(Expression.step(Expression.get("point_count"), Expression.literal(18f), Expression.stop(10, 22f), Expression.stop(30, 26f))),
            PropertyFactory.circleStrokeColor(AColor.WHITE),
            PropertyFactory.circleStrokeWidth(3f),
        ).withFilter(hasCount)
    )
    style.addLayer(
        SymbolLayer("aj-cluster-count", SRC_LABELS).withProperties(
            PropertyFactory.textField(Expression.toString(Expression.get("point_count"))),
            PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
            PropertyFactory.textSize(14f),
            PropertyFactory.textColor(AColor.WHITE),
            PropertyFactory.textAllowOverlap(true),
            PropertyFactory.textIgnorePlacement(true),
        ).withFilter(hasCount)
    )
    val textMain = if (dark) "#D5DBE4" else "#1F2937"
    val halo = if (dark) "#14171C" else "#FFFFFF"
    style.addLayer(
        SymbolLayer(LAYER_ICONS, SRC_PLACES).withProperties(
            PropertyFactory.iconImage(Expression.get("img")),
            PropertyFactory.iconSize(Expression.switchCase(Expression.toBool(Expression.get("mine")), Expression.literal(1.1f), Expression.literal(0.9f))),
            PropertyFactory.iconOpacity(Expression.switchCase(Expression.toBool(Expression.get("dim")), Expression.literal(0.4f), Expression.literal(1f))),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
            PropertyFactory.symbolSortKey(Expression.switchCase(Expression.toBool(Expression.get("mine")), Expression.literal(2f), Expression.literal(1f))),
        ).withFilter(Expression.not(hasCount))
    )
    style.addLayer(
        SymbolLayer("aj-labels", SRC_LABELS).withProperties(
            PropertyFactory.symbolSortKey(Expression.switchCase(Expression.toBool(Expression.get("mine")), Expression.literal(1f), Expression.literal(2f))),
            // подпись под значком: моя цена — зелёным, иначе название (у безымянных подписи нет)
            PropertyFactory.textField(Expression.get("label")),
            PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
            PropertyFactory.textSize(Expression.switchCase(Expression.toBool(Expression.get("priced")), Expression.literal(12.5f), Expression.literal(11f))),
            PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
            PropertyFactory.textOffset(arrayOf(0f, 1.5f)),
            PropertyFactory.textColor(Expression.switchCase(Expression.toBool(Expression.get("priced")), Expression.color(AColor.parseColor(if (dark) "#6EE7A0" else "#1B7F3B")), Expression.color(AColor.parseColor(textMain)))),
            PropertyFactory.textHaloColor(AColor.parseColor(halo)),
            PropertyFactory.textHaloWidth(1.6f),
            PropertyFactory.textAllowOverlap(false),
        ).withFilter(Expression.not(hasCount))
    )
    style.addLayer(
        CircleLayer("aj-me", SRC_ME).withProperties(
            PropertyFactory.circleRadius(7f),
            PropertyFactory.circleColor(AColor.parseColor("#2B7CFF")),
            PropertyFactory.circleStrokeColor(AColor.WHITE),
            PropertyFactory.circleStrokeWidth(3f),
        )
    )
}

private fun showMe(m: MapLibreMap, lat: Double, lon: Double) {
    m.style?.getSourceAs<GeoJsonSource>(SRC_ME)?.setGeoJson(Feature.fromGeometry(Point.fromLngLat(lon, lat)))
}

/** Есть ли сейчас сеть. */
@Composable
private fun rememberOnline(): androidx.compose.runtime.State<Boolean> {
    val ctx = LocalContext.current
    return androidx.compose.runtime.produceState(true) {
        val cm = ctx.getSystemService(android.net.ConnectivityManager::class.java)
        val cb = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) { value = true }
            override fun onLost(network: android.net.Network) { value = false }
        }
        runCatching { cm?.registerDefaultNetworkCallback(cb) }
        // пропала связь ещё до подписки — уведомления не будет, поэтому изредка спрашиваем и сами
        try {
            withContext(Dispatchers.Main) { while (true) { value = cm?.activeNetwork != null; delay(4_000) } }
        } finally { runCatching { cm?.unregisterNetworkCallback(cb) } }
    }
}

/** Фильтр «Мои» — вместо вида места. */
private const val MINE = "mine"

private fun pointFeature(p: com.avtojournal.data.MyPoint, masters: Int): Feature =
    Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat)).apply {
        addStringProperty("id", "my:${p.id}")
        addStringProperty("kind", MINE)
        addStringProperty("img", MapIcons.myImage(masters))
        addBooleanProperty("mine", true)
        addBooleanProperty("dim", false)
        addBooleanProperty("priced", false)
        addStringProperty("label", p.name.take(28))
    }

@Composable
private fun ChoiceRow(icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        com.avtojournal.ui.IconTile(icon, color, 42.dp)
        Column(Modifier.padding(start = 12.dp)) {
            Text(title, style = com.avtojournal.ui.nameStyle())
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun masterFeature(m: com.avtojournal.data.Master): Feature =
    Feature.fromGeometry(Point.fromLngLat(m.lon ?: 0.0, m.lat ?: 0.0)).apply {
        addStringProperty("id", "master:${m.id}")
        addStringProperty("kind", "car_repair")
        addStringProperty("img", MapIcons.imageId("car_repair", true))
        addBooleanProperty("mine", true)
        addBooleanProperty("dim", false)
        addBooleanProperty("priced", false)
        addStringProperty("label", "${m.name.take(24)} · запись")
    }

private fun feature(p: MapPlace, mine: List<Place>, records: List<CarRecord>, vehicle: Vehicle?, currency: String): Feature {
    val local = MapLogic.linkedPlace(p, mine)
    val price = if (p.kind == "fuel") MapLogic.myFuelPrice(local, records)?.first else null
    val fuel = MapLogic.myFuel(vehicle)
    return Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat)).apply {
        addStringProperty("id", p.id)
        addStringProperty("kind", p.kind)
        addStringProperty("img", MapIcons.imageId(MapKinds.of(p.kind).id, local != null))
        addBooleanProperty("mine", local != null)
        addBooleanProperty("dim", MapLogic.dim(p, vehicle))
        addBooleanProperty("priced", price != null)
        addStringProperty("label", MapLogic.mapLabel(p, price).let { if (price != null) listOfNotNull(fuel, "$it $currency").joinToString(" ") else it })
    }
}

// ======================= Список =======================

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaceList(
    items: List<MapPlace>, kind: String?, vehicle: Vehicle?, from: Pair<Double, Double>,
    myPlaces: List<Place>, records: List<CarRecord>, fuelFilter: String?, serviceFilter: String?, error: String?, currency: String,
    onFuel: (String) -> Unit, onService: (String) -> Unit, onOpen: (MapPlace) -> Unit,
) {
    val shown = remember(items, vehicle, from, fuelFilter, serviceFilter, kind) {
        MapLogic.sortForVehicle(items, vehicle, from.first, from.second)
            .filter { MapLogic.matches(it, if (kind == "fuel") fuelFilter else null, if (kind == "car_repair") serviceFilter else null) }
    }
    LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), modifier = Modifier.fillMaxSize()) {
        if (kind == "fuel") item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(end = 80.dp)) {
                listOf("ДТ", "А-95", "Газ", "AdBlue", "24/7").forEach { f -> FilterChip(selected = fuelFilter == f, onClick = { onFuel(f) }, label = { Text(f) }) }
            }
            if (MapLogic.isDiesel(vehicle)) Text("Сверху — АЗС с дизелем: у вас дизельная машина", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (kind == "car_repair") item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(end = 80.dp)) {
                listOf("дизель", "автоэлектрик", "развал-схождение", "кузовной ремонт", "кондиционеры", "диагностика").forEach { s ->
                    FilterChip(selected = serviceFilter == s, onClick = { onService(s) }, label = { Text(s) })
                }
            }
        }
        if (error != null) item { Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 12.dp)) }
        else if (shown.isEmpty()) item { Text("Рядом ничего не найдено", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp)) }
        items(shown, key = { it.id }) { p ->
            val local = MapLogic.linkedPlace(p, myPlaces)
            val price = if (p.kind == "fuel") MapLogic.myFuelPrice(local, records) else null
            val visits = MapLogic.myVisits(local, records)
            val d = MapLogic.distanceM(from.first, from.second, p.lat, p.lon)
            Row(Modifier.fillMaxWidth().clickable { onOpen(p) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                KindDot(p.kind)
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(MapLogic.title(p), fontWeight = FontWeight.SemiBold)
                    Text(
                        listOf(MapLogic.distanceText(d), MapLogic.hours(p), if (MapLogic.unnamed(p)) "без названия" else "").filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Tags(p.fuels + p.services.filter { it != "круглосуточно" }, highlight = setOfNotNull(MapLogic.myFuel(vehicle), if (MapLogic.isDiesel(vehicle)) "дизель" else null))
                    if (local != null && visits.first > 0 && p.kind != "fuel") {
                        Text("Мои визиты: ${visits.first}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
                price?.let { (pr, _) ->
                    Column(horizontalAlignment = Alignment.End) {
                        Text("${MapLogic.priceLabel(pr)} $currency", fontWeight = FontWeight.Bold, color = Color(0xFF1B7F3B))
                        Text("мой чек", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun KindDot(kind: String) {
    val ctx = LocalContext.current
    val img = remember(kind) { MapIcons.bitmap(ctx, kind, false, 32f).asImageBitmap() }
    androidx.compose.foundation.Image(img, MapKinds.of(kind).title, Modifier.size(44.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Tags(tags: List<String>, highlight: Set<String> = emptySet()) {
    if (tags.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 3.dp)) {
        tags.forEach { t ->
            val on = t in highlight
            Text(
                t, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
                color = if (on) Color(0xFF1B7F3B) else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 3.dp).clip(RoundedCornerShape(6.dp))
                    .background(if (on) com.avtojournal.ui.StatusColors.bg(com.avtojournal.data.Health.OK) else MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

// ======================= Карточка места =======================

@Composable
private fun PlaceCard(
    p: MapPlace, me: Pair<Double, Double>?, myPlaces: List<Place>, records: List<CarRecord>, currency: String,
    pending: List<PlaceEdit>, onOpenPlace: (String) -> Unit, onEdit: () -> Unit, onLink: (Place?) -> Unit,
) {
    val ctx = LocalContext.current
    val local = MapLogic.linkedPlace(p, myPlaces)
    val price = if (p.kind == "fuel") MapLogic.myFuelPrice(local, records) else null
    val visits = MapLogic.myVisits(local, records)
    var chooseLink by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            KindDot(p.kind)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(MapLogic.title(p), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    listOfNotNull(
                        me?.let { MapLogic.distanceText(MapLogic.distanceM(it.first, it.second, p.lat, p.lon)) },
                        MapLogic.hours(p).ifBlank { null }?.let { if (it == "круглосуточно") "открыто круглосуточно" else it },
                    ).joinToString(" · ").ifBlank { MapKinds.single(p.kind) },
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        MapLogic.addressText(p).takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp)) }
        if (pending.isNotEmpty()) {
            val rep = pending.lastOrNull { it.report != null }?.report
            Text(
                if (pending.any { it.newPlace }) "Вы добавили это место — остальные увидят его после проверки"
                else if (rep != null) "Вы сообщили: ${MapLogic.reports.firstOrNull { it.first == rep }?.second?.lowercase()} — на проверке"
                else "Ваша правка на проверке — остальные увидят её после проверки",
                style = MaterialTheme.typography.bodySmall, color = Color(0xFFB45309), fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 6.dp),
            )
        } else MapLogic.fixedText(p.fixedAt, System.currentTimeMillis(), MapLogic.byDriver(p))?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
        Tags(p.fuels + p.services.filter { it != "круглосуточно" })
        price?.let { (pr, date) ->
            Text(
                "Ваша цена: ${MapLogic.priceLabel(pr)} $currency/л · ${Fmt.date(date)}, из чека",
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(com.avtojournal.ui.StatusColors.bg(com.avtojournal.data.Health.OK)).padding(10.dp),
            )
        }
        if (local != null && visits.first > 0 && p.kind != "fuel") {
            Text(
                "Мои визиты: ${visits.first} · ${Fmt.moneyR(visits.second, currency)} · что делали →",
                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 4.dp).clickable { onOpenPlace(local.id) }.padding(vertical = 8.dp),
            )
        }
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { navigate(ctx, p) }, modifier = Modifier.weight(1f)) { Text("Поехали") }
            val phone = p.phone.ifBlank { local?.phone.orEmpty() }
            FilledTonalButton(
                onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${phone.filter { it.isDigit() || it == '+' }}"))) } },
                enabled = phone.isNotBlank(), modifier = Modifier.weight(1f),
            ) { Text(if (phone.isBlank()) "Телефона нет" else "Позвонить") }
        }
        Row(Modifier.padding(top = 4.dp)) {
            if (local == null) TextButton(onClick = { chooseLink = true }) { Text("+ В мои места") }
            else Text("В моих местах: «${local.name}»", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
            Spacer(Modifier.weight(1f))
            if (pending.none { it.newPlace }) TextButton(onClick = onEdit) { Text("Исправить") }
        }
        Text("Данные © участники OpenStreetMap", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    if (chooseLink) {
        // Если такое место у меня уже есть (например, «OKKO Измаил»), связываем, а не создаём дубль
        val candidates = myPlaces.filter { it.mapId.isBlank() && it.kind == MapKinds.toLocalKind(p.kind) }
        AlertDialog(
            onDismissRequest = { chooseLink = false },
            title = { Text("В мои места") },
            text = {
                LazyColumn {
                    item {
                        Text(
                            "Новое место «${MapLogic.title(p)}»", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.fillMaxWidth().clickable { chooseLink = false; onLink(null) }.padding(vertical = 12.dp),
                        )
                    }
                    if (candidates.isNotEmpty()) item {
                        Text("Или это одно из ваших:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    items(candidates, key = { it.id }) { c ->
                        Text(c.name, modifier = Modifier.fillMaxWidth().clickable { chooseLink = false; onLink(c) }.padding(vertical = 10.dp))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { chooseLink = false }) { Text("Отмена") } },
        )
    }
}

private fun navigate(ctx: Context, p: MapPlace) = navigateTo(ctx, p.lat, p.lon, MapLogic.title(p))

internal fun navigateTo(ctx: Context, lat: Double, lon: Double, title: String) {
    val nav = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$lat,$lon"))
    val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lon?q=$lat,$lon(${Uri.encode(title)})"))
    runCatching { ctx.startActivity(nav) }.onFailure { runCatching { ctx.startActivity(geo) } }
}

private fun hasLocation(ctx: Context) =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

/** Для других экранов (форма заправки). */
fun hasLocationOf(ctx: Context) = hasLocation(ctx)
fun lastLocationOf(ctx: Context): Location? = lastLocation(ctx)

@SuppressLint("MissingPermission")
/** Только для робота: «телефон находится здесь». */
@Volatile internal var fakeLocation: Pair<Double, Double>? = null

private fun lastLocation(ctx: Context): Location? {
    fakeLocation?.let { (la, lo) -> return Location("robot").apply { latitude = la; longitude = lo } }
    if (!hasLocation(ctx)) return null
    val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    return listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
        .maxByOrNull { it.time }
}


// ======================= «Исправить» =======================

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun EditPlaceDialog(p: MapPlace, onDismiss: () -> Unit, onSend: suspend (PlaceEdit) -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(if (MapLogic.unnamed(p)) "" else p.name.ifBlank { p.brand }) }
    var phone by remember { mutableStateOf(p.phone) }
    var hours by remember { mutableStateOf(p.openingHours) }
    var services by remember { mutableStateOf(p.services.filter { it in MapLogic.editServices }.toSet()) }
    var fuels by remember { mutableStateOf(p.fuels.toSet()) }
    var report by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val edit = MapLogic.buildEdit(p, name, phone, hours, services, fuels, report, System.currentTimeMillis())
    val showServices = p.kind != "fuel" && p.kind != "charging" && p.kind != "border"

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.IconButton(onClick = onDismiss) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад")
                    }
                    Column {
                        Text("Исправить место", style = MaterialTheme.typography.titleLarge)
                        Text(MapLogic.title(p), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                    Text(
                        "Знаете это место? Поправьте — после проверки увидят все водители. Свою правку вы увидите сразу.",
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 12.dp),
                    )
                    OutlinedTextField(name, { name = it }, label = { Text("Название") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        supportingText = if (MapLogic.unnamed(p)) ({ Text("сейчас: без названия") }) else null)
                    OutlinedTextField(phone, { phone = it }, label = { Text("Телефон") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone))
                    OutlinedTextField(hours, { hours = it }, label = { Text("Часы работы") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        placeholder = { Text("например: Пн–Сб 8:00–19:00") })
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                        listOf("Круглосуточно", "Пн–Пт 9:00–18:00", "Пн–Сб 8:00–19:00").forEach { h ->
                            androidx.compose.material3.SuggestionChip(onClick = { hours = h }, label = { Text(h) })
                        }
                    }
                    if (showServices) {
                        Text("Что делают", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MapLogic.editServices.forEach { sv ->
                                FilterChip(selected = sv in services, onClick = { services = if (sv in services) services - sv else services + sv }, label = { Text(sv) })
                            }
                        }
                    }
                    if (p.kind == "fuel") {
                        Text("Какое топливо есть", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MapLogic.editFuels.forEach { f ->
                                FilterChip(selected = f in fuels, onClick = { fuels = if (f in fuels) fuels - f else fuels + f }, label = { Text(f) })
                            }
                        }
                    }
                    Text("Или сообщить", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MapLogic.reports.forEach { (id, t) ->
                            FilterChip(selected = report == id, onClick = { report = if (report == id) null else id }, label = { Text(t) })
                        }
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 12.dp)) }
                    Spacer(Modifier.size(16.dp))
                }
                Button(
                    enabled = !edit.isEmpty && !sending,
                    onClick = {
                        sending = true
                        error = null
                        scope.launch {
                            try { onSend(edit) } catch (e: MapException) { error = e.message } finally { sending = false }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(16.dp).height(50.dp),
                ) { Text(if (sending) "Отправляю…" else if (edit.isEmpty) "Ничего не изменено" else "Отправить") }
            }
        }
    }
}


// ======================= «Добавить место» =======================

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddPlaceDialog(
    lat: Double, lon: Double, kind0: String?, items: List<MapPlace>,
    onDismiss: () -> Unit, onEditExisting: (MapPlace) -> Unit, onSend: suspend (PlaceEdit) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val kinds = MapKinds.all.filter { it.id != "border" }
    var kind by remember { mutableStateOf(kind0?.takeIf { k -> kinds.any { it.id == k } }) }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var hours by remember { mutableStateOf("") }
    var services by remember { mutableStateOf(emptySet<String>()) }
    var fuels by remember { mutableStateOf(emptySet<String>()) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val dup = kind?.let { MapLogic.duplicateNear(items, it, lat, lon) }
    val showServices = kind != null && kind != "fuel" && kind != "charging"
    val ready = kind != null && name.trim().count { it.isLetter() } >= 2

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
                    Column {
                        Text("Новое место", style = MaterialTheme.typography.titleLarge)
                        Text("в отмеченной точке на карте", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                    Text(
                        "Нет места на карте? Добавьте — после проверки его увидят все водители. Вы увидите его сразу.",
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 10.dp),
                    )
                    Text("Что это", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(bottom = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        kinds.forEach { k -> FilterChip(selected = kind == k.id, onClick = { kind = k.id }, label = { Text(MapKinds.single(k.id)) }) }
                    }
                    dup?.let { (d, m) ->
                        Surface(
                            Modifier.padding(top = 10.dp).fillMaxWidth(), shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text("Рядом уже есть «${MapLogic.title(d)}» — $m м", fontWeight = FontWeight.SemiBold)
                                Text("Если это оно — лучше исправьте его, чтобы не было двух одинаковых точек.", style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = { onEditExisting(d) }) { Text("Исправить его") }
                            }
                        }
                    }
                    OutlinedTextField(name, { name = it }, label = { Text("Название") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        placeholder = { Text("например: Шиномонтаж на Болградской") })
                    OutlinedTextField(phone, { phone = it }, label = { Text("Телефон (если знаете)") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone))
                    OutlinedTextField(hours, { hours = it }, label = { Text("Часы работы (если знаете)") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                        listOf("Круглосуточно", "Пн–Пт 9:00–18:00", "Пн–Сб 8:00–19:00").forEach { h ->
                            androidx.compose.material3.SuggestionChip(onClick = { hours = h }, label = { Text(h) })
                        }
                    }
                    if (showServices) {
                        Text("Что делают", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MapLogic.editServices.forEach { sv ->
                                FilterChip(selected = sv in services, onClick = { services = if (sv in services) services - sv else services + sv }, label = { Text(sv) })
                            }
                        }
                    }
                    if (kind == "fuel") {
                        Text("Какое топливо есть", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MapLogic.editFuels.forEach { f ->
                                FilterChip(selected = f in fuels, onClick = { fuels = if (f in fuels) fuels - f else fuels + f }, label = { Text(f) })
                            }
                        }
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 12.dp)) }
                    Spacer(Modifier.size(16.dp))
                }
                Button(
                    enabled = ready && !sending,
                    onClick = {
                        sending = true
                        error = null
                        val k = kind ?: return@Button
                        val edit = PlaceEdit(
                            placeId = "", name = name.trim(), phone = phone.trim().ifBlank { null }, openingHours = hours.trim().ifBlank { null },
                            services = services.toList().sorted().takeIf { showServices && it.isNotEmpty() },
                            fuels = fuels.toList().sorted().takeIf { k == "fuel" && it.isNotEmpty() },
                            at = System.currentTimeMillis(), kind = k, lat = lat, lon = lon, newPlace = true,
                        )
                        scope.launch {
                            try { onSend(edit) } catch (e: MapException) { error = e.message } finally { sending = false }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(16.dp).height(50.dp),
                ) {
                    Text(
                        when {
                            sending -> "Отправляю…"
                            kind == null -> "Выберите, что это"
                            !ready -> "Впишите название"
                            else -> "Добавить на проверку"
                        }
                    )
                }
            }
        }
    }
}
