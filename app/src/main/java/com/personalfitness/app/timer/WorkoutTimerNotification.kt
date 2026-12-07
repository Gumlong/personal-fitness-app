package com.personalfitness.app.timer

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import com.personalfitness.app.MainActivity
import com.personalfitness.app.R

private const val TIMER_CHANNEL_ID = "workout_timer"
private const val TIMER_NOTIFICATION_ID = 1

internal class WorkoutTimerNotification(context: Context) {
    private val context = context.applicationContext
    private val manager = this.context.getSystemService(NotificationManager::class.java)

    fun canShow(): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false

        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(TIMER_CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun update(timer: WorkoutTimer) {
        if (!canShow()) {
            cancel()
            return
        }

        val notification = buildWorkoutTimerNotification(
            context,
            timer,
            elapsedRealtime = SystemClock.elapsedRealtime(),
            wallTime = System.currentTimeMillis(),
        )
        if (notification == null) {
            cancel()
            return
        }

        try {
            val channel = NotificationChannel(
                TIMER_CHANNEL_ID,
                "训练计时",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            manager.createNotificationChannel(channel)
            manager.notify(TIMER_NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission can be revoked between checking settings and posting.
        }
    }

    fun cancel() {
        manager.cancel(TIMER_NOTIFICATION_ID)
    }

    fun settingsIntent(): Intent {
        val useChannelSettings = manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(TIMER_CHANNEL_ID) != null
        return if (useChannelSettings) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, TIMER_CHANNEL_ID)
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
    }
}

internal fun buildWorkoutTimerNotification(
    context: Context,
    timer: WorkoutTimer,
    elapsedRealtime: Long,
    wallTime: Long,
): Notification? {
    val elapsed = timer.elapsedMillis(elapsedRealtime)
    if (!timer.isRunning && elapsed == 0L) return null

    val returnToTraining = Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_MAIN
        addCategory(Intent.CATEGORY_LAUNCHER)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
    }
    val contentIntent = PendingIntent.getActivity(
        context,
        TIMER_NOTIFICATION_ID,
        returnToTraining,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    val builder = Notification.Builder(context, TIMER_CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_workout_timer)
        .setContentTitle("训练计时")
        .setContentText(
            if (timer.isRunning) "计时中 · 点按返回训练记录"
            else "已暂停 · ${stopwatchText(elapsed / 1_000)}"
        )
        .setContentIntent(contentIntent)
        .setCategory(Notification.CATEGORY_PROGRESS)
        .setVisibility(Notification.VISIBILITY_PRIVATE)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setShowWhen(timer.isRunning)
        .setUsesChronometer(timer.isRunning)

    if (timer.isRunning) builder.setWhen(wallTime - elapsed)
    return builder.build()
}
