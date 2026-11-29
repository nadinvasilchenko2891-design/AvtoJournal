package com.avtojournal.ui

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.avtojournal.ui.record.RecordEditScreen
import com.avtojournal.ui.settings.SettingsScreen
import com.avtojournal.ui.vehicle.VehicleDetailScreen
import com.avtojournal.ui.vehicle.VehicleEditScreen
import com.avtojournal.ui.vehicle.VehicleListScreen

object Routes {
    const val VEHICLES = "vehicles"
    const val SETTINGS = "settings"
    const val VEHICLE = "vehicle/{id}"
    const val VEHICLE_EDIT = "vehicle_edit?id={id}"
    const val RECORD_EDIT = "record_edit/{vehicleId}?id={id}"

    fun vehicle(id: String) = "vehicle/$id"
    fun vehicleEdit(id: String? = null) = if (id == null) "vehicle_edit" else "vehicle_edit?id=$id"
    fun recordEdit(vehicleId: String, id: String? = null) =
        if (id == null) "record_edit/$vehicleId" else "record_edit/$vehicleId?id=$id"
}

@Composable
fun AppNavHost() {
    val nav = rememberNavController()
    val optionalId = navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = null }

    NavHost(navController = nav, startDestination = Routes.VEHICLES) {
        composable(Routes.VEHICLES) {
            VehicleListScreen(
                onOpen = { nav.navigate(Routes.vehicle(it)) },
                onAdd = { nav.navigate(Routes.vehicleEdit()) },
                onSettings = { nav.navigate(Routes.SETTINGS) },
            )
        }
        composable(Routes.VEHICLE_EDIT, arguments = listOf(optionalId)) { entry ->
            VehicleEditScreen(
                vehicleId = entry.arguments?.getString("id"),
                onDone = { nav.popBackStack() },
            )
        }
        composable(Routes.VEHICLE) { entry ->
            val id = entry.arguments?.getString("id")!!
            VehicleDetailScreen(
                vehicleId = id,
                onBack = { nav.popBackStack() },
                onEdit = { nav.navigate(Routes.vehicleEdit(id)) },
                onAddRecord = { nav.navigate(Routes.recordEdit(id)) },
                onOpenRecord = { nav.navigate(Routes.recordEdit(id, it)) },
            )
        }
        composable(Routes.RECORD_EDIT, arguments = listOf(optionalId)) { entry ->
            RecordEditScreen(
                vehicleId = entry.arguments?.getString("vehicleId")!!,
                recordId = entry.arguments?.getString("id"),
                onDone = { nav.popBackStack() },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(onBack = { nav.popBackStack() })
        }
    }
}
