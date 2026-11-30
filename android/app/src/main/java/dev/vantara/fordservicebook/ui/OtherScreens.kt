package dev.vantara.fordservicebook.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.EventNote
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import dev.vantara.fordservicebook.BuildConfig
import dev.vantara.fordservicebook.data.Vehicle
import dev.vantara.fordservicebook.data.nextMot

// ---------------------------------------------------------------- MOT history

@Composable
fun MotScreen(nav: NavHostController, carId: String) {
    val car = app.garage.get(carId) ?: run { Message("This car has been removed."); return }
    var state by remember { mutableStateOf<Result<Vehicle>?>(null) }
    LaunchedEffect(carId) {
        state = runCatching { if (car.reg.isNotBlank()) app.mot.byReg(car.reg) else app.mot.byVin(car.vin) }
        state?.getOrNull()?.let { v ->
            // Keep the car's MOT due date up to date for reminders.
            if (v.nextMot.isNotBlank() && v.nextMot != car.motDue) app.garage.put(car.copy(motDue = v.nextMot))
        }
    }
    Scaffold(topBar = { Bar("MOT history", car.reg.ifBlank { car.name }, onBack = { nav.popBackStack() }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            when (val s = state) {
                null -> Spinner()
                else -> s.fold({ MotList(it) }, { e ->
                    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center) {
                        Text(e.message ?: "Lookup failed.")
                        if (!app.settings.dvsaReady) Button(onClick = { nav.navigate(Routes.SETTINGS) }, modifier = Modifier.padding(top = 12.dp)) { Text("Open Settings") }
                    }
                })
            }
        }
    }
}

@Composable
private fun MotList(v: Vehicle) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("${v.make} ${v.model}", style = MaterialTheme.typography.titleMedium)
                    if (v.nextMot.isNotBlank()) Text("MOT valid until ${nice(v.nextMot)}")
                    when (v.recall.uppercase()) {
                        "YES" -> Text("This vehicle has an outstanding safety recall – contact a Ford dealer.", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                        "NO" -> Text("No outstanding safety recalls.")
                        else -> {}
                    }
                }
            }
        }
        if (v.tests.isEmpty()) item { Text("No MOT tests yet – the car may be too new.") }
        items(v.tests.sortedByDescending { it.date }) { t ->
            val pass = t.result.startsWith("PASS", ignoreCase = true)
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = if (pass) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.errorContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("${nice(t.date)} – ${if (pass) "Pass" else "Fail"}", style = MaterialTheme.typography.titleSmall)
                    if (t.mileage.isNotBlank()) Text("${t.mileage} ${if (t.unit.equals("KM", true)) "km" else "miles"}")
                    if (t.expiry.isNotBlank()) Text("Expires ${nice(t.expiry)}", style = MaterialTheme.typography.bodySmall)
                    t.defects.forEach { d ->
                        Text("• ${d.type.lowercase().replaceFirstChar { it.uppercase() }}: ${d.text}", style = MaterialTheme.typography.bodySmall,
                            color = if (d.dangerous) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
        item { Text("Contains public sector information from the DVSA, licensed under the Open Government Licence v3.0.", style = MaterialTheme.typography.bodySmall) }
    }
}

// ---------------------------------------------------------------- settings

@Composable
fun SettingsScreen(nav: NavHostController) {
    val s = app.settings
    var clientId by remember { mutableStateOf(s.dvsaClientId) }
    var secret by remember { mutableStateOf(s.dvsaClientSecret) }
    var key by remember { mutableStateOf(s.dvsaApiKey) }
    var tokenUrl by remember { mutableStateOf(s.dvsaTokenUrl) }
    var scope by remember { mutableStateOf(s.dvsaScope) }
    var reminders by remember { mutableStateOf(s.remindersOn) }
    var saved by remember { mutableStateOf(false) }
    val context = LocalContext.current

    Scaffold(topBar = { Bar("Settings", onBack = { nav.popBackStack() }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Reminders", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Notify me when a service or MOT is due within 30 days", Modifier.weight(1f))
                Switch(reminders, { reminders = it; s.remindersOn = it })
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("DVSA MOT history", style = MaterialTheme.typography.titleMedium)
            Text(
                "Number plate lookups and MOT history use your own free DVSA key. Register at documentation.history.mot.api.gov.uk – DVSA emails you these details. They’re kept on this phone only.",
                style = MaterialTheme.typography.bodySmall,
            )
            TextButton(onClick = { open(context, "https://documentation.history.mot.api.gov.uk/mot-history-api/register") }) { Text("Register for a DVSA key") }
            OutlinedTextField(clientId, { clientId = it; saved = false }, label = { Text("Client ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(secret, { secret = it; saved = false }, label = { Text("Client secret") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                visualTransformation = PasswordVisualTransformation())
            OutlinedTextField(key, { key = it; saved = false }, label = { Text("API key") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                visualTransformation = PasswordVisualTransformation())
            OutlinedTextField(tokenUrl, { tokenUrl = it; saved = false }, label = { Text("Token URL (https://login.microsoftonline.com/…/token)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(scope, { scope = it; saved = false }, label = { Text("Scope") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                s.dvsaClientId = clientId; s.dvsaClientSecret = secret; s.dvsaApiKey = key; s.dvsaTokenUrl = tokenUrl; s.dvsaScope = scope
                saved = true
            }, modifier = Modifier.fillMaxWidth()) { Text(if (saved) "Saved" else "Save DVSA details") }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("About", style = MaterialTheme.typography.titleMedium)
            Text("Ford ServiceBook ${BuildConfig.VERSION_NAME}")
            Text("${app.guides.all.size} repair guides in this copy of the app.", style = MaterialTheme.typography.bodySmall)
            Text("Ford is a trademark of Ford Motor Company. This app is not affiliated with or endorsed by Ford.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

// ---------------------------------------------------------------- search

@Composable
fun SearchScreen(nav: NavHostController, carId: String) {
    val car = app.garage.get(carId) ?: run { Message("This car has been removed."); return }
    var q by rememberSaveable { mutableStateOf("") }
    val words = q.lowercase().split(' ').filter { it.length >= 2 }
    fun hit(vararg text: String) = words.isNotEmpty() && words.all { w -> text.any { it.lowercase().contains(w) } }
    val guides = remember(q) { app.guides.forCar(car).filter { hit(it.title, it.category) } }
    val notes = remember(q) { app.notes.forCar(carId).filter { hit(it.title, it.body) } }
    val docs = remember(q) { app.docs.forCar(carId).filter { hit(it.title) } }
    val log = remember(q) { app.log.forCar(carId).filter { hit(it.kind, it.details) } }

    Scaffold(topBar = { Bar("Search", car.name, onBack = { nav.popBackStack() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            item {
                OutlinedTextField(q, { q = it }, placeholder = { Text("Guides, notes, documents, service log") }, singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, null) }, modifier = Modifier.fillMaxWidth().padding(16.dp))
            }
            if (guides.isNotEmpty()) item { SectionTitle("Repair guides") }
            items(guides, key = { "g" + it.id }) { Row2(Icons.Default.PictureAsPdf, it.title, it.category, onClick = { nav.navigate(Routes.guide(it.id)) }); HorizontalDivider() }
            if (notes.isNotEmpty()) item { SectionTitle("My notes") }
            items(notes, key = { "n" + it.id }) { Row2(Icons.Default.EditNote, it.title.ifBlank { "Untitled note" }, nice(it.date), onClick = { nav.navigate(Routes.note(carId, it.id)) }); HorizontalDivider() }
            if (docs.isNotEmpty()) item { SectionTitle("Documents") }
            items(docs, key = { "d" + it.id }) { Row2(Icons.Default.Description, it.title, null, onClick = { nav.navigate(Routes.doc(it.id)) }); HorizontalDivider() }
            if (log.isNotEmpty()) item { SectionTitle("Service log") }
            items(log, key = { "l" + it.id }) { Row2(Icons.Default.EventNote, "${it.kind} – ${nice(it.date)}", it.details, onClick = { nav.navigate(Routes.log(carId, it.id)) }); HorizontalDivider() }
            if (words.isNotEmpty() && guides.isEmpty() && notes.isEmpty() && docs.isEmpty() && log.isEmpty()) item { Text("Nothing found for “$q”.", Modifier.padding(16.dp)) }
        }
    }
}
