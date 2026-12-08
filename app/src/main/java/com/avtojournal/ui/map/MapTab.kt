package com.avtojournal.ui.map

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
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.avtojournal.data.Vehicle
import com.avtojournal.ui.Fmt
import com.avtojournal.ui.LocalAppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

/** Бесплатные карты OpenFreeMap на данных OpenStreetMap — без ключей и оплаты за просмотры. */
private const val MAP_STYLE = "https://tiles.openfreemap.org/styles/liberty"
private const val SRC_PLACES = "aj-places"
private const val SRC_ME = "aj-me"
private const val LAYER_DOTS = "aj-dots"

/**
 * Общая карта: всё для машины рядом. Точки — с нашего сервера, поверх — мои цены и визиты.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MapTab(vehicle: Vehicle?, records: List<CarRecord>, myPlaces: List<Place>, currency: String) {
    val ctx = LocalContext.current
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val api = remember { MapApi() }

    var kind by rememberSaveable { mutableStateOf<String?>(null) }       // null = все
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
    var loadJob by remember { mutableStateOf<Job?>(null) }

    // ---------- геолокация ----------
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.any { it }) lastLocation(ctx)?.let { me = it.latitude to it.longitude }
    }
    LaunchedEffect(Unit) {
        if (hasLocation(ctx)) lastLocation(ctx)?.let { me = it.latitude to it.longitude }
        else askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    LaunchedEffect(me, map) {
        val m = map ?: return@LaunchedEffect
        me?.let { (la, lo) ->
            m.cameraPosition = CameraPosition.Builder().target(LatLng(la, lo)).zoom(13.5).build()
            showMe(m, la, lo)
        }
    }

    // ---------- загрузка точек ----------
    fun reload() {
        loadJob?.cancel()
        loadJob = scope.launch {
            delay(250)
            loading = true
            error = null
            try {
                val kinds = kind?.let { listOf(it) }
                items = withContext(Dispatchers.IO) {
                    val b = bounds
                    if (listMode || b == null) {
                        val (la, lo) = me ?: center
                        api.nearby(la, lo, 15.0, kinds)
                    } else {
                        if (MapApi.bboxTooBig(b[0], b[1], b[2], b[3])) throw MapException("Приблизьте карту, чтобы увидеть места")
                        api.bbox(b[0], b[1], b[2], b[3], kinds)
                    }
                }
            } catch (e: MapException) {
                error = e.message
            } finally {
                loading = false
            }
        }
    }
    LaunchedEffect(kind, listMode, bounds, me) { reload() }

    // точки на карту
    LaunchedEffect(items, map, myPlaces, records) {
        val m = map ?: return@LaunchedEffect
        val style = m.style ?: return@LaunchedEffect
        val src = style.getSourceAs<GeoJsonSource>(SRC_PLACES) ?: return@LaunchedEffect
        src.setGeoJson(FeatureCollection.fromFeatures(items.map { p -> feature(p, myPlaces, records) }))
    }

    Column(Modifier.fillMaxSize()) {
        // ---------- фильтры по видам ----------
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilterChip(selected = kind == null, onClick = { kind = null }, label = { Text("Все") })
            MapKinds.all.take(7).forEach { k ->
                FilterChip(selected = kind == k.id, onClick = { kind = if (kind == k.id) null else k.id }, label = { Text(k.title) })
            }
            FilterChip(selected = kind == "border", onClick = { kind = if (kind == "border") null else "border" }, label = { Text("Граница") })
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (listMode) {
                PlaceList(
                    items, kind, vehicle, me ?: center, myPlaces, records, fuelFilter, serviceFilter, error, currency,
                    onFuel = { fuelFilter = if (fuelFilter == it) null else it },
                    onService = { serviceFilter = if (serviceFilter == it) null else it },
                    onOpen = { selected = it },
                )
            } else {
                MapLibreBox(
                    onReady = { m -> map = m },
                    onCamera = { s, w, n, e, la, lo -> bounds = doubleArrayOf(s, w, n, e); center = la to lo },
                    onPick = { id -> selected = items.firstOrNull { it.id == id } },
                )
                error?.let {
                    Surface(
                        Modifier.align(Alignment.TopCenter).padding(12.dp), shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.inverseSurface,
                    ) { Text(it, Modifier.padding(horizontal = 14.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.inverseOnSurface) }
                }
                SmallFloatingActionButton(
                    onClick = {
                        if (!hasLocation(ctx)) askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                        else lastLocation(ctx)?.let { me = it.latitude to it.longitude }
                            ?: Toast.makeText(ctx, "Местоположение пока неизвестно", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp),
                ) { Icon(Icons.Filled.MyLocation, "Я здесь") }
                Surface(
                    Modifier.align(Alignment.BottomStart).padding(12.dp), shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp,
                ) {
                    Text(
                        if (items.isEmpty()) "Мест не найдено" else "Мест: ${items.size} · OpenStreetMap",
                        Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            Surface(
                Modifier.align(Alignment.TopEnd).padding(10.dp).clip(RoundedCornerShape(10.dp)).clickable { listMode = !listMode },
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
                onLink = { existing ->
                    scope.launch {
                        val saved = container.repository.linkMapPlace(p, existing)
                        Toast.makeText(ctx, "«${saved.name}» — в моих местах", Toast.LENGTH_SHORT).show()
                    }
                },
            )
        }
    }
}

// ======================= Карта (MapLibre) =======================

@Composable
private fun MapLibreBox(onReady: (MapLibreMap) -> Unit, onCamera: (Double, Double, Double, Double, Double, Double) -> Unit, onPick: (String) -> Unit) {
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val view = remember {
        MapLibre.getInstance(ctx)
        MapView(ctx).apply {
            onCreate(Bundle())
            getMapAsync { m ->
                m.uiSettings.isRotateGesturesEnabled = false
                m.uiSettings.isTiltGesturesEnabled = false
                m.cameraPosition = CameraPosition.Builder().target(LatLng(DEFAULT_MAP_LAT, DEFAULT_MAP_LON)).zoom(12.5).build()
                m.setStyle(Style.Builder().fromUri(MAP_STYLE)) { style ->
                    addLayers(style)
                    onReady(m)
                    fun report() {
                        val b = m.projection.visibleRegion.latLngBounds
                        val t = m.cameraPosition.target ?: return
                        onCamera(b.latitudeSouth, b.longitudeWest, b.latitudeNorth, b.longitudeEast, t.latitude, t.longitude)
                    }
                    m.addOnCameraIdleListener { report() }
                    report()
                }
                m.addOnMapClickListener { ll ->
                    val pt = m.projection.toScreenLocation(ll)
                    val f = m.queryRenderedFeatures(android.graphics.RectF(pt.x - 24, pt.y - 24, pt.x + 24, pt.y + 24), LAYER_DOTS).firstOrNull()
                    val id = f?.getStringProperty("id")
                    if (id != null) {
                        onPick(id)
                        true
                    } else false
                }
            }
        }
    }
    DisposableEffect(lifecycle) {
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
            view.onPause(); view.onStop(); view.onDestroy()
        }
    }
    AndroidView({ view }, Modifier.fillMaxSize())
}

private fun hex(c: Long) = String.format("#%06X", c and 0xFFFFFF)

private fun addLayers(style: Style) {
    style.addSource(GeoJsonSource(SRC_PLACES))
    style.addSource(GeoJsonSource(SRC_ME))
    val colors = MapKinds.all.flatMap { listOf(Expression.literal(it.id), Expression.color(AColor.parseColor(hex(it.color)))) }
    style.addLayer(
        CircleLayer(LAYER_DOTS, SRC_PLACES).withProperties(
            PropertyFactory.circleRadius(Expression.switchCase(Expression.toBool(Expression.get("mine")), Expression.literal(9f), Expression.literal(7.5f))),
            PropertyFactory.circleColor(Expression.match(Expression.get("kind"), Expression.color(AColor.DKGRAY), *colors.toTypedArray())),
            PropertyFactory.circleStrokeColor(AColor.WHITE),
            PropertyFactory.circleStrokeWidth(2f),
        )
    )
    // подписи: моя цена на АЗС или название — на крупном масштабе
    style.addLayer(
        SymbolLayer("aj-labels", SRC_PLACES).withProperties(
            PropertyFactory.textField(Expression.get("label")),
            PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
            PropertyFactory.textSize(12f),
            PropertyFactory.textOffset(arrayOf(0f, -1.4f)),
            PropertyFactory.textColor(Expression.switchCase(Expression.toBool(Expression.get("mine")), Expression.color(AColor.parseColor("#1B7F3B")), Expression.color(AColor.parseColor("#344054")))),
            PropertyFactory.textHaloColor(AColor.WHITE),
            PropertyFactory.textHaloWidth(1.6f),
            PropertyFactory.textAllowOverlap(false),
            PropertyFactory.textOptional(true),
        ).withFilter(
            Expression.any(Expression.toBool(Expression.get("mine")), Expression.gte(Expression.zoom(), Expression.literal(14.5f)))
        )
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

private fun feature(p: MapPlace, mine: List<Place>, records: List<CarRecord>): Feature {
    val local = MapLogic.linkedPlace(p, mine)
    val price = if (p.kind == "fuel") MapLogic.myFuelPrice(local, records) else null
    return Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat)).apply {
        addStringProperty("id", p.id)
        addStringProperty("kind", p.kind)
        addBooleanProperty("mine", local != null)
        addStringProperty("label", price?.let { MapLogic.priceLabel(it.first) } ?: MapLogic.title(p))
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
    val k = MapKinds.of(kind)
    Box(Modifier.size(36.dp).clip(CircleShape).background(Color(k.color)), contentAlignment = Alignment.Center) {
        Text(k.short, color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
    }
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
                    .background(if (on) Color(0xFFE6F4EA) else MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

// ======================= Карточка места =======================

@Composable
private fun PlaceCard(p: MapPlace, me: Pair<Double, Double>?, myPlaces: List<Place>, records: List<CarRecord>, currency: String, onLink: (Place?) -> Unit) {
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
        if (p.address.isNotBlank()) Text(p.address, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
        Tags(p.fuels + p.services.filter { it != "круглосуточно" })
        price?.let { (pr, date) ->
            Text(
                "Ваша цена: ${MapLogic.priceLabel(pr)} $currency/л · ${Fmt.date(date)}, из чека",
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFFE6F4EA)).padding(10.dp),
            )
        }
        if (local != null && visits.first > 0 && p.kind != "fuel") {
            Text(
                "Мои визиты: ${visits.first} · ${Fmt.money(visits.second, currency)}",
                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp),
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
            TextButton(onClick = { Toast.makeText(ctx, "Исправления от водителей — в следующем обновлении", Toast.LENGTH_SHORT).show() }) {
                Text("Исправить")
            }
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

private fun navigate(ctx: Context, p: MapPlace) {
    val nav = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${p.lat},${p.lon}"))
    val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:${p.lat},${p.lon}?q=${p.lat},${p.lon}(${Uri.encode(MapLogic.title(p))})"))
    runCatching { ctx.startActivity(nav) }.onFailure { runCatching { ctx.startActivity(geo) } }
}

private fun hasLocation(ctx: Context) =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

@SuppressLint("MissingPermission")
private fun lastLocation(ctx: Context): Location? {
    if (!hasLocation(ctx)) return null
    val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    return listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
        .maxByOrNull { it.time }
}
