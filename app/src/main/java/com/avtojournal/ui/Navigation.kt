package com.avtojournal.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.avtojournal.ui.document.DocumentEditScreen
import com.avtojournal.ui.record.RecordEditScreen
import com.avtojournal.ui.settings.SettingsScreen
import com.avtojournal.ui.vehicle.VehicleDetailScreen
import com.avtojournal.ui.vehicle.VehicleEditScreen
import com.avtojournal.ui.vehicle.VehicleListScreen

object Routes {
    const val VEHICLES = "vehicles"
    const val ONBOARDING = "onboarding"
    const val SETTINGS = "settings"
    const val TELEGRAM = "telegram"
    const val NAV_SETTINGS = "nav_settings"
    const val DIRECTORIES = "directories"
    const val VEHICLE = "vehicle/{id}"
    const val VEHICLE_EDIT = "vehicle_edit?id={id}&focus={focus}"
    const val RECORD_EDIT = "record_edit/{vehicleId}?id={id}&copy={copy}&type={type}&stock={stock}&garage={garage}&draft={draft}"
    const val DOCUMENT_EDIT = "document_edit/{vehicleId}?id={id}"
    const val PARTS_ASK = "parts_ask/{vehicleId}?what={what}"
    const val PARTS_REQUEST = "parts_request/{vehicleId}/{rid}"

    fun partsAsk(vehicleId: String, what: String? = null) =
        "parts_ask/$vehicleId" + (what?.let { "?what=" + android.net.Uri.encode(it) } ?: "")
    fun partsRequest(vehicleId: String, rid: Long) = "parts_request/$vehicleId/$rid"
    const val MASTERS = "masters/{vehicleId}"
    const val MASTER = "master/{vehicleId}/{mid}"
    const val BOOKING = "booking/{vehicleId}/{bid}"
    const val MY_MASTER = "my_master/{pid}"
    fun myMaster(placeId: String) = "my_master/$placeId"
    const val GARAGE = "garage"
    const val STOCK = "stock"
    const val STOCK_ITEM = "stock_item/{sid}?install={install}"
    const val STOCK_EDIT = "stock_edit?id={id}&title={title}&vehicle={vehicle}&buy={buy}&install={install}"
    const val TO_BUY = "to_buy"
    const val GARAGE_COSTS = "garage_costs"
    const val GARAGE_PLACES = "garage_places/{kind}"
    const val MY_POINTS = "my_points"
    const val OFFLINE_MAPS = "offline_maps?pick={pick}"
    fun offlineMaps(pick: Boolean) = "offline_maps" + if (pick) "?pick=1" else ""
    fun stockItem(id: String, install: Boolean = false) = "stock_item/$id" + if (install) "?install=1" else ""
    fun stockEdit(id: String? = null, title: String? = null, vehicle: String? = null, buy: String? = null, install: Boolean = false) = "stock_edit" +
        listOfNotNull(id?.let { "id=$it" }, title?.let { "title=" + android.net.Uri.encode(it) }, vehicle?.let { "vehicle=$it" }, buy?.let { "buy=$it" }, if (install) "install=1" else null)
            .let { if (it.isEmpty()) "" else "?" + it.joinToString("&") }
    fun garagePlaces(kind: String) = "garage_places/$kind"
    fun masters(vehicleId: String) = "masters/$vehicleId"
    fun master(vehicleId: String, mid: Long) = "master/$vehicleId/$mid"
    fun booking(vehicleId: String, bid: Long) = "booking/$vehicleId/$bid"

    fun vehicle(id: String) = "vehicle/$id"
    fun vehicleEdit(id: String? = null, focus: String? = null) =
        if (id == null) "vehicle_edit" else "vehicle_edit?id=$id" + (focus?.let { "&focus=$it" } ?: "")
    fun recordEdit(vehicleId: String, id: String? = null, copyFrom: String? = null, type: String? = null, stock: String? = null, garage: Boolean = false, draft: String? = null) = buildString {
        append("record_edit/$vehicleId")
        val params = listOfNotNull(id?.let { "id=$it" }, copyFrom?.let { "copy=$it" }, type?.let { "type=$it" }, stock?.let { "stock=" + android.net.Uri.encode(it) }, if (garage) "garage=1" else null, draft?.let { "draft=$it" })
        if (params.isNotEmpty()) append("?" + params.joinToString("&"))
    }
    fun documentEdit(vehicleId: String, id: String? = null) =
        if (id == null) "document_edit/$vehicleId" else "document_edit/$vehicleId?id=$id"
}

@Composable
fun AppNavHost(
    openVehicleId: String? = null,
    onOpenVehicleConsumed: () -> Unit = {},
    openAction: String? = null,
    onActionConsumed: () -> Unit = {},
) {
    val nav = rememberNavController()
    androidx.compose.runtime.DisposableEffect(nav) {
        val l = androidx.navigation.NavController.OnDestinationChangedListener { _, d, _ -> com.avtojournal.CrashLog.screen = d.route ?: "?" }
        nav.addOnDestinationChangedListener(l)
        onDispose { nav.removeOnDestinationChangedListener(l) }
    }
    // отладка (только debug-сборка): как меняется стек экранов — для разбора падений в CI
    if (com.avtojournal.BuildConfig.DEBUG) LaunchedEffect(nav) {
        nav.currentBackStack.collect { st ->
            android.util.Log.w("NavTrace", st.joinToString(" > ") { (it.destination.route ?: "?") + "[" + it.lifecycle.currentState.name.take(4) + "]" })
        }
    }
    fun optional(name: String) = navArgument(name) { type = NavType.StringType; nullable = true; defaultValue = null }

    // Быстрое действие из виджета / ярлыка на иконке
    val container = LocalAppContainer.current
    val pendingImport by container.pendingImport.collectAsState()
    LaunchedEffect(pendingImport) {
        if (pendingImport != null && nav.currentDestination?.route != Routes.SETTINGS) nav.navigate(Routes.SETTINGS)
    }
    LaunchedEffect(openAction) {
        val action = openAction ?: return@LaunchedEffect
        val vid = openVehicleId
            ?: container.settings.lastVehicleId?.takeIf { container.repository.getVehicle(it) != null }
            ?: container.repository.getVehicles().firstOrNull()?.id
        // после чтения базы — обратно в главный поток (правило 4.30.1)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
            onActionConsumed()
            if (vid != null) {
                onOpenVehicleConsumed()
                nav.popBackStack(Routes.VEHICLES, inclusive = false)
                nav.navigate(Routes.vehicle(vid))
                nav.navigate(Routes.recordEdit(vid, type = if (action == "FUEL") "FUEL" else null))
            }
        }
    }

    // Открытие машины из уведомления
    LaunchedEffect(openVehicleId) {
        if (openVehicleId != null && openAction == null) {
            nav.popBackStack(Routes.VEHICLES, inclusive = false)
            nav.navigate(Routes.vehicle(openVehicleId))
            onOpenVehicleConsumed()
        }
    }

    // ---------- экскурсии (V28): шаги бывают и на экране машины, и в записи, и в Настройках ----------
    val G = com.avtojournal.ui.tour.Guide
    LaunchedEffect(G.topic, G.step) {
        val st = G.current
        val vid = G.vehicleId
        val route = nav.currentDestination?.route
        val opened = route == Routes.RECORD_EDIT || route == Routes.SETTINGS
        val want = st?.screen?.takeIf { it != com.avtojournal.ui.tour.GuideScreen.CAR }
        if (want == null) {
            // шаг на экране машины (или экскурсия закончилась) — закрыть экран, который открыли сами
            if (G.openedRecord && opened) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) { nav.popBackStack() }
            G.openedRecord = false
            return@LaunchedEffect
        }
        if (want == com.avtojournal.ui.tour.GuideScreen.SETTINGS) {
            if (route != Routes.SETTINGS) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                G.openedRecord = true
                nav.navigate(Routes.SETTINGS) { launchSingleTop = true }
            }
            return@LaunchedEffect
        }
        if (route == Routes.RECORD_EDIT || vid == null) return@LaunchedEffect
        val rid = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val recs = container.repository.getRecords(vid).sortedByDescending { it.date }
            when (want) {
                com.avtojournal.ui.tour.GuideScreen.RECORD_FUEL -> recs.firstOrNull { it.type == com.avtojournal.data.RecordType.FUEL && it.fullTank }
                else -> recs.firstOrNull { it.doneItems().isNotEmpty() }
            }?.id
        }
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
            if (rid == null) { // нечего показать — шаг пропускаем
                if (G.step < (G.topic?.steps?.lastIndex ?: -1)) G.step++ else G.stop()
            } else {
                G.openedRecord = true
                nav.navigate(Routes.recordEdit(vid, rid)) { launchSingleTop = true }
            }
        }
    }

    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
    NavHost(navController = nav, startDestination = Routes.VEHICLES) {
        composable(Routes.ONBOARDING) {
            com.avtojournal.ui.onboarding.OnboardingScreen(onDone = { id ->
                // назад в гараж обычным «назад» (раньше — сброс всего стека вместе с корнем графа: при закрытии
                // приложения это давало падение «State must be at least CREATED» у экрана машины)
                if (!nav.popBackStack(Routes.VEHICLES, inclusive = false)) {
                    nav.navigate(Routes.VEHICLES) { popUpTo(Routes.ONBOARDING) { inclusive = true } }
                }
                if (id != null) nav.navigate(Routes.vehicle(id)) { launchSingleTop = true }
            })
        }
        composable(Routes.VEHICLES) {
            // первый запуск: пустой гараж сам предлагает добавить машину или загрузить копию — мастер не открываем без спроса
            val c = LocalAppContainer.current
            androidx.compose.runtime.LaunchedEffect(Unit) {
                if (c.settings.onboardingDone) return@LaunchedEffect
                if (c.repository.getVehicles().isNotEmpty()) c.settings.setOnboardingDone() // у старых пользователей машины уже есть
            }
            VehicleListScreen(
                onOpen = { nav.navigate(Routes.vehicle(it)) { launchSingleTop = true } },
                onAdd = { nav.navigate(Routes.vehicleEdit()) },
                onSettings = { nav.navigate(Routes.SETTINGS) },
                onQuickStart = { nav.navigate(Routes.ONBOARDING) },
                onRestore = { nav.navigate(Routes.SETTINGS) },
                onGarage = { nav.navigate(Routes.GARAGE) { launchSingleTop = true } },
                // под записью — её машина: сохранили и сразу видно, куда легло
                onDraft = { d -> nav.navigate(Routes.vehicle(d.vehicleId)) { launchSingleTop = true }; nav.navigate(Routes.recordEdit(d.vehicleId, id = d.recordId, draft = d.id)) },
            )
        }
        composable(Routes.VEHICLE_EDIT, arguments = listOf(optional("id"), optional("focus"))) { entry ->
            VehicleEditScreen(
                vehicleId = entry.arguments?.getString("id"),
                focus = entry.arguments?.getString("focus"),
                onDone = { nav.popBackStack() },
            )
        }
        composable(Routes.VEHICLE) { entry ->
            val id = entry.arguments?.getString("id")!!
            VehicleDetailScreen(
                vehicleId = id,
                onBack = { nav.popBackStack() },
                onEdit = { f -> nav.navigate(Routes.vehicleEdit(id, f)) },
                onAddRecord = { t -> nav.navigate(Routes.recordEdit(id, type = t)) },
                onDraft = { d -> nav.navigate(Routes.recordEdit(d.vehicleId, id = d.recordId, draft = d.id)) },
                onAddStock = { nav.navigate(Routes.recordEdit(id, type = "PARTS", garage = true)) },
                onOpenRecord = { nav.navigate(Routes.recordEdit(id, it)) },
                onOpenDocument = { nav.navigate(Routes.documentEdit(id, it)) },
                onNavSettings = { nav.navigate(Routes.NAV_SETTINGS) },
                onAskParts = { w -> nav.navigate(Routes.partsAsk(id, w)) },
                onOpenPartsRequest = { r -> nav.navigate(Routes.partsRequest(id, r)) },
                onMasters = { nav.navigate(Routes.masters(id)) },
                onOpenMaster = { mid -> nav.navigate(Routes.master(id, mid)) },
                onOpenBooking = { bid -> nav.navigate(Routes.booking(id, bid)) },
                onOpenPlace = { pid -> nav.navigate(Routes.myMaster(pid)) },
                onOpenMaps = { pick -> nav.navigate(Routes.offlineMaps(pick)) { launchSingleTop = true } },
                onSettings = { nav.navigate(Routes.SETTINGS) },
                onTelegram = { nav.navigate(Routes.TELEGRAM) },
            )
        }
        composable(Routes.GARAGE) {
            com.avtojournal.ui.garage.GarageScreen(
                onBack = { nav.popBackStack() }, onStock = { nav.navigate(Routes.STOCK) }, onBuy = { nav.navigate(Routes.TO_BUY) },
                onCosts = { nav.navigate(Routes.GARAGE_COSTS) }, onPlaces = { nav.navigate(Routes.garagePlaces(it)) }, onPoints = { nav.navigate(Routes.MY_POINTS) },
            )
        }
        composable(Routes.STOCK) {
            com.avtojournal.ui.garage.StockScreen(
                onBack = { nav.popBackStack() }, onItem = { nav.navigate(Routes.stockItem(it)) }, onAdd = { nav.navigate(Routes.stockEdit()) },
                onVehicle = { nav.navigate(Routes.vehicle(it)) },
            )
        }
        composable(Routes.STOCK_ITEM, arguments = listOf(optional("install"))) { entry ->
            val sid = entry.arguments?.getString("sid")!!
            com.avtojournal.ui.garage.StockItemScreen(
                itemId = sid, installNow = entry.arguments?.getString("install") == "1", onBack = { nav.popBackStack() },
                onEdit = { nav.navigate(Routes.stockEdit(id = sid)) },
                onInstall = { vid, qty -> nav.navigate(Routes.recordEdit(vid, type = "REPAIR", stock = "$sid:$qty")) },
                onRecord = { vid, rid -> nav.navigate(Routes.recordEdit(vid, rid)) },
            )
        }
        composable(Routes.STOCK_EDIT, arguments = listOf(optional("id"), optional("title"), optional("vehicle"), optional("buy"), optional("install"))) { entry ->
            val a = entry.arguments
            com.avtojournal.ui.garage.StockEditScreen(
                itemId = a?.getString("id"), title0 = a?.getString("title").orEmpty(), vehicle0 = a?.getString("vehicle"), buyId = a?.getString("buy"),
                onBack = { nav.popBackStack() },
                onSaved = { id ->
                    nav.popBackStack(); if (a?.getString("install") == "1") nav.navigate(Routes.stockItem(id, install = true))
                },
            )
        }
        composable(Routes.TO_BUY) {
            com.avtojournal.ui.garage.ToBuyScreen(
                onBack = { nav.popBackStack() },
                onBought = { e, install -> nav.navigate(Routes.stockEdit(title = e.title, vehicle = e.vehicleId.ifBlank { null }, buy = e.id, install = install)) },
            )
        }
        composable(Routes.GARAGE_COSTS) { com.avtojournal.ui.garage.GarageCostsScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.OFFLINE_MAPS, arguments = listOf(optional("pick"))) { entry ->
            com.avtojournal.ui.map.OfflineMapsScreen(pickNow = entry.arguments?.getString("pick") == "1", onBack = { nav.popBackStack() })
        }
        composable(Routes.GARAGE_PLACES) { entry ->
            com.avtojournal.ui.settings.GaragePlacesScreen(
                kind = entry.arguments?.getString("kind")!!, onBack = { nav.popBackStack() }, onOpenPlace = { nav.navigate(Routes.myMaster(it)) },
            )
        }
        composable(Routes.MY_POINTS) {
            com.avtojournal.ui.garage.MyPointsScreen(onBack = { nav.popBackStack() }, onOpenPlace = { nav.navigate(Routes.myMaster(it)) })
        }
        composable(Routes.MY_MASTER) { entry ->
            com.avtojournal.ui.map.MyMasterScreen(
                placeId = entry.arguments?.getString("pid")!!, onBack = { nav.popBackStack() },
                onOpenRecord = { vid, rid -> nav.navigate(Routes.recordEdit(vid, rid)) { launchSingleTop = true } },
            )
        }
        composable(Routes.MASTERS) { entry ->
            val vid = entry.arguments?.getString("vehicleId")!!
            com.avtojournal.ui.masters.MastersScreen(
                vehicleId = vid, onBack = { nav.popBackStack() },
                onMaster = { nav.navigate(Routes.master(vid, it)) }, onBooking = { nav.navigate(Routes.booking(vid, it)) },
            )
        }
        composable(Routes.MASTER) { entry ->
            val vid = entry.arguments?.getString("vehicleId")!!
            com.avtojournal.ui.masters.MasterScreen(
                vehicleId = vid, masterId = entry.arguments?.getString("mid")!!.toLong(), onBack = { nav.popBackStack() },
                onBooked = { bid -> nav.popBackStack(); nav.navigate(Routes.booking(vid, bid)) },
            )
        }
        composable(Routes.BOOKING) { entry ->
            val vid = entry.arguments?.getString("vehicleId")!!
            com.avtojournal.ui.masters.BookingScreen(vehicleId = vid, bookingId = entry.arguments?.getString("bid")!!.toLong(), onBack = { nav.popBackStack() })
        }
        composable(Routes.PARTS_ASK, arguments = listOf(optional("what"))) { entry ->
            val vid = entry.arguments?.getString("vehicleId")!!
            com.avtojournal.ui.parts.PartsAskScreen(
                vehicleId = vid, initialWhat = entry.arguments?.getString("what"),
                onBack = { nav.popBackStack() },
                onSent = { rid -> nav.popBackStack(); nav.navigate(Routes.partsRequest(vid, rid)) },
            )
        }
        composable(Routes.PARTS_REQUEST) { entry ->
            val vid = entry.arguments?.getString("vehicleId")!!
            com.avtojournal.ui.parts.PartsRequestScreen(
                vehicleId = vid, requestId = entry.arguments?.getString("rid")!!.toLong(),
                onBack = { nav.popBackStack() },
                onOpenRecord = { nav.navigate(Routes.recordEdit(vid, it)) },
            )
        }
        composable(Routes.RECORD_EDIT, arguments = listOf(optional("id"), optional("copy"), optional("type"), optional("stock"), optional("garage"), optional("draft"))) { entry ->
            val vehicleId = entry.arguments?.getString("vehicleId")!!
            RecordEditScreen(
                vehicleId = vehicleId,
                recordId = entry.arguments?.getString("id"),
                copyFromId = entry.arguments?.getString("copy"),
                initialType = entry.arguments?.getString("type"),
                fromStock = entry.arguments?.getString("stock"),
                toGarage = entry.arguments?.getString("garage") == "1",
                draftId = entry.arguments?.getString("draft"),
                onDone = { nav.popBackStack() },
                onRepeat = { fromId ->
                    nav.popBackStack()
                    nav.navigate(Routes.recordEdit(vehicleId, copyFrom = fromId))
                },
                onTank = { nav.navigate(Routes.vehicleEdit(vehicleId, com.avtojournal.ui.vehicle.PassportFocus.TANK)) },
                onStock = { sid -> nav.popBackStack(); nav.navigate(Routes.stockItem(sid)) },
            )
        }
        composable(Routes.DOCUMENT_EDIT, arguments = listOf(optional("id"))) { entry ->
            DocumentEditScreen(
                vehicleId = entry.arguments?.getString("vehicleId")!!,
                documentId = entry.arguments?.getString("id"),
                onDone = { nav.popBackStack() },
            )
        }
        composable(Routes.NAV_SETTINGS) {
            com.avtojournal.ui.vehicle.NavSettingsScreen(onDone = { nav.popBackStack() })
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { nav.popBackStack() },
                onDirectories = { nav.navigate(Routes.DIRECTORIES) },
                onTelegram = { nav.navigate(Routes.TELEGRAM) },
            )
        }
        composable(Routes.TELEGRAM) {
            com.avtojournal.ui.settings.TelegramScreen(onBack = { nav.popBackStack() })
        }
        composable(Routes.DIRECTORIES) {
            com.avtojournal.ui.settings.DirectoriesScreen(onBack = { nav.popBackStack() })
        }
    }
    if (G.active) {
        androidx.activity.compose.BackHandler { G.stop() }
        com.avtojournal.ui.tour.TourOverlay(
            onSkip = { G.stop() },
            onFinish = {
                G.topic?.let { container.settings.setGuideDone(it.id) }
                G.stop()
            },
        )
    }
    }
}
