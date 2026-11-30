package dev.vantara.fordservicebook.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import dev.vantara.fordservicebook.CrashLog

@Composable
fun HomeScreen(nav: NavHostController) {
    val context = LocalContext.current
    val cars by app.garage.items.collectAsState()
    var crash by remember { mutableStateOf(CrashLog.read(context)) }

    // Reminders need notification permission on Android 13+.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(cars.isNotEmpty()) {
        if (cars.isNotEmpty() && Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    Scaffold(topBar = {
        Bar("Ford ServiceBook", actions = { IconButton(onClick = { nav.navigate(Routes.SETTINGS) }) { Icon(Icons.Default.Settings, "Settings") } })
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            crash?.let { report ->
                item { CrashCard(report) { CrashLog.clear(context); crash = null } }
            }
            item { AddCarCard(nav) }
            if (cars.isNotEmpty()) item { SectionTitle("My garage") }
            items(cars, key = { it.id }) { car ->
                val due = app.log.due(car).filter { it.soon }
                Row2(
                    Icons.Default.DirectionsCar, car.name,
                    listOfNotNull(
                        car.reg.ifBlank { null },
                        listOf(app.models.name(car.modelId), car.year?.toString().orEmpty()).filter { it.isNotBlank() }.joinToString(" "),
                        due.firstOrNull()?.let { if (it.overdue) "${it.label} overdue" else "${it.label} due soon" },
                    ).joinToString(" · "),
                    onClick = { nav.navigate(Routes.car(car.id)) },
                ) { if (due.isNotEmpty()) Icon(Icons.Default.Warning, "Due", tint = MaterialTheme.colorScheme.error) }
                HorizontalDivider()
            }
            if (!app.guides.available) item {
                Text(
                    "This copy of the app was built without the repair guides.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun AddCarCard(nav: NavHostController) {
    var vin by rememberSaveable { mutableStateOf("") }
    Card(Modifier.fillMaxWidth().padding(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Add a car", style = MaterialTheme.typography.titleMedium)
            Button(onClick = { nav.navigate(Routes.ADD_REG) }, modifier = Modifier.fillMaxWidth()) { Text("Look up by number plate") }
            OutlinedTextField(
                value = vin, onValueChange = { vin = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(17) },
                label = { Text("VIN (17 characters)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (vin.isNotBlank()) nav.navigate(Routes.addVin(vin)) }),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { nav.navigate(Routes.addVin(vin)) }, enabled = vin.length == 17, modifier = Modifier.weight(1f)) { Text("Find my car") }
                OutlinedButton(onClick = { nav.navigate(Routes.SCAN) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.CameraAlt, null); Spacer(Modifier.padding(4.dp)); Text("Scan")
                }
            }
            TextButton(onClick = { nav.navigate(Routes.addManual()) }) {
                Icon(Icons.Default.List, null); Spacer(Modifier.padding(4.dp)); Text("Pick the model from a list")
            }
        }
    }
}

@Composable
private fun CrashCard(report: String, onDismiss: () -> Unit) {
    val clip = LocalClipboardManager.current
    Card(Modifier.fillMaxWidth().padding(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.padding(16.dp)) {
            Text("The app closed unexpectedly last time.", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            Text("You can copy the details for a bug report. Nothing has been sent anywhere.", style = MaterialTheme.typography.bodySmall)
            Row {
                TextButton(onClick = { clip.setText(AnnotatedString(report)) }) { Text("Copy details") }
                TextButton(onClick = onDismiss) { Text("Dismiss") }
            }
        }
    }
}
