package dev.vantara.fordservicebook.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import dev.vantara.fordservicebook.data.LogEntry
import dev.vantara.fordservicebook.data.Note
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

// ---------------------------------------------------------------- DIY note

@Composable
fun NoteScreen(nav: NavHostController, carId: String, id: String) {
    val existing = remember(id) { app.notes.get(id) }
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var body by remember { mutableStateOf(existing?.body ?: "") }
    var date by remember { mutableStateOf(existing?.date ?: LocalDate.now().toString()) }
    val photos = remember { mutableStateListOf<String>().apply { addAll(existing?.photos.orEmpty()) } }
    var confirm by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        uris.forEach { runCatching { photos += app.notes.addPhoto(it) } }
    }
    fun save() {
        app.notes.put(Note(id = existing?.id ?: java.util.UUID.randomUUID().toString(), carId = carId, title = title.trim(), body = body, date = date, photos = photos.toList()))
        nav.popBackStack()
    }

    Scaffold(topBar = {
        Bar(if (existing == null) "New note" else "Note", app.garage.get(carId)?.name, onBack = { nav.popBackStack() }) {
            if (existing != null) IconButton(onClick = { confirm = true }) { Icon(Icons.Default.Delete, "Delete") }
            TextButton(onClick = { save() }) { Text("Save") }
        }
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(title, { title = it }, label = { Text("Job (e.g. Injector 2 removal)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            DateField("Date", date) { date = it }
            OutlinedTextField(body, { body = it }, label = { Text("Steps, torque figures, part numbers…") }, modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp))
            OutlinedButton(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Icon(Icons.Default.AddAPhoto, null, Modifier.padding(end = 8.dp)); Text("Add photos")
            }
            if (photos.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(photos.toList(), key = { it }) { name ->
                    val bmp = remember(name) { runCatching { decodeThumb(app.notes.photo(name).path) }.getOrNull() }
                    Box {
                        if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.size(140.dp), contentScale = ContentScale.Crop)
                        IconButton(onClick = { photos.remove(name); app.notes.photo(name).delete() }) { Icon(Icons.Default.Close, "Remove photo") }
                    }
                }
            }
        }
    }
    if (confirm) Confirm("Delete this note?", "Its photos are deleted too.", "Delete", onYes = { app.notes.remove(id); nav.popBackStack() }) { confirm = false }
}

private fun decodeThumb(path: String): android.graphics.Bitmap? {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, o)
    var sample = 1
    while (o.outWidth / sample > 600) sample *= 2
    return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
}

// ---------------------------------------------------------------- service log entry

@Composable
fun LogEntryScreen(nav: NavHostController, carId: String, id: String) {
    val existing = remember(id) { app.log.value.firstOrNull { it.id == id } }
    var kind by remember { mutableStateOf(existing?.kind ?: LogEntry.KIND_SERVICE) }
    var date by remember { mutableStateOf(existing?.date ?: LocalDate.now().toString()) }
    var mileage by remember { mutableStateOf(existing?.mileage?.toString() ?: "") }
    var cost by remember { mutableStateOf(existing?.cost ?: "") }
    var details by remember { mutableStateOf(existing?.details ?: "") }
    var confirm by remember { mutableStateOf(false) }

    Scaffold(topBar = {
        Bar(if (existing == null) "Add to service log" else "Service log", app.garage.get(carId)?.name, onBack = { nav.popBackStack() }) {
            if (existing != null) IconButton(onClick = { confirm = true }) { Icon(Icons.Default.Delete, "Delete") }
        }
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Picker("Type", kind, LogEntry.KINDS.map { it to it }, Modifier.fillMaxWidth()) { kind = it }
            DateField("Date", date) { date = it }
            OutlinedTextField(mileage, { mileage = it.filter { c -> c.isDigit() }.take(7) }, label = { Text("Mileage") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            OutlinedTextField(cost, { cost = it.filter { c -> c.isDigit() || c == '.' }.take(9) }, label = { Text("Cost (£)") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            OutlinedTextField(details, { details = it }, label = { Text("What was done, parts used, who did it") }, modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp))
            Button(onClick = {
                app.log.put(LogEntry(id = existing?.id ?: java.util.UUID.randomUUID().toString(), carId = carId, date = date,
                    mileage = mileage.toIntOrNull(), kind = kind, details = details.trim(), cost = cost))
                // An MOT entry moves the MOT due date on a year.
                if (kind == "MOT") app.garage.get(carId)?.let { car ->
                    runCatching { LocalDate.parse(date).plusYears(1).minusDays(1).toString() }.getOrNull()?.let { due ->
                        if (car.motDue.isBlank() || due > car.motDue) app.garage.put(car.copy(motDue = due))
                    }
                }
                nav.popBackStack()
            }, modifier = Modifier.fillMaxWidth()) { Text("Save") }
        }
    }
    if (confirm) Confirm("Delete this entry?", "", "Delete", onYes = { app.log.remove(id); nav.popBackStack() }) { confirm = false }
}

/** A read-only text field that opens a date picker. Dates are kept as yyyy-MM-dd. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, value: String, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text("$label: ${nice(value)}") }
    }
    if (open) {
        val initial = runCatching { LocalDate.parse(value).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
        val state = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()) }
                    open = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}
