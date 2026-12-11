package com.personalfitness.app

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personalfitness.app.assistant.AssistantSession
import com.personalfitness.app.data.ExerciseMediaLibrary
import com.personalfitness.app.data.ProgressRepository
import com.personalfitness.app.data.ProgressSnapshot
import com.personalfitness.app.data.WorkoutDatabase
import com.personalfitness.app.data.WorkoutDraft
import com.personalfitness.app.data.WorkoutEntry
import com.personalfitness.app.data.WorkoutPlan
import com.personalfitness.app.data.WorkoutRepository
import com.personalfitness.app.timer.WorkoutTimerNotification
import com.personalfitness.app.ui.BodyProgressActions
import com.personalfitness.app.ui.CalendarPlanActions
import com.personalfitness.app.ui.FitnessMainPages
import com.personalfitness.app.ui.FitnessTheme
import com.personalfitness.app.ui.LocalExerciseMediaLibrary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine

class FitnessApplication : Application() {
    private val database by lazy { WorkoutDatabase.open(this) }
    val workouts by lazy { WorkoutRepository(database) }
    internal val progress by lazy { ProgressRepository(this, database) }
    internal val assistant by lazy { AssistantSession(this) }
    internal val exerciseMedia by lazy { ExerciseMediaLibrary(this) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) WorkoutTimerNotification(this).cancel()
        enableEdgeToEdge()
        val fitness = application as FitnessApplication
        setContent {
            FitnessTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        Box(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                            CompositionLocalProvider(LocalExerciseMediaLibrary provides fitness.exerciseMedia) {
                                FitnessHome(fitness.workouts, fitness.progress, fitness.assistant)
                            }
                        }
                    }
                }
            }
        }
    }
}

private sealed interface FitnessState {
    data object Loading : FitnessState
    data object Unavailable : FitnessState
    data class Ready(
        val entries: List<WorkoutEntry>,
        val plans: List<WorkoutPlan>,
        val draft: WorkoutDraft?,
        val progress: ProgressSnapshot,
    ) : FitnessState
}

@Composable
private fun FitnessHome(
    repository: WorkoutRepository,
    progressRepository: ProgressRepository,
    assistant: AssistantSession,
) {
    var retry by remember { mutableIntStateOf(0) }
    val data = remember(repository, progressRepository, retry) {
        val ready: Flow<FitnessState> = combine(
            repository.entries,
            repository.plans,
            repository.draft,
            progressRepository.state,
        ) { entries, plans, draft, progress ->
            FitnessState.Ready(entries, plans, draft, progress)
        }
        ready.catch { emit(FitnessState.Unavailable) }
    }
    val state by data.collectAsStateWithLifecycle(initialValue = FitnessState.Loading)
    when (val current = state) {
        is FitnessState.Ready -> FitnessMainPages(
            entries = current.entries,
            assistant = assistant,
            onSaveWorkout = repository::save,
            onDeleteWorkout = repository::delete,
            onSavePlan = repository::savePlan,
            onDeletePlan = repository::deletePlan,
            planActions = CalendarPlanActions(
                plans = current.plans,
                draft = current.draft,
                startPlan = repository::startPlan,
                saveDraft = repository::saveDraft,
                deleteDraft = repository::deleteDraft,
                finishDraft = repository::finishDraft,
                addPlanExercises = repository::addPlanExercises,
            ),
            bodyProgress = BodyProgressActions(
                snapshot = current.progress,
                saveWeight = progressRepository::saveWeight,
                deleteWeight = progressRepository::deleteWeight,
                saveGoal = progressRepository::saveGoal,
                importPhotos = progressRepository::importPhotos,
                movePhoto = progressRepository::movePhoto,
                deletePhoto = progressRepository::deletePhoto,
                photoFile = progressRepository::photoFile,
            ),
        )

        FitnessState.Loading -> Box(
            modifier = Modifier.fillMaxSize().safeDrawingPadding(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }

        FitnessState.Unavailable -> Box(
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
