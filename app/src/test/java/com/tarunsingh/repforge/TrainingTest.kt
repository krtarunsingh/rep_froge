package com.tarunsingh.repforge

import com.google.gson.Gson
import com.tarunsingh.repforge.data.Archive
import com.tarunsingh.repforge.data.BackupFormat
import com.tarunsingh.repforge.model.*
import java.io.File
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class TrainingTest {
    private val assets = File("src/main/assets").takeIf { it.isDirectory } ?: File("app/src/main/assets")
    private val catalog = Gson().fromJson(File(assets, "data/catalog.json").readText(), Catalog::class.java)
    private val monday = LocalDate.of(2026, 12, 14)
    private val time = 1_797_223_200_000L

    @Test fun ageUsesBirthdayAndCurrentDate() {
        val profile = Profile(dob = "2000-03-14")
        assertNull(Profile().age(LocalDate.of(2026, 3, 14)))
        assertEquals(25, profile.age(LocalDate.of(2026, 3, 13)))
        assertEquals(26, profile.age(LocalDate.of(2026, 3, 14)))
        assertEquals(27, profile.age(LocalDate.of(2027, 3, 14)))
    }

    @Test fun weekdaySelectsExactWorkoutOrderAndTargets() {
        val expected = listOf(
            "squat:3:8:10 leg_press:3:10:12 leg_extension:3:12:15 seated_curl:3:12:12 standing_calf:3:15:20 crunch:3:15:15 plank:2:30:45",
            "bench:3:8:10 incline_db:3:10:12 cable_fly:2:12:15 shoulder_press:2:10:12 db_lateral:3:15:15 rope_push:3:12:12 overhead_triceps:2:12:12",
            "lat_wide:3:12:12 cable_row:3:12:12 db_row:3:10:10 face_pull:3:15:15 ez_curl:3:12:12 hammer:2:12:12 wrist_curl:2:15:15",
            "rdl:3:8:10 split_squat:3:10:10 hip_thrust:3:12:12 lying_curl:2:12:12 seated_calf:3:20:20 back_extension:2:12:12 knee_raise:3:12:12 bird_dog:2:10:10",
            "incline_bench:3:10:10 machine_press:3:12:12 pec_deck:2:15:15 shoulder_press:3:10:10 cable_lateral:3:15:15 assisted_dips:2:10:10 cable_push:2:12:12",
            "lat_neutral:3:12:12 tbar:3:10:10 straight_arm:2:12:12 reverse_pec:3:15:15 shrug:3:12:12 preacher:3:12:12 reverse_curl:2:15:15 farmer:2:30:30",
            "walking:1:1200:1800 chin_tuck:2:10:10 wall_angel:2:10:10 cat_cow:2:10:10 bridge:2:15:15 bird_dog:2:10:10 hip_flexor:1:30:30"
        )
        val titles = listOf("Legs A", "Push A", "Pull A", "Legs B", "Push B", "Pull B", "Active recovery")
        (1..7).forEach { day ->
            assertEquals(day, workoutDay(monday.plusDays(day - 1L)))
            val plan = catalog.plan(day)
            assertEquals(titles[day - 1], plan.title)
            assertEquals(expected[day - 1], plan.exercises.joinToString(" ") { "${it.exerciseId}:${it.sets}:${it.low}:${it.high}" })
        }
        assertEquals((1..6).toList(), Profile().days)
    }

    @Test fun catalogContainsDistinctBundledStepFiles() {
        val used = catalog.plans.flatMap { it.exercises }.map { it.exerciseId }.toSet() +
            catalog.mobility.map { it.exerciseId } + setOf("treadmill_warm_up", "treadmill_cool_down")
        assertEquals(used, catalog.exercises.map { it.id }.toSet())
        catalog.exercises.forEach { exercise ->
            assertTrue(exercise.steps.size >= 2)
            assertEquals((1..exercise.steps.size).toList(), exercise.steps.map { it.number })
            val files = exercise.steps.map { File(assets, it.asset) }
            files.forEach {
                assertTrue(it.path, it.isFile && it.length() > 32)
                val header = it.inputStream().use { stream -> String(stream.readNBytes(12), Charsets.US_ASCII) }
                assertTrue(it.path, header.startsWith("RIFF") && header.endsWith("WEBP"))
            }
            assertEquals(exercise.id, files.size, files.map { it.readBytes().contentHashCode() }.distinct().size)
        }
    }

    @Test fun sessionCreationAppliesTreadmillAndBeginnerVolumeOnlyToTraining() {
        val settings = Settings(beginner = true, warmSeconds = 360, coolSeconds = 720)
        val training = session(1, settings)
        assertEquals("treadmill_warm_up", training.stages.first().rx.exerciseId)
        assertEquals(360, training.stages.first().rx.low)
        assertEquals("treadmill_cool_down", training.stages.last().rx.exerciseId)
        assertEquals(720, training.stages.last().rx.low)
        assertEquals(2, training.stages[1].sets.size)
        assertEquals(3, session(1).stages[1].sets.size)
        assertTrue(training.stages.flatMap { it.sets }.all { !it.done && it.weight == null })
        assertTrue(session(7, settings).stages.none { it.cardio })
    }

    @Test fun completingSetSavesValuesAndComputesProgress() {
        val live = session(1).select(1)
        val rest = live.completeSet(0, SetLog(40.0, 10, effort = 7, notes = "Controlled"), 120, time)
        assertTrue(rest.stage.sets.first().done)
        assertEquals(40.0, rest.stage.sets.first().weight)
        assertEquals(1, rest.doneSets)
        assertEquals(5, rest.percent)
        assertEquals(120, rest.rest!!.remaining(time))
    }

    @Test fun restDeadlineResumesFromPersistedRemaining() {
        val running = Countdown(120).resume(time)
        assertEquals(90, running.remaining(time + 30_000))
        val paused = running.pause(time + 30_000)
        assertEquals(90, paused.remaining(time + 75_000))
        val adjusted = paused.adjust(15, time + 75_000).resume(time + 75_000)
        assertEquals(105, adjusted.remaining(time + 75_000))
        assertEquals(0, adjusted.remaining(time + 200_000))
        assertEquals(0, Countdown(10).resume(time).adjust(-15, time).remaining(time))
    }

    @Test fun recordsAndProgressionUseCompletedLogsAndEnoughRecovery() {
        val trained = session(1).select(1).let { s ->
            s.replace(s.stage.copy(sets = List(3) { SetLog(40.0, 10, effort = 7, done = true) }))
                .copy(completed = time + 1000)
        }
        val second = trained.copy(id = "second", date = monday.plusDays(3).toString(), completed = time + 259_201_000)
        val abandoned = session(1).copy(date = monday.plusDays(6).toString())
        val all = listOf(trained, second, abandoned)
        assertEquals(PersonalRecord("squat", 40.0, monday.toString()), records(all, catalog).single())
        assertNull(progression(catalog.exercise("squat"), all, monday.plusDays(4)))
        assertEquals(42.5, progression(catalog.exercise("squat"), all, monday.plusDays(6))?.next)
        assertNull(progression(catalog.exercise("squat"), all.take(1), monday.plusDays(10)))
    }

    @Test fun backupRoundTripValidatesSchemaAndPreservesCustomizedAndUnfinishedData() {
        val customized = catalog.plans.map { if (it.day == 1) it.copy(exercises = it.exercises.reversed()) else it }
        val unfinished = session(1).select(1).completeSet(0, SetLog(40.0, 10), 120, time)
        val archive = Archive(1, Profile(), customized, listOf(unfinished), listOf(Measurement("initial", monday.toString(), 72.0, initial = true)), Settings(), emptyList())
        val encoded = BackupFormat.encode(archive)
        assertEquals(archive, BackupFormat.decode(encoded, catalog))
        assertThrows(IllegalArgumentException::class.java) { BackupFormat.decode(encoded.replace("\"version\":1", "\"version\":9"), catalog) }
        assertThrows(IllegalArgumentException::class.java) { BackupFormat.decode("{\"version\":1}", catalog) }
    }

    @Test fun csvExportsOnlyFinishedSessionsAndDistinguishesAssistance() {
        val live = session(5).select(6)
        val completed = live.completeSet(0, SetLog(32.0, 10, notes = "Paused, \"steady\""), 0, time)
            .copy(id = "finished", completed = time + 360_000, notes = "=unsafe spreadsheet formula")
        val csv = BackupFormat.csv(listOf(live, completed), catalog)
        assertTrue(csv.startsWith("Date,Workout,Started,Finished"))
        assertTrue(csv.contains("\"Assistance\""))
        assertTrue(csv.contains("\"Paused, \"\"steady\"\"\""))
        assertTrue(csv.contains("'=unsafe spreadsheet formula"))
        assertEquals(2, Regex("\"Assisted Dips\"").findAll(csv).count())
    }

    private fun session(day: Int, settings: Settings = Settings()) =
        Session.create("session", catalog.plan(day), catalog, settings, monday.plusDays(day - 1L), time)
}

