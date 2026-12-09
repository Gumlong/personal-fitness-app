package com.personalfitness.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import com.personalfitness.app.R
import com.personalfitness.app.assistant.AssistantSession
import com.personalfitness.app.data.SaveWorkoutResult
import com.personalfitness.app.data.WorkoutEntry
import com.personalfitness.app.data.WorkoutPlan

private enum class FitnessPage(val label: String, val icon: Int, val tag: String) {
    CALENDAR("日历", R.drawable.ic_tab_calendar, "tab-calendar"),
    PROGRESS("我的进度", R.drawable.ic_tab_progress, "tab-progress"),
    ASSISTANT("AI 助手", R.drawable.ic_tab_assistant, "tab-assistant"),
}

@Composable
internal fun FitnessMainPages(
    entries: List<WorkoutEntry>,
    planActions: CalendarPlanActions,
    onSaveWorkout: suspend (WorkoutEntry, Boolean) -> SaveWorkoutResult,
    onDeleteWorkout: suspend (Long) -> Unit,
    onSavePlan: suspend (WorkoutPlan) -> Long,
    onDeletePlan: suspend (Long) -> Unit,
    bodyProgress: BodyProgressActions? = null,
    assistant: AssistantSession? = null,
) {
    var selectedPage by rememberSaveable { mutableStateOf(FitnessPage.CALENDAR) }
    var editing by remember(selectedPage) { mutableStateOf(false) }
    val pageState = rememberSaveableStateHolder()
    BackHandler(enabled = selectedPage != FitnessPage.CALENDAR && !editing) {
        selectedPage = FitnessPage.CALENDAR
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (!editing) {
                val colors = MaterialTheme.colorScheme
                NavigationBar(containerColor = colors.surfaceContainer) {
                    val visiblePages = if (assistant == null) FitnessPage.entries.dropLast(1) else FitnessPage.entries
                    visiblePages.forEach { page ->
                        NavigationBarItem(
                            selected = selectedPage == page,
                            onClick = { selectedPage = page },
                            icon = { Icon(painterResource(page.icon), contentDescription = null) },
                            label = { Text(page.label) },
                            modifier = Modifier.testTag(page.tag),
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = colors.onPrimaryContainer,
                                selectedTextColor = colors.primary,
                                indicatorColor = colors.primaryContainer,
                                unselectedIconColor = colors.onSurfaceVariant,
                                unselectedTextColor = colors.onSurfaceVariant,
                            ),
                        )
                    }
                }
            }
        },
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets)) {
            pageState.SaveableStateProvider(selectedPage.name) {
                when (selectedPage) {
                    FitnessPage.CALENDAR -> WorkoutCalendarScreen(
                        entries = entries,
                        onSave = onSaveWorkout,
                        onDelete = onDeleteWorkout,
                        planActions = planActions.copy(plans = planActions.plans.filterNot(WorkoutPlan::archived)),
                        onOpenProgress = { selectedPage = FitnessPage.PROGRESS },
                        onEditingChanged = { editing = it },
                    )

                    FitnessPage.ASSISTANT -> if (assistant != null) {
                        FitnessAssistantRoute(assistant, entries, bodyProgress)
                    }

                    FitnessPage.PROGRESS -> FitnessProgressScreen(
                        entries = entries,
                        plans = planActions.plans,
                        onSave = onSavePlan,
                        onDelete = onDeletePlan,
                        onEditingChanged = { editing = it },
                        bodyProgress = bodyProgress,
                    )
                }
            }
        }
    }
}
