package com.tarunsingh.repforge.data

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.tarunsingh.repforge.MainActivity
import com.tarunsingh.repforge.R
import com.tarunsingh.repforge.model.Profile
import com.tarunsingh.repforge.model.Settings
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            val store = TrainingStore(context)
            try {
                val settings = store.settings.first()
                val state = store.state.first()
                val now = LocalDateTime.now()
                val action = intent.action
                val inHours = now.toLocalTime() in LocalTime.parse(settings.workStart)..LocalTime.parse(settings.workEnd)
                val showGym = action == GYM && settings.gymReminder && now.dayOfWeek.value in state.profile.days
                val showMove = action == MOVE && settings.mobilityReminder && inHours && now.dayOfWeek.value <= 5
                if (showGym || showMove) notify(context, showGym)
                if (state.ready) schedule(context, state.profile, settings)
            } finally {
                pending.finish()
            }
        }
    }

    private fun notify(context: Context, gym: Boolean) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("training", "Training and movement", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 100, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(if (gym) 101 else 102, NotificationCompat.Builder(context, "training")
            .setSmallIcon(R.drawable.launcher_foreground)
            .setContentTitle(if (gym) "Time to train" else "Time to move")
            .setContentText(if (gym) "Open your RepForge workout." else "Take a short walk or open your desk mobility routine.")
            .setContentIntent(open).setAutoCancel(true).build())
    }

    companion object {
        private const val GYM = "com.tarunsingh.repforge.GYM"
        private const val MOVE = "com.tarunsingh.repforge.MOVE"

        fun schedule(context: Context, profile: Profile, prefs: Settings) {
            val now = LocalDateTime.now()
            val alarm = context.getSystemService(AlarmManager::class.java)
            fun set(request: Int, action: String, next: LocalDateTime?) {
                val intent = Intent(context, ReminderReceiver::class.java).setAction(action)
                val operation = PendingIntent.getBroadcast(context, request, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                alarm.cancel(operation)
                if (next != null) {
                    val target = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    alarm.setWindow(AlarmManager.RTC_WAKEUP, target, 10 * 60_000L, operation)
                }
            }
            val gym = if (prefs.gymReminder) (0L..7L).asSequence().map {
                now.toLocalDate().plusDays(it).atTime(LocalTime.parse(profile.gymTime))
            }.firstOrNull { it.isAfter(now) && it.dayOfWeek.value in profile.days } else null
            val move = if (prefs.mobilityReminder) (0L..7L).asSequence().map { now.toLocalDate().plusDays(it) }
                .filter { it.dayOfWeek.value <= 5 }
                .flatMap { date ->
                    val start = date.atTime(LocalTime.parse(prefs.workStart))
                    val end = date.atTime(LocalTime.parse(prefs.workEnd))
                    generateSequence(start.plusMinutes(prefs.breakMinutes.toLong())) { it.plusMinutes(prefs.breakMinutes.toLong()) }
                        .takeWhile { !it.isAfter(end) }
                }.firstOrNull { it.isAfter(now) } else null
            set(101, GYM, gym)
            set(102, MOVE, move)
        }
    }
}

