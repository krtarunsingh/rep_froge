package com.tarunsingh.repforge.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.navigation.NavHostController
import com.tarunsingh.repforge.RepForgeModel
import com.tarunsingh.repforge.data.TrainingState
import com.tarunsingh.repforge.data.validateProfile
import com.tarunsingh.repforge.data.validateSettings
import com.tarunsingh.repforge.model.*
import java.time.LocalDate
import java.util.UUID

@Composable
fun ProfileScreen(state: TrainingState, settings: Settings, today: LocalDate, nav: NavHostController, model: RepForgeModel) {
    var edit by rememberSaveable { mutableStateOf(false) }
    val profile = state.profile
    val weight = state.measurements.firstOrNull { it.weight != null }?.weight
    Page("Profile") {
        Panel {
            Row(horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically) {
                IconTile(Icons.Outlined.PersonOutline, true)
                Column(Modifier.weight(1f)) {
                    Text(profile.name, style = MaterialTheme.typography.headlineSmall)
                    if (profile.occupation.isNotBlank()) Muted(profile.occupation)
                }
                IconButton({ edit = true }) { Icon(Icons.Outlined.Edit, "Edit profile") }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val metrics = listOfNotNull(
                profile.age(today)?.let { "$it years" },
                profile.height?.let { "${number(it)} cm" },
                weight?.let { "${displayLoad(it, settings.pounds)} ${loadLabel(settings.pounds)}" }
            )
            if (metrics.isNotEmpty()) Text(metrics.joinToString(" · "))
            Muted("Gym at ${profile.gymTime} · ${profile.days.sorted().joinToString(" ") { dayName(it).take(3) }}")
            Muted(listOf(profile.lifestyle, "Sunday recovery optional").filter(String::isNotBlank).joinToString(" · "))
        }
        Panel {
            Section("Training goals")
            Text("Build an athletic physique and improve strength, stamina, and consistency.")
            Muted("Develop upper and lower body, strengthen the core and lower back, and improve neck mobility and posture.")
        }
        ActionRow("Settings", "Theme, units, timers, reminders and data", Icons.Outlined.Settings) { nav.navigate("settings") }
        ActionRow("Desk mobility", "A routine for desk-heavy days", Icons.Outlined.SelfImprovement) { nav.navigate("mobility") }
        ActionRow("Body measurements", "Log your weight or circumferences", Icons.Outlined.MonitorWeight) { nav.navigate("measurements") }
        Wordmark()
        Muted("Forge your strongest self.")
    }
    if (edit) EditProfile(profile, weight, settings, { edit = false }) { person, newWeight ->
        model.run {
            model.store.saveProfile(person)
            if (newWeight != null && (weight == null || kotlin.math.abs(newWeight - weight) > 0.005)) {
                model.store.measure(Measurement(UUID.randomUUID().toString(), today.toString(), weight = newWeight))
            }
        }
        edit = false
    }
}

@Composable
private fun EditProfile(profile: Profile, weight: Double?, settings: Settings, close: () -> Unit, save: (Profile, Double?) -> Unit) {
    var name by rememberSaveable { mutableStateOf(profile.name) }
    var dob by rememberSaveable { mutableStateOf(profile.dob) }
    var height by rememberSaveable { mutableStateOf(profile.height?.let(::number).orEmpty()) }
    var gym by rememberSaveable { mutableStateOf(profile.gymTime) }
    var currentWeight by rememberSaveable { mutableStateOf(weight?.let { displayLoad(it, settings.pounds) }.orEmpty()) }
    var days by rememberSaveable { mutableStateOf(profile.days) }
    val next = profile.copy(name = name.trim(), dob = dob.trim(), height = height.replace(',', '.').toDoubleOrNull(),
        gymTime = gym.trim(), days = days.sorted())
    val newWeight = parseLoad(currentWeight, settings.pounds)
    val valid = runCatching { validateProfile(next) }.isSuccess && (height.isBlank() || next.height != null) &&
        (currentWeight.isBlank() || newWeight?.let { it in 1.0..700.0 } == true)
    AlertDialog(close, title = { Text("Edit profile") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Entry(name, { name = it }, "Name")
            Entry(dob, { dob = it }, "Birth date (YYYY-MM-DD)")
            Entry(height, { height = it }, "Height (cm)", keyboard = KeyboardType.Decimal)
            Entry(currentWeight, { currentWeight = it }, "Body weight (${loadLabel(settings.pounds)})", keyboard = KeyboardType.Decimal)
            Entry(gym, { gym = it }, "Gym time (HH:MM)")
            Text("Preferred workout days")
            (1..7).forEach { day ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(day in days, { checked -> days = if (checked) days + day else days - day })
                    Text(dayName(day))
                }
            }
        }
    }, confirmButton = { TextButton({ save(next, newWeight) }, enabled = valid) { Text("Save") } }, dismissButton = { TextButton(close) { Text("Cancel") } })
}

@Composable
fun SettingsScreen(settings: Settings, nav: NavHostController, model: RepForgeModel) {
    val context = LocalContext.current
    val requestNotification = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) model.notice("Allow notifications in Android settings to receive reminders.")
    }
    fun notifyPermission(enabled: Boolean) {
        if (enabled && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestNotification.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    var config by rememberSaveable { mutableStateOf("") }
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    var restoreUri by rememberSaveable { mutableStateOf<String?>(null) }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        restoreUri = uri?.toString()
    }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) model.run { model.store.export(uri, settings, csv = false, includePhotos = true); model.notice("Backup saved") }
    }
    val exportJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) model.run { model.store.export(uri, settings, csv = false, includePhotos = false); model.notice("JSON export saved") }
    }
    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) model.run { model.store.export(uri, settings, csv = true, includePhotos = false); model.notice("CSV export saved") }
    }
    Page("Settings", back = { nav.popBackStack() }) {
        Panel {
            Section("Appearance")
            Choice("Theme", settings.theme, listOf("Dark", "Light", "System")) { value -> model.setting { it.copy(theme = value) } }
            Choice("Weight unit", if (settings.pounds) "Pounds" else "Kilograms", listOf("Kilograms", "Pounds")) { value ->
                model.setting { it.copy(pounds = value == "Pounds") }
            }
        }
        Panel {
            Section("Workout")
            Toggle("Beginner mode", "Use up to two working sets per exercise", settings.beginner) { checked -> model.setting { it.copy(beginner = checked) } }
            if (settings.beginner) TextButton({ config = "volume" }) { Text("Restore full volume by training day") }
            Toggle("Reduced volume", "Temporarily cap working sets at two", settings.reduced) { checked -> model.setting { it.copy(reduced = checked) } }
            Toggle("Prefill last load", "Use your previously recorded weight", settings.prefill) { checked -> model.setting { it.copy(prefill = checked) } }
            Toggle("Progression suggestions", "Consider small load adjustments when your recent sets qualify", settings.showProgression) { checked ->
                model.setting { it.copy(showProgression = checked) }
            }
            Toggle("Automatic rest", "Start after a completed working set", settings.autoRest) { checked -> model.setting { it.copy(autoRest = checked) } }
            Toggle("Timer sound", "Play a short tone when rest ends", settings.sound) { checked -> model.setting { it.copy(sound = checked) } }
            Toggle("Timer vibration", "Vibrate when rest ends", settings.vibration) { checked -> model.setting { it.copy(vibration = checked) } }
            TextButton({ config = "rest" }) { Text(if (settings.restOverride == 0) "Default rest · By exercise" else "Default rest · ${settings.restOverride}s") }
            TextButton({ config = "treadmill" }) { Text("Edit treadmill stages") }
        }
        Panel {
            Section("Reminders")
            Toggle("Training reminder", "At your preferred gym time on selected days", settings.gymReminder) { checked ->
                model.setting { it.copy(gymReminder = checked) }; notifyPermission(checked)
            }
            Toggle("Desk movement reminders", "${settings.workStart}–${settings.workEnd} · Every ${settings.breakMinutes} min on weekdays", settings.mobilityReminder) { checked ->
                model.setting { it.copy(mobilityReminder = checked) }; notifyPermission(checked)
            }
            TextButton({ config = "hours" }) { Text("Edit working hours and interval") }
        }
        ActionRow("Edit workout plan", "Choose a day and adjust its exercises", Icons.Outlined.EditCalendar) { nav.navigate("workouts") }
        OutlinedButton({ confirmReset = true }, Modifier.fillMaxWidth()) { Text("Restore all default plans") }
        Section("Local data")
        ActionRow("Back up RepForge", "Save a JSON backup with private photos", Icons.Outlined.SaveAlt) {
            backup.launch("RepForge-backup-${LocalDate.now()}.json")
        }
        ActionRow("Restore backup", "Replace local data with a RepForge backup", Icons.Outlined.Restore) {
            restore.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
        }
        ActionRow("Export application data", "Save JSON without photo files", Icons.Outlined.DataObject) {
            exportJson.launch("RepForge-data-${LocalDate.now()}.json")
        }
        ActionRow("Export workout history", "Save a CSV of sessions and recorded sets", Icons.Outlined.TableChart) {
            exportCsv.launch("RepForge-workouts-${LocalDate.now()}.csv")
        }
    }
    if (confirmReset) Confirm("Restore all default plans?", "This replaces all seven customized schedules. Your workout history and profile are retained.", "Restore", { confirmReset = false }) {
        model.run { model.store.resetPlans(); model.notice("Defaults restored") }
    }
    restoreUri?.let { path ->
        Confirm("Replace local data?", "Restoring replaces your local plans, profile, sessions, settings, measurements, and photos.", "Restore", { restoreUri = null }) {
            model.run { model.store.restore(path.toUri()); model.notice("Backup restored") }
        }
    }
    if (config == "volume") AlertDialog({ config = "" }, title = { Text("Restore full volume") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Muted("Choose days to return to their planned working sets. Reduced volume still applies while enabled.")
            (1..6).forEach { day ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(day in settings.fullVolumeDays, { selected ->
                        model.setting { current ->
                            current.copy(fullVolumeDays = if (selected) (current.fullVolumeDays + day).distinct()
                                else current.fullVolumeDays - day)
                        }
                    })
                    Text(dayName(day))
                }
            }
        }
    }, confirmButton = { TextButton({ config = "" }) { Text("Done") } })
    else if (config.isNotEmpty()) SettingsDialog(config, settings, { config = "" }) { change ->
        model.setting(change)
        config = ""
    }
}

@Composable
private fun Toggle(name: String, detail: String, current: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium)
            Muted(detail)
        }
        Switch(current, change)
    }
}

@Composable
private fun SettingsDialog(kind: String, settings: Settings, close: () -> Unit, save: ((Settings) -> Settings) -> Unit) {
    val fields = when (kind) {
        "rest" -> listOf("Override (seconds, 0 uses exercise defaults)" to settings.restOverride.toString())
        "hours" -> listOf("Start (HH:MM)" to settings.workStart, "End (HH:MM)" to settings.workEnd, "Interval (15–240 minutes)" to settings.breakMinutes.toString())
        else -> listOf("Warm-up minutes" to number(settings.warmSeconds / 60.0), "Warm-up speed (km/h)" to settings.warmSpeed,
            "Warm-up incline (%)" to settings.warmIncline, "Cooldown minutes (default 10–15)" to number(settings.coolSeconds / 60.0),
            "Cooldown speed (km/h)" to settings.coolSpeed, "Cooldown incline (%)" to settings.coolIncline)
    }
    var inputs by rememberSaveable(kind) { mutableStateOf(fields.map { it.second }) }
    fun apply(s: Settings): Settings = when (kind) {
        "rest" -> s.copy(restOverride = inputs[0].toInt())
        "hours" -> s.copy(workStart = inputs[0].trim(), workEnd = inputs[1].trim(), breakMinutes = inputs[2].toInt())
        else -> s.copy(warmSeconds = (inputs[0].replace(',', '.').toDouble() * 60).toInt(), warmSpeed = inputs[1].trim(),
            warmIncline = inputs[2].trim(), coolSeconds = (inputs[3].replace(',', '.').toDouble() * 60).toInt(),
            coolSpeed = inputs[4].trim(), coolIncline = inputs[5].trim())
    }
    val valid = runCatching { validateSettings(apply(settings)) }.isSuccess
    AlertDialog(close, title = { Text(when (kind) { "rest" -> "Default rest"; "hours" -> "Desk reminders"; else -> "Treadmill settings" }) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            fields.forEachIndexed { i, (label, _) ->
                Entry(inputs[i], { input -> inputs = inputs.toMutableList().apply { set(i, input) } }, label)
            }
        }
    }, confirmButton = { TextButton({ save(::apply) }, enabled = valid) { Text("Save") } }, dismissButton = { TextButton(close) { Text("Cancel") } })
}

