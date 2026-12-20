package com.avtojournal.ui.vehicle

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.avtojournal.data.CarDocument
import com.avtojournal.data.CarRecord
import com.avtojournal.data.CarRepository
import com.avtojournal.data.DAY_MS
import com.avtojournal.data.DueStatus
import com.avtojournal.data.Maintenance
import com.avtojournal.data.MaintenanceItem
import com.avtojournal.data.OdometerInfo
import com.avtojournal.data.OdometerReading
import com.avtojournal.data.PhotoStorage
import com.avtojournal.data.Vehicle
import com.avtojournal.data.now
import com.avtojournal.ui.Fmt
import com.avtojournal.data.Health
import com.avtojournal.ui.monthIn
import com.avtojournal.ui.StatusChip
import com.avtojournal.ui.StatusColors
import com.avtojournal.ui.LocalAppContainer
import kotlinx.coroutines.launch
import com.avtojournal.ui.appViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.util.Calendar

/** Машина в «Гараже» со сводкой. */
data class GarageItem(
    val vehicle: Vehicle,
    val odometer: Int,
    val monthTotal: Double,
    /** Самое срочное: «Масло через ~1 200 км». null — всё в порядке. */
    val nextDue: String?,
    val overdue: Boolean,
    val attention: Int,
    val overdueCount: Int = 0,
    /** Есть записи или регламент — можно честно сказать «всё в порядке». */
    val hasData: Boolean = false,
    val planEmpty: Boolean = false,
)

data class GarageState(val items: List<GarageItem>, val monthTotal: Double, val attention: Int) {
    val overdue get() = items.sumOf { it.overdueCount }
    val soon get() = attention - overdue
}

private fun monthStart(): Long = Calendar.getInstance().apply {
    set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

private data class Extra(
    val maintenance: List<MaintenanceItem>,
    val documents: List<CarDocument>,
    val readings: List<OdometerReading>,
)

class GarageViewModel(repo: CarRepository, private val unit: () -> String) : ViewModel() {
    private val extra = combine(
        repo.observeAllMaintenance(), repo.observeAllDocuments(), repo.observeAllReadings(),
    ) { m, d, o -> Extra(m, d, o) }

    val state = combine(repo.observeVehicles(), repo.observeAllRecords(), extra) { vehicles, records, ex ->
        build(vehicles, records, ex)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private fun build(vehicles: List<Vehicle>, records: List<CarRecord>, ex: Extra): GarageState {
        val t = now()
        val from = monthStart()
        val u = unit()
        val items = vehicles.map { v ->
            val recs = records.filter { it.vehicleId == v.id }
            val info = OdometerInfo.compute(v, recs, ex.readings.filter { it.vehicleId == v.id })
            val est = info.estimate(t)
            // Кандидаты «что скоро»: (порядок срочности, текст, просрочено)
            val due = ArrayList<Triple<Int, String, Boolean>>()
            ex.maintenance.filter { it.vehicleId == v.id }.forEach { m ->
                val d = Maintenance.due(m, est, t)
                if (d.status == DueStatus.SOON || d.status == DueStatus.OVERDUE) {
                    val over = d.status == DueStatus.OVERDUE
                    val km = d.kmLeft
                    val days = d.daysLeft
                    val text = when {
                        over -> "${m.title}: просрочено"
                        m.oneTime -> m.title
                        km != null && (days == null || km <= m.notifyKm) -> "${m.title} через ~${Fmt.number(km)} $u"
                        days != null -> "${m.title} ${com.avtojournal.data.HomeLogic.inDays(days)}"
                        else -> m.title
                    }
                    due += Triple(if (over) 0 else 2, text, over)
                }
            }
            ex.documents.filter { it.vehicleId == v.id }.forEach { doc ->
                val exp = doc.expiryDate ?: return@forEach
                val days = Math.floorDiv(exp - t, DAY_MS).toInt()
                if (days <= doc.notifyDays) {
                    val name = doc.title.ifBlank { doc.type }
                    due += Triple(if (days < 0) 0 else 1, if (days < 0) "$name: срок истёк" else "$name: ${com.avtojournal.data.HomeLogic.shortDays(days, exp)}", days < 0)
                }
            }
            val first = due.minByOrNull { it.first }
            GarageItem(
                vehicle = v,
                odometer = info.lastOdometer,
                monthTotal = recs.filter { it.date >= from }.sumOf { it.cost },
                nextDue = first?.second,
                overdue = first?.third ?: false,
                attention = due.size,
                overdueCount = due.count { it.third },
                hasData = recs.isNotEmpty() || ex.maintenance.any { it.vehicleId == v.id },
                planEmpty = ex.maintenance.none { it.vehicleId == v.id && it.enabled && !it.oneTime },
            )
        }
        return GarageState(items, items.sumOf { it.monthTotal }, items.sumOf { it.attention })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VehicleListScreen(onOpen: (String) -> Unit, onAdd: () -> Unit, onSettings: () -> Unit, onQuickStart: () -> Unit = {}) {
    val demoCtx = androidx.compose.ui.platform.LocalContext.current
    val demoContainer = LocalAppContainer.current
    val demoScope = androidx.compose.runtime.rememberCoroutineScope()
    var demoBusy by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val openDemo: () -> Unit = {
        if (!demoBusy) {
            demoBusy = true
            demoScope.launch {
                val ok = runCatching { com.avtojournal.backup.DemoCar.load(demoCtx, demoContainer.backup) }.isSuccess
                demoBusy = false
                android.widget.Toast.makeText(
                    demoCtx,
                    if (ok) "Демо-машина добавлена. Удалить её можно в Паспорте → Данные" else "Не удалось открыть демо",
                    android.widget.Toast.LENGTH_LONG,
                ).show()
            }
        }
    }
    val container = LocalAppContainer.current
    val vm = appViewModel { c -> GarageViewModel(c.repository) { c.settings.distanceUnit.value } }
    val state by vm.state.collectAsStateWithLifecycle()
    val currency by container.settings.currency.collectAsStateWithLifecycle()
    val unit by container.settings.distanceUnit.collectAsStateWithLifecycle()

    Scaffold { padding ->
        val st = state ?: return@Scaffold
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(start = 4.dp, top = 8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(Fmt.month(now()), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Гараж", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "Настройки") }
                }
            }
            if (st.items.isNotEmpty()) {
                item {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Потрачено ${monthIn(now())}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(Fmt.money(st.monthTotal, currency), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            if (st.items.size > 1) Text("на ${st.items.size} машины", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Box(Modifier.padding(horizontal = 12.dp).width(1.dp).height(44.dp).background(MaterialTheme.colorScheme.outlineVariant))
                        Column(Modifier.weight(1f)) {
                            Text("Требует внимания", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            when {
                                st.overdue > 0 -> {
                                    Text("${st.overdue} просрочено", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = StatusColors.fg(Health.OVERDUE), maxLines = 1)
                                    if (st.soon > 0) Text("+${st.soon} скоро", style = MaterialTheme.typography.bodySmall, color = StatusColors.fg(Health.SOON))
                                }
                                st.soon > 0 -> Text("${st.soon} скоро", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = StatusColors.fg(Health.SOON))
                                else -> Text("✓ всё в порядке", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = StatusColors.fg(Health.OK))
                            }
                        }
                    }
                }
            } else {
                item { EmptyGarage(onQuickStart, openDemo, demoBusy) }
            }
            items(st.items, key = { it.vehicle.id }) { item ->
                GarageCard(item, container.photos, currency, unit) { onOpen(item.vehicle.id) }
            }
            item {
                AddRowButton("Добавить автомобиль", onAdd, Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun EmptyGarage(onQuickStart: () -> Unit, onDemo: () -> Unit = {}, demoBusy: Boolean = false) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.DirectionsCar, null, Modifier.size(96.dp), tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
        Spacer(Modifier.height(16.dp))
        Text("Пока нет автомобилей", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            "Добавьте свой автомобиль, чтобы вести журнал ремонтов, ТО и расходов. " +
                "Если у вас есть резервная копия — загрузите её в Настройках.",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        androidx.compose.material3.Button(onClick = onQuickStart) { Text("Быстрый старт: 3 шага") }
        Spacer(Modifier.height(8.dp))
        androidx.compose.material3.OutlinedButton(onClick = onDemo, enabled = !demoBusy) {
            Text(if (demoBusy) "Загружаю демо…" else "Посмотреть на демо-машине")
        }
        Text(
            "Заполненный журнал для примера — потом его можно удалить.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
fun VehiclePhoto(vehicle: Vehicle, photos: PhotoStorage, size: Dp) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (vehicle.photoFile != null) {
            AsyncImage(
                model = photos.file(vehicle.photoFile),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                Icons.Filled.DirectionsCar, null,
                Modifier.size(size / 2),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun GarageCard(item: GarageItem, photos: PhotoStorage, currency: String, unit: String, onClick: () -> Unit) {
    val v = item.vehicle
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            VehiclePhoto(v, photos, 60.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(v.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = listOfNotNull(
                    v.plate.ifBlank { null },
                    if (item.odometer > 0) "${Fmt.number(item.odometer)} $unit" else null,
                ).joinToString(" · ").ifBlank {
                    listOf(v.brand, v.model).filter { it.isNotBlank() }.joinToString(" ")
                }
                if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // один цвет — одно состояние: красный — просрочено, оранжевый — скоро, зелёный — всё в порядке
                val chip: Pair<String, Health>? = when {
                    item.overdueCount > 1 -> "● ${item.overdueCount} просрочено" to Health.OVERDUE
                    item.overdueCount == 1 -> (item.nextDue ?: "● просрочено") to Health.OVERDUE
                    item.nextDue != null -> item.nextDue to Health.SOON
                    item.planEmpty -> "Регламент не заполнен" to Health.EMPTY
                    item.hasData -> "✓ Всё в порядке" to Health.OK
                    else -> null
                }
                chip?.let { (text, lv) -> StatusChip(text, lv, Modifier.padding(top = 6.dp)) }
            }
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 8.dp)) {
                Text(Fmt.money(item.monthTotal, currency), fontWeight = FontWeight.SemiBold)
                Text(monthIn(now()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
