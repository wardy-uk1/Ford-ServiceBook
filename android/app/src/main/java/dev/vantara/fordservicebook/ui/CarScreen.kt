package dev.vantara.fordservicebook.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.EventNote
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import dev.vantara.fordservicebook.data.Car
import android.widget.Toast

private val TABS = listOf("Overview", "Guides", "Notes", "Documents", "Service log")

@Composable
fun CarScreen(nav: NavHostController, id: String) {
    val cars by app.garage.items.collectAsState()
    val car = cars.firstOrNull { it.id == id } ?: run { Message("This car has been removed."); return }
    var tab by rememberSaveable { mutableStateOf(0) }
    val context = LocalContext.current
    val importPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try { app.docs.import(car.id, uri) } catch (e: Exception) { Toast.makeText(context, "Couldn’t import: ${e.message}", Toast.LENGTH_LONG).show() }
    }

    Scaffold(
        topBar = {
            Column {
                Bar(car.name, listOf(car.reg, app.models.name(car.modelId), car.year?.toString().orEmpty()).filter { it.isNotBlank() }.joinToString(" · "),
                    onBack = { nav.popBackStack() }, actions = {
                        IconButton(onClick = { nav.navigate(Routes.search(car.id)) }) { Icon(Icons.Default.Search, "Search") }
                        IconButton(onClick = { nav.navigate(Routes.editCar(car.id)) }) { Icon(Icons.Default.Edit, "Edit car") }
                    })
                ScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
                    TABS.forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) }) }
                }
            }
        },
        floatingActionButton = {
            when (tab) {
                2 -> ExtendedFloatingActionButton(onClick = { nav.navigate(Routes.note(car.id)) }, icon = { Icon(Icons.Default.Add, null) }, text = { Text("New note") })
                3 -> ExtendedFloatingActionButton(onClick = { importPdf.launch(arrayOf("application/pdf")) }, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Import PDF") })
                4 -> ExtendedFloatingActionButton(onClick = { nav.navigate(Routes.log(car.id)) }, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Add entry") })
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            when (tab) {
                0 -> Overview(nav, car) { tab = it }
                1 -> GuidesTab(nav, car)
                2 -> NotesTab(nav, car)
                3 -> DocsTab(nav, car)
                4 -> LogTab(nav, car)
            }
        }
    }
}

@Composable
private fun Overview(nav: NavHostController, car: Car, goTab: (Int) -> Unit) {
    val log by app.log.items.collectAsState()
    val due = remember(log, car) { app.log.due(car) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        due.forEach { d ->
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(
                containerColor = when { d.overdue -> MaterialTheme.colorScheme.errorContainer; d.soon -> MaterialTheme.colorScheme.tertiaryContainer; else -> MaterialTheme.colorScheme.surfaceVariant },
            )) {
                Column(Modifier.padding(16.dp)) {
                    Text(if (d.overdue) "${d.label} overdue" else "Next ${d.label}", style = MaterialTheme.typography.titleMedium)
                    Text(listOfNotNull(d.date?.let { nice(it) }, d.miles?.let { "%,d miles".format(it) }).joinToString(" or "))
                }
            }
        }
        if (due.none { it.label == "Service" }) Text(
            "Add a service to the service log and ServiceBook will work out when the next one is due.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Details", style = MaterialTheme.typography.titleMedium)
                listOf(
                    "Model" to listOf(app.models.name(car.modelId), app.models.generationName(car.modelId, car.generation)).filter { it.isNotBlank() }.joinToString(" – "),
                    "Number plate" to car.reg, "VIN" to car.vin, "Year" to (car.year?.toString() ?: ""),
                    "Engine" to car.engine, "Fuel" to car.fuel, "Colour" to car.colour,
                    "Mileage" to (app.log.latestMileage(car.id)?.let { "%,d (from the service log)".format(it) } ?: ""),
                    "Service every" to "${car.serviceMonths} months or %,d miles".format(car.serviceMiles),
                ).filter { it.second.isNotBlank() }.forEach { (k, v) -> Text("$k: $v") }
            }
        }
        if (car.reg.isNotBlank() || car.vin.isNotBlank()) {
            OutlinedButton(onClick = { nav.navigate(Routes.mot(car.id)) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.FactCheck, null, Modifier.padding(end = 8.dp)); Text("MOT history and recalls")
            }
        }
        OutlinedButton(onClick = { goTab(1) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Build, null, Modifier.padding(end = 8.dp)); Text("Repair guides (${app.guides.forCar(car).size})")
        }
    }
}

@Composable
private fun GuidesTab(nav: NavHostController, car: Car) {
    val all = remember(car) { app.guides.forCar(car) }
    var filter by rememberSaveable { mutableStateOf("") }
    if (!app.guides.available) { Message("This copy of the app was built without the repair guides."); return }
    if (all.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center) {
            Text("No guides for ${app.models.name(car.modelId)} yet.")
            if (car.generation.isNotBlank()) Button(onClick = { app.garage.put(car.copy(generation = "")) }, modifier = Modifier.padding(top = 12.dp)) {
                Text("Show guides for every generation")
            }
        }
        return
    }
    val words = filter.lowercase().split(' ').filter { it.isNotBlank() }
    val shown = all.filter { g -> words.all { g.title.lowercase().contains(it) || g.category.lowercase().contains(it) } }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            OutlinedTextField(filter, { filter = it }, label = { Text("Filter guides (e.g. brake pads)") }, singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, null) }, modifier = Modifier.fillMaxWidth().padding(16.dp))
        }
        shown.groupBy { it.category }.toSortedMap().forEach { (cat, list) ->
            item(key = "cat-$cat") { SectionTitle(cat) }
            items(list.sortedBy { it.title }, key = { it.id }) { g ->
                Row2(Icons.Default.PictureAsPdf, g.title,
                    if (car.generation.isBlank()) app.models.generationName(g.model, g.generation) else null,
                    onClick = { nav.navigate(Routes.guide(g.id)) })
                HorizontalDivider()
            }
        }
        if (shown.isEmpty()) item { Text("Nothing matches “$filter”.", Modifier.padding(16.dp)) }
    }
}

@Composable
private fun NotesTab(nav: NavHostController, car: Car) {
    val all by app.notes.items.collectAsState()
    val notes = all.filter { it.carId == car.id }.sortedByDescending { it.date }
    if (notes.isEmpty()) { Message("Write up jobs you do – steps, torque figures, part numbers and photos – so they’re here next time."); return }
    LazyColumn(Modifier.fillMaxSize()) {
        items(notes, key = { it.id }) { n ->
            Row2(Icons.Default.EditNote, n.title.ifBlank { "Untitled note" },
                listOf(nice(n.date), n.body.lineSequence().firstOrNull().orEmpty(), if (n.photos.isNotEmpty()) "${n.photos.size} photo(s)" else "").filter { it.isNotBlank() }.joinToString(" · "),
                onClick = { nav.navigate(Routes.note(car.id, n.id)) })
            HorizontalDivider()
        }
    }
}

@Composable
private fun DocsTab(nav: NavHostController, car: Car) {
    val all by app.docs.items.collectAsState()
    val docs = all.filter { it.carId == car.id }.sortedBy { it.title.lowercase() }
    if (docs.isEmpty()) { Message("Import PDFs you own – owner’s manual, Haynes manual, receipts – and they’ll be kept here, offline."); return }
    LazyColumn(Modifier.fillMaxSize()) {
        items(docs, key = { it.id }) { d ->
            Row2(Icons.Default.Description, d.title, "Added ${nice(d.added)}", onClick = { nav.navigate(Routes.doc(d.id)) })
            HorizontalDivider()
        }
    }
}

@Composable
private fun LogTab(nav: NavHostController, car: Car) {
    val all by app.log.items.collectAsState()
    val entries = remember(all, car.id) { app.log.forCar(car.id) }
    if (entries.isEmpty()) { Message("Record services, MOTs, repairs and parts with the date and mileage. Services also set your next-service reminder."); return }
    LazyColumn(Modifier.fillMaxSize()) {
        items(entries, key = { it.id }) { e ->
            Row2(Icons.Default.EventNote, "${e.kind} – ${nice(e.date)}",
                listOf(e.mileage?.let { "%,d miles".format(it) }.orEmpty(), e.cost.ifBlank { "" }.let { if (it.isBlank()) "" else "£$it" }, e.details.lineSequence().firstOrNull().orEmpty())
                    .filter { it.isNotBlank() }.joinToString(" · "),
                onClick = { nav.navigate(Routes.log(car.id, e.id)) })
            HorizontalDivider()
        }
    }
}
