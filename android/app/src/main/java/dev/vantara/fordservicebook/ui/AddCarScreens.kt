package dev.vantara.fordservicebook.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import dev.vantara.fordservicebook.data.Car
import dev.vantara.fordservicebook.data.Vehicle
import dev.vantara.fordservicebook.data.nextMot
import kotlinx.coroutines.launch

/** The editable details of a car, shared by every add/edit screen. */
class CarFormState(car: Car) {
    var base by mutableStateOf(car)
    var name by mutableStateOf(car.name)
    var modelId by mutableStateOf(car.modelId)
    var generation by mutableStateOf(car.generation)
    var reg by mutableStateOf(car.reg)
    var vin by mutableStateOf(car.vin)
    var year by mutableStateOf(car.year?.toString() ?: "")
    var engine by mutableStateOf(car.engine)
    var serviceMonths by mutableStateOf(car.serviceMonths.toString())
    var serviceMiles by mutableStateOf(car.serviceMiles.toString())

    fun apply(v: Vehicle) {
        reg = v.reg.ifBlank { reg }
        app.models.match(v.model)?.let { if (it.id != modelId) { modelId = it.id; generation = "" } }
        if (year.isBlank()) year = (v.manufactureDate.ifBlank { v.firstUsed }).take(4)
        if (engine.isBlank() && v.engineCc.isNotBlank()) engine = listOf("${v.engineCc} cc", v.fuel.lowercase()).joinToString(" ").trim()
        base = base.copy(fuel = v.fuel, colour = v.colour, motDue = v.nextMot)
    }

    val valid get() = modelId.isNotBlank()

    fun toCar() = base.copy(
        name = name.ifBlank { listOf(app.models.name(modelId), reg).filter { it.isNotBlank() }.joinToString(" ") },
        modelId = modelId, generation = generation, reg = reg.uppercase().trim(), vin = vin.uppercase().trim(),
        year = year.toIntOrNull(), engine = engine.trim(),
        serviceMonths = serviceMonths.toIntOrNull()?.coerceIn(1, 60) ?: 12,
        serviceMiles = serviceMiles.toIntOrNull()?.coerceIn(500, 100_000) ?: 12_000,
    )
}

@Composable
fun CarForm(f: CarFormState, showIntervals: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Picker("Model", f.modelId, app.models.all.map { it.id to it.name }, Modifier.fillMaxWidth()) {
            if (it != f.modelId) { f.modelId = it; f.generation = "" }
        }
        val gens = app.models.get(f.modelId)?.generations.orEmpty()
        if (gens.isNotEmpty()) {
            Picker("Generation", f.generation, listOf("" to "Not sure") + gens.map { it.id to listOf(it.name, it.years).filter { s -> s.isNotBlank() }.joinToString(", ") }, Modifier.fillMaxWidth()) {
                f.generation = it
            }
        }
        OutlinedTextField(f.name, { f.name = it }, label = { Text("Name (e.g. “Family S-Max”)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(f.reg, { f.reg = it.uppercase() }, label = { Text("Number plate") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters))
        OutlinedTextField(f.year, { f.year = it.filter { c -> c.isDigit() }.take(4) }, label = { Text("Year") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        OutlinedTextField(f.engine, { f.engine = it }, label = { Text("Engine (e.g. 2.0 TDCi)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        if (showIntervals) {
            Text("Service interval", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
            OutlinedTextField(f.serviceMonths, { f.serviceMonths = it.filter { c -> c.isDigit() }.take(2) }, label = { Text("Every … months") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            OutlinedTextField(f.serviceMiles, { f.serviceMiles = it.filter { c -> c.isDigit() }.take(6) }, label = { Text("or every … miles") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
    }
}

// ---------------------------------------------------------------- by VIN

@Composable
fun AddVinScreen(nav: NavHostController, raw: String) {
    val result = remember(raw) { app.vin.decode(raw) }
    val first = result.models.firstOrNull()
    val form = remember(raw) { CarFormState(Car(name = "", modelId = first?.modelId ?: "", generation = first?.generation ?: "", vin = result.vin, year = result.year)) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var lookupMsg by remember { mutableStateOf<String?>(null) }

    Scaffold(topBar = { Bar("Add by VIN", result.vin, onBack = { nav.popBackStack() }) }) { pad ->
        if (result.error != null) { Column(Modifier.padding(pad)) { Message(result.error) }; return@Scaffold }
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(result.maker, style = MaterialTheme.typography.titleMedium)
                    listOfNotNull(
                        result.year?.let { "Built $it" },
                        result.plant.ifBlank { null }?.let { "Plant: $it" },
                    ).forEach { Text(it) }
                    if (result.europe) Text(
                        "Ford VINs don’t include the engine, so fill that in below (or look the car up on DVSA).",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            if (result.models.size > 1) {
                Text("This VIN could be one of these – tap yours:")
                result.models.forEach { m ->
                    FilterChip(selected = form.modelId == m.modelId, onClick = { form.modelId = m.modelId; form.generation = m.generation },
                        label = { Text(listOf(app.models.name(m.modelId), app.models.generationName(m.modelId, m.generation)).filter { it.isNotBlank() }.joinToString(" – ")) })
                }
            } else if (result.models.isEmpty()) {
                Text("ServiceBook doesn’t recognise the model from this VIN yet – pick it below.")
            }
            OutlinedButton(enabled = !busy, onClick = {
                busy = true; lookupMsg = null
                scope.launch {
                    try { form.apply(app.mot.byVin(result.vin)); lookupMsg = "Details filled in from DVSA." }
                    catch (e: Exception) { lookupMsg = e.message }
                    busy = false
                }
            }) { if (busy) CircularProgressIndicator(Modifier.padding(end = 8.dp)); Text("Fill in from DVSA (MOT, engine size)") }
            lookupMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            CarForm(form)
            Button(enabled = form.valid, onClick = { val car = form.toCar(); app.garage.put(car); nav.openNewCar(car.id) }, modifier = Modifier.fillMaxWidth()) {
                Text("Save to My garage")
            }
        }
    }
}

// ---------------------------------------------------------------- by number plate

@Composable
fun AddRegScreen(nav: NavHostController) {
    var reg by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var vehicle by remember { mutableStateOf<Vehicle?>(null) }
    val form = remember { CarFormState(Car(name = "", modelId = "")) }
    val scope = rememberCoroutineScope()

    Scaffold(topBar = { Bar("Add by number plate", onBack = { nav.popBackStack() }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!app.settings.dvsaReady) {
                Text("Number plate lookups use your own free DVSA MOT history key. Add it in Settings first.")
                Button(onClick = { nav.navigate(Routes.SETTINGS) }) { Text("Open Settings") }
                return@Column
            }
            OutlinedTextField(reg, { reg = it.uppercase() }, label = { Text("Number plate") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters))
            Button(enabled = reg.isNotBlank() && !busy, onClick = {
                busy = true; error = null
                scope.launch {
                    try {
                        val v = app.mot.byReg(reg)
                        if (!v.make.equals("FORD", ignoreCase = true)) error = "That’s a ${v.make.lowercase().replaceFirstChar { it.uppercase() }}, not a Ford – you can still save it."
                        vehicle = v; form.apply(v)
                    } catch (e: Exception) { error = e.message }
                    busy = false
                }
            }, modifier = Modifier.fillMaxWidth()) { if (busy) CircularProgressIndicator(Modifier.padding(end = 8.dp)); Text("Look up") }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            vehicle?.let { v ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("${v.make} ${v.model}", style = MaterialTheme.typography.titleMedium)
                        listOfNotNull(
                            v.colour.ifBlank { null }, v.fuel.ifBlank { null },
                            v.engineCc.ifBlank { null }?.let { "$it cc" },
                            v.firstUsed.ifBlank { null }?.let { "First registered ${nice(it)}" },
                            v.nextMot.ifBlank { null }?.let { "MOT due ${nice(it)}" },
                        ).forEach { Text(it) }
                    }
                }
                CarForm(form)
                Button(enabled = form.valid, onClick = { val car = form.toCar(); app.garage.put(car); nav.openNewCar(car.id) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Save to My garage")
                }
            }
        }
    }
}

// ---------------------------------------------------------------- from the list

@Composable
fun AddManualScreen(nav: NavHostController, model: String) {
    val form = remember { CarFormState(Car(name = "", modelId = model)) }
    Scaffold(topBar = { Bar("Pick your model", onBack = { nav.popBackStack() }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CarForm(form)
            Button(enabled = form.valid, onClick = { val car = form.toCar(); app.garage.put(car); nav.openNewCar(car.id) }, modifier = Modifier.fillMaxWidth()) {
                Text("Save to My garage")
            }
        }
    }
}

// ---------------------------------------------------------------- edit

@Composable
fun EditCarScreen(nav: NavHostController, id: String) {
    val car = app.garage.get(id) ?: run { Message("This car has been removed."); return }
    val form = remember(id) { CarFormState(car) }
    var confirm by remember { mutableStateOf(false) }
    Scaffold(topBar = { Bar("Edit car", car.name, onBack = { nav.popBackStack() }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CarForm(form, showIntervals = true)
            Button(enabled = form.valid, onClick = { app.garage.put(form.toCar()); nav.popBackStack() }, modifier = Modifier.fillMaxWidth()) { Text("Save") }
            OutlinedButton(onClick = { confirm = true }, modifier = Modifier.fillMaxWidth()) { Text("Remove from My garage") }
        }
    }
    if (confirm) Confirm("Remove ${car.name}?", "This also deletes its notes, imported documents and service log from this phone.", "Remove", onYes = {
        app.docs.removeCar(id); app.notes.removeCar(id); app.log.removeCar(id); app.garage.remove(id)
        nav.popBackStack(Routes.HOME, inclusive = false)
    }) { confirm = false }
}
