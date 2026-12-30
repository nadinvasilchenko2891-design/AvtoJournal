package com.avtojournal.ui.vehicle

import androidx.compose.foundation.layout.offset
import com.avtojournal.ui.kit.softCard
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CarRepair
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import com.avtojournal.ui.kit.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import com.avtojournal.ui.kit.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import com.avtojournal.ui.kit.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import com.avtojournal.ui.kit.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import com.avtojournal.data.CarDocument
import com.avtojournal.data.CarRecord
import com.avtojournal.data.DAY_MS
import com.avtojournal.data.DueStatus
import com.avtojournal.data.Maintenance
import com.avtojournal.data.MaintenanceItem
import com.avtojournal.data.OdometerInfo
import com.avtojournal.data.PartWithRecord
import com.avtojournal.data.RecordType
import com.avtojournal.data.TireSet
import com.avtojournal.data.Vehicle
import com.avtojournal.data.now
import com.avtojournal.ui.ConfirmDialog
import com.avtojournal.ui.DateTimeRow
import com.avtojournal.ui.Fmt
import com.avtojournal.ui.LocalAppContainer
import com.avtojournal.ui.PhotoViewerDialog
import com.avtojournal.ui.appViewModel
import com.avtojournal.ui.color
import com.avtojournal.ui.icon
import com.avtojournal.ui.parseInt
import com.avtojournal.ui.report.ReportDialog
import com.avtojournal.ui.AutoSizeText
import com.avtojournal.ui.recordMoney
import com.avtojournal.data.Period
import androidx.compose.ui.unit.sp


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VehicleDetailScreen(
    vehicleId: String,
    onBack: () -> Unit,
    onEdit: (focus: String?) -> Unit,
    onAddRecord: (type: String) -> Unit,
    onAddStock: () -> Unit = {},
    onDraft: (com.avtojournal.data.Draft) -> Unit = {},
    onOpenRecord: (String) -> Unit,
    onOpenDocument: (String?) -> Unit,
    onNavSettings: () -> Unit,
    onAskParts: (String?) -> Unit = {},
    onOpenPartsRequest: (Long) -> Unit = {},
    onMasters: () -> Unit = {},
    onOpenMaster: (Long) -> Unit = {},
    onOpenBooking: (Long) -> Unit = {},
    onOpenPlace: (String) -> Unit = {},
    onOpenMaps: (pick: Boolean) -> Unit = {},
    onSettings: () -> Unit = {},
    onTelegram: () -> Unit = {},
) {
    val container = LocalAppContainer.current
    // V28: кнопка «?» — короткие экскурсии по разделам машины
    val G = com.avtojournal.ui.tour.Guide
    var topicsSheet by remember { mutableStateOf(false) }
    var guideDone by remember { mutableStateOf(container.settings.guideDone) }
    val vm = appViewModel { VehicleDetailViewModel(it.repository, vehicleId) }
    val vehicle by vm.vehicle.collectAsStateWithLifecycle()
    // незаконченные записи (V41): своей машины — первыми, чужие — с названием машины
    val allDrafts by container.drafts.all.collectAsStateWithLifecycle()
    val carNames by androidx.compose.runtime.remember { container.repository.observeVehicles() }.collectAsStateWithLifecycle(emptyList())
    val drafts = allDrafts.filter { d -> carNames.any { it.id == d.vehicleId } }.sortedByDescending { it.vehicleId == vehicleId }
    val records by vm.records.collectAsStateWithLifecycle()
    val photoCounts by vm.photoCounts.collectAsStateWithLifecycle()
    val maintenance by vm.maintenance.collectAsStateWithLifecycle()
    val documents by vm.documents.collectAsStateWithLifecycle()
    val tires by vm.tires.collectAsStateWithLifecycle()
    val readings by vm.readings.collectAsStateWithLifecycle()
    val parts by vm.parts.collectAsStateWithLifecycle()
    val odo by vm.odometer.collectAsStateWithLifecycle()
    val currency by container.settings.currency.collectAsStateWithLifecycle()
    val myPlaces by remember { container.repository.observePlaces() }.collectAsStateWithLifecycle(initialValue = emptyList())
    val unit by container.settings.distanceUnit.collectAsStateWithLifecycle()
    val slotNames by container.settings.navSlots.collectAsStateWithLifecycle()
    val slots = CarSection.slots(slotNames)

    var sectionName by rememberSaveable { mutableStateOf<String?>(null) }
    val section = sectionName?.let { CarSection.of(it) } ?: slots.firstOrNull { it != CarSection.MENU } ?: CarSection.HOME
    androidx.compose.runtime.SideEffect { com.avtojournal.CrashLog.screen = "машина · " + section.title }
    val complaints by vm.complaints.collectAsStateWithLifecycle()
    var planPageName by rememberSaveable { mutableStateOf(PlanPage.MAINTENANCE.name) }
    // вкладки разделов; если в ячейке панели стоял старый раздел («Шины»), открываем его вкладку
    var passportPageName by rememberSaveable { mutableStateOf(com.avtojournal.data.NavSlots.startPage(slotNames, "PASSPORT") ?: PassportPage.DATA.name) }
    var statsPageName by rememberSaveable { mutableStateOf(com.avtojournal.data.NavSlots.startPage(slotNames, "STATS") ?: Period.MONTH.name) }
    var situationPageName by rememberSaveable { mutableStateOf(com.avtojournal.data.NavSlots.startPage(slotNames, "SITUATIONS") ?: SituationPage.INSPECTION.name) }
    var addSheet by remember { mutableStateOf(false) }
    var editComplaint by remember { mutableStateOf<com.avtojournal.data.Complaint?>(null) }
    var oilDialog by remember { mutableStateOf(false) }
    var costDialog by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(vehicleId) { container.settings.lastVehicleId = vehicleId }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showReport by remember { mutableStateOf(false) }
    var showTransfer by remember { mutableStateOf(false) }
    var showOdometer by remember { mutableStateOf(false) }
    var viewPhoto by remember { mutableStateOf(false) }
    var editMaintenance by remember { mutableStateOf<MaintenanceItem?>(null) }
    var editTire by remember { mutableStateOf<TireSet?>(null) }

    val v = vehicle
    val menuInBar = CarSection.MENU in slots
    val foreignSymbol: (String) -> String = { container.settings.symbolOf(it) }

    // путь по разделам: «Назад» возвращает в предыдущий раздел, в Гараж — только с главного
    var history by rememberSaveable { mutableStateOf("") }
    fun select(s: CarSection) {
        // вкладки нижней панели — «плоские» (назад → главная машины); разделы из меню и ссылки — запоминаем, откуда пришли
        history = if (s in slots) "" else if (s != section) (history.split(',').filter { it.isNotBlank() } + section.name).takeLast(20).joinToString(",") else history
        sectionName = s.name
        if (s != CarSection.JOURNAL) { searching = false; query = "" }
    }
    val home = slots.firstOrNull { it != CarSection.MENU } ?: CarSection.HOME
    fun goBack() {
        if (searching) { searching = false; query = ""; return }
        val stack = history.split(',').filter { it.isNotBlank() }.toMutableList()
        while (stack.isNotEmpty()) {
            val prev = CarSection.of(stack.removeAt(stack.lastIndex))
            if (prev != null && prev != section && prev != CarSection.MENU) {
                history = stack.joinToString(",")
                sectionName = prev.name
                return
            }
        }
        history = ""
        if (section != home) { sectionName = home.name; return }
        onBack()
    }
    androidx.activity.compose.BackHandler(enabled = true) { if (G.active) G.stop() else goBack() }
    // каждый шаг экскурсии открывает свой раздел (и вкладку в нём)
    LaunchedEffect(G.topic, G.step) {
        val st = G.current ?: return@LaunchedEffect
        if (G.vehicleId != vehicleId || st.screen != com.avtojournal.ui.tour.GuideScreen.CAR) return@LaunchedEffect
        val sec = st.section?.let { n -> CarSection.entries.firstOrNull { it.name == n } } ?: return@LaunchedEffect
        st.page?.let { pg ->
            when (sec) {
                CarSection.MAINTENANCE -> planPageName = pg
                CarSection.PASSPORT -> passportPageName = pg
                CarSection.STATS -> statsPageName = pg
                CarSection.SITUATIONS -> situationPageName = pg
                else -> {}
            }
        }
        sectionName = sec.name
    }
    // что включено на сервере (магазины, мастера) — тихо, без ошибок на экране
    val mastersOn by container.settings.mastersEnabled.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { com.avtojournal.data.MastersApi().features() }.onSuccess {
                container.settings.setPartsFeature(it.parts); container.settings.setMastersFeature(it.masters)
            }
        }
    }
    // отметки мастеров «Готово» и «рекомендовано мастером» — только если Telegram подключён
    val tgLinked by container.settings.tgName.collectAsStateWithLifecycle()
    val tgEvery by container.settings.tgEveryDays.collectAsStateWithLifecycle()
    val abUri by container.settings.autoBackupUri.collectAsStateWithLifecycle()
    val cloudId by container.settings.cloudProviderId.collectAsStateWithLifecycle()
    val stepsHidden by container.settings.firstStepsHidden.collectAsStateWithLifecycle()
    var toImport by remember { mutableStateOf<List<com.avtojournal.data.Booking>>(emptyList()) }
    var masterRecs by remember { mutableStateOf<List<com.avtojournal.data.MasterRec>>(emptyList()) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(mastersOn, tgLinked) {
        if (!mastersOn || tgLinked == null) return@LaunchedEffect
        val api = com.avtojournal.data.MastersApi()
        val s = container.settings
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { api.mine(vehicleId, s.tgDeviceId, s.tgSecret) }.onSuccess { toImport = com.avtojournal.data.MastersLogic.toImport(it, s.importedBookings) }
            runCatching { api.recommendations(vehicleId, s.tgDeviceId, s.tgSecret) }.onSuccess { masterRecs = it }
        }
    }

    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }
    /** Скрыть пункт плана и несколько секунд предлагать «Отменить» — на случай промаха. */
    fun hidePlanItem(item: MaintenanceItem) {
        vm.saveMaintenance(item.copy(enabled = false))
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar("Пункт скрыт", actionLabel = "Отменить", duration = androidx.compose.material3.SnackbarDuration.Short)
            if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) vm.saveMaintenance(item.copy(enabled = true))
        }
    }

    Scaffold(
        // тёмная строка в обеих темах, «Отменить» — голубым, а не сиреневым по умолчанию
        snackbarHost = {
            androidx.compose.material3.SnackbarHost(snackbar) {
                androidx.compose.material3.Snackbar(
                    it, shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    containerColor = androidx.compose.ui.graphics.Color(0xFF22314A), contentColor = androidx.compose.ui.graphics.Color.White,
                    actionColor = androidx.compose.ui.graphics.Color(0xFF9CC2FF),
                )
            }
        },
        topBar = {
            TopAppBar(
                title = {
                    if (searching && section == CarSection.JOURNAL) {
                        OutlinedTextField(
                            value = query, onValueChange = { query = it },
                            placeholder = { Text("Поиск по журналу") }, singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else if (section == CarSection.JOURNAL || section == CarSection.HOME) {
                        Text(v?.name ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else {
                        Column {
                            com.avtojournal.ui.AutoSizeText(section.full, style = MaterialTheme.typography.titleLarge, minSize = 13.sp)
                            Text(
                                v?.name ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = { IconButton(onClick = { goBack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
                actions = {
                    IconButton(onClick = { guideDone = container.settings.guideDone; topicsSheet = true }) {
                        Box(
                            Modifier.size(30.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, androidx.compose.foundation.shape.CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { Text("?", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
                    }
                    if (section == CarSection.JOURNAL) {
                        IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                            Icon(if (searching) Icons.Filled.Close else Icons.Filled.Search, "Поиск")
                        }
                    }
                    if (!searching && !menuInBar) {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.Menu, "Ещё") }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            CarBottomBar(
                slots = slots, selected = section,
                onSelect = { if (it == CarSection.MENU) menu = true else select(it) },
                onAdd = { addSheet = true },
            )
        },
    ) { padding ->
        if (v == null) return@Scaffold
        Column(Modifier.padding(padding).fillMaxSize()) {
          // подсказка при первом входе в раздел (V28-9)
          val hintsSeen by container.settings.hintsSeen.collectAsStateWithLifecycle()
          if (!G.active && section.name !in hintsSeen) com.avtojournal.ui.tour.Guides.hint(section.name)?.let { (text, topic) ->
              com.avtojournal.ui.tour.SectionHint(
                  text,
                  onOk = { container.settings.setHintSeen(section.name) },
                  onMore = {
                      container.settings.setHintSeen(section.name)
                      if (topic != null) G.start(topic, vehicleId) else { guideDone = container.settings.guideDone; topicsSheet = true }
                  },
              )
          }
          toImport.firstOrNull()?.let { b ->
            MasterDoneBanner(b, toImport.size,
                onAdd = {
                    scope.launch {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.avtojournal.ui.masters.MasterImport.run(container, vehicleId, b) }
                        toImport = toImport.drop(1)
                    }
                },
                onOpen = { onOpenBooking(b.id) },
            )
          }
          Box(Modifier.weight(1f).fillMaxSize()) {
            when (section) {
                CarSection.HOME -> {
                    val range = remember(v, records, odo) { com.avtojournal.data.Range.estimate(v, records, odo) }
                    val signals = remember(v, records, parts, odo, range) {
                        com.avtojournal.data.Signals.build(v, records, parts, odo, range, unit, { Fmt.decimal(it) })
                    }
                    HomeTab(
                        drafts = drafts, draftCar = { d -> if (d.vehicleId == vehicleId) null else carNames.firstOrNull { it.id == d.vehicleId }?.name },
                        onDraft = onDraft,
                        vehicle = v, odo = odo, range = range, signals = signals,
                        soon = soonItems(maintenance, documents, odo.lastOdometer, unit),
                        maybe = remember(maintenance, odo) { com.avtojournal.data.OdometerAsk.maybe(maintenance, odo) },
                        openComplaints = complaints.count { !it.resolved },
                        hasRecords = records.isNotEmpty(), unit = unit,
                        health = remember(maintenance, documents, odo.lastOdometer, records.isNotEmpty()) {
                            com.avtojournal.data.HomeLogic.health(maintenance, documents, odo.lastOdometer, records.isNotEmpty(), unit)
                        },
                        docs = remember(documents) { com.avtojournal.data.HomeLogic.documents(documents) },
                        month = remember(records, readings) { com.avtojournal.data.MonthSummaries.build(records, readings, 0) },
                        consumption = remember(records) { com.avtojournal.data.Fuel.stats(records, 0).avgConsumption },
                        recent = remember(records) { records.sortedByDescending { it.date }.take(3) },
                        kmPerMonth = remember(records, readings, odo) {
                            val first = (records.filter { it.odometer != null }.map { it.date } + readings.map { it.date } +
                                listOfNotNull(v.createdAt.takeIf { v.initialOdometer != null })).minOrNull()
                            com.avtojournal.data.HomeLogic.kmPerMonth(odo.kmPerDay, first, odo.lastDate)
                        },
                        currency = currency, symbolOf = foreignSymbol,
                        onJournal = { select(CarSection.JOURNAL) },
                        onOpenRecord = onOpenRecord,
                        onPhoto = { if (v.photoFile != null) viewPhoto = true },
                        onOdometer = { showOdometer = true },
                        onTank = { onEdit(PassportFocus.TANK) },
                        onSoon = { if (it == CarSection.STATS) statsPageName = Period.ALL.name; select(it) },
                        onComplaints = { planPageName = PlanPage.COMPLAINTS.name; select(CarSection.MAINTENANCE) },
                        firstSteps = if (stepsHidden || records.isEmpty()) null else com.avtojournal.data.FirstStepsLogic.build(
                            hasPlan = maintenance.isNotEmpty(), hasDocument = documents.isNotEmpty(),
                            backupOn = abUri != null || cloudId != null || (tgLinked != null && tgEvery > 0),
                            telegramOn = tgLinked != null,
                        ),
                        onFirstStep = { st ->
                            when (st) {
                                com.avtojournal.data.FirstStep.PLAN -> { planPageName = PlanPage.MAINTENANCE.name; select(CarSection.MAINTENANCE) }
                                com.avtojournal.data.FirstStep.DOCUMENT -> onOpenDocument(null)
                                com.avtojournal.data.FirstStep.BACKUP -> onSettings()
                                com.avtojournal.data.FirstStep.TELEGRAM -> onTelegram()
                            }
                        },
                        onHideFirstSteps = { container.settings.setFirstStepsHidden() },
                    )
                }
                CarSection.JOURNAL -> JournalTab(
                    records = records, photoCounts = photoCounts, parts = parts, query = query,
                    currency = currency, unit = unit, symbolOf = foreignSymbol,
                    onOpenRecord = onOpenRecord,
                    onMonth = { statsPageName = Period.MONTH.name; select(CarSection.STATS) },
                )
                CarSection.MAINTENANCE -> Column {
                    val page = PlanPage.valueOf(planPageName)
                    PlanHeader(page, complaints.count { !it.resolved }) { planPageName = it.name }
                    Box(Modifier.weight(1f)) {
                        when (page) {
                            PlanPage.MAINTENANCE -> Column {
                              if (masterRecs.isNotEmpty()) MasterRecCards(masterRecs,
                                  onBook = { onOpenMaster(it.master_id) },
                                  onAsk = { onAskParts(it.text) },
                                  onDismiss = { r ->
                                      masterRecs = masterRecs - r
                                      scope.launch { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                          runCatching { com.avtojournal.data.MastersApi().dismissRec(r.id, container.settings.tgDeviceId, container.settings.tgSecret) } } }
                                  })
                              Box(Modifier.weight(1f)) { MaintenanceTab(
                                items = maintenance, odometer = odo.lastOdometer, unit = unit,
                                odometerNote = if (odo.hasData && odo.daysAgo() > 0) "Сроки — от ${Fmt.number(odo.lastOdometer)} $unit, вписан ${com.avtojournal.data.OdometerAsk.ago(odo.daysAgo())}" else null,
                                onOdometer = { showOdometer = true },
                                onEdit = { editMaintenance = it },
                                onHide = { hidePlanItem(it) },
                                onRestore = { vm.saveMaintenance(it.copy(enabled = true)) },
                                onToggleDone = { vm.saveMaintenance(it.copy(done = !it.done)) },
                                onTemplate = { vm.addTemplate() },
                                onAdd = { editMaintenance = MaintenanceItem(vehicleId = vehicleId, title = "") },
                                recommended = if (maintenance.none { !it.oneTime }) com.avtojournal.data.Recommendations.forVehicle(maintenance) else emptyList(),
                                onRecommended = { r ->
                                    editMaintenance = MaintenanceItem(vehicleId = vehicleId, title = r.title, intervalKm = r.km, intervalMonths = r.months)
                                },
                            ) }
                            }
                            PlanPage.BUDGET -> {
                                val b = remember(maintenance, documents, records, odo) {
                                    com.avtojournal.data.Budgets.build(maintenance, documents, records, odo)
                                }
                                BudgetView(b, currency) { planPageName = PlanPage.MAINTENANCE.name }
                            }
                            PlanPage.COMPLAINTS -> ComplaintsView(
                                complaints, unit,
                                onAdd = { editComplaint = com.avtojournal.data.Complaint(vehicleId = vehicleId, text = "", odometer = odo.enteredToday()) },
                                onEdit = { editComplaint = it },
                            )
                        }
                    }
                }
                CarSection.PASSPORT -> Column {
                    val page = PassportPage.valueOf(passportPageName)
                    SubTabs(PassportPage.entries.map { it.title }, page.ordinal) { passportPageName = PassportPage.entries[it].name }
                    Box(Modifier.weight(1f)) {
                        when (page) {
                            PassportPage.DATA -> PassportTab(v, parts, unit, odo, onEdit = onEdit, onDelete = { confirmDelete = true })
                            PassportPage.PARTS -> PartsTab(parts, currency, unit, onAskParts = onAskParts, onOpenRequest = onOpenPartsRequest, vehicleId = vehicleId) { onOpenRecord(it) }
                            PassportPage.TIRES -> TiresTab(
                                tires, odo.lastOdometer, unit,
                                onEdit = { editTire = it },
                                onInstall = { vm.installTire(it) },
                                onRemove = { vm.removeTire(it) },
                                onAdd = { editTire = TireSet(vehicleId = vehicleId) },
                            )
                        }
                    }
                }
                CarSection.DOCUMENTS -> DocumentsTab(documents, onAdd = { onOpenDocument(null) }) { onOpenDocument(it) }
                CarSection.STATS -> Column {
                    val page = Period.valueOf(statsPageName)
                    SubTabs(Period.entries.map { it.title }, page.ordinal) { statsPageName = Period.entries[it].name }
                    Box(Modifier.weight(1f)) {
                        if (page == Period.MONTH) MonthTab(
                            build = { off -> com.avtojournal.data.MonthSummaries.build(records, readings, off) },
                            vehicle = v, currency = currency, unit = unit,
                        ) else StatsTab(v, records, readings, parts, currency, unit, period = page)
                    }
                }
                CarSection.MAP -> com.avtojournal.ui.map.MapTab(v, records, myPlaces, currency, onOpenMaster = onOpenMaster, onOpenPlace = onOpenPlace, onOpenMaps = onOpenMaps)
                CarSection.SITUATIONS -> Column {
                    val page = SituationPage.valueOf(situationPageName)
                    SubTabs(SituationPage.entries.map { it.title }, page.ordinal) { situationPageName = SituationPage.entries[it].name }
                    Box(Modifier.weight(1f)) {
                        when (page) {
                            SituationPage.INSPECTION -> InspectionTab(records) { checked, problems, comment, toC ->
                                vm.saveInspection(checked, problems, comment, toC, odo.enteredToday())
                            }
                            SituationPage.ACCIDENT -> AccidentTab(documents) { f, ph -> vm.saveAccident(f, ph, odo.enteredToday()) }
                            SituationPage.BORDER -> BorderTab(
                                vehicleId, documents,
                                onAddDocument = { onOpenDocument(null) },
                                onInspection = { situationPageName = SituationPage.INSPECTION.name },
                            )
                        }
                    }
                }
                CarSection.MENU -> Unit
            }
          }
        }
    }

    // ---------- меню ☰ ----------
    if (menu) {
        ModalBottomSheet(
            onDismissRequest = { menu = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(bottom = 24.dp)) {
                if (mastersOn) {
                    MenuHeader("Сервис")
                    MenuRow(Icons.Filled.CarRepair, "Записаться к мастеру", tile = androidx.compose.ui.graphics.Color(0xFFF97316)) { menu = false; onMasters() }
                }
                // разделы — плитками по 3 в ряд (V26): всё меню помещается на один экран даже при крупном шрифте
                val others = CarSection.entries.filter { it !in slots && it != CarSection.MENU }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    others.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { s -> MenuTile(s, Modifier.weight(1f).fillMaxHeight()) { menu = false; select(s) } }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                // действия — одним списком; «Удалить автомобиль» теперь внизу Паспорта (случайно не нажмёшь)
                Column(
                    Modifier.padding(horizontal = 16.dp, vertical = 10.dp).clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surface)
                ) {
                    MenuRow(Icons.Filled.Speed, "Обновить пробег") { menu = false; showOdometer = true }
                    MenuRow(Icons.Filled.PictureAsPdf, "Отчёт для покупателя (PDF)") { menu = false; showReport = true }
                    MenuRow(Icons.Filled.SwapHoriz, "Передать историю новому владельцу") { menu = false; showTransfer = true }
                    MenuRow(Icons.Filled.Dashboard, "Настроить нижнюю панель", accent = true) { menu = false; onNavSettings() }
                }
            }
        }
    }

    // ---------- окно «+» ----------
    if (addSheet) {
        AddSheet(
            onRecord = { t -> addSheet = false; onAddRecord(t.name) },
            onStock = { addSheet = false; onAddStock() },
            draft = drafts.firstOrNull { it.vehicleId == vehicleId && it.recordId == null }, onDraft = { addSheet = false; onDraft(it) },
            onCost = { addSheet = false; costDialog = true },
            carName = v?.name.orEmpty(),
            onComplaint = { addSheet = false; editComplaint = com.avtojournal.data.Complaint(vehicleId = vehicleId, text = "", odometer = odo.enteredToday()) },
            onOil = { addSheet = false; oilDialog = true },
            onDismiss = { addSheet = false },
        )
    }
    if (costDialog) com.avtojournal.ui.garage.NewCostDialog { costDialog = false }
    editComplaint?.let { c ->
        ComplaintDialog(
            initial = c, exists = complaints.any { it.id == c.id }, unit = unit,
            onSave = { vm.saveComplaint(it); editComplaint = null },
            onDelete = { vm.deleteComplaint(c.id); editComplaint = null },
            onDismiss = { editComplaint = null },
        )
    }
    if (oilDialog) {
        OilDialog(odo.lastOdometer, unit, currency, onSave = { l, c, o -> vm.addOil(l, c, o); oilDialog = false }, onDismiss = { oilDialog = false })
    }

    // ---------- диалоги ----------
    if (topicsSheet) com.avtojournal.ui.tour.TopicsSheet(
        done = guideDone,
        onPick = { t -> topicsSheet = false; G.start(t, vehicleId) },
        onDismiss = { topicsSheet = false },
    )
    if (confirmDelete) {
        ConfirmDialog(
            title = "Удалить автомобиль?",
            text = "Будут удалены все записи, фото, файлы, документы и регламент этого автомобиля. Это действие нельзя отменить.",
            onConfirm = { vm.deleteVehicle(onBack) },
            onDismiss = { confirmDelete = false },
        )
    }
    if (showOdometer) {
        OdometerDialog(
            info = odo, unit = unit,
            source = remember(odo, v, records, readings) { com.avtojournal.data.OdometerInfo.source(odo, v, records, readings) },
            onRemove = { vm.deleteReading(it) },
            onRecord = { showOdometer = false; onOpenRecord(it) },
            onVehicle = { showOdometer = false; onEdit(null) },
            onSave = { vm.addReading(it); showOdometer = false },
            onDismiss = { showOdometer = false },
        )
    }
    editMaintenance?.let { m ->
        MaintenanceDialog(
            initial = m, unit = unit, currentOdometer = odo.lastOdometer,
            onSave = { vm.saveMaintenance(it); editMaintenance = null },
            onDelete = if (maintenance.any { it.id == m.id }) ({ vm.deleteMaintenance(m.id); editMaintenance = null }) else null,
            parts = parts,
            onDismiss = { editMaintenance = null },
            onHide = { editMaintenance = null; hidePlanItem(m) },
            onRestore = { vm.saveMaintenance(m.copy(enabled = true)); editMaintenance = null },
        )
    }
    editTire?.let { t ->
        TireDialog(
            initial = t,
            onSave = { vm.saveTire(it); editTire = null },
            onDelete = if (tires.any { it.id == t.id }) ({ vm.deleteTire(t.id); editTire = null }) else null,
            onDismiss = { editTire = null },
        )
    }
    if (showTransfer && v != null) {
        TransferDialog(v, records) { showTransfer = false }
    }
    if (showReport && v != null) {
        ReportDialog(vehicle = v, records = records, onDismiss = { showReport = false })
    }
    val photoFile = v?.photoFile
    if (viewPhoto && photoFile != null) {
        PhotoViewerDialog(listOf(container.photos.file(photoFile)), 0) { viewPhoto = false }
    }
}

@Composable
private fun MenuHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 24.dp, top = 6.dp, bottom = 2.dp),
    )
}

@Composable
private fun MenuTile(s: CarSection, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        com.avtojournal.ui.IconTile(s.icon, s.tint, 40.dp)
        // одной строкой, при нехватке места шрифт уменьшается: «Статистика» не должна ломаться на «Статисти-ка»
        com.avtojournal.ui.AutoSizeText(s.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, minSize = 10.sp)
        s.sub?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
private fun MenuRow(
    icon: ImageVector,
    text: String,
    badge: String? = null,
    accent: Boolean = false,
    danger: Boolean = false,
    tile: androidx.compose.ui.graphics.Color? = null,
    sub: String? = null,
    onClick: () -> Unit,
) {
    val color = when {
        danger -> MaterialTheme.colorScheme.error
        accent -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = if (tile != null) 8.dp else 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (tile != null) com.avtojournal.ui.IconTile(icon, tile, 34.dp) else Icon(icon, null, tint = color)
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(text, color = color, fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Normal)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (badge != null) {
            Box(
                Modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) { Text(badge, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.labelMedium) }
        }
    }
}

/** Что скоро нужно сделать: самые срочные пункты регламента, документы и напоминания. */
data class SoonItem(val title: String, val value: String, val overdue: Boolean, val section: CarSection, val order: Int)

fun soonItems(
    maintenance: List<MaintenanceItem>,
    documents: List<CarDocument>,
    odometer: Int,
    unit: String,
): List<SoonItem> {
    val t = now()
    val list = ArrayList<SoonItem>()
    maintenance.forEach { m ->
        val d = Maintenance.due(m, odometer, t)
        if (d.status == DueStatus.SOON || d.status == DueStatus.OVERDUE) {
            val km = d.kmLeft
            val days = d.daysLeft
            val value = when {
                m.oneTime && d.status == DueStatus.SOON -> "пора"
                d.status == DueStatus.OVERDUE -> com.avtojournal.data.HomeLogic.overdueText(km, days, unit)
                km != null && (days == null || km <= m.notifyKm) -> "${Fmt.number(km)}\u00A0$unit"
                days != null -> com.avtojournal.data.HomeLogic.shortDays(days)
                else -> ""
            }
            list += SoonItem(m.title, value, d.status == DueStatus.OVERDUE, CarSection.MAINTENANCE, if (d.status == DueStatus.OVERDUE) 0 else 2)
        }
    }
    documents.forEach { doc ->
        val exp = doc.expiryDate ?: return@forEach
        val days = Math.floorDiv(exp - t, DAY_MS).toInt()
        if (days <= doc.notifyDays) {
            // тип, а не название: в названии часто страховая — «Арсенал Страхование, 5 дн.» читалось как ОСАГО, а кончалась зелёная карта
            val name = com.avtojournal.data.HomeLogic.docHeadline(doc.type, doc.title).first
            list += SoonItem(name, if (days >= 0) com.avtojournal.data.HomeLogic.docLeft(days, exp) else com.avtojournal.data.HomeLogic.overdueText(null, days, unit), days < 0, CarSection.DOCUMENTS, if (days < 0) 0 else 1)
        }
    }
    return list.sortedBy { it.order }
}

@Composable
private fun JournalTab(
    records: List<CarRecord>,
    photoCounts: Map<String, Int>,
    parts: List<PartWithRecord>,
    query: String,
    currency: String,
    unit: String,
    symbolOf: (String) -> String,
    onOpenRecord: (String) -> Unit,
    onMonth: () -> Unit = {},
) {
    var filter by rememberSaveable { mutableStateOf<RecordType?>(null) }
    var periodName by rememberSaveable { mutableStateOf(Period.ALL.name) }
    val period = Period.valueOf(periodName)
    var periodMenu by remember { mutableStateOf(false) }
    val q = query.trim().lowercase()
    val partsByRecord = remember(parts) { parts.groupBy { it.part.recordId } }
    val filtered = records.filter { r ->
        (filter == null || r.type == filter) && period.contains(r.date) && (q.isEmpty() ||
            r.title.lowercase().contains(q) || r.notes.lowercase().contains(q) || r.place.lowercase().contains(q) ||
            partsByRecord[r.id].orEmpty().any { p ->
                p.part.name.lowercase().contains(q) || p.part.brand.lowercase().contains(q) ||
                    p.part.partNumber.lowercase().contains(q) || p.part.shop.lowercase().contains(q)
            })
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
        item(key = "filters") {
            val usedTypes = RecordType.entries.filter { t -> records.any { it.type == t } }
            if (records.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        Box {
                            FilterChip(
                                selected = period != Period.ALL,
                                onClick = { periodMenu = true },
                                label = { Text(if (period == Period.ALL) "Период ▾" else "${period.title} ▾") },
                            )
                            DropdownMenu(expanded = periodMenu, onDismissRequest = { periodMenu = false }) {
                                Period.entries.forEach { p ->
                                    DropdownMenuItem(
                                        text = { Text(if (p == Period.MONTH) "Этот месяц" else if (p == Period.YEAR) "Этот год" else "Всё время") },
                                        onClick = { periodName = p.name; periodMenu = false },
                                    )
                                }
                            }
                        }
                    }
                    if (usedTypes.size > 1) item { FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text("Все") }) }
                    if (usedTypes.size > 1) items(usedTypes) { t ->
                        FilterChip(
                            selected = filter == t,
                            onClick = { filter = if (filter == t) null else t },
                            label = { Text(t.title) },
                            leadingIcon = { com.avtojournal.ui.IconTile(t.icon, t.color, 20.dp) },
                        )
                    }
                }
            }
        }
        if (filtered.isEmpty()) {
            item {
                EmptyHint(
                    if (q.isNotEmpty()) "Ничего не найдено по запросу «$query»."
                    else "Записей пока нет. Нажмите «+» внизу, чтобы добавить ремонт, ТО, заправку или другой расход."
                )
            }
        }
        // записи по месяцам: заголовок с числом записей и суммой, записи одной карточкой
        val thisMonth = Fmt.month(now())
        val groups = filtered.groupBy { Fmt.month(it.date) }
        groups.forEach { (month, list) ->
            item(key = "m_$month") {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 6.dp),
                ) {
                    Text(month, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).alignByBaseline())
                    Text(
                        listOf("${list.size} ${recordsWord(list.size)}", Fmt.moneyShort(list.sumOf { it.cost }, currency)).filter { it.isNotEmpty() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.alignByBaseline(),
                    )
                }
            }
            item(key = "g_$month") {
                Column(
                    Modifier.padding(horizontal = 16.dp).fillMaxWidth().softCard()
                ) {
                    list.forEachIndexed { i, r ->
                        if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)))
                        RecordRow(r, photoCounts[r.id] ?: 0, partsByRecord[r.id]?.size ?: 0, currency, unit, symbolOf) { onOpenRecord(r.id) }
                    }
                }
            }
            if (month == thisMonth && list.isNotEmpty()) item(key = "mlink_$month") {
                Text(
                    "Итоги месяца →", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(start = 16.dp, top = 2.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onMonth).padding(horizontal = 6.dp, vertical = 6.dp),
                )
            }
        }
    }
}

private fun recordsWord(n: Int): String {
    val a = n % 100
    val b = n % 10
    return when {
        a in 11..14 -> "записей"
        b == 1 -> "запись"
        b in 2..4 -> "записи"
        else -> "записей"
    }
}

@Composable
private fun SoonCard(s: SoonItem, modifier: Modifier, onClick: () -> Unit) {
    val bg = if (s.overdue) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.tertiaryContainer
    val fg = if (s.overdue) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onTertiaryContainer
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(s.title, color = fg, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(s.value, color = fg, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun RecordRow(r: CarRecord, photos: Int, parts: Int, currency: String, unit: String, symbolOf: (String) -> String, onClick: () -> Unit) {
    // месяц уже в заголовке — здесь только число; место и запчасти — если помещаются целиком
    val details = buildList {
        add(java.text.SimpleDateFormat("dd.MM", java.util.Locale.ROOT).format(java.util.Date(r.date)))
        val l = r.liters
        if (r.type == RecordType.FUEL && l != null) add("${Fmt.decimal(l)} л")
        r.odometer?.let { add("${Fmt.number(it)} $unit") }
        if (r.place.isNotBlank()) add(r.place)
        if (parts > 0) add("запчастей: $parts")
    }
    RecordLine(r, details, photos, currency, symbolOf, onClick)
}

/**
 * Строка записи — одна на Журнал и Главную (V31): название спокойное и до двух строк, детали серым одной строкой,
 * жирная только сумма (без копеек; ноль не показываем).
 */
@Composable
fun RecordLine(r: CarRecord, details: List<String>, photos: Int, currency: String, symbolOf: (String) -> String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.avtojournal.ui.IconTile(r.type.icon, r.type.color, 38.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            // значок фото — сразу за последним словом, и когда название в две строки
            var nameEnd by remember { androidx.compose.runtime.mutableIntStateOf(0) }
            Box {
                Text(
                    com.avtojournal.ui.glueNumbers(r.title.ifBlank { r.type.title }),
                    style = com.avtojournal.ui.nameStyle(), maxLines = com.avtojournal.ui.nameLines(), overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = if (photos > 0) 19.dp else 0.dp),
                    onTextLayout = { nameEnd = it.getLineRight(it.lineCount - 1).toInt() },
                )
                if (photos > 0) Icon(
                    Icons.Filled.Photo, "Фото: $photos",
                    Modifier.align(Alignment.BottomStart)
                        .offset { androidx.compose.ui.unit.IntOffset(nameEnd + 5.dp.roundToPx(), -3.dp.roundToPx()) }.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
            }
            com.avtojournal.ui.FitText((details.size downTo 1).map { details.take(it).joinToString(" · ") }, Modifier.padding(top = 1.dp))
        }
        val sum = com.avtojournal.ui.recordMoneyShort(r, currency, symbolOf)
        if (sum.isNotEmpty()) Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 8.dp)) {
            Text(sum, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
            if (r.isForeign) Text(Fmt.moneyShort(r.cost, currency), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun EmptyHint(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(24.dp),
    )
}

@Composable
private fun OdometerDialog(
    info: com.avtojournal.data.OdometerInfo,
    unit: String,
    source: com.avtojournal.data.OdometerSource?,
    onRemove: (String) -> Unit,
    onRecord: (String) -> Unit,
    onVehicle: () -> Unit,
    onSave: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var askRemove by remember { mutableStateOf<com.avtojournal.data.OdometerSource.Reading?>(null) }
    val buzz = com.avtojournal.ui.kit.rememberSavedBuzz()
    var text by remember { mutableStateOf("") }
    val value = parseInt(text)
    val current = info.lastOdometer
    val tooLow = value != null && current > 0 && value < current
    val tooFar = value != null && info.tooFar(value)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Текущий пробег") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (current > 0) Text("Последний: ${Fmt.number(current)} $unit, вписан ${com.avtojournal.data.OdometerAsk.ago(info.daysAgo())}", style = MaterialTheme.typography.bodySmall)
                // ошибочное число убираем там, где оно вписано: здесь, в записи или в данных машины
                when (source) {
                    is com.avtojournal.data.OdometerSource.Reading ->
                        TextButton(onClick = { askRemove = source }) { Text("Вписан неверно? Убрать") }
                    is com.avtojournal.data.OdometerSource.Record -> {
                        Text("Он из записи «${source.title}».", style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { onRecord(source.id) }) { Text("Неверный? Открыть запись") }
                    }
                    com.avtojournal.data.OdometerSource.Initial ->
                        TextButton(onClick = onVehicle) { Text("Неверный? Изменить данные машины") }
                    null -> {}
                }
                OutlinedTextField(
                    text, { text = it.filter(Char::isDigit) },
                    label = { Text("Пробег с приборной панели") }, suffix = { Text(unit) }, singleLine = true,
                    isError = tooLow || tooFar,
                    supportingText = { if (tooLow) Text("Меньше последнего") else if (tooFar) Text("Намного больше последнего. Нет ли лишней цифры?") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Text(
                    "Чем чаще вы обновляете пробег, тем точнее напоминания о ТО.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = value != null && value > 0 && !tooLow, onClick = { if (value != null) { buzz(); onSave(value) } }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
    askRemove?.let { s ->
        com.avtojournal.ui.ConfirmDialog(
            title = "Убрать ${Fmt.number(current)} $unit?",
            text = if (s.left.hasData) "Последним станет ${Fmt.number(s.left.lastOdometer)} $unit, вписан ${com.avtojournal.data.OdometerAsk.ago(s.left.daysAgo())}. Записи в Журнале не изменятся."
            else "Другого пробега нет — впишите верный.",
            confirmText = "Убрать",
            onConfirm = { onRemove(s.id); askRemove = null },
            onDismiss = { askRemove = null },
        )
    }
}


/** Баннер: мастер отметил «Готово» — перенести в журнал. */
@Composable
private fun MasterDoneBanner(b: com.avtojournal.data.Booking, count: Int, onAdd: () -> Unit, onOpen: () -> Unit) {
    val ok = com.avtojournal.ui.StatusColors.fg(com.avtojournal.data.Health.OK)
    androidx.compose.material3.Surface(
        color = com.avtojournal.ui.StatusColors.bg(com.avtojournal.data.Health.OK),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clickable(onClick = onOpen),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("🏁 ${b.master.name}: работа выполнена", fontWeight = FontWeight.Bold, color = ok)
                Text(
                    com.avtojournal.data.MastersLogic.doneTitle(b) + (b.done?.total?.let { " · ${it.toLong()}" } ?: "") + if (count > 1) " · ещё ${count - 1}" else "",
                    style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            com.avtojournal.ui.kit.Button(onClick = onAdd) { Text("В журнал") }
        }
    }
}

/** «Рекомендовано мастером»: работа, отложенная водителем («не сейчас»). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun MasterRecCards(
    list: List<com.avtojournal.data.MasterRec>,
    onBook: (com.avtojournal.data.MasterRec) -> Unit,
    onAsk: (com.avtojournal.data.MasterRec) -> Unit,
    onDismiss: (com.avtojournal.data.MasterRec) -> Unit,
) {
    Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
        list.take(3).forEach { r ->
            androidx.compose.material3.Surface(
                color = com.avtojournal.ui.StatusColors.bg(com.avtojournal.data.Health.SOON),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text("🔧 Рекомендовано мастером · ${r.master}", style = MaterialTheme.typography.labelMedium,
                        color = com.avtojournal.ui.StatusColors.fg(com.avtojournal.data.Health.SOON), fontWeight = FontWeight.Bold)
                    Text(r.text + (r.price?.let { " — ${it.toLong()}" } ?: ""), fontWeight = FontWeight.Bold)
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                        com.avtojournal.ui.kit.Button(onClick = { onBook(r) }) { Text("Записаться к мастеру") }
                        com.avtojournal.ui.kit.OutlinedButton(onClick = { onAsk(r) }) { Text("Спросить у магазинов") }
                        com.avtojournal.ui.kit.TextButton(onClick = { onDismiss(r) }) { Text("Убрать") }
                    }
                }
            }
        }
    }
}
