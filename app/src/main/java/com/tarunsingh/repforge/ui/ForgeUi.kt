package com.tarunsingh.repforge.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import com.tarunsingh.repforge.R
import com.tarunsingh.repforge.RepForgeModel
import com.tarunsingh.repforge.model.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

val Lime = Color(0xFFB8F34A)
private val Dark = darkColorScheme(
    background = Color(0xFF0B0E11), surface = Color(0xFF15191E), surfaceVariant = Color(0xFF1D232A),
    surfaceContainer = Color(0xFF15191E), surfaceContainerHigh = Color(0xFF1D232A),
    surfaceContainerHighest = Color(0xFF272D35), outline = Color(0xFF818A96), outlineVariant = Color(0xFF272D35),
    primary = Lime, onPrimary = Color(0xFF141C06), primaryContainer = Color(0xFF293819), onPrimaryContainer = Lime,
    onBackground = Color(0xFFF5F7FA), onSurface = Color(0xFFF5F7FA), onSurfaceVariant = Color(0xFF9CA3AF),
    error = Color(0xFFF97066)
)
private val Light = lightColorScheme(
    background = Color(0xFFF4F6F0), surface = Color(0xFFFFFFFF), surfaceVariant = Color(0xFFE8EDE2),
    surfaceContainer = Color(0xFFF0F3EB), surfaceContainerHigh = Color(0xFFE8EDE2), surfaceContainerHighest = Color(0xFFDFE6D8),
    outline = Color(0xFF66705E), outlineVariant = Color(0xFFD4DCCB), primary = Color(0xFF3D5E08),
    onPrimary = Color.White, primaryContainer = Color(0xFFDFF5BA), onPrimaryContainer = Color(0xFF1E3300),
    onBackground = Color(0xFF131913), onSurface = Color(0xFF131913), onSurfaceVariant = Color(0xFF515C4E),
    error = Color(0xFFB3261E)
)

private val ForgeTypography = Typography(
    displayMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Black, fontSize = 40.sp, letterSpacing = (-1.7).sp, lineHeight = 43.sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 32.sp, letterSpacing = (-1.1).sp, lineHeight = 36.sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 24.sp, letterSpacing = (-0.5).sp, lineHeight = 30.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 25.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 1.1.sp)
)
@Composable fun ForgeTheme(dark: Boolean, content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = ForgeTypography, content = content)

private data class Tab(val route: String, val label: String, val icon: ImageVector)
private val tabs = listOf(
    Tab("today", "Today", Icons.Outlined.SpaceDashboard),
    Tab("workouts", "Workouts", Icons.Outlined.FitnessCenter),
    Tab("progress", "Progress", Icons.Outlined.BarChart),
    Tab("profile", "Profile", Icons.Outlined.PersonOutline)
)

@Composable
fun RepForge(model: RepForgeModel, settings: Settings) {
    val state by model.state.collectAsStateWithLifecycle()
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route ?: "today"
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(model) { model.notices.collect { snackbar.showSnackbar(it) } }
    val day by produceState(LocalDate.now()) {
        while (true) {
            value = LocalDate.now()
            delay(1000)
        }
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (tabs.any { it.route == route }) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                    tabs.forEach { tab ->
                        NavigationBarItem(selected = route == tab.route, onClick = {
                            nav.navigate(tab.route) {
                                popUpTo("today") { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }, icon = { Icon(tab.icon, null) }, label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary
                            ))
                    }
                }
            }
        },
        contentWindowInsets = WindowInsets.safeDrawing
    ) { insets ->
        Box(Modifier.padding(insets).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            if (!state.ready) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                return@Box
            }
            val catalog = model.store.catalog
            NavHost(nav, "today", Modifier.fillMaxHeight().widthIn(max = 780.dp).fillMaxWidth()) {
                composable("today") { TodayScreen(state, day, nav, model) }
                composable("workouts") { WorkoutsScreen(state, day, nav) }
                composable("progress") { ProgressScreen(state, settings, catalog, day, nav, model) }
                composable("profile") { ProfileScreen(state, settings, day, nav, model) }
                composable("settings") { SettingsScreen(settings, nav, model) }
                composable("library") { LibraryScreen(catalog, nav) }
                composable("exercise/{id}") { entry ->
                    catalog.findExercise(entry.arguments?.getString("id"))?.let { GuideScreen(it, catalog, nav) }
                }
                composable("day/{day}") { entry ->
                    state.plans.firstOrNull { it.day == entry.arguments?.getString("day")?.toIntOrNull() }?.let {
                        PlanScreen(it, state, day, catalog, settings, nav, model)
                    }
                }
                composable("session") {
                    val active = state.active
                    if (active != null) LiveScreen(active, state.history, day, catalog, settings, nav, model)
                    else Page("Workout", back = { nav.popBackStack() }) {
                        if (state.history.isNotEmpty()) {
                            val last = state.history.first()
                            Panel {
                                Text(last.title, style = MaterialTheme.typography.headlineSmall)
                                Text("${last.doneSets} sets and stages completed · ${durationText(last.duration(last.completed ?: last.started))}")
                                AssetArt("branding/completion.webp", null, Modifier.fillMaxWidth().height(130.dp))
                                Primary("View workout summary", Icons.AutoMirrored.Outlined.ReceiptLong) { nav.navigate("history/${last.id}") }
                            }
                        } else {
                            EmptyPanel("No workout in progress", "Choose a session from your weekly plan.", Icons.Outlined.FitnessCenter)
                        }
                    }
                }
                composable("history") { HistoryScreen(state.history, nav) }
                composable("history/{id}") { entry ->
                    state.history.firstOrNull { it.id == entry.arguments?.getString("id") }?.let {
                        HistoryDetail(it, state.history, catalog, settings, nav, model)
                    } ?: Page("Session", back = { nav.popBackStack() }) { EmptyPanel("Session unavailable", "This record may have been deleted.", Icons.Outlined.History) }
                }
                composable("mobility") { MobilityScreen(catalog, state, nav, model) }
                composable("coverage") { CoverageScreen(state.plans, catalog, nav) }
                composable("measurements") { MeasurementsScreen(state.measurements, settings, nav, model) }
                composable("photos") { PhotosScreen(state.photos, nav, model) }
            }
        }
    }
}

@Composable
fun Page(title: String, subtitle: String? = null, back: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    ScrollPage {
        Heading(title, subtitle, back)
        content()
    }
}

@Composable
fun ScrollPage(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 15.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
}

@Composable
fun Heading(title: String, subtitle: String? = null, back: (() -> Unit)? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (back != null) IconButton(back, Modifier.offset(x = (-9).dp)) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        Text(title, style = MaterialTheme.typography.headlineLarge)
        if (subtitle != null) Muted(subtitle)
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable fun Muted(value: String, modifier: Modifier = Modifier) =
    Text(value, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)

@Composable fun Tag(value: String, modifier: Modifier = Modifier) =
    Text(value.uppercase(), modifier, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)

@Composable fun Section(title: String) = Text(title, style = MaterialTheme.typography.titleLarge)

@Composable
fun Primary(text: String, icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 51.dp), enabled = enabled, shape = RoundedCornerShape(13.dp)) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp))
            Spacer(Modifier.width(9.dp))
        }
        Text(text)
    }
}

@Composable
fun ActionRow(title: String, description: String, icon: ImageVector, onClick: () -> Unit) {
    Surface(onClick, Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Muted(description)
            }
            Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun IconTile(icon: ImageVector, accent: Boolean = false) {
    Surface(shape = RoundedCornerShape(11.dp), color = if (accent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant) {
        Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(21.dp), tint = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun EmptyPanel(title: String, detail: String, icon: ImageVector) {
    Panel {
        AssetArt("branding/empty.webp", null, Modifier.fillMaxWidth().height(96.dp))
        IconTile(icon, true)
        Text(title, style = MaterialTheme.typography.titleMedium)
        Muted(detail)
    }
}

@Composable
fun AssetArt(
    path: String, description: String?, modifier: Modifier = Modifier, small: Boolean = false,
    scale: ContentScale = ContentScale.Fit, alignment: Alignment = Alignment.Center
) {
    val assets = LocalContext.current.assets
    val bitmap by produceState<ImageBitmap?>(null, path, small) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                assets.open(path).use {
                    val options = BitmapFactory.Options().apply { inSampleSize = if (small) 4 else 1 }
                    BitmapFactory.decodeStream(it, null, options)?.asImageBitmap()
                }
            }.getOrNull()
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        bitmap?.let { Image(it, description, Modifier.fillMaxSize(), alignment = alignment, contentScale = scale) }
    }
}

@Composable
fun Wordmark() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(color = Color(0xFF15191E), shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, Color(0xFF272D35))) {
            Image(painterResource(R.drawable.launcher_foreground), null, Modifier.size(42.dp))
        }
        Spacer(Modifier.width(9.dp))
        Text("Rep", style = MaterialTheme.typography.titleLarge)
        Text("Forge", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
fun Thumb(exercise: Exercise, modifier: Modifier = Modifier) {
    val step = exercise.steps.first()
    AssetArt(step.asset, null, modifier.size(60.dp).clip(RoundedCornerShape(11.dp)).background(Color(0xFFF2EFEB)), small = true)
}

@Composable
fun Confirm(title: String, description: String, action: String, close: () -> Unit, accept: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = { Text(description) },
        dismissButton = { TextButton(close) { Text("Cancel") } },
        confirmButton = { TextButton({ accept(); close() }) { Text(action) } })
}

@Composable
fun Entry(value: String, change: (String) -> Unit, label: String, modifier: Modifier = Modifier,
          keyboard: KeyboardType = KeyboardType.Text, error: Boolean = false) {
    OutlinedTextField(value, change, modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, isError = error,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard), shape = RoundedCornerShape(12.dp))
}

@Composable
fun Choice(label: String, selected: String, options: List<String>, choose: (String) -> Unit) {
    var show by rememberSaveable { mutableStateOf(false) }
    Box {
        OutlinedButton({ show = true }, Modifier.fillMaxWidth()) { Text("$label  ·  $selected"); Icon(Icons.Outlined.ArrowDropDown, null) }
        DropdownMenu(show, { show = false }, Modifier.heightIn(max = 350.dp)) {
            options.forEach { option -> DropdownMenuItem({ Text(option) }, { choose(option); show = false }) }
        }
    }
}

fun dateText(date: LocalDate): String = date.format(DateTimeFormatter.ofPattern("EEEE, d MMM", Locale.ENGLISH))
fun dayName(day: Int): String = DayOfWeek.of(day).name.lowercase().replaceFirstChar { it.uppercase() }
fun weekStart(date: LocalDate): LocalDate = date.minusDays((date.dayOfWeek.value - 1).toLong())
fun label(rx: Prescription, exercise: Exercise): String {
    val range = if (rx.low == rx.high) rx.low.toString() else "${rx.low}–${rx.high}"
    if (exercise.type.timed && rx.low >= 60 && rx.low % 60 == 0 && rx.high % 60 == 0) {
        val minutes = if (rx.low == rx.high) "${rx.low / 60}" else "${rx.low / 60}–${rx.high / 60}"
        return if (rx.sets == 1) "$minutes min" else "${rx.sets} × $minutes min"
    }
    return "${rx.sets} × $range ${exercise.unit}"
}
fun durationText(seconds: Long): String = when {
    seconds >= 3600 -> "${seconds / 3600}h ${seconds % 3600 / 60}m"
    seconds >= 60 -> "${seconds / 60}m ${seconds % 60}s"
    else -> "${seconds}s"
}
fun clockText(seconds: Long) = "%02d:%02d".format(Locale.ROOT, seconds / 60, seconds % 60)
fun number(value: Double): String = String.format(Locale.ROOT, "%.2f", value).trimEnd('0').trimEnd('.')
fun loadLabel(pounds: Boolean) = if (pounds) "lb" else "kg"
fun displayLoad(value: Double, pounds: Boolean) = number(if (pounds) value * 2.2046226218 else value)
fun parseLoad(value: String, pounds: Boolean) = value.trim().replace(',', '.').toDoubleOrNull()?.let { if (pounds) it / 2.2046226218 else it }
fun NavHostController.openGuide(id: String) = navigate("exercise/$id")
fun estimatedMinutes(plan: Plan, catalog: Catalog, settings: Settings): Int =
    (plan.exercises.sumOf { rx ->
        val exercise = catalog.exercise(rx.exerciseId)
        val sets = settings.setsFor(plan.day, rx, exercise)
        val work = if (exercise.type.timed) rx.high * if (exercise.unit.contains("per side")) 2 else 1 else rx.high * if (exercise.unit.contains("per ")) 6 else 3
        val rest = rx.rest ?: settings.restOverride.takeIf { it > 0 } ?: exercise.rest
        sets * work + (sets - 1) * rest + 35
    } + if (plan.day in 1..6) settings.warmSeconds + settings.coolSeconds else 0) / 60

