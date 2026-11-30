package dev.vantara.fordservicebook.ui

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController

object Routes {
    const val HOME = "home"
    const val SCAN = "scan"
    const val SETTINGS = "settings"
    const val ADD_REG = "addreg"
    fun addVin(vin: String) = "addvin/${Uri.encode(vin)}"
    fun addManual(model: String = "") = "addmanual?model=${Uri.encode(model)}"
    fun car(id: String) = "car/$id"
    fun editCar(id: String) = "editcar/$id"
    fun guide(id: String) = "guide/${Uri.encode(id)}"
    fun doc(id: String) = "doc/$id"
    fun note(carId: String, id: String = "new") = "note/$carId/$id"
    fun log(carId: String, id: String = "new") = "log/$carId/$id"
    fun mot(carId: String) = "mot/$carId"
    fun search(carId: String) = "search/$carId"
}

@Composable
fun AppNav() {
    val nav = rememberNavController()
    NavHost(nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) { HomeScreen(nav) }
        composable(Routes.SCAN) {
            ScanScreen(onBack = { nav.popBackStack() }, onVin = { vin ->
                nav.popBackStack()
                nav.navigate(Routes.addVin(vin))
            })
        }
        composable(Routes.SETTINGS) { SettingsScreen(nav) }
        composable(Routes.ADD_REG) { AddRegScreen(nav) }
        composable("addvin/{vin}") { AddVinScreen(nav, Uri.decode(it.arguments?.getString("vin") ?: "")) }
        composable("addmanual?model={model}") { AddManualScreen(nav, Uri.decode(it.arguments?.getString("model") ?: "")) }
        composable("car/{id}") { CarScreen(nav, it.arguments?.getString("id") ?: "") }
        composable("editcar/{id}") { EditCarScreen(nav, it.arguments?.getString("id") ?: "") }
        composable("guide/{id}") { GuideScreen(nav, Uri.decode(it.arguments?.getString("id") ?: "")) }
        composable("doc/{id}") { DocScreen(nav, it.arguments?.getString("id") ?: "") }
        composable("note/{carId}/{id}") { NoteScreen(nav, it.arguments!!.getString("carId")!!, it.arguments!!.getString("id")!!) }
        composable("log/{carId}/{id}") { LogEntryScreen(nav, it.arguments!!.getString("carId")!!, it.arguments!!.getString("id")!!) }
        composable("mot/{carId}") { MotScreen(nav, it.arguments?.getString("carId") ?: "") }
        composable("search/{carId}") { SearchScreen(nav, it.arguments?.getString("carId") ?: "") }
    }
}

/** Go back to a car's page after adding it, dropping the add-car screens from the back stack. */
fun NavHostController.openNewCar(id: String) {
    popBackStack(Routes.HOME, inclusive = false)
    navigate(Routes.car(id))
}
