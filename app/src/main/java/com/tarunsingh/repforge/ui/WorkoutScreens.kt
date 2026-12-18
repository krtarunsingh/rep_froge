package com.tarunsingh.repforge.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.tarunsingh.repforge.RepForgeModel
import com.tarunsingh.repforge.R
import com.tarunsingh.repforge.data.TrainingState
import com.tarunsingh.repforge.model.*
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.launch

private fun planIcon(day: Int): Int = when (day) {
    1, 4 -> R.drawable.muscle_legs
    2, 5 -> R.drawable.muscle_push
    3, 6 -> R.drawable.muscle_pull
    else -> R.drawable.muscle_recovery
}

@Composable
fun TodayScreen(state: TrainingState, date: LocalDate, nav: NavHostController, model: RepForgeModel) {
    val plan = state.plans.first { it.day == workoutDay(date) }
    val active = state.active
    val lastToday = state.history.firstOrNull { it.date == date.toString() && it.day == plan.day && it.doneSets > 0 }
    val done = lastToday != null
    val current = active?.takeIf { it.day == plan.day }?.percent ?: lastToday?.percent ?: 0
    val catalog = model.store.catalog
    val settings by model.settings.collectAsStateWithLifecycle()
    val resting = settings.sundayRestDate == date.toString()
    val openSession: () -> Unit = { nav.navigate("session") { launchSingleTop = true } }
    val start = { if (active == null) model.start(plan, openSession) else openSession() }
    val name = state.profile.name.substringBefore(' ')
    val greeting = when (LocalTime.now().hour) { in 0..11 -> "Good morning"; in 12..17 -> "Good afternoon"; else -> "Good evening" }
    ScrollPage {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Wordmark()
            IconButton({ nav.navigate("settings") }) { Icon(Icons.Outlined.Settings, "Settings") }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Tag(dateText(date))
            Text("$greeting, $name", style = MaterialTheme.typography.headlineLarge)
        }
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(23.dp),
            color = Color(0xFF15191E), border = BorderStroke(1.dp, Color(0xFF343D30))) {
            Column {
                Box(Modifier.fillMaxWidth().heightIn(min = 174.dp)) {
                    Box(Modifier.matchParentSize()) {
                        AssetArt("branding/training.webp", null, Modifier.fillMaxSize(),
                            scale = ContentScale.Crop, alignment = Alignment.TopCenter)
                        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xFF15191E), Color(0xE815191E), Color(0x2215191E)))))
                    }
                    Column(Modifier.padding(18.dp).widthIn(max = 265.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Text(if (plan.day == 7) "OPTIONAL RECOVERY" else "TODAY’S WORKOUT", color = Lime, style = MaterialTheme.typography.labelSmall)
                        Text(if (resting) "Rest day" else plan.title, color = Color.White, style = MaterialTheme.typography.displayMedium)
                        Text(if (resting) "Recovery selected" else plan.muscles, color = Color(0xFFD1D8D6), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Column(Modifier.padding(start = 17.dp, end = 17.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        HeroMetric(Icons.Outlined.FitnessCenter, "${plan.exercises.size} exercises")
                        HeroMetric(Icons.Outlined.Schedule, "~${estimatedMinutes(plan, catalog, settings)} min")
                        Spacer(Modifier.weight(1f))
                        Text("$current%", color = Lime, style = MaterialTheme.typography.titleMedium)
                    }
                    LinearProgressIndicator({ current / 100f }, Modifier.fillMaxWidth(), color = Lime, trackColor = Color(0xFF353D33))
                    Button(start, Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = RoundedCornerShape(13.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Lime, contentColor = Color(0xFF141C06))) {
                        Icon(if (active == null) Icons.Outlined.PlayArrow else Icons.Outlined.PlayCircleOutline, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (active != null) "Continue workout" else if (plan.day == 7) "Start recovery" else if (done) "Train again" else "Start workout")
                    }
                }
            }
        }
        if (plan.day == 7) OutlinedButton({
            model.setting { it.copy(sundayRestDate = if (resting) "" else date.toString()) }
        }, Modifier.fillMaxWidth()) { Text(if (resting) "Show optional recovery" else "Take a complete rest day") }
        if (active != null && active.day != plan.day) Muted("In progress · ${active.title}")
        Section("This week")
        WeekStrip(state.history, date) { nav.navigate("day/$it") }
        state.history.firstOrNull()?.let {
            ActionRow("Previous workout", "${it.title} · ${it.doneSets} sets and stages", Icons.Outlined.History) { nav.navigate("history/${it.id}") }
        } ?: ActionRow("Workout history", "Your completed sessions will appear here", Icons.Outlined.History) { nav.navigate("history") }
        ActionRow("Desk mobility", "Short movement sessions", Icons.Outlined.SelfImprovement) { nav.navigate("mobility") }
    }
}

@Composable
private fun HeroMetric(icon: ImageVector, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(icon, null, Modifier.size(16.dp), tint = Color(0xFFABB5B2))
        Text(title, color = Color(0xFFD1D8D6), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun WeekStrip(history: List<Session>, today: LocalDate, select: ((Int) -> Unit)? = null) {
    val start = weekStart(today)
    val complete = history.filter { it.doneSets > 0 }.map { it.date to it.day }.toSet()
    Panel {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            (1..7).forEach { day ->
                val date = start.plusDays(day - 1L)
                val done = (date.toString() to day) in complete
                val chosen = date == today
                Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                    .then(if (select != null) Modifier.clickable { select(day) } else Modifier).padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(dayName(day).take(3), maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall)
                    Surface(shape = RoundedCornerShape(10.dp), color = if (done) MaterialTheme.colorScheme.primary
                        else if (chosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant) {
                        Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                            if (done) Icon(Icons.Outlined.Check, "Completed", Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onPrimary)
                            else Text(if (day == 7) "·" else date.dayOfMonth.toString(), color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WorkoutsScreen(state: TrainingState, date: LocalDate, nav: NavHostController) {
    val start = weekStart(date)
    Page("Workouts", "Your weekly training split") {
        ActionRow("Exercise library", "Browse offline visual guides", Icons.AutoMirrored.Outlined.MenuBook) { nav.navigate("library") }
        state.plans.forEach { plan ->
            val planned = start.plusDays(plan.day - 1L)
            val completed = state.history.any { it.date == planned.toString() && it.day == plan.day && it.doneSets > 0 }
            val subtitle = when {
                completed -> "Completed"
                state.active?.day == plan.day -> "In progress"
                plan.day == 7 -> "Optional"
                date == planned -> "Today"
                else -> "Scheduled"
            }
            Surface(onClick = { nav.navigate("day/${plan.day}") }, shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Row(Modifier.fillMaxWidth().padding(13.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    val current = planned == date
                    Surface(shape = RoundedCornerShape(11.dp),
                        color = if (current) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant) {
                        Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                            Icon(painterResource(planIcon(plan.day)), null, Modifier.size(24.dp),
                                tint = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Tag(dayName(plan.day))
                        Text(plan.title, style = MaterialTheme.typography.titleMedium)
                        Muted(plan.muscles)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        if (completed) Icon(Icons.Outlined.CheckCircle, "Completed", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                        else Muted(subtitle)
                        Muted("${plan.exercises.size} moves")
                    }
                }
            }
        }
        ActionRow("Muscle coverage", "Primary and secondary work across the week", Icons.Outlined.AccessibilityNew) { nav.navigate("coverage") }
        ActionRow("Desk mobility", "Optional movement and stretches", Icons.Outlined.SelfImprovement) { nav.navigate("mobility") }
    }
}

@Composable
fun PlanScreen(plan: Plan, state: TrainingState, date: LocalDate, catalog: Catalog, settings: Settings, nav: NavHostController, model: RepForgeModel) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var editIndex by rememberSaveable { mutableIntStateOf(-1) }
    var pickerIndex by rememberSaveable { mutableIntStateOf(-2) }
    val logged = (listOfNotNull(state.active) + state.history).firstOrNull { it.day == plan.day && !LocalDate.parse(it.date).isBefore(weekStart(date)) }
    val active = state.active
    fun changeList(change: MutableList<Prescription>.() -> Unit) = model.plan(plan.copy(exercises = plan.exercises.toMutableList().apply(change)))
    Page(plan.title, "${dayName(plan.day)} · ${plan.muscles}", { nav.popBackStack() }) {
        Panel {
            Tag(if (plan.day == 7) "Optional recovery" else "Training day")
            Text("${plan.exercises.size} exercises · ~${estimatedMinutes(plan, catalog, settings)} min", style = MaterialTheme.typography.titleMedium)
            if (plan.day in 1..6) Muted("Treadmill warm-up and cooldown included")
            Primary(if (active != null) "Continue workout" else "Start workout", Icons.Outlined.PlayArrow) {
                val open: () -> Unit = { nav.navigate("session") { launchSingleTop = true } }
                if (active == null) model.start(plan, open) else open()
            }
            if (active != null && active.day != plan.day) Muted("Current session · ${active.title}")
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Section("Exercise order")
            TextButton({ editing = !editing }) { Text(if (editing) "Done editing" else "Edit plan") }
        }
        plan.exercises.forEachIndexed { index, rx ->
            val exercise = catalog.exercise(rx.exerciseId)
            val effective = rx.copy(sets = settings.setsFor(plan.day, rx, exercise))
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Thumb(exercise, Modifier.size(62.dp).clickable { nav.openGuide(exercise.id) })
                    Column(Modifier.weight(1f)) {
                        Text(exercise.name, style = MaterialTheme.typography.titleMedium)
                        Muted(exercise.primary.joinToString(" · "))
                        Muted(label(if (editing) rx else effective, exercise) + " · " +
                            if (exercise.type.timed) durationText((rx.high * effective.sets).toLong())
                            else "~${maxOf(1, (effective.sets * rx.high * 3 + (exercise.rest * (effective.sets - 1))) / 60)} min")
                    }
                    IconButton({ nav.openGuide(exercise.id) }) { Icon(Icons.AutoMirrored.Outlined.MenuBook, "Exercise guide") }
                }
                if (logged?.stages?.any { it.rx.exerciseId == exercise.id && it.sets.all { set -> set.done } } == true) Tag("Completed")
                if (editing) {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        IconButton({ changeList { add(index - 1, removeAt(index)) } }, enabled = index > 0) { Icon(Icons.Outlined.KeyboardArrowUp, "Move up") }
                        IconButton({ changeList { add(index + 1, removeAt(index)) } }, enabled = index < plan.exercises.lastIndex) { Icon(Icons.Outlined.KeyboardArrowDown, "Move down") }
                        IconButton({ editIndex = index }) { Icon(Icons.Outlined.Edit, "Edit sets and target") }
                        IconButton({ pickerIndex = index }) { Icon(Icons.Outlined.SwapHoriz, "Replace exercise") }
                        IconButton({ changeList { removeAt(index) } }, enabled = plan.exercises.size > 1) { Icon(Icons.Outlined.RemoveCircleOutline, "Remove exercise") }
                    }
                }
            }
        }
        if (editing) {
            Primary("Add exercise", Icons.Outlined.Add, enabled = plan.exercises.size < 50) { pickerIndex = -1 }
            OutlinedButton({ confirm = true }, Modifier.fillMaxWidth()) { Text("Restore default for ${dayName(plan.day)}") }
        }
    }
    if (editIndex in plan.exercises.indices) {
        val rx = plan.exercises[editIndex]
        PrescriptionDialog(rx, catalog.exercise(rx.exerciseId), { editIndex = -1 }) { new ->
            changeList { this[editIndex] = new }
            editIndex = -1
        }
    }
    if (pickerIndex != -2) {
        ExercisePicker(catalog, { pickerIndex = -2 }) { exercise ->
            val rx = catalog.recommended(exercise.id)
            changeList { if (pickerIndex == -1) add(rx) else this[pickerIndex] = rx }
            pickerIndex = -2
        }
    }
    if (confirm) Confirm("Restore ${dayName(plan.day)}?", "This replaces the saved exercise order and targets for this day.", "Restore", { confirm = false }) {
        model.plan(catalog.plan(plan.day))
    }
}

@Composable
private fun PrescriptionDialog(rx: Prescription, exercise: Exercise, close: () -> Unit, save: (Prescription) -> Unit) {
    var sets by rememberSaveable { mutableStateOf(rx.sets.toString()) }
    var low by rememberSaveable { mutableStateOf(rx.low.toString()) }
    var high by rememberSaveable { mutableStateOf(rx.high.toString()) }
    var rest by rememberSaveable { mutableStateOf(rx.rest?.toString().orEmpty()) }
    val range = if (exercise.type.timed) 1..3600 else 1..999
    val valid = sets.toIntOrNull() in 1..20 && low.toIntOrNull() in range && high.toIntOrNull() in range &&
        (low.toIntOrNull() ?: 0) <= (high.toIntOrNull() ?: -1) && (rest.isBlank() || rest.toIntOrNull() in 0..600)
    AlertDialog(close, title = { Text(exercise.name) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Entry(sets, { sets = it }, "Sets (1–20)", keyboard = KeyboardType.Number)
            Entry(low, { low = it }, "Minimum ${exercise.unit}", keyboard = KeyboardType.Number)
            Entry(high, { high = it }, "Maximum ${exercise.unit}", keyboard = KeyboardType.Number)
            if (exercise.type.rests) Entry(rest, { rest = it }, "Rest override (seconds)", keyboard = KeyboardType.Number)
        }
    }, confirmButton = { TextButton({ save(rx.copy(sets = sets.toInt(), low = low.toInt(), high = high.toInt(), rest = rest.toIntOrNull())) }, enabled = valid) { Text("Save") } },
        dismissButton = { TextButton(close) { Text("Cancel") } })
}

@Composable
fun LibraryScreen(catalog: Catalog, nav: NavHostController) {
    var query by rememberSaveable { mutableStateOf("") }
    var muscle by rememberSaveable { mutableStateOf("All") }
    var equipment by rememberSaveable { mutableStateOf("All") }
    var difficulty by rememberSaveable { mutableStateOf("All") }
    var filters by rememberSaveable { mutableStateOf(false) }
    val results = catalog.exercises.filtered(query).filter {
        (muscle == "All" || muscle in it.primary || muscle in it.secondary) &&
            (equipment == "All" || it.equipment == equipment) && (difficulty == "All" || it.difficulty == difficulty)
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Heading("Exercise library", back = { nav.popBackStack() }) }
        item { Entry(query, { query = it }, "Search exercises") }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Muted("${results.size} exercises")
                OutlinedButton({ filters = !filters }) { Icon(Icons.Outlined.Tune, null); Spacer(Modifier.width(6.dp)); Text("Filters") }
            }
        }
        if (filters) item {
            Panel {
                Choice("Muscles", muscle, listOf("All") + catalog.exercises.flatMap { it.primary + it.secondary }.distinct().sorted()) { muscle = it }
                Choice("Equipment", equipment, listOf("All") + catalog.exercises.map { it.equipment }.distinct().sorted()) { equipment = it }
                Choice("Difficulty", difficulty, listOf("All", "Beginner", "Intermediate", "Advanced")) { difficulty = it }
            }
        }
        if (results.isEmpty()) item { EmptyPanel("No matching exercises", "Change your search or filters.", Icons.Outlined.Search) }
        items(results, key = { it.id }) { exercise -> LibraryItem(exercise) { nav.openGuide(exercise.id) } }
    }
}

private fun List<Exercise>.filtered(query: String) = filter {
    (listOf(it.name, it.equipment) + it.primary + it.secondary).any { field -> field.contains(query.trim(), ignoreCase = true) }
}.sortedBy { it.name }

@Composable
private fun LibraryItem(exercise: Exercise, open: () -> Unit) {
    Surface(open, Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumb(exercise)
            Column(Modifier.weight(1f)) {
                Text(exercise.name, style = MaterialTheme.typography.titleMedium)
                Muted("${exercise.primary.joinToString(" · ")} · ${exercise.equipment}")
            }
            Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(18.dp))
        }
    }
}

@Composable
private fun ExercisePicker(catalog: Catalog, close: () -> Unit, select: (Exercise) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    Dialog(close) {
        Surface(shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Section("Choose an exercise")
                Entry(query, { query = it }, "Search exercises")
                LazyColumn(Modifier.heightIn(max = 385.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(catalog.exercises.filtered(query), key = { it.id }) { e -> LibraryItem(e) { select(e) } }
                }
                TextButton(close) { Text("Cancel") }
            }
        }
    }
}

@Composable
fun GuideScreen(exercise: Exercise, catalog: Catalog, nav: NavHostController) {
    val pager = rememberPagerState { exercise.steps.size }
    val scope = rememberCoroutineScope()
    var enlarged by rememberSaveable { mutableIntStateOf(-1) }
    val recommended = catalog.recommended(exercise.id)
    val alternatives = catalog.exercises.filter {
        it.id != exercise.id && it.type.timed == exercise.type.timed && it.primary.any(exercise.primary::contains)
    }.take(3)
    Page(exercise.name, "${exercise.equipment} · ${exercise.difficulty}", { nav.popBackStack() }) {
        Panel {
            Tag("Visual guide")
            HorizontalPager(pager, pageSpacing = 12.dp, verticalAlignment = Alignment.Top) { page ->
                val step = exercise.steps[page]
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AssetArt(step.asset, step.description, Modifier.fillMaxWidth().aspectRatio(1.4f)
                        .clip(RoundedCornerShape(13.dp)).background(Color(0xFFF2EFEB)).clickable(onClickLabel = "Enlarge illustration") { enlarged = page })
                    Text("${step.number}. ${step.title}", style = MaterialTheme.typography.titleLarge)
                    Text(step.instruction)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton({ scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }, enabled = pager.currentPage > 0) { Text("Previous") }
                Tag("${pager.currentPage + 1} / ${exercise.steps.size}")
                TextButton({ scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, enabled = pager.currentPage < exercise.steps.lastIndex) { Text("Next") }
            }
        }
        Panel {
            Section("Training targets")
            Text("Primary · ${exercise.primary.joinToString(", ")}")
            if (exercise.secondary.isNotEmpty()) Muted("Secondary · ${exercise.secondary.joinToString(", ")}")
            Muted(label(recommended, exercise))
        }
        Panel {
            Section("Technique")
            listOf("Breathing" to exercise.breathing, "Form" to exercise.form, "Common mistake" to exercise.mistake, "Safety" to exercise.safety).forEach { (title, value) ->
                Text(title, fontWeight = FontWeight.SemiBold)
                Muted(value)
            }
        }
        if (alternatives.isNotEmpty()) {
            Section("Alternatives")
            alternatives.forEach { alt -> LibraryItem(alt) { nav.openGuide(alt.id) } }
        }
    }
    if (enlarged in exercise.steps.indices) {
        val step = exercise.steps[enlarged]
        Dialog({ enlarged = -1 }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxWidth().padding(12.dp), shape = RoundedCornerShape(19.dp)) {
                Column(Modifier.padding(12.dp)) {
                    AssetArt(step.asset, step.description, Modifier.fillMaxWidth().aspectRatio(1.2f))
                    TextButton({ enlarged = -1 }, Modifier.align(Alignment.End)) { Text("Close") }
                }
            }
        }
    }
}

@Composable
fun MobilityScreen(catalog: Catalog, state: TrainingState, nav: NavHostController, model: RepForgeModel) {
    Page("Desk mobility", "Optional movement for desk-heavy days", { nav.popBackStack() }) {
        Panel {
            Tag("5–10 minutes")
            Text("Movement break", style = MaterialTheme.typography.headlineSmall)
            Muted("Move slowly in a comfortable range. Stop if a movement causes pain, dizziness, or tingling.")
            Primary(if (state.active != null) "Continue current workout" else "Start mobility session", Icons.Outlined.PlayArrow) {
                val open: () -> Unit = { nav.navigate("session") { launchSingleTop = true } }
                if (state.active == null) model.start(Plan(0, "Desk mobility", "Neck, upper back and hips", catalog.mobility), open)
                else open()
            }
        }
        catalog.mobility.forEach {
            val exercise = catalog.exercise(it.exerciseId)
            LibraryItem(exercise) { nav.openGuide(exercise.id) }
        }
        ActionRow("Movement reminders", "Set working hours and intervals", Icons.Outlined.NotificationsNone) { nav.navigate("settings") }
    }
}

@Composable
fun CoverageScreen(plans: List<Plan>, catalog: Catalog, nav: NavHostController) {
    val overview = listOf("Chest", "Shoulders", "Triceps", "Biceps", "Forearms", "Traps", "Upper back", "Middle back",
        "Lower back", "Lats", "Quadriceps", "Hamstrings", "Glutes", "Calves", "Abs", "Core")
    var muscle by rememberSaveable { mutableStateOf("Chest") }
    fun match(fields: List<String>) = muscle in fields || muscle == "Shoulders" && fields.any { it.endsWith("shoulders") }
    Page("Muscle coverage", "Weekly training and supporting muscle work", { nav.popBackStack() }) {
        Choice("Muscle", muscle, overview) { muscle = it }
        Panel {
            val image = if (muscle in listOf("Triceps", "Traps", "Upper back", "Middle back", "Lower back", "Lats", "Hamstrings", "Glutes", "Calves")) "rear" else "front"
            val areas = mapOf("Chest" to (.50f to .25f), "Shoulders" to (.31f to .23f), "Triceps" to (.32f to .35f),
                "Biceps" to (.33f to .32f), "Forearms" to (.29f to .43f), "Traps" to (.50f to .23f), "Upper back" to (.50f to .27f),
                "Middle back" to (.50f to .35f), "Lower back" to (.50f to .43f), "Lats" to (.42f to .34f),
                "Quadriceps" to (.42f to .60f), "Hamstrings" to (.42f to .60f), "Glutes" to (.50f to .50f), "Calves" to (.43f to .76f),
                "Abs" to (.50f to .35f), "Core" to (.50f to .39f))
            Box(Modifier.fillMaxWidth().height(242.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFFF2EFEB)),
                contentAlignment = Alignment.Center) {
                Box(Modifier.width(160.dp).fillMaxHeight()) {
                    AssetArt("anatomy/$image.webp", "$image anatomy highlighting $muscle", Modifier.fillMaxSize())
                    val highlight = Lime.copy(alpha = 0.48f)
                    val (x, y) = areas.getValue(muscle)
                    Canvas(Modifier.fillMaxSize()) {
                        drawOval(highlight, androidx.compose.ui.geometry.Offset(size.width * x - 13.dp.toPx(), size.height * y - 9.dp.toPx()),
                            androidx.compose.ui.geometry.Size(26.dp.toPx(), 18.dp.toPx()))
                        if (x < .49f) drawOval(highlight, androidx.compose.ui.geometry.Offset(size.width * (1f - x) - 13.dp.toPx(), size.height * y - 9.dp.toPx()),
                            androidx.compose.ui.geometry.Size(26.dp.toPx(), 18.dp.toPx()))
                    }
                }
            }
            Tag("$image view  ·  $muscle")
        }
        plans.forEach { plan ->
            val exercises = plan.exercises.map { catalog.exercise(it.exerciseId) }
            val primary = exercises.filter { match(it.primary) }
            val secondary = exercises.filter { it !in primary && match(it.secondary) }
            if (primary.isNotEmpty() || secondary.isNotEmpty()) Panel {
                Tag(dayName(plan.day))
                if (primary.isNotEmpty()) Text("Primary · ${primary.joinToString { it.name }}")
                if (secondary.isNotEmpty()) Muted("Secondary · ${secondary.joinToString { it.name }}")
            }
        }
    }
}

