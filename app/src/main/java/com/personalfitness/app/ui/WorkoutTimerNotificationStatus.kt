package com.personalfitness.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.personalfitness.app.timer.WorkoutTimer
import com.personalfitness.app.timer.WorkoutTimerNotification

@Composable
internal fun WorkoutTimerNotificationStatus(timer: WorkoutTimer) {
    val context = LocalContext.current
    val app = context.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val notification = remember(app) { WorkoutTimerNotification(app) }
    var canNotify by remember(notification) { mutableStateOf(notification.canShow()) }
    val requestPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        canNotify = notification.canShow()
    }

    DisposableEffect(lifecycle, notification) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) canNotify = notification.canShow()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            notification.cancel()
        }
    }

    LaunchedEffect(timer.isRunning) {
        if (!timer.isRunning || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@LaunchedEffect
        val permission = Manifest.permission.POST_NOTIFICATIONS
        if (app.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) return@LaunchedEffect

        val preferences = app.getSharedPreferences("timer_notification", Context.MODE_PRIVATE)
        if (!preferences.getBoolean("permission_requested", false)) {
            preferences.edit().putBoolean("permission_requested", true).apply()
            requestPermission.launch(permission)
        }
    }

    LaunchedEffect(timer, canNotify) {
        if (canNotify) notification.update(timer) else notification.cancel()
    }

    if (!canNotify && (timer.isRunning || timer.accumulatedMillis > 0L)) {
        TextButton(
            onClick = { context.startActivity(notification.settingsIntent()) },
            modifier = Modifier.heightIn(min = 48.dp),
            shape = MaterialTheme.shapes.medium,
        ) {
            Text("开启通知栏计时")
        }
    }
}
