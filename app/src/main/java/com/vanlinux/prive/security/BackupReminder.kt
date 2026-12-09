package com.vanlinux.prive.security

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.vanlinux.prive.MainActivity
import com.vanlinux.prive.PriveApp
import com.vanlinux.prive.R
import com.vanlinux.prive.data.Reminder
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

class BackupReminder(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        val policy = runCatching { (context as PriveApp).devicePolicy.data.first() }.getOrNull()
            ?: return Result.retry()
        val days = inputData.getLong("days", 0)
        if (days <= 0) return Result.success()
        val elapsed = System.currentTimeMillis() - (policy.lastBackup ?: 0)
        if (elapsed < TimeUnit.DAYS.toMillis(days)) return Result.success()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return Result.success()

        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Recordatorios de respaldo",
            NotificationManager.IMPORTANCE_LOW).apply { lockscreenVisibility = android.app.Notification.VISIBILITY_SECRET })
        val intent = PendingIntent.getActivity(context, 1, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.prive_mark)
            .setContentTitle("Recordatorio de respaldo")
            .setContentText("Puedes crear una copia cuando tengas tiempo.")
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setContentIntent(intent)
            .setAutoCancel(true)
            .build()
        manager.notify(1, notification)
        return Result.success()
    }

    companion object {
        private const val CHANNEL = "backup_reminder"
        private const val WORK = "prive-backup-reminder"

        fun schedule(context: Context, reminder: Reminder) {
            val work = WorkManager.getInstance(context)
            if (reminder == Reminder.OFF) {
                work.cancelUniqueWork(WORK)
                context.getSystemService(NotificationManager::class.java).cancel(1)
                return
            }
            val request = PeriodicWorkRequestBuilder<BackupReminder>(reminder.days, TimeUnit.DAYS)
                .setInitialDelay(reminder.days, TimeUnit.DAYS)
                .setInputData(androidx.work.workDataOf("days" to reminder.days))
                .build()
            work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}
