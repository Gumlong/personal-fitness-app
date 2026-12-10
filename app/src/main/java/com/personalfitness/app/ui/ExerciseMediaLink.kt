package com.personalfitness.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
internal fun ExerciseMediaLink(exerciseId: String?, name: String) {
    val library = LocalExerciseMediaLibrary.current ?: return
    if (exerciseId == null) return
    val media = library.media.collectAsStateWithLifecycle().value[exerciseId] ?: return
    var showPreview by rememberSaveable(exerciseId) { mutableStateOf(false) }
    TextButton(
        onClick = { showPreview = true },
        modifier = Modifier.heightIn(min = 48.dp).testTag("saved-exercise-media-" + exerciseId),
    ) {
        ExerciseMediaThumbnail(media, Modifier.size(30.dp))
        Text("动作演示", modifier = Modifier.weight(1f, fill = false))
    }
    if (showPreview) {
        AlertDialog(
            onDismissRequest = { showPreview = false },
            title = { Text(name, style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ExerciseMediaPreview(media)
                }
            },
            confirmButton = { TextButton(onClick = { showPreview = false }) { Text("关闭") } },
        )
    }
}
