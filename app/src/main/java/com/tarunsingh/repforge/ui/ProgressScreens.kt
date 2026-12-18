package com.tarunsingh.repforge.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.navigation.NavHostController
import com.tarunsingh.repforge.RepForgeModel
import com.tarunsingh.repforge.data.PhotoRow
import com.tarunsingh.repforge.data.TrainingState
import com.tarunsingh.repforge.model.*
import com.google.gson.Gson
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ProgressScreen(state: TrainingState, settings: Settings, catalog: Catalog, today: LocalDate, nav: NavHostController, model: RepForgeModel) {
    var range by rememberSaveable { mutableStateOf("This month") }
    var exerciseName by rememberSaveable { mutableStateOf("") }
    val first = when (range) {
        "This week" -> weekStart(today)
        "This month" -> today.withDayOfMonth(1)
        "Last three months" -> today.minusMonths(3).plusDays(1)
        else -> LocalDate.MIN
    }
    val history = state.history.filter { LocalDate.parse(it.date) in first..today }
    val week = state.history.filter { it.date >= weekStart(today).toString() && it.date <= today.toString() }
    val attended = (1..6).count { day -> week.any {
        it.day == day && it.date == weekStart(today).plusDays(day - 1L).toString() && it.doneSets > 0
    } }
    val month = state.history.count { it.date >= today.withDayOfMonth(1).toString() && it.date <= today.toString() }
    val totalSeconds = history.sumOf { it.duration(it.completed ?: it.started) }
    val volume = history.sumOf { s ->
        s.stages.sumOf { stage ->
            if (catalog.exercise(stage.rx.exerciseId).type !in listOf(ExerciseType.WEIGHTED, ExerciseType.UNILATERAL)) 0.0
            else stage.sets.filter { it.done }.sumOf { (it.weight ?: 0.0) * (it.reps ?: 0) *
                if (catalog.exercise(stage.rx.exerciseId).type == ExerciseType.UNILATERAL) 2 else 1 }
        }
    }
    val personal = remember(history, catalog) { records(history, catalog) }
    val choices = history.flatMap { s ->
        s.stages.filter { it.sets.any(SetLog::done) }.map { catalog.exercise(it.rx.exerciseId) }
    }.distinctBy { it.id }.sortedBy { it.name }
    val selected = choices.firstOrNull { it.name == exerciseName } ?: choices.firstOrNull()
    Page("Progress", "Training history and measurements") {
        Choice("Date range", range, listOf("This week", "This month", "Last three months", "All time")) { range = it }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("${history.size}", "Workouts", Modifier.weight(1f))
            Stat(durationText(totalSeconds), "Training time", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("$attended / 6", "This week", Modifier.weight(1f))
            Stat("$month", "This month", Modifier.weight(1f))
        }
        if (volume > 0) Panel {
            Tag("Recorded training volume")
            Text("${displayLoad(volume, settings.pounds)} ${loadLabel(settings.pounds)}", style = MaterialTheme.typography.headlineSmall)
        }
        Panel {
            Section("Training frequency")
            val chart = if (range == "This week") (0L..6L).map { offset ->
                val date = weekStart(today).plusDays(offset)
                dayName(date.dayOfWeek.value).take(2) to history.count { it.date == date.toString() }.toDouble()
            } else if (range == "This month") (1..5).map { weekNumber ->
                "W$weekNumber" to history.count { (LocalDate.parse(it.date).dayOfMonth - 1) / 7 + 1 == weekNumber }.toDouble()
            } else {
                val buckets = history.groupBy { it.date.substring(0, 7) }.toSortedMap()
                buckets.entries.toList().takeLast(9).map { (monthKey, records) ->
                    LocalDate.parse("$monthKey-01").format(DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)) to records.size.toDouble()
                }
            }
            if (history.isEmpty()) Muted("Complete a workout to see your training frequency.")
            else BarChart(chart, "Sessions")
        }
        if (selected != null) Panel {
            Section("Exercise progression")
            Choice("Exercise", selected.name, choices.map { it.name }) { exerciseName = it }
            val tracks = history.sortedBy { it.started }.mapNotNull { s ->
                val sets = s.stages.filter { it.rx.exerciseId == selected.id }.flatMap { it.sets }.filter { it.done }
                val metric = when {
                    selected.type.weight && sets.any { it.weight != null } ->
                        sets.mapNotNull { it.weight }.let { if (selected.type == ExerciseType.ASSISTED) it.minOrNull() else it.maxOrNull() }
                            ?.let { if (settings.pounds) it * 2.2046226218 else it }
                    selected.type.timed -> sets.mapNotNull { it.seconds }.maxOrNull()?.toDouble()
                    else -> sets.mapNotNull { it.reps }.maxOrNull()?.toDouble()
                }
                metric?.let { LocalDate.parse(s.date).format(DateTimeFormatter.ofPattern("d/M")) to it }
            }.takeLast(8)
            val unit = when {
                selected.type.weight && history.any { session -> session.stages.any { it.rx.exerciseId == selected.id && it.sets.any { log -> log.done && log.weight != null } } } ->
                    if (selected.type == ExerciseType.ASSISTED) "Best assistance (${loadLabel(settings.pounds)})" else "Top load (${loadLabel(settings.pounds)})"
                selected.type.timed -> "Longest hold (s)"
                else -> "Repetitions"
            }
            if (tracks.isEmpty()) Muted("No measured results for this exercise in this range.") else BarChart(tracks, unit)
        }
        Section("Personal records")
        if (personal.isEmpty()) EmptyPanel("No strength records yet", "Your best recorded resistance for each exercise will appear here.", Icons.Outlined.EmojiEvents)
        else Panel {
            personal.forEach {
                Text(catalog.exercise(it.exerciseId).name, style = MaterialTheme.typography.titleMedium)
                Muted("${displayLoad(it.kg, settings.pounds)} ${loadLabel(settings.pounds)} · ${it.date}")
            }
        }
        ActionRow("Workout history", "${state.history.size} saved workouts", Icons.Outlined.History) { nav.navigate("history") }
        ActionRow("Body measurements", state.measurements.firstOrNull { it.weight != null }?.let {
            "${displayLoad(requireNotNull(it.weight), settings.pounds)} ${loadLabel(settings.pounds)}${if (it.initial) " · Initial" else ""}"
        } ?: "Log an optional measurement", Icons.Outlined.MonitorWeight) { nav.navigate("measurements") }
        ActionRow("Progress photos", "${state.photos.size} private photos", Icons.Outlined.PhotoLibrary) { nav.navigate("photos") }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Panel(modifier) {
        Text(value, style = MaterialTheme.typography.headlineSmall)
        Muted(label)
    }
}

@Composable
private fun BarChart(series: List<Pair<String, Double>>, metric: String) {
    val maximum = series.maxOfOrNull { it.second }?.coerceAtLeast(1.0) ?: 1.0
    Muted(metric)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        series.forEach { (label, value) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(number(value), style = MaterialTheme.typography.bodySmall)
                Box(Modifier.height(83.dp).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.widthIn(max = 32.dp).fillMaxWidth().height((80 * value / maximum).toFloat().coerceAtLeast(3f).dp)
                        .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                        .background(if (value > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant))
                }
                Text(label, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
        }
    }
}

@Composable
fun HistoryScreen(sessions: List<Session>, nav: NavHostController) {
    Page("Workout history", "${sessions.size} completed sessions", { nav.popBackStack() }) {
        if (sessions.isEmpty()) EmptyPanel("No completed workouts", "Finish a workout to add it to your history.", Icons.Outlined.History)
        sessions.sortedByDescending { it.completed }.forEach { session ->
            ActionRow(session.title, "${dateText(LocalDate.parse(session.date))} · ${session.doneSets} logged · ${durationText(session.duration(session.completed ?: session.started))}",
                Icons.Outlined.EventAvailable) { nav.navigate("history/${session.id}") }
        }
    }
}

@Composable
fun HistoryDetail(session: Session, history: List<Session>, catalog: Catalog, settings: Settings, nav: NavHostController, model: RepForgeModel) {
    var remove by rememberSaveable { mutableStateOf(false) }
    var editStage by rememberSaveable { mutableIntStateOf(-1) }
    var editSet by rememberSaveable { mutableIntStateOf(-1) }
    var editInfo by rememberSaveable { mutableStateOf(false) }
    val clock = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())
    val records = records(history, catalog).filter { it.date == session.date }
    Page(session.title, dateText(LocalDate.parse(session.date)), { nav.popBackStack() }) {
        Panel {
            Tag("Session summary")
            Text("${session.doneSets} completed sets and stages · ${durationText(session.duration(session.completed ?: session.started))}")
            Muted("${clock.format(Instant.ofEpochMilli(session.started))} – ${clock.format(Instant.ofEpochMilli(requireNotNull(session.completed)))}")
            if (session.notes.isNotBlank()) Muted(session.notes)
            TextButton({ editInfo = true }) { Text("Correct date or notes") }
        }
        session.stages.forEachIndexed { i, stage ->
            val exercise = catalog.exercise(stage.rx.exerciseId)
            Panel {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Thumb(exercise)
                    Text(exercise.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    IconButton({ nav.openGuide(exercise.id) }) { Icon(Icons.AutoMirrored.Outlined.MenuBook, "Exercise instructions") }
                }
                if (stage.skipped) Tag("Skipped")
                records.firstOrNull { p -> p.exerciseId == exercise.id && stage.sets.any { it.done && it.weight == p.kg } }?.let {
                    Tag("Personal record")
                }
                val treadmill = listOfNotNull(stage.speed?.let { "${number(it)} km/h" }, stage.incline?.let { "${number(it)}% incline" })
                if (treadmill.isNotEmpty()) Muted(treadmill.joinToString(" · "))
                stage.sets.forEachIndexed { index, set ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (exercise.type == ExerciseType.CARDIO) "Cardio stage" else "Set ${index + 1}")
                            Muted(if (set.done || set.seconds != null) formatSet(set, exercise, settings.pounds) else "Incomplete")
                            if (set.notes.isNotBlank()) Muted(set.notes)
                        }
                        IconButton({ editStage = i; editSet = index }) { Icon(Icons.Outlined.Edit, "Correct recorded set") }
                    }
                }
            }
        }
        OutlinedButton({ remove = true }, Modifier.fillMaxWidth()) { Text("Delete workout", color = MaterialTheme.colorScheme.error) }
    }
    if (remove) Confirm("Delete workout?", "The session and all its recorded sets will be permanently removed.", "Delete", { remove = false }) {
        model.run { model.store.deleteSession(session.id) }
        nav.popBackStack()
    }
    if (editStage in session.stages.indices && editSet in session.stages[editStage].sets.indices) {
        val index = editStage
        val setIndex = editSet
        val stage = session.stages[index]
        val exercise = catalog.exercise(stage.rx.exerciseId)
        val close = { editStage = -1; editSet = -1 }
        var speed by rememberSaveable(index, setIndex) { mutableStateOf(stage.speed?.let(::number).orEmpty()) }
        var incline by rememberSaveable(index, setIndex) { mutableStateOf(stage.incline?.let(::number).orEmpty()) }
        val cardioValid = !stage.cardio || (speed.isBlank() || speed.toDoubleOrNull()?.let { it in 0.0..40.0 } == true) &&
            (incline.isBlank() || incline.toDoubleOrNull()?.let { it in 0.0..50.0 } == true)
        Dialog(close) {
            Surface(shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (stage.cardio) {
                        Entry(speed, { speed = it.replace(',', '.') }, "Actual km/h", keyboard = KeyboardType.Decimal)
                        Entry(incline, { incline = it.replace(',', '.') }, "Actual incline %", keyboard = KeyboardType.Decimal)
                    }
                    SetEditor(exercise.name, exercise, settings, stage.sets[setIndex], enabled = cardioValid, button = "Save correction") { correction ->
                        model.editHistory(session.id) { old ->
                            val replacement = old.stages[index].copy(skipped = false,
                                sets = old.stages[index].sets.mapIndexed { i, set -> if (i == setIndex) correction else set },
                                speed = speed.toDoubleOrNull(), incline = incline.toDoubleOrNull())
                            old.copy(stages = old.stages.mapIndexed { i, item -> if (i == index) replacement else item })
                        }
                        close()
                    }
                    if (stage.sets[setIndex].done) TextButton({
                        model.editHistory(session.id) { old ->
                            old.copy(stages = old.stages.mapIndexed { i, item -> if (i != index) item
                                else item.copy(sets = item.sets.mapIndexed { j, set -> if (j == setIndex) set.copy(done = false) else set }) })
                        }
                        close()
                    }) { Text("Mark incomplete") }
                    TextButton(close) { Text("Cancel") }
                }
            }
        }
    }
    if (editInfo) {
        var date by rememberSaveable { mutableStateOf(session.date) }
        var notes by rememberSaveable { mutableStateOf(session.notes) }
        val valid = runCatching { LocalDate.parse(date) <= LocalDate.now() }.getOrDefault(false)
        AlertDialog({ editInfo = false }, title = { Text("Correct session") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Entry(date, { date = it }, "Workout date (YYYY-MM-DD)")
                Entry(notes, { notes = it.take(1000) }, "Session notes")
            }
        }, confirmButton = { TextButton({
            model.editHistory(session.id) {
                val days = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(it.date), LocalDate.parse(date))
                val zone = ZoneId.systemDefault()
                fun shift(time: Long) = Instant.ofEpochMilli(time).atZone(zone).plusDays(days).toInstant().toEpochMilli()
                it.copy(date = date, started = shift(it.started), completed = it.completed?.let(::shift), notes = notes)
            }
            editInfo = false
        }, enabled = valid) { Text("Save") } }, dismissButton = { TextButton({ editInfo = false }) { Text("Cancel") } })
    }
}

@Composable
fun MeasurementsScreen(measurements: List<Measurement>, settings: Settings, nav: NavHostController, model: RepForgeModel) {
    var adding by rememberSaveable { mutableStateOf(false) }
    Page("Body measurements", "Optional private measurements", { nav.popBackStack() }) {
        Primary("Add measurement", Icons.Outlined.Add) { adding = true }
        val weights = measurements.filter { it.weight != null }.sortedBy { it.date }.takeLast(8)
        if (weights.size > 1) Panel {
            Section("Body weight")
            BarChart(weights.map { m ->
                LocalDate.parse(m.date).format(DateTimeFormatter.ofPattern("d/M")) to
                    (if (settings.pounds) requireNotNull(m.weight) * 2.2046226218 else requireNotNull(m.weight))
            }, loadLabel(settings.pounds))
        }
        measurements.forEach { m ->
            Panel {
                Tag(if (m.initial) "Initial measurement" else dateText(LocalDate.parse(m.date)))
                if (m.initial) Muted(m.date)
                m.weight?.let { Text("${displayLoad(it, settings.pounds)} ${loadLabel(settings.pounds)}", style = MaterialTheme.typography.headlineSmall) }
                listOf("Waist" to m.waist, "Chest" to m.chest, "Arm" to m.arm, "Forearm" to m.forearm,
                    "Thigh" to m.thigh, "Neck" to m.neck).forEach { (label, size) ->
                    size?.let { Muted("$label · ${number(it)} cm") }
                }
                if (m.notes.isNotBlank()) Text(m.notes)
            }
        }
    }
    if (adding) MeasurementDialog(settings, { adding = false }) {
        model.run { model.store.measure(it) }
        adding = false
    }
}

@Composable
private fun MeasurementDialog(settings: Settings, close: () -> Unit, save: (Measurement) -> Unit) {
    val fields = listOf("Weight (${loadLabel(settings.pounds)})", "Waist (cm)", "Chest (cm)", "Arm (cm)", "Forearm (cm)", "Thigh (cm)", "Neck (cm)")
    var entries by rememberSaveable { mutableStateOf(List(fields.size) { "" }) }
    var notes by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    val values = entries.mapIndexed { i, value -> parseLoad(value, i == 0 && settings.pounds) }
    val valid = entries.indices.all { i -> entries[i].isBlank() || values[i]?.let { it in 1.0..700.0 } == true }
        && (values.any { it != null } || notes.isNotBlank()) && runCatching { LocalDate.parse(date) <= LocalDate.now() }.getOrDefault(false)
    AlertDialog(close, title = { Text("Log measurement") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Entry(date, { date = it }, "Date (YYYY-MM-DD)")
            fields.forEachIndexed { i, label ->
                Entry(entries[i], { input -> entries = entries.toMutableList().apply { set(i, input) } }, label, keyboard = KeyboardType.Decimal)
            }
            Entry(notes, { notes = it.take(2000) }, "Progress notes")
        }
    }, confirmButton = { TextButton({
        save(Measurement(UUID.randomUUID().toString(), date, values[0], values[1], values[2], values[3], values[4], values[5], values[6], notes))
    }, enabled = valid) { Text("Save") } }, dismissButton = { TextButton(close) { Text("Cancel") } })
}

@Composable
fun PhotosScreen(photos: List<PhotoRow>, nav: NavHostController, model: RepForgeModel) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var confirm by rememberSaveable { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.run { model.store.addPhoto(uri) }
    }
    Page("Progress photos", "Photos are stored in RepForge’s private storage", { nav.popBackStack() }) {
        Primary("Add photo", Icons.Outlined.AddPhotoAlternate) { pick.launch(arrayOf("image/*")) }
        if (photos.isEmpty()) EmptyPanel("No photos yet", "Add a photo if you want a visual record of your progress.", Icons.Outlined.PhotoLibrary)
        photos.forEach { row ->
            val photo = remember(row) { Gson().fromJson(row.json, Photo::class.java) }
            Panel {
                PrivatePhoto(row, model, Modifier.fillMaxWidth().height(160.dp).clickable { selected = row.id })
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(photo.date, Modifier.weight(1f))
                    IconButton({ confirm = row.id }) { Icon(Icons.Outlined.DeleteOutline, "Delete photo") }
                }
            }
        }
    }
    photos.firstOrNull { it.id == selected }?.let { row ->
        Dialog({ selected = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxWidth().padding(12.dp), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(10.dp)) {
                    PrivatePhoto(row, model, Modifier.fillMaxWidth().height(395.dp), full = true)
                    TextButton({ selected = null }, Modifier.align(Alignment.End)) { Text("Close") }
                }
            }
        }
    }
    confirm?.let { id ->
        Confirm("Delete photo?", "This photo will be removed permanently from RepForge.", "Delete", { confirm = null }) {
            model.run { model.store.deletePhoto(id) }
        }
    }
}

@Composable
private fun PrivatePhoto(row: PhotoRow, model: RepForgeModel, modifier: Modifier, full: Boolean = false) {
    val image by produceState<ImageBitmap?>(null, row.file, full) {
        value = withContext(Dispatchers.IO) {
            BitmapFactory.decodeFile(model.store.photoFile(row).path, BitmapFactory.Options().apply {
                inSampleSize = if (full) 1 else 4
            })?.asImageBitmap()
        }
    }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        image?.let { Image(it, "Progress photo", Modifier.fillMaxSize(), contentScale = if (full) ContentScale.Fit else ContentScale.Crop) }
    }
}

