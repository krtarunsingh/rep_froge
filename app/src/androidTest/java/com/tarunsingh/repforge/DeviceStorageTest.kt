package com.tarunsingh.repforge

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tarunsingh.repforge.data.TrainingDatabase
import com.tarunsingh.repforge.data.TrainingStore
import com.tarunsingh.repforge.model.*
import java.time.LocalDate
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceStorageTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun initializeResumeAndPreservePlansAcrossDatabaseReopen() = runBlocking {
        val name = "test-${UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(context, TrainingDatabase::class.java, name).build()
        val day = LocalDate.of(2026, 12, 14)
        val time = System.currentTimeMillis()
        var db = open()
        try {
            var store = TrainingStore(context, db)
            store.initialize(day)
            val original = store.state.first()
            assertTrue(original.profile.name.isNotBlank())
            assertTrue(original.measurements.all { it.initial })
            val plan = original.plans.first().copy(exercises = original.plans.first().exercises.reversed())
            store.savePlan(plan)
            val session = store.start(plan, Settings(), day, time)
            assertEquals(session.id, store.start(plan, Settings(), day, time).id)
            store.changeSession(session.id) { it.select(1).completeSet(0, SetLog(seconds = 33), 60, time) }
            db.close()
            db = open()
            store = TrainingStore(context, db)
            store.initialize(day.plusDays(1))
            val active = store.state.first()
            assertEquals(plan, active.plans.first())
            assertEquals(original.measurements, active.measurements)
            assertTrue(active.history.isEmpty())
            assertEquals(33, active.active!!.stage.sets.first().seconds)
            assertEquals(40, active.active!!.rest!!.remaining(time + 20_000))
            store.changeSession(session.id) { it.copy(completed = time + 300_000, rest = null) }
            db.close()
            db = open()
            store = TrainingStore(context, db)
            val finished = store.state.first()
            assertNull(finished.active)
            assertEquals(33, finished.history.single().stage.sets.first().seconds)
            assertEquals(plan, finished.plans.first())
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun everyInstructionAssetIsReadableOnAndroid() {
        val db = Room.inMemoryDatabaseBuilder(context, TrainingDatabase::class.java).build()
        try {
            val catalog = TrainingStore(context, db).catalog
            assertEquals(54, catalog.exercises.size)
            catalog.exercises.forEach { exercise ->
                val hashes = mutableSetOf<Int>()
                exercise.steps.forEach { step ->
                    val bitmap = context.assets.open(step.asset).use {
                        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 4 })
                    }
                    assertNotNull(step.asset, bitmap)
                    requireNotNull(bitmap)
                    val data = IntArray(bitmap.width * bitmap.height)
                    bitmap.getPixels(data, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                    assertTrue(step.asset, hashes.add(data.contentHashCode()))
                    bitmap.recycle()
                }
            }
        } finally {
            db.close()
        }
    }

    @Test fun exportAndRestorePersistTheValidatedArchive() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, TrainingDatabase::class.java).build()
        val file = File.createTempFile("repforge-", ".json", context.cacheDir)
        try {
            val store = TrainingStore(context, db)
            val day = LocalDate.of(2026, 12, 14)
            store.initialize(day)
            val customized = store.catalog.plan(1).let { it.copy(exercises = it.exercises.reversed()) }
            store.savePlan(customized)
            val now = System.currentTimeMillis()
            val active = store.start(customized, Settings(), day, now)
            store.changeSession(active.id) { it.select(1).completeSet(0, SetLog(seconds = 39), 60, now) }
            val uri = Uri.fromFile(file)
            val settings = store.settings.first()
            store.export(uri, settings, csv = false, includePhotos = true)
            store.resetPlans()
            assertNotEquals(customized, store.state.first().plans.first())
            store.restore(uri)
            assertEquals(customized, store.state.first().plans.first())
            assertEquals(39, store.state.first().active!!.stage.sets.first().seconds)
            file.writeText("{\"version\":9}")
            try {
                store.restore(uri)
                fail("Invalid backup was accepted")
            } catch (_: IllegalArgumentException) {
                assertEquals(customized, store.state.first().plans.first())
            }
        } finally {
            db.close()
            file.delete()
        }
    }
}

