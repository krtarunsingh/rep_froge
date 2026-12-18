package com.tarunsingh.repforge.model

import java.time.LocalDate
import java.time.Period
import kotlin.math.roundToInt

enum class ExerciseType {
    WEIGHTED, BODYWEIGHT, UNILATERAL, ASSISTED, TIMED, LOADED_TIMED, CARDIO, MOBILITY, STRETCH;
    val timed get() = this in listOf(TIMED, LOADED_TIMED, CARDIO, STRETCH)
    val weight get() = this in listOf(WEIGHTED, UNILATERAL, ASSISTED, LOADED_TIMED)
    val rests get() = this !in listOf(CARDIO, MOBILITY, STRETCH)
}

data class GuideStep(val number: Int, val asset: String, val title: String, val instruction: String, val description: String)
data class Exercise(
    val id: String, val name: String, val primary: List<String>, val secondary: List<String>,
    val equipment: String, val difficulty: String, val type: ExerciseType, val rest: Int,
    val unit: String, val breathing: String, val form: String, val mistake: String,
    val safety: String, val steps: List<GuideStep>
)
data class Prescription(val exerciseId: String, val sets: Int, val low: Int, val high: Int, val rest: Int? = null)
data class Plan(val day: Int, val title: String, val muscles: String, val exercises: List<Prescription>)
data class Catalog(val exercises: List<Exercise>, val plans: List<Plan>, val mobility: List<Prescription>) {
    fun plan(day: Int) = plans.first { it.day == day }
    fun findExercise(id: String?) = exercises.firstOrNull { it.id == id }
    fun exercise(id: String) = requireNotNull(findExercise(id)) { "Unknown exercise $id" }
    fun recommended(id: String) = (plans.flatMap { it.exercises } + mobility)
        .firstOrNull { it.exerciseId == id } ?: Prescription(id, 1, 60, 60)
}

data class Profile(
    val name: String = "Athlete", val dob: String = "", val height: Double? = null,
    val gymTime: String = "06:00", val days: List<Int> = (1..6).toList(),
    val occupation: String = "", val lifestyle: String = ""
) {
    fun age(on: LocalDate): Int? = dob.takeIf { it.isNotBlank() }?.let {
        Period.between(LocalDate.parse(it), on).years.coerceAtLeast(0)
    }
}

data class Settings(
    val theme: String = "Dark", val pounds: Boolean = false, val beginner: Boolean = false,
    val reduced: Boolean = false, val autoRest: Boolean = true, val restOverride: Int = 0,
    val sound: Boolean = false, val vibration: Boolean = true, val prefill: Boolean = true,
    val mobilityReminder: Boolean = false, val gymReminder: Boolean = false,
    val workStart: String = "10:00", val workEnd: String = "18:00", val breakMinutes: Int = 60,
    val warmSeconds: Int = 300, val coolSeconds: Int = 600,
    val warmSpeed: String = "4–5", val warmIncline: String = "0–2",
    val coolSpeed: String = "4.5–5.5", val coolIncline: String = "2–5",
    val fullVolumeDays: List<Int> = emptyList(), val sundayRestDate: String = "",
    val showProgression: Boolean = true
) {
    fun setsFor(day: Int, rx: Prescription, exercise: Exercise): Int {
        val reducedDay = reduced || beginner && day !in fullVolumeDays
        return if (reducedDay && exercise.type.rests) minOf(rx.sets, 2) else rx.sets
    }
}

data class SetLog(
    val weight: Double? = null, val reps: Int? = null, val seconds: Int? = null,
    val effort: Int? = null, val notes: String = "", val done: Boolean = false
)

data class Stage(
    val rx: Prescription, val sets: List<SetLog>, val skipped: Boolean = false,
    val speed: Double? = null, val incline: Double? = null
) {
    val cardio get() = rx.exerciseId in setOf("treadmill_warm_up", "treadmill_cool_down")
}

data class Countdown(val total: Int, val until: Long? = null, val held: Int = total) {
    fun remaining(now: Long): Int = until?.let { ((it - now + 999).coerceAtLeast(0) / 1000).coerceAtMost(total.toLong()).toInt() } ?: held
    fun resume(now: Long) = copy(until = now + held * 1000L)
    fun pause(now: Long) = copy(until = null, held = remaining(now))
    fun adjust(seconds: Int, now: Long): Countdown {
        val remaining = (remaining(now) + seconds).coerceIn(0, 3600)
        return Countdown((total + seconds).coerceIn(maxOf(remaining, 1), 3600),
            if (until == null) null else now + remaining * 1000L, remaining)
    }
}

data class Session(
    val id: String, val date: String, val day: Int, val title: String, val started: Long,
    val stages: List<Stage>, val current: Int = 0, val completed: Long? = null,
    val pausedAt: Long? = null, val pausedMillis: Long = 0, val rest: Countdown? = null,
    val cardio: Countdown? = null, val notes: String = ""
) {
    val stage get() = stages[current]
    val doneSets get() = stages.sumOf { stage -> stage.sets.count { it.done } }
    val totalSets get() = stages.sumOf { it.sets.size }
    val percent get() = if (totalSets == 0) 0 else (100.0 * doneSets / totalSets).roundToInt()
    fun duration(now: Long) = (((completed ?: pausedAt ?: now) - started - pausedMillis) / 1000).coerceAtLeast(0)
    fun replace(stage: Stage) = copy(stages = stages.toMutableList().apply { set(current, stage) })
    fun select(target: Int) = if (target in stages.indices && target != current) copy(current = target, cardio = null) else this
    fun completeSet(index: Int, set: SetLog, restSeconds: Int, now: Long): Session {
        val stage = stage.copy(sets = stage.sets.toMutableList().apply { this[index] = set.copy(done = true) }, skipped = false)
        return replace(stage).copy(rest = if (restSeconds > 0) Countdown(restSeconds).resume(now) else null)
    }

    companion object {
        fun create(id: String, plan: Plan, catalog: Catalog, settings: Settings, date: LocalDate, now: Long): Session {
            val stages = plan.exercises.map { rx ->
                val count = settings.setsFor(plan.day, rx, catalog.exercise(rx.exerciseId))
                Stage(rx.copy(sets = count), List(count) { SetLog() })
            }
            fun treadmill(id: String, seconds: Int) = Stage(Prescription(id, 1, seconds, seconds), listOf(SetLog()))
            val programmed = if (plan.day in 1..6)
                listOf(treadmill("treadmill_warm_up", settings.warmSeconds)) + stages +
                    treadmill("treadmill_cool_down", settings.coolSeconds)
                else stages
            return Session(id, date.toString(), plan.day, plan.title, now, programmed)
        }
    }
}

data class Measurement(
    val id: String, val date: String, val weight: Double? = null, val waist: Double? = null,
    val chest: Double? = null, val arm: Double? = null, val forearm: Double? = null,
    val thigh: Double? = null, val neck: Double? = null, val notes: String = "", val initial: Boolean = false
)
data class Photo(val id: String, val date: String, val notes: String = "")
data class PersonalRecord(val exerciseId: String, val kg: Double, val date: String)

fun workoutDay(date: LocalDate) = date.dayOfWeek.value
fun records(sessions: List<Session>, catalog: Catalog): List<PersonalRecord> =
    sessions.filter { it.completed != null }.flatMap { session ->
        session.stages.filter { catalog.exercise(it.rx.exerciseId).type in
            listOf(ExerciseType.WEIGHTED, ExerciseType.UNILATERAL, ExerciseType.LOADED_TIMED) }.mapNotNull { stage ->
            stage.sets.filter { it.done }.mapNotNull { it.weight }.maxOrNull()?.takeIf { it > 0 }?.let {
                PersonalRecord(stage.rx.exerciseId, it, session.date)
            }
        }
    }.groupBy { it.exerciseId }.values.mapNotNull { entries ->
        entries.maxWithOrNull(compareBy<PersonalRecord> { it.kg }.thenByDescending { it.date })
    }.sortedByDescending { it.date }

data class Progression(val current: Double, val next: Double, val assistance: Boolean)
fun progression(exercise: Exercise, sessions: List<Session>, date: LocalDate): Progression? {
    if (exercise.type !in listOf(ExerciseType.WEIGHTED, ExerciseType.UNILATERAL, ExerciseType.ASSISTED)) return null
    val prior = sessions.filter { it.completed != null }.sortedByDescending { it.completed }.mapNotNull { session ->
        session.stages.firstOrNull { it.rx.exerciseId == exercise.id && !it.skipped }?.let { session.date to it }
    }.distinctBy { it.first }.take(2)
    if (prior.size < 2 || LocalDate.parse(prior.first().first).plusDays(2).isAfter(date)) return null
    val complete = prior.flatMap { (_, stage) ->
        if (stage.sets.size < 2 || stage.sets.any { !it.done || (it.reps ?: 0) < stage.rx.high || (it.effort ?: 10) > 8 }) return null
        stage.sets
    }
    val load = complete.first().weight ?: return null
    if (load <= 0 || complete.any { it.weight != load }) return null
    val assisted = exercise.type == ExerciseType.ASSISTED
    val increment = if (load < 20) 1.0 else 2.5
    return Progression(load, if (assisted) (load - increment).coerceAtLeast(0.0) else load + increment, assisted)
}
