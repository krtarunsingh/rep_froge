package com.tarunsingh.repforge.ui

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.tarunsingh.repforge.RepForgeModel
import com.tarunsingh.repforge.model.*
import java.time.LocalDate
import kotlinx.coroutines.delay

@Composable
fun LiveScreen(session: Session, history: List<Session>, today: LocalDate, catalog: Catalog, settings: Settings, nav: NavHostController, model: RepForgeModel) {
    val stage = session.stage
    val exercise = catalog.exercise(stage.rx.exerciseId)
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(250)
            value = System.currentTimeMillis()
        }
    }
    val paused = session.pausedAt != null
    val context = LocalContext.current
    val restRemaining = session.rest?.remaining(now)
    val hasRestEnded = session.rest?.until != null && restRemaining == 0
    LaunchedEffect(session.id, hasRestEnded) {
        if (hasRestEnded) {
            if (settings.vibration) {
                val vibrator = if (Build.VERSION.SDK_INT >= 31) context.getSystemService(VibratorManager::class.java).defaultVibrator
                    else @Suppress("DEPRECATION") (context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
                vibrator.vibrate(VibrationEffect.createOneShot(180, VibrationEffect.DEFAULT_AMPLITUDE))
            }
            if (settings.sound) {
                val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 55)
                try {
                    tone.startTone(ToneGenerator.TONE_PROP_BEEP, 250)
                    delay(280)
                } finally {
                    tone.release()
                }
            }
            model.session(session.id) { if (it.rest?.remaining(System.currentTimeMillis()) == 0) it.copy(rest = null) else it }
        }
    }
    fun update(change: (Session) -> Session) = model.session(session.id, change)
    var finish by rememberSaveable(session.id) { mutableStateOf(false) }
    var notes by rememberSaveable(session.id) { mutableStateOf(session.notes) }
    val previous = remember(exercise.id, history) {
        history.sortedByDescending { it.completed }.firstNotNullOfOrNull { past ->
            past.stages.firstOrNull { it.rx.exerciseId == exercise.id && it.sets.any(SetLog::done) }
        }
    }
    val setIndex = stage.sets.indexOfFirst { !it.done }
    val progression = remember(exercise.id, history, today, settings.showProgression) {
        if (settings.showProgression) progression(exercise, history, today) else null
    }
    val switchExercise: (Int) -> Unit = { target ->
        update { current -> if (current.current == session.current && current.pausedAt == null) current.select(target) else current }
    }
    Page(session.title, "${clockText(session.duration(now))} elapsed · ${session.percent}% complete", { nav.popBackStack() }) {
        LinearProgressIndicator({ session.percent / 100f }, Modifier.fillMaxWidth())
        if (paused) Panel {
            Tag("Workout paused")
            Primary("Resume workout", Icons.Outlined.PlayArrow) {
                update { s ->
                    val time = System.currentTimeMillis()
                    s.pausedAt?.let { s.copy(pausedAt = null, pausedMillis = s.pausedMillis + (time - it).coerceAtLeast(0)) } ?: s
                }
            }
        }
        if (session.rest != null && restRemaining != null && restRemaining > 0) {
            val rest = session.rest
            Panel {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.size(93.dp), contentAlignment = Alignment.Center) {
                        val restProgress by androidx.compose.animation.core.animateFloatAsState(
                            (restRemaining.toFloat() / rest.total).coerceIn(0f, 1f), label = "Rest progress")
                        CircularProgressIndicator({ restProgress }, Modifier.fillMaxSize(), strokeWidth = 5.dp,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant)
                        Text(clockText(restRemaining.toLong()), style = MaterialTheme.typography.headlineSmall)
                    }
                    Column(Modifier.weight(1f)) {
                        Tag("Between sets")
                        Section("Rest timer")
                        Muted(if (rest.until == null) "Paused" else "Counting down")
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton({ update { it.copy(rest = it.rest?.adjust(-15, System.currentTimeMillis())) } }, enabled = !paused) { Text("−15s") }
                    TextButton({ update { it.copy(rest = it.rest?.adjust(15, System.currentTimeMillis())) } }, enabled = !paused) { Text("+15s") }
                    TextButton({ update {
                        val time = System.currentTimeMillis()
                        it.copy(rest = it.rest?.let { timer -> if (timer.until == null) timer.resume(time) else timer.pause(time) })
                    } }, enabled = !paused) { Text(if (rest.until == null) "Resume" else "Pause") }
                    TextButton({ update { it.copy(rest = null) } }) { Text("Skip") }
                }
            }
        }
        Panel {
            val warmup = if (session.stages.first().cardio) 1 else 0
            val trainingCount = session.stages.count { !it.cardio }
            Tag(if (stage.cardio) (if (exercise.id == "treadmill_warm_up") "Warm-up" else "Cooldown")
                else "Exercise ${session.current + 1 - warmup} of $trainingCount")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Thumb(exercise)
                Column(Modifier.weight(1f)) {
                    Text(exercise.name, style = MaterialTheme.typography.headlineSmall)
                    Muted(label(stage.rx, exercise))
                }
                IconButton({ nav.openGuide(exercise.id) }) { Icon(Icons.AutoMirrored.Outlined.MenuBook, "Exercise instructions") }
            }
            if (stage.skipped) Tag("Skipped")
            if (previous != null) {
                val summary = previous.sets.filter { it.done }.joinToString(" · ") { formatSet(it, exercise, settings.pounds) }
                Muted("Previous · $summary")
            } else Muted("No previous record")
        }
        if (exercise.type == ExerciseType.CARDIO) key(session.current) {
            CardioLogger(session, stage, settings, now, paused, ::update)
        } else {
            stage.sets.forEachIndexed { index, set ->
                if (set.done) Panel {
                    Tag("Set ${index + 1} completed")
                    Text(formatSet(set, exercise, settings.pounds))
                    if (set.notes.isNotBlank()) Muted(set.notes)
                    TextButton({ update { s ->
                        if (s.current != session.current || s.pausedAt != null) s
                        else s.replace(s.stage.copy(sets = s.stage.sets.mapIndexed { i, row -> if (i == index) row.copy(done = false) else row }))
                    } }, enabled = !paused) { Text("Reopen set") }
                }
            }
            if (setIndex >= 0) key(session.id, session.current, setIndex) {
                val initial = stage.sets[setIndex]
                val prefill = if (settings.prefill) stage.sets.lastOrNull { it.done }?.weight
                    ?: previous?.sets?.lastOrNull { it.done }?.weight else null
                SetEditor(
                    title = "Set ${setIndex + 1} of ${stage.sets.size}", exercise = exercise, settings = settings,
                    seed = initial.copy(weight = initial.weight ?: prefill, reps = initial.reps ?: stage.rx.high,
                        seconds = initial.seconds ?: stage.rx.high),
                    enabled = !paused, progression = progression.takeIf { stage.sets.none(SetLog::done) }
                ) { set ->
                    val rest = if (settings.autoRest && exercise.type.rests)
                        stage.rx.rest ?: settings.restOverride.takeIf { it > 0 } ?: exercise.rest else 0
                    update { current ->
                        if (current.current != session.current || current.pausedAt != null ||
                            current.stage.sets.getOrNull(setIndex)?.done != false) current
                        else current.completeSet(setIndex, set, rest, System.currentTimeMillis())
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ update { s ->
                    if (s.current == session.current && s.pausedAt == null && s.stage.sets.size < 20)
                        s.replace(s.stage.copy(sets = s.stage.sets + SetLog())) else s
                } }, enabled = !paused && stage.sets.size < 20) { Text("Add set") }
                OutlinedButton({ update { s ->
                    val last = s.stage.sets.indexOfLast { !it.done }
                    if (s.current == session.current && s.pausedAt == null && s.stage.sets.size > 1 && last >= 0)
                        s.replace(s.stage.copy(sets = s.stage.sets.filterIndexed { i, _ -> i != last })) else s
                } }, enabled = !paused && stage.sets.size > 1 && stage.sets.any { !it.done }) { Text("Remove set") }
            }
            if (setIndex == -1) Tag("All sets complete")
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ switchExercise(session.current - 1) }, Modifier.weight(1f), enabled = !paused && session.current > 0) { Text("Previous exercise") }
            OutlinedButton({ switchExercise(session.current + 1) }, Modifier.weight(1f), enabled = !paused && session.current < session.stages.lastIndex) { Text("Next exercise") }
        }
        if (exercise.type != ExerciseType.CARDIO) {
            TextButton({ update { s ->
                if (s.current != session.current || s.pausedAt != null) s
                else s.replace(s.stage.copy(skipped = true)).select(s.current + 1)
            } }, enabled = !paused) { Text("Skip exercise") }
        }
        Panel {
            if (!paused) OutlinedButton({ update { s ->
                val time = System.currentTimeMillis()
                if (s.pausedAt != null) s else s.copy(pausedAt = time, rest = s.rest?.pause(time), cardio = s.cardio?.pause(time))
            } }, Modifier.fillMaxWidth()) { Text("Pause workout") }
            Primary("Finish workout", Icons.Outlined.Flag) { finish = true }
        }
    }
    if (finish) AlertDialog({ finish = false }, title = { Text("Finish workout?") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${session.doneSets} of ${session.totalSets} sets and stages completed")
            if (session.doneSets < session.totalSets) Muted("Unfinished sets and stages will be marked incomplete in history.")
            Entry(notes, { notes = it.take(1000) }, "Session notes (optional)")
        }
    }, confirmButton = { TextButton({
        update {
            val time = System.currentTimeMillis()
            val pause = it.pausedAt?.let { started -> (time - started).coerceAtLeast(0) } ?: 0L
            it.copy(completed = time, pausedAt = null, pausedMillis = it.pausedMillis + pause, rest = null, cardio = null, notes = notes)
        }
        finish = false
    }) { Text("Finish and save") } }, dismissButton = { TextButton({ finish = false }) { Text("Keep training") } })
}

@Composable
private fun CardioLogger(session: Session, stage: Stage, settings: Settings, now: Long, paused: Boolean, update: ((Session) -> Session) -> Unit) {
    val warm = stage.rx.exerciseId == "treadmill_warm_up"
    val treadmill = stage.cardio
    val timer = session.cardio
    val completed = stage.sets.first().done
    var minutes by rememberSaveable { mutableStateOf(((timer?.total ?: stage.rx.low) / 60).toString()) }
    var seconds by rememberSaveable { mutableStateOf(((timer?.total ?: stage.rx.low) % 60).toString()) }
    var speed by rememberSaveable { mutableStateOf(stage.speed?.let(::number).orEmpty()) }
    var incline by rememberSaveable { mutableStateOf(stage.incline?.let(::number).orEmpty()) }
    val duration = (minutes.toIntOrNull() ?: -1) * 60L + (seconds.toIntOrNull() ?: -1)
    val validDuration = minutes.toIntOrNull() in 0..60 && seconds.toIntOrNull() in 0..59 && duration in 1..3600
    val validSpeed = speed.isBlank() || speed.toDoubleOrNull()?.let { it in 0.0..40.0 } == true
    val validIncline = incline.isBlank() || incline.toDoubleOrNull()?.let { it in 0.0..50.0 } == true
    val remaining = timer?.remaining(now) ?: duration.coerceIn(0L, 3600L).toInt()
    Panel {
        if (treadmill) Muted("Suggested · ${if (warm) settings.warmSpeed else settings.coolSpeed} km/h · ${if (warm) settings.warmIncline else settings.coolIncline}% incline")
        if (completed) {
            Tag("Stage complete")
            Text(durationText(stage.sets.first().seconds?.toLong() ?: 0))
            if (stage.speed != null || stage.incline != null) Muted(listOfNotNull(stage.speed?.let { "${number(it)} km/h" }, stage.incline?.let { "${number(it)}% incline" }).joinToString(" · "))
            return@Panel
        }
        Text(clockText(remaining.toLong()), style = MaterialTheme.typography.displayMedium)
        if (timer?.until == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Entry(minutes, { minutes = it }, "Minutes", Modifier.weight(1f), KeyboardType.Number)
                Entry(seconds, { seconds = it }, "Seconds", Modifier.weight(1f), KeyboardType.Number)
            }
            if (timer != null && validDuration && duration.toInt() != timer.total) TextButton({
                update { s -> if (s.current == session.current) s.copy(cardio = Countdown(duration.toInt())) else s }
            }, enabled = !paused) { Text("Apply new duration") }
        }
        if (treadmill) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Entry(speed, { speed = it.replace(',', '.') }, "Actual km/h", Modifier.weight(1f), KeyboardType.Decimal, !validSpeed)
                Entry(incline, { incline = it.replace(',', '.') }, "Actual incline %", Modifier.weight(1f), KeyboardType.Decimal, !validIncline)
            }
        }
        if (timer == null || remaining > 0) Primary(
            if (timer?.until != null) "Pause timer" else if (timer != null) "Resume timer" else "Start timer",
            enabled = !paused && (timer != null || validDuration)
        ) {
            update { s ->
                val time = System.currentTimeMillis()
                if (s.current != session.current || s.pausedAt != null) s
                else s.copy(cardio = s.cardio?.let { if (it.until == null) it.resume(time) else it.pause(time) } ?: Countdown(duration.toInt()).resume(time))
            }
        }
        if (timer != null && remaining == 0) Tag("Time complete")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button({ update { s ->
                if (s.current != session.current || s.pausedAt != null || s.stage.sets.first().done) s
                else {
                    val time = System.currentTimeMillis()
                    val actual = s.cardio?.let { (it.total - it.remaining(time)).coerceAtLeast(1) } ?: duration.toInt()
                    s.replace(
                        s.stage.copy(sets = listOf(SetLog(seconds = actual, done = true)), skipped = false, speed = speed.toDoubleOrNull(), incline = incline.toDoubleOrNull())
                    ).copy(cardio = null)
                }
            } }, enabled = !paused && (timer != null || validDuration) && validSpeed && validIncline) { Text("Complete") }
            TextButton({ update { s ->
                if (s.current != session.current || s.pausedAt != null) s else {
                    val elapsed = s.cardio?.let { timer -> timer.total - timer.remaining(System.currentTimeMillis()) }?.takeIf { it > 0 }
                    s.replace(s.stage.copy(skipped = true, sets = listOf(SetLog(seconds = elapsed)), speed = speed.toDoubleOrNull(), incline = incline.toDoubleOrNull()))
                        .copy(cardio = null).select(s.current + 1)
                }
            } }, enabled = !paused && validSpeed && validIncline) { Text("Skip stage") }
        }
    }
}

@Composable
fun SetEditor(
    title: String, exercise: Exercise, settings: Settings, seed: SetLog, enabled: Boolean = true,
    progression: Progression? = null, button: String = "Complete set", save: (SetLog) -> Unit
) {
    var weight by rememberSaveable { mutableStateOf(seed.weight?.let { displayLoad(it, settings.pounds) }.orEmpty()) }
    var reps by rememberSaveable { mutableStateOf(seed.reps?.toString().orEmpty()) }
    var seconds by rememberSaveable { mutableStateOf(seed.seconds?.toString().orEmpty()) }
    var effort by rememberSaveable { mutableStateOf(seed.effort?.toString().orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(seed.notes) }
    var showExtra by rememberSaveable { mutableStateOf(seed.effort != null || seed.notes.isNotBlank()) }
    var showSuggestion by rememberSaveable { mutableStateOf(progression != null) }
    val load = parseLoad(weight, settings.pounds)
    val validWeight = !exercise.type.weight || weight.isBlank() || load?.let { it in 0.0..1000.0 } == true
    val validResult = if (exercise.type.timed) seconds.toIntOrNull() in 1..7200 else reps.toIntOrNull() in 1..999
    val valid = validWeight && validResult && (effort.isBlank() || effort.toIntOrNull() in 1..10)
    Panel {
        Section(title)
        if (exercise.type.weight) {
            val term = if (exercise.type == ExerciseType.ASSISTED) "Assistance" else "Weight"
            Entry(weight, { weight = it }, "$term (${loadLabel(settings.pounds)})", keyboard = KeyboardType.Decimal, error = !validWeight)
        }
        Entry(if (exercise.type.timed) seconds else reps, { if (exercise.type.timed) seconds = it else reps = it },
            if (exercise.type == ExerciseType.TIMED || exercise.type == ExerciseType.LOADED_TIMED) "Actual seconds" else "Actual ${exercise.unit}", keyboard = KeyboardType.Number)
        if (progression != null && showSuggestion) {
            Tag("Optional progression")
            Muted("Your last two sessions reached the upper rep target. If recovered, consider " +
                "${displayLoad(progression.next, settings.pounds)} ${loadLabel(settings.pounds)}" +
                if (progression.assistance) " assistance." else ".")
            TextButton({ weight = displayLoad(progression.next, settings.pounds); showSuggestion = false }) { Text("Use suggestion") }
            TextButton({ weight = displayLoad(progression.current, settings.pounds); showSuggestion = false }) { Text("Keep current") }
            TextButton({
                val change = if (progression.assistance) 2.5 else -2.5
                weight = displayLoad((progression.current + change).coerceAtLeast(0.0), settings.pounds)
                showSuggestion = false
            }) { Text(if (progression.assistance) "Use more assistance" else "Reduce weight") }
            TextButton({ showSuggestion = false }) { Text("Ignore") }
        }
        if (showExtra) {
            Entry(effort, { effort = it }, "Effort (1–10)", keyboard = KeyboardType.Number)
            Entry(notes, { notes = it.take(1000) }, "Set notes")
        } else TextButton({ showExtra = true }) { Text("Add effort or notes") }
        Primary(button, Icons.Outlined.Check, enabled && valid) {
            save(SetLog(if (exercise.type.weight) load else null,
                if (exercise.type.timed) null else reps.toIntOrNull(),
                if (exercise.type.timed) seconds.toIntOrNull() else null,
                effort.toIntOrNull(), notes, true))
        }
    }
}

fun formatSet(set: SetLog, exercise: Exercise, pounds: Boolean): String = listOfNotNull(
    set.weight?.let { "${displayLoad(it, pounds)} ${loadLabel(pounds)}${if (exercise.type == ExerciseType.ASSISTED) " assistance" else ""}" },
    set.reps?.let { "$it ${exercise.unit}" },
    set.seconds?.let { "${durationText(it.toLong())}${if (exercise.unit.contains("per side")) " per side" else ""}" },
    set.effort?.let { "Effort $it/10" }
).joinToString(" · ").ifBlank { "No recorded values" }

