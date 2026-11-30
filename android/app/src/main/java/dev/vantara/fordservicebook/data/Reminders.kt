package dev.vantara.fordservicebook.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.vantara.fordservicebook.FordServiceBookApp
import dev.vantara.fordservicebook.MainActivity
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/** Once a day, checks every car and posts a notification when a service or MOT is due within 30 days. */
object Reminders {
    private const val CHANNEL = "reminders"

    fun schedule(context: Context) {
        val req = PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("reminders", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun check(context: Context) {
        val app = context.applicationContext as FordServiceBookApp
        if (!app.settings.remindersOn) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Service and MOT reminders", NotificationManager.IMPORTANCE_DEFAULT))
        val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
        val fmt = DateTimeFormatter.ofPattern("d MMM yyyy")
        app.garage.value.forEach { car ->
            app.log.due(car).filter { it.soon }.forEach { due ->
                // One notification per car, per item, per due date.
                val key = "${car.id}-${due.label}-${due.date}-${due.miles}"
                if (prefs.getBoolean(key, false)) return@forEach
                val text = buildString {
                    append(if (due.overdue) "${due.label} overdue" else "${due.label} due soon")
                    due.date?.let { append(" – ${it.format(fmt)}") }
                    due.miles?.let { append(" or at %,d miles".format(it)) }
                }
                val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
                val n = NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(android.R.drawable.ic_popup_reminder)
                    .setContentTitle(car.name)
                    .setContentText(text)
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build()
                try { NotificationManagerCompat.from(context).notify(key.hashCode(), n) } catch (_: SecurityException) {}
                prefs.edit().putBoolean(key, true).apply()
            }
        }
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Reminders.check(applicationContext)
        return Result.success()
    }
}
