package com.avtojournal.ui.parts

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.AlertDialog
import com.avtojournal.ui.kit.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import com.avtojournal.ui.kit.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.avtojournal.ui.kit.OutlinedButton
import com.avtojournal.ui.kit.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import com.avtojournal.ui.kit.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.collectAsState
import com.avtojournal.ui.Fmt
import com.avtojournal.data.MyPartRequest
import com.avtojournal.data.PartAnswer
import com.avtojournal.data.PartRequestBody
import com.avtojournal.data.PartRequestView
import com.avtojournal.data.PartsApi
import com.avtojournal.data.PartsLogic
import com.avtojournal.data.Vehicle
import com.avtojournal.ui.IconTile
import com.avtojournal.ui.LocalAppContainer
import com.avtojournal.ui.Palette
import com.avtojournal.ui.StatusColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

private val api = PartsApi()

/** JPEG до 1280 px по длинной стороне — магазину хватает, сеть не грузим. */
private fun compressPhoto(ctx: android.content.Context, uri: Uri): ByteArray? = runCatching {
    val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
    val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    val k = 1280f / maxOf(src.width, src.height)
    val bmp = if (k < 1f) Bitmap.createScaledBitmap(src, (src.width * k).toInt(), (src.height * k).toInt(), true) else src
    ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
}.getOrNull()

// ======================= Блок в разделе «Запчасти» =======================

/** Кнопка «Спросить у магазинов» и мои запросы. Видно, только если на сервере включено. */
@Composable
fun PartsShopsBlock(vehicleId: String, onAsk: () -> Unit, onOpen: (Long) -> Unit) {
    val c = LocalAppContainer.current
    val enabled by c.settings.partsEnabled.collectAsState()
    val pilot by c.settings.partsPilot.collectAsState()
    var mine by remember(vehicleId) { mutableStateOf<List<MyPartRequest>>(emptyList()) }
    var car by remember(vehicleId) { mutableStateOf("") }
    LaunchedEffect(vehicleId) {
        c.repository.getVehicle(vehicleId)?.let { v -> car = PartsLogic.carLine(PartsLogic.carInfo(v)).ifBlank { v.name } }
        withContext(Dispatchers.IO) {
            runCatching { api.features() }.onSuccess { c.settings.setPartsFeature(it.parts) }
            // только запросы этой машины
            if (c.settings.partsEnabled.value) runCatching { api.mine(vehicleId, c.settings.tgDeviceId, c.settings.tgSecret) }.onSuccess { mine = it }
        }
    }
    if (!enabled) return
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onAsk).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconTile(Icons.Filled.Storefront, Palette.parts, 40.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text("Спросить у магазинов", fontWeight = FontWeight.Bold)
                Text(
                    if (car.isNotBlank()) "для $car" else "цена и наличие у магазинов " + c.settings.partsCity.let { if (it == "Измаил") "Измаила" else it },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                )
            }
            if (pilot) PilotBadge()
        }
        mine.take(5).forEach { r ->
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(r.id) }.padding(start = 64.dp, end = 12.dp, top = 6.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(r.what, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    Text(Fmt.date(r.created_at), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    when {
                        r.state == "chosen" -> "выбрано ✓"
                        r.offers > 0 -> "предложений: ${r.offers} →"
                        r.state == "closed" -> "закрыт"
                        else -> "ждём ответы…"
                    },
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                    color = if (r.offers > 0 || r.state == "chosen") StatusColors.fg(com.avtojournal.data.Health.OK) else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PilotBadge() {
    Text(
        "Пилот · Измаил", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color(0xFF7C3AED),
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFF7C3AED).copy(alpha = 0.12f)).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

// ======================= Запрос =======================

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PartsAskScreen(vehicleId: String, initialWhat: String?, onBack: () -> Unit, onSent: (Long) -> Unit) {
    val c = LocalAppContainer.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var vehicle by remember { mutableStateOf<Vehicle?>(null) }
    LaunchedEffect(vehicleId) { vehicle = c.repository.getVehicle(vehicleId) }
    var what by rememberSaveable { mutableStateOf(initialWhat.orEmpty()) }
    var urgency by rememberSaveable { mutableStateOf("week") }
    var quality by rememberSaveable { mutableStateOf("any") }
    var withVin by rememberSaveable { mutableStateOf(false) }
    var photo by remember { mutableStateOf<ByteArray?>(null) }
    var busy by remember { mutableStateOf(false) }
    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = cameraUri
        if (ok && u != null) photo = compressPhoto(ctx, Uri.parse(u))
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) photo = compressPhoto(ctx, uri)
    }
    val pilot by c.settings.partsPilot.collectAsState()

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Найти запчасть") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
            actions = { if (pilot) Box(Modifier.padding(end = 12.dp)) { PilotBadge() } },
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                what, { what = it.take(200) }, label = { Text("Что нужно") },
                placeholder = { Text("Колодки тормозные передние") },
                modifier = Modifier.fillMaxWidth(), maxLines = 3,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = {
                    val u = c.photos.newCameraUri(); cameraUri = u.toString(); camera.launch(u)
                }) { Icon(Icons.Filled.CameraAlt, null, Modifier.size(18.dp)); Text("  Фото детали") }
                OutlinedButton(onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                    Icon(Icons.Filled.PhotoLibrary, null, Modifier.size(18.dp))
                }
                photo?.let { b ->
                    val bmp = remember(b) { BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() }
                    if (bmp != null) Image(bmp, null, Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).clickable { photo = null }, contentScale = ContentScale.Crop)
                }
            }
            Text("Когда нужно", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(urgency == "today", { urgency = "today" }, { Text("Сегодня") })
                FilterChip(urgency == "week", { urgency = "week" }, { Text("В течение недели") })
            }
            Text("Какую", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(quality == "any", { quality = "any" }, { Text("Любую") })
                FilterChip(quality == "orig", { quality = "orig" }, { Text("Оригинал") })
                FilterChip(quality == "cheap", { quality = "cheap" }, { Text("Аналог подешевле") })
            }
            vehicle?.let { v ->
                val car = PartsLogic.carInfo(v)
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp)
                ) {
                    Text("Магазины увидят машину", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(PartsLogic.carLine(car).ifBlank { v.name }, fontWeight = FontWeight.SemiBold)
                    Text("Ваш телефон и имя магазины не видят", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (v.vin.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { withVin = !withVin }) {
                        Checkbox(withVin, { withVin = it })
                        Text("Показать VIN — подберут точнее", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            val shops = c.settings.partsShops
            Text(
                "Получат магазины ${if (c.settings.partsCity == "Измаил") "Измаила" else c.settings.partsCity}" + (if (shops > 0) ": $shops" else "") + " · обычно отвечают за 15–40 мин",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = {
                    val v = vehicle ?: return@Button
                    busy = true
                    scope.launch {
                        val body = PartRequestBody(
                            what = what.trim(), urgency = urgency, quality = quality, car = PartsLogic.carInfo(v),
                            vin = v.vin.takeIf { withVin && it.isNotBlank() },
                            photo_b64 = photo?.let { Base64.encodeToString(it, Base64.NO_WRAP) },
                            vehicle = vehicleId,
                        )
                        val res = withContext(Dispatchers.IO) { runCatching { api.create(body, c.settings.tgDeviceId, c.settings.tgSecret) } }
                        busy = false
                        res.onSuccess { onSent(it.id) }
                            .onFailure { Toast.makeText(ctx, it.message ?: "Не отправилось", Toast.LENGTH_LONG).show() }
                    }
                },
                enabled = !busy && vehicle != null && (what.trim().length >= 3 || photo != null),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                else Text("Спросить у магазинов", fontWeight = FontWeight.Bold)
            }
        }
    }
}

// ======================= Ответы =======================

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PartsRequestScreen(vehicleId: String, requestId: Long, onBack: () -> Unit, onOpenRecord: (String) -> Unit) {
    val c = LocalAppContainer.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var view by remember { mutableStateOf<PartRequestView?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableStateOf(0) }
    var chooseFor by remember { mutableStateOf<PartAnswer?>(null) }
    var sort by rememberSaveable { mutableStateOf(0) }
    val here = remember { com.avtojournal.ui.map.lastLocationOf(ctx) }

    LaunchedEffect(requestId, tick) {
        // пока запрос открыт — обновляем раз в 20 секунд
        while (true) {
            val r = withContext(Dispatchers.IO) { runCatching { api.view(requestId, c.settings.tgDeviceId, c.settings.tgSecret) } }
            r.onSuccess { view = it; error = null }.onFailure { error = it.message }
            if (view?.state != "open") break
            delay(20_000)
        }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(view?.what ?: "Запрос", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
        )
    }) { pad ->
        val v = view
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (v == null) {
                Text(error ?: "Загружаю…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }
            val offers = v.answers.filter { it.status != "none" }
            val chosen = v.answers.firstOrNull { it.chosen }
            Text(
                if (chosen != null) "Выбрано: ${chosen.shop.name}"
                else "Ответили ${v.answered} из ${v.shops_total}" + if (v.answered < v.shops_total && v.state == "open") " · ещё ждём ${v.shops_total - v.answered}" else "",
                fontWeight = FontWeight.Bold,
            )
            Text("Запрос отправлен ${Fmt.dateTime(v.created_at)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (chosen != null) ChosenCard(chosen, v, vehicleId, onOpenRecord, onRate = { ok ->
                scope.launch {
                    withContext(Dispatchers.IO) { runCatching { api.rate(chosen.id, ok, c.settings.tgDeviceId, c.settings.tgSecret) } }
                    tick++
                }
            })
            if (offers.isEmpty() && v.state == "open") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("  Ждём ответы магазинов — обычно 15–40 минут. Можно закрыть экран.", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (chosen == null && offers.size > 1) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(sort == 0, { sort = 0 }, { Text("Все · ${offers.size}") })
                    FilterChip(sort == 1, { sort = 1 }, { Text("Дешевле") })
                    FilterChip(sort == 2, { sort = 2 }, { Text("Оригинал") })
                }
            }
            if (chosen == null) {
                val groups = PartsLogic.byShop(v.answers)
                val grades = groups.flatMap { PartsLogic.grades(it).entries }.associate { it.key to it.value }
                when (sort) {
                    1 -> offers.sortedBy { it.price ?: Double.MAX_VALUE }.forEach { a ->
                        ShopCard(listOf(a), grades, here?.latitude, here?.longitude) { chooseFor = it }
                    }
                    2 -> {
                        val orig = offers.filter { grades[it.id] == PartsLogic.Grade.ORIG }
                        if (orig.isEmpty()) Text("Оригинал пока никто не предложил", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        orig.sortedBy { it.price ?: Double.MAX_VALUE }.forEach { a -> ShopCard(listOf(a), grades, here?.latitude, here?.longitude) { chooseFor = it } }
                    }
                    else -> groups.forEach { g -> ShopCard(g, grades, here?.latitude, here?.longitude) { chooseFor = it } }
                }
            }
            v.answers.filter { it.status == "none" }.forEach { a ->
                Text("«${a.shop.name}» — нет в наличии", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (v.state == "open" && chosen == null) TextButton(onClick = {
                scope.launch {
                    withContext(Dispatchers.IO) { runCatching { api.close(v.id, c.settings.tgDeviceId, c.settings.tgSecret) } }
                    onBack()
                }
            }) { Text("Больше не нужно — закрыть запрос") }
        }
    }

    chooseFor?.let { a ->
        var name by remember { mutableStateOf(c.settings.partsName) }
        var phone by remember { mutableStateOf(c.settings.partsPhone) }
        var busy by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { chooseFor = null },
            title = { Text("Беру у «${a.shop.name}»") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Магазин отложит деталь. Имя и телефон увидит только этот магазин — по желанию.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(name, { name = it.take(40) }, label = { Text("Имя") }, singleLine = true)
                    OutlinedTextField(
                        phone, { phone = it.filter { ch -> ch.isDigit() || ch in "+ ()-" }.take(20) }, label = { Text("Телефон") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    )
                }
            },
            confirmButton = {
                Button(enabled = !busy, onClick = {
                    busy = true
                    c.settings.partsName = name.trim(); c.settings.partsPhone = phone.trim()
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { runCatching { api.choose(a.id, name.trim(), phone.trim(), c.settings.tgDeviceId, c.settings.tgSecret) } }
                        busy = false
                        r.onSuccess { chooseFor = null; tick++ }
                            .onFailure { Toast.makeText(ctx, it.message ?: "Не отправилось", Toast.LENGTH_LONG).show() }
                    }
                }) { Text("Отложите") }
            },
            dismissButton = { TextButton(onClick = { chooseFor = null }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun ShopActions(s: com.avtojournal.data.ShopInfo) {
    val ctx = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (s.phone.isNotBlank()) OutlinedButton(onClick = {
            runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + s.phone.filter { it.isDigit() || it == '+' }))) }
        }) { Icon(Icons.Filled.Phone, null, Modifier.size(16.dp)); Text(" Позвонить") }
        if (s.lat != null && s.lon != null || s.address.isNotBlank()) OutlinedButton(onClick = {
            val q = if (s.lat != null && s.lon != null) "${s.lat},${s.lon}(${Uri.encode(s.name)})" else Uri.encode(s.address)
            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$q"))) }
        }) { Icon(Icons.Filled.Directions, null, Modifier.size(16.dp)); Text(" Маршрут") }
    }
}

/** Магазин и его варианты (до 3): цена, бренд, пометка, «Беру» у каждого. */
@Composable
private fun ShopCard(variants: List<PartAnswer>, grades: Map<Long, PartsLogic.Grade>, lat: Double?, lon: Double?, onChoose: (PartAnswer) -> Unit) {
    val shop = variants.first().shop
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Filled.Storefront, Palette.parts, 36.dp)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(shop.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val dist = PartsLogic.distanceKm(lat, lon, shop)
                val info = listOfNotNull(PartsLogic.ratingText(shop).ifBlank { null }, dist?.let { "${Fmt.decimal(it)} км" }).joinToString(" · ")
                if (info.isNotBlank()) Text("⭐ $info", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        variants.forEach { a ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        grades[a.id]?.let { GradeBadge(it) }
                        Text(a.note.ifBlank { "деталь" }, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        PartsLogic.statusText(a) + if (a.auto) " · по прайсу" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (a.status == "have") StatusColors.fg(com.avtojournal.data.Health.OK) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(a.price?.let { Fmt.money(it, "₴") } ?: "—", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 8.dp))
                OutlinedButton(onClick = { onChoose(a) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp)) { Text("Беру") }
            }
        }
        ShopActions(shop)
    }
}

@Composable
private fun GradeBadge(g: PartsLogic.Grade) {
    val col = when (g) {
        PartsLogic.Grade.ECO -> Color(0xFF0369A1)
        PartsLogic.Grade.MID -> Color(0xFF64748B)
        PartsLogic.Grade.PREMIUM -> Color(0xFFB45309)
        PartsLogic.Grade.ORIG -> Color(0xFF7C3AED)
    }
    Text(
        g.title, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = col,
        modifier = Modifier.padding(end = 6.dp).clip(RoundedCornerShape(6.dp)).background(col.copy(alpha = 0.13f)).padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

@Composable
private fun ChosenCard(a: PartAnswer, v: PartRequestView, vehicleId: String, onOpenRecord: (String) -> Unit, onRate: (Boolean) -> Unit) {
    val c = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val ok = com.avtojournal.data.Health.OK
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(StatusColors.bg(ok)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("✓ Отложено для вас", fontWeight = FontWeight.Bold, color = StatusColors.fg(ok))
        Text(listOfNotNull(a.note.ifBlank { null }, a.price?.let { Fmt.money(it, "₴") }).joinToString(" — "), fontWeight = FontWeight.SemiBold)
        Text(listOf(a.shop.name, a.shop.address).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
        ShopActions(a.shop)
        OutlinedButton(onClick = {
            scope.launch {
                val odo = withContext(Dispatchers.IO) { runCatching { c.repository.getRecords(vehicleId).mapNotNull { it.odometer }.maxOrNull() }.getOrNull() }
                val (rec, part) = PartsLogic.toRecord(vehicleId, v.what, a, odo)
                c.repository.saveRecord(rec, emptyList(), emptyList(), listOf(part), emptyList())
                onOpenRecord(rec.id)
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("+ Добавить в журнал") }
        Text("Деталь, бренд, артикул, цена и магазин подставятся сами", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (a.price_ok == null) {
            Text("Цена совпала?", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onRate(true) }) { Text("Да") }
                OutlinedButton(onClick = { onRate(false) }) { Text("Нет, дороже") }
            }
            Text("Так другие водители видят, кому можно верить", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else Text(if (a.price_ok == true) "Спасибо! Цена совпала 👍" else "Спасибо, учтём в рейтинге", style = MaterialTheme.typography.bodySmall)
    }
}
