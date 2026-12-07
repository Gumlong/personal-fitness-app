package com.personalfitness.app

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personalfitness.app.data.WorkoutDatabase
import com.personalfitness.app.data.WorkoutEntry
import com.personalfitness.app.data.WorkoutRepository
import com.personalfitness.app.timer.WorkoutTimerNotification
import com.personalfitness.app.ui.WorkoutCalendarScreen
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

class FitnessApplication : Application() {
    val workouts: WorkoutRepository by lazy {
        WorkoutRepository(WorkoutDatabase.open(this))
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) WorkoutTimerNotification(this).cancel()
        enableEdgeToEdge()
        val workouts = (application as FitnessApplication).workouts
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    FitnessHome(workouts)
                }
            }
        }
    }
}

private sealed interface CalendarState {
    data object Loading : CalendarState
    data object Unavailable : CalendarState
    data class Ready(val entries: List<WorkoutEntry>) : CalendarState
}

@Composable
private fun FitnessHome(repository: WorkoutRepository) {
    var retry by remember { mutableIntStateOf(0) }
    val calendar = remember(repository, retry) {
        repository.entries
            .map<List<WorkoutEntry>, CalendarState> { CalendarState.Ready(it) }
            .catch { emit(CalendarState.Unavailable) }
    }
    val state by calendar.collectAsStateWithLifecycle(initialValue = CalendarState.Loading)
    when (val current = state) {
        is CalendarState.Ready -> WorkoutCalendarScreen(
            entries = current.entries,
            onSave = repository::save,
            onDelete = repository::delete,
        )

        CalendarState.Loading -> Box(
            modifier = Modifier.fillMaxSize().safeDrawingPadding(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }

        CalendarState.Unavailable -> Box(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("暂时无法读取训练记录")
                Button(onClick = { retry++ }) { Text("重试") }
            }
        }
    }
}

private val LightColors = lightColorScheme(
    primary = Color(0xFF5141A5),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEAE5FB),
    onPrimaryContainer = Color(0xFF281A63),
    background = Color(0xFFF5F6FA),
    onBackground = Color(0xFF20263B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF20263B),
    surfaceVariant = Color(0xFFECEEF6),
    onSurfaceVariant = Color(0xFF505A73),
    outlineVariant = Color(0xFFD9DDEA),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFBDB2FF),
    onPrimary = Color(0xFF211759),
    primaryContainer = Color(0xFF302950),
    onPrimaryContainer = Color(0xFFE8E1FF),
    background = Color(0xFF11141D),
    onBackground = Color(0xFFF1F3FA),
    surface = Color(0xFF1A1F2C),
    onSurface = Color(0xFFF1F3FA),
    surfaceVariant = Color(0xFF242B3B),
    onSurfaceVariant = Color(0xFFAAB4CA),
    outlineVariant = Color(0xFF303848),
)
