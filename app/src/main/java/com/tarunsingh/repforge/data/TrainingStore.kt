package com.tarunsingh.repforge.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.exifinterface.media.ExifInterface
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.withTransaction
import com.google.gson.Gson
import com.tarunsingh.repforge.model.*
import java.io.File
import java.io.FileNotFoundException
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Entity(tableName = "profile")
data class ProfileRow(@PrimaryKey val id: Int = 1, val json: String)
@Entity(tableName = "plans")
data class PlanRow(@PrimaryKey val day: Int, val json: String)
@Entity(tableName = "sessions")
data class SessionRow(@PrimaryKey val id: String, val started: Long, val finished: Long?, val json: String)
@Entity(tableName = "measurements")
data class MeasurementRow(@PrimaryKey val id: String, val date: String, val json: String)
@Entity(tableName = "photos")
data class PhotoRow(@PrimaryKey val id: String, val file: String, val json: String)

@Dao
interface TrainingDao {
    @Query("SELECT * FROM profile WHERE id = 1") fun profile(): Flow<ProfileRow?>
    @Query("SELECT * FROM profile WHERE id = 1") suspend fun readProfile(): ProfileRow?
    @Query("SELECT * FROM plans ORDER BY day") fun plans(): Flow<List<PlanRow>>
    @Query("SELECT * FROM plans ORDER BY day") suspend fun readPlans(): List<PlanRow>
    @Query("SELECT * FROM sessions ORDER BY started DESC") fun sessions(): Flow<List<SessionRow>>
    @Query("SELECT * FROM sessions ORDER BY started DESC") suspend fun readSessions(): List<SessionRow>
    @Query("SELECT * FROM sessions WHERE finished IS NULL LIMIT 1") suspend fun active(): SessionRow?
    @Query("SELECT * FROM sessions WHERE id = :id") suspend fun session(id: String): SessionRow?
    @Query("SELECT * FROM measurements ORDER BY date DESC, rowid DESC") fun measurements(): Flow<List<MeasurementRow>>
    @Query("SELECT * FROM measurements ORDER BY date DESC, rowid DESC") suspend fun readMeasurements(): List<MeasurementRow>
    @Query("SELECT * FROM photos ORDER BY rowid DESC") fun photos(): Flow<List<PhotoRow>>
    @Query("SELECT * FROM photos ORDER BY rowid DESC") suspend fun readPhotos(): List<PhotoRow>
    @Query("SELECT * FROM photos WHERE id = :id") suspend fun photo(id: String): PhotoRow?
    @Upsert suspend fun put(row: ProfileRow)
    @Upsert suspend fun put(row: PlanRow)
    @Upsert suspend fun put(row: SessionRow)
    @Upsert suspend fun put(row: MeasurementRow)
    @Upsert suspend fun put(row: PhotoRow)
    @Query("DELETE FROM plans") suspend fun clearPlans()
    @Query("DELETE FROM sessions") suspend fun clearSessions()
    @Query("DELETE FROM measurements") suspend fun clearMeasurements()
    @Query("DELETE FROM photos") suspend fun clearPhotos()
    @Query("DELETE FROM sessions WHERE id = :id AND finished IS NOT NULL") suspend fun deleteHistory(id: String)
    @Query("DELETE FROM photos WHERE id = :id") suspend fun deletePhoto(id: String)
}

@Database(entities = [ProfileRow::class, PlanRow::class, SessionRow::class, MeasurementRow::class, PhotoRow::class], version = 1)
abstract class TrainingDatabase : RoomDatabase() {
    abstract fun dao(): TrainingDao
}

private val Context.preferences by preferencesDataStore("repforge_preferences")
private val settingsKey = stringPreferencesKey("settings")

data class TrainingState(
    val profile: Profile = Profile(), val plans: List<Plan> = emptyList(),
    val sessions: List<Session> = emptyList(), val measurements: List<Measurement> = emptyList(),
    val photos: List<PhotoRow> = emptyList(), val ready: Boolean = false
) {
    val active get() = sessions.firstOrNull { it.completed == null }
    val history get() = sessions.filter { it.completed != null }
}
data class ArchivedPhoto(val photo: Photo, val bytes: String)
private data class InitialProfile(val profile: Profile, val weightKg: Double?)
data class Archive(
    val version: Int, val profile: Profile, val plans: List<Plan>, val sessions: List<Session>,
    val measurements: List<Measurement>, val settings: Settings, val photos: List<ArchivedPhoto>
)

class TrainingStore(private val context: Context, private val db: TrainingDatabase = open(context)) {
    private val dao = db.dao()
    private val json = Gson()
    private val fileLock = Mutex()
    private val photoFolder = File(context.filesDir, "photos").also { it.mkdirs() }
    private inline fun <reified T> decode(raw: String): T = json.fromJson(raw, T::class.java)
    val catalog: Catalog by lazy { context.assets.open("data/catalog.json").bufferedReader().use { decode(it.readText()) } }
    val settings = context.preferences.data.map { readSettings(it[settingsKey]) }
    val state = combine(dao.profile(), dao.plans(), dao.sessions(), dao.measurements(), dao.photos()) { person, plans, sessions, measurements, photos ->
        TrainingState(
            person?.let { decode<Profile>(it.json) } ?: Profile(),
            catalog.plans.map { base -> plans.firstOrNull { it.day == base.day }?.let { decode<Plan>(it.json) } ?: base },
            sessions.map { decode<Session>(it.json) },
            measurements.map { decode<Measurement>(it.json) }, photos, person != null
        )
    }

    suspend fun initialize(date: LocalDate = LocalDate.now()) {
        withContext(Dispatchers.IO) { catalog }
        db.withTransaction {
            if (dao.readProfile() == null) {
                val initial = withContext(Dispatchers.IO) { readInitialProfile() }
                validateProfile(initial.profile)
                dao.put(ProfileRow(json = json.toJson(initial.profile)))
                initial.weightKg?.let { weight ->
                    val measurement = Measurement("initial", date.toString(), weight, initial = true)
                    validateMeasurement(measurement)
                    dao.put(MeasurementRow(measurement.id, measurement.date, json.toJson(measurement)))
                }
                catalog.plans.forEach { dao.put(PlanRow(it.day, json.toJson(it))) }
            }
        }
    }

    private fun readInitialProfile(): InitialProfile {
        val input = try {
            context.assets.open("data/profile.local.json")
        } catch (_: FileNotFoundException) {
            return InitialProfile(Profile(), null)
        }
        return input.bufferedReader().use { decode(it.readText()) }
    }

    suspend fun saveProfile(profile: Profile) {
        validateProfile(profile)
        dao.put(ProfileRow(json = json.toJson(profile)))
    }

    suspend fun saveSettings(transform: (Settings) -> Settings) {
        context.preferences.edit { prefs ->
            val settings = transform(readSettings(prefs[settingsKey]))
            validateSettings(settings)
            prefs[settingsKey] = json.toJson(settings)
        }
    }

    suspend fun savePlan(plan: Plan) {
        validatePlan(plan, catalog)
        dao.put(PlanRow(plan.day, json.toJson(plan)))
    }

    suspend fun resetPlans() = db.withTransaction {
        dao.clearPlans()
        catalog.plans.forEach { dao.put(PlanRow(it.day, json.toJson(it))) }
    }

    suspend fun start(plan: Plan, settings: Settings, date: LocalDate, now: Long) = db.withTransaction {
        dao.active()?.let { return@withTransaction decode<Session>(it.json) }
        require(plan.exercises.isNotEmpty())
        Session.create(UUID.randomUUID().toString(), plan, catalog, settings, date, now).also { saveSession(it) }
    }

    suspend fun changeSession(id: String, finished: Boolean = false, transform: (Session) -> Session) = db.withTransaction {
        val row = dao.session(id) ?: return@withTransaction
        if ((row.finished != null) != finished) return@withTransaction
        val before = decode<Session>(row.json)
        val after = transform(before)
        if (after != before) saveSession(after)
    }

    private suspend fun saveSession(session: Session) = dao.put(
        SessionRow(session.id, session.started, session.completed, json.toJson(session))
    )

    suspend fun deleteSession(id: String) = dao.deleteHistory(id)

    suspend fun measure(measurement: Measurement) {
        validateMeasurement(measurement)
        dao.put(MeasurementRow(measurement.id, measurement.date, json.toJson(measurement)))
    }

    fun photoFile(row: PhotoRow) = File(photoFolder, row.file)

    suspend fun addPhoto(source: Uri) = fileLock.withLock {
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Select a readable image." }
            val options = BitmapFactory.Options()
            while (maxOf(bounds.outWidth, bounds.outHeight) / options.inSampleSize.coerceAtLeast(1) > 2400) {
                options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
            }
            val bitmap = resolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, options) }
                ?: error("This photo format could not be read.")
            val orientation = runCatching {
                resolver.openInputStream(source)?.use {
                    ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                }
            }.getOrNull()
            val transform = Matrix().apply {
                when (orientation) {
                    ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
                    ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
                    ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
                    ExifInterface.ORIENTATION_TRANSPOSE -> { setRotate(90f); postScale(-1f, 1f) }
                    ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
                    ExifInterface.ORIENTATION_TRANSVERSE -> { setRotate(270f); postScale(-1f, 1f) }
                    ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(270f)
                    else -> Unit
                }
            }
            val upright = if (transform.isIdentity) bitmap else Bitmap.createBitmap(
                bitmap, 0, 0, bitmap.width, bitmap.height, transform, true
            )
            val photo = Photo(UUID.randomUUID().toString(), LocalDate.now().toString())
            val row = PhotoRow(photo.id, "${photo.id}.jpg", json.toJson(photo))
            val file = photoFile(row)
            try {
                file.outputStream().use { check(upright.compress(Bitmap.CompressFormat.JPEG, 88, it)) }
                dao.put(row)
            } catch (error: Exception) {
                file.delete()
                throw error
            } finally {
                if (upright !== bitmap) upright.recycle()
                bitmap.recycle()
            }
        }
    }

    suspend fun deletePhoto(id: String) = fileLock.withLock {
        withContext(Dispatchers.IO) {
            dao.photo(id)?.let {
                dao.deletePhoto(id)
                photoFile(it).delete()
            }
        }
    }

    private fun readSettings(raw: String?): Settings = raw?.let(::decode) ?: Settings()

    suspend fun export(uri: Uri, currentSettings: Settings, csv: Boolean, includePhotos: Boolean) = fileLock.withLock {
        withContext(Dispatchers.IO) {
            val storedPhotos = if (includePhotos && !csv) dao.readPhotos() else emptyList()
            require(storedPhotos.sumOf { photoFile(it).length() } <= 34_000_000L) {
                "Photos exceed the full backup size limit. Export data without photos to back up your training records."
            }
            val archive = db.withTransaction {
                val plans = dao.readPlans().associateBy { it.day }
                Archive(1,
                    dao.readProfile()?.let { decode<Profile>(it.json) } ?: Profile(),
                    catalog.plans.map { base -> plans[base.day]?.let { decode<Plan>(it.json) } ?: base },
                    dao.readSessions().map { decode<Session>(it.json) },
                    dao.readMeasurements().map { decode<Measurement>(it.json) }, currentSettings,
                    storedPhotos.map {
                        ArchivedPhoto(decode(it.json), Base64.encodeToString(photoFile(it).readBytes(), Base64.NO_WRAP))
                    }
                )
            }
            val body = if (csv) BackupFormat.csv(archive.sessions, catalog) else BackupFormat.encode(archive)
            require(csv || body.length <= 48_000_000) { "The backup exceeds 48 MB." }
            context.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use { it.write(body) }
                ?: error("The selected file is unavailable.")
        }
    }

    suspend fun restore(uri: Uri) = fileLock.withLock {
        withContext(Dispatchers.IO) {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                val content = StringBuilder()
                val buffer = CharArray(8192)
                while (true) {
                    val count = reader.read(buffer)
                    if (count == -1) break
                    require(content.length + count <= 48_000_000) { "Backup exceeds the 48 MB import limit." }
                    content.append(buffer, 0, count)
                }
                content.toString()
            } ?: error("The selected file is unavailable.")
            val backup = BackupFormat.decode(raw, catalog)
            val oldPhotos = dao.readPhotos()
            val restoredPhotos = mutableListOf<PhotoRow>()
            try {
                backup.photos.forEach { archived ->
                    val bytes = Base64.decode(archived.bytes, Base64.DEFAULT)
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    require(bounds.outMimeType == "image/jpeg" && bounds.outWidth in 1..2400 && bounds.outHeight in 1..2400) {
                        "The backup contains an invalid photo."
                    }
                    val row = PhotoRow(archived.photo.id, "${UUID.randomUUID()}.jpg", json.toJson(archived.photo))
                    restoredPhotos.add(row)
                    photoFile(row).writeBytes(bytes)
                }
                db.withTransaction {
                    dao.put(ProfileRow(json = json.toJson(backup.profile)))
                    dao.clearPlans()
                    backup.plans.forEach { dao.put(PlanRow(it.day, json.toJson(it))) }
                    dao.clearSessions()
                    backup.sessions.asReversed().forEach { saveSession(it) }
                    dao.clearMeasurements()
                    backup.measurements.asReversed().forEach { dao.put(MeasurementRow(it.id, it.date, json.toJson(it))) }
                    dao.clearPhotos()
                    restoredPhotos.asReversed().forEach { dao.put(it) }
                }
            } catch (error: Exception) {
                restoredPhotos.forEach { photoFile(it).delete() }
                throw error
            }
            oldPhotos.forEach { photoFile(it).delete() }
            saveSettings { backup.settings }
        }
    }

    companion object {
        private fun open(context: Context) =
            Room.databaseBuilder(context, TrainingDatabase::class.java, "repforge.db").build()
    }
}

object BackupFormat {
    private val gson = Gson()
    private val id = Regex("[A-Za-z0-9_-]{1,80}")

    fun encode(archive: Archive): String = gson.toJson(archive)

    fun decode(raw: String, catalog: Catalog): Archive {
        val data: Archive = try {
            gson.fromJson(raw, Archive::class.java) ?: error("Empty file")
        } catch (error: Exception) {
            throw IllegalArgumentException("This file is not a RepForge backup.", error)
        }
        return try {
            require(data.version == 1)
            validateProfile(data.profile)
            validateSettings(data.settings)
            require(data.plans.map { it.day }.sorted() == (1..7).toList())
            data.plans.forEach { validatePlan(it, catalog) }
            require(data.sessions.map { it.id }.distinct().size == data.sessions.size && data.sessions.count { it.completed == null } <= 1)
            data.sessions.forEach { s ->
                require(id.matches(s.id) && s.day in 0..7 && s.started > 0 && s.pausedMillis >= 0 && s.title.isNotBlank())
                LocalDate.parse(s.date)
                require(s.completed == null || s.completed >= s.started)
                require(s.pausedAt == null || s.pausedAt >= s.started)
                require(s.current in s.stages.indices && s.stages.size <= 52)
                listOfNotNull(s.rest, s.cardio).forEach { require(it.total in 1..3600 && it.held in 0..it.total) }
                s.stages.forEach { stage ->
                    validateRx(stage.rx, catalog)
                    require(stage.sets.size in 1..20)
                    require(stage.speed == null || stage.speed in 0.0..40.0)
                    require(stage.incline == null || stage.incline in 0.0..50.0)
                    stage.sets.forEach {
                        require(it.weight == null || it.weight in 0.0..1000.0)
                        require(it.reps == null || it.reps in 1..999)
                        require(it.seconds == null || it.seconds in 1..7200)
                        require(it.effort == null || it.effort in 1..10)
                        require(it.notes.length <= 1000)
                    }
                }
            }
            require(data.measurements.map { it.id }.distinct().size == data.measurements.size)
            data.measurements.forEach { validateMeasurement(it) }
            require(data.photos.map { it.photo.id }.distinct().size == data.photos.size)
            data.photos.forEach {
                require(id.matches(it.photo.id) && it.bytes.isNotBlank() && it.bytes.length <= 12_000_000)
                LocalDate.parse(it.photo.date)
            }
            data
        } catch (error: Exception) {
            throw IllegalArgumentException("The backup is incomplete, unsupported, or contains invalid records.", error)
        }
    }

    fun csv(sessions: List<Session>, catalog: Catalog): String = buildString {
        append("Date,Workout,Started,Finished,Session seconds,Exercise,Set,Completed,Skipped,Load kg,Load type,Reps,Seconds,Effort,Set notes,Treadmill km/h,Treadmill incline %,Session notes\r\n")
        sessions.filter { it.completed != null }.forEach { session ->
            session.stages.forEach { stage ->
                val exercise = catalog.exercise(stage.rx.exerciseId)
                stage.sets.forEachIndexed { index, set ->
                    val type = if (set.weight == null) "" else if (exercise.type == ExerciseType.ASSISTED) "Assistance" else "Resistance"
                    val values = listOf(session.date, session.title, java.time.Instant.ofEpochMilli(session.started),
                        java.time.Instant.ofEpochMilli(requireNotNull(session.completed)), session.duration(session.completed),
                        exercise.name, index + 1, set.done, stage.skipped, set.weight, type, set.reps, set.seconds,
                        set.effort, set.notes, stage.speed, stage.incline, session.notes)
                    append(values.joinToString(",") { csvCell(it) })
                    append("\r\n")
                }
            }
        }
    }

    private fun csvCell(value: Any?): String {
        if (value == null) return ""
        val raw = value.toString()
        val safe = if (value is String && raw.firstOrNull() in listOf('=', '+', '-', '@', '\t', '\r')) "'$raw" else raw
        return "\"" + safe.replace("\"", "\"\"") + "\""
    }
}

fun validateProfile(profile: Profile) {
    require(profile.name.isNotBlank() && profile.name.length <= 80) { "Enter a name up to 80 characters." }
    require(profile.dob.isBlank() || LocalDate.parse(profile.dob) in LocalDate.of(1900, 1, 1)..LocalDate.now()) {
        "Enter a valid date of birth."
    }
    require(profile.height == null || profile.height in 50.0..275.0) { "Enter a height between 50 and 275 cm." }
    LocalTime.parse(profile.gymTime)
    require(profile.days.isNotEmpty() && profile.days.distinct().size == profile.days.size && profile.days.all { it in 1..7 })
}

fun validateSettings(settings: Settings) {
    require(settings.theme in listOf("Dark", "Light", "System"))
    require(settings.restOverride in 0..600 && settings.breakMinutes in 15..240)
    require(settings.fullVolumeDays == settings.fullVolumeDays.distinct() && settings.fullVolumeDays.all { it in 1..6 })
    require(settings.sundayRestDate.isEmpty() || LocalDate.parse(settings.sundayRestDate).dayOfWeek.value == 7)
    require(settings.warmSeconds in 1..3600 && settings.coolSeconds in 1..3600)
    require(LocalTime.parse(settings.workEnd) > LocalTime.parse(settings.workStart)) { "Working hours must end after they start." }
    val range = Regex("[0-9]+(\\.[0-9]+)?(?:[–-][0-9]+(?:\\.[0-9]+)?)?")
    val targets = listOf(settings.warmSpeed to 40.0, settings.warmIncline to 50.0, settings.coolSpeed to 40.0, settings.coolIncline to 50.0)
    require(targets.all { (raw, max) ->
        range.matches(raw) && raw.split('–', '-').map(String::toDouble).let { values ->
            values.first() <= values.last() && values.all { it in 0.0..max }
        }
    }) {
        "Use a number or a range such as 4–5."
    }
}

fun validatePlan(plan: Plan, catalog: Catalog) {
    require(plan.day in 1..7 && plan.title.isNotBlank() && plan.exercises.size in 1..50)
    plan.exercises.forEach { validateRx(it, catalog) }
}

fun validateRx(rx: Prescription, catalog: Catalog) {
    val exercise = catalog.exercise(rx.exerciseId)
    require(rx.sets in 1..20 && rx.low in 1..rx.high && rx.high <= if (exercise.type.timed) 3600 else 999)
    require(rx.rest == null || rx.rest in 0..600)
}

fun validateMeasurement(m: Measurement) {
    require(m.id.matches(Regex("[A-Za-z0-9_-]{1,80}")))
    LocalDate.parse(m.date)
    val values = listOfNotNull(m.weight, m.waist, m.chest, m.arm, m.forearm, m.thigh, m.neck)
    require(values.isNotEmpty() || m.notes.isNotBlank()) { "Enter a measurement or a note." }
    require(values.all { it in 1.0..700.0 } && m.notes.length <= 2000) { "Enter a value between 1 and 700." }
}

