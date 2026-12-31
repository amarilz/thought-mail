package com.amarildo.thoughtmail

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private fun timer(ms: Long): String {
    val seconds = ms / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

private val nightColors = darkColorScheme(
    background = Color(0xff101816), onBackground = Color(0xffedf5f0),
    surface = Color(0xff101816), onSurface = Color(0xffedf5f0),
    onSurfaceVariant = Color(0xffbfcec6), outline = Color(0xff8c9f94),
    primary = Color(0xff94ddbd), onPrimary = Color(0xff073828),
    secondaryContainer = Color(0xff304d40), onSecondaryContainer = Color(0xffd5f7e4),
    error = Color(0xffffb4a8), onError = Color(0xff5d160e)
)

@Composable
private fun ThoughtMailTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = nightColors) {
        Surface(modifier = Modifier.fillMaxSize(), color = nightColors.background,
            contentColor = nightColors.onBackground, content = content)
    }
}

@Composable
fun App(vault: SettingsVault, controller: CaptureController, queue: DeliveryQueue, version: String,
        backHandler: @Composable (Boolean, () -> Unit) -> Unit = { _, _ -> }) {
    val state by controller.state.collectAsState()
    val delivery by queue.state.collectAsState()
    var deletion by remember { mutableStateOf<WaitingNote?>(null) }
    var settings by remember { mutableStateOf(false) }
    var discardDialog by remember { mutableStateOf(false) }
    var elapsed by remember { mutableLongStateOf(0) }
    LaunchedEffect(state.phase) {
        while (state.phase == CapturePhase.RECORDING) {
            elapsed = controller.elapsedMs()
            delay(100)
        }
        elapsed = 0
    }
    backHandler(settings || state.phase == CapturePhase.REVIEW) {
        if (settings) settings = false else discardDialog = true
    }
    ThoughtMailTheme {
        if (settings) {
            EmailSettings(vault, { settings = false }) { settings = false; queue.settingsSaved() }
            return@ThoughtMailTheme
        }
        Column(Modifier.fillMaxSize().safeContentPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("ThoughtMail", Modifier.alignByBaseline(), style = MaterialTheme.typography.titleLarge)
                    Text(version, Modifier.alignByBaseline(), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (state.phase == CapturePhase.READY) TextButton(onClick = { settings = true }) {
                    Text(if (delivery.configured) "Email settings" else "Set up email")
                }
            }
            // The queue takes the space below the button; without it the capture controls stay centered.
            val showNotes = delivery.notes.isNotEmpty() &&
                (state.phase == CapturePhase.READY || state.phase == CapturePhase.STARTING)
            if (showNotes) Spacer(Modifier.height(24.dp)) else Spacer(Modifier.weight(1f))
            when (state.phase) {
                CapturePhase.READY, CapturePhase.STARTING -> Button(onClick = controller::record,
                    enabled = state.phase == CapturePhase.READY, modifier = Modifier.size(148.dp), shape = CircleShape) {
                    Text("Record", fontSize = 24.sp)
                }
                CapturePhase.RECORDING -> {
                    Text("${timer(elapsed)} / 1:00", style = MaterialTheme.typography.displaySmall)
                    Spacer(Modifier.height(24.dp))
                    Button(onClick = controller::stop, modifier = Modifier.size(148.dp), shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = nightColors.error, contentColor = nightColors.onError)) { Text("Stop", fontSize = 24.sp) }
                }
                CapturePhase.REVIEW -> {
                    var scrub by remember { mutableStateOf<Long?>(null) }
                    LaunchedEffect(state.playing) {
                        while (state.playing) {
                            controller.refreshPosition()
                            delay(100)
                        }
                    }
                    val position = scrub ?: state.positionMs
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(timer(position))
                        Text(timer(state.durationMs))
                    }
                    Slider(value = position.toFloat(),
                        onValueChange = { scrub = it.toLong() },
                        onValueChangeFinished = { scrub?.let(controller::seek); scrub = null },
                        valueRange = 0f..state.durationMs.coerceAtLeast(1).toFloat(),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Playback position" })
                    Spacer(Modifier.height(24.dp))
                    OutlinedButton(onClick = controller::togglePlayback) { Text(if (state.playing) "Pause" else "Play") }
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton(onClick = { discardDialog = true }) { Text("Discard") }
                        Button(onClick = { controller.confirm(); queue.refresh() }) { Text("Confirm") }
                    }
                }
            }
            if (state.message.isNotEmpty()) Text(state.message, modifier = Modifier.padding(top = 16.dp))
            if (showNotes) {
                Spacer(Modifier.height(24.dp))
                LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                    item {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            DeliveryProblem(delivery, queue::retry)
                        }
                        Text("Pending notes", style = MaterialTheme.typography.titleMedium)
                    }
                    items(delivery.notes, key = { it.name }) { note ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(localTime(note.created))
                                Text(listOfNotNull(timer(note.duration), note.size?.let(::audioSize),
                                    note.status.takeIf { it != "Pending" }).joinToString(" · "),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(enabled = note.name != delivery.sending, onClick = { deletion = note }) { Text("Delete") }
                        }
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
                if (delivery.sending != null) Text("Sending")
                if (delivery.sent && delivery.notes.isEmpty()) Text("Sent")
                DeliveryProblem(delivery, queue::retry)
            }
        }
        deletion?.let { note ->
            AlertDialog(onDismissRequest = { deletion = null }, title = { Text("Delete this note?") },
                confirmButton = { TextButton(onClick = { deletion = null; queue.delete(note.name) }) { Text("Delete") } },
                dismissButton = { TextButton(onClick = { deletion = null }) { Text("Cancel") } })
        }
        if (discardDialog) AlertDialog(onDismissRequest = { discardDialog = false },
            title = { Text("Discard this recording?") },
            confirmButton = { TextButton(onClick = { discardDialog = false; controller.discard() }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { discardDialog = false }) { Text("Keep draft") } })
    }
}

@Composable
private fun DeliveryProblem(delivery: QueueState, onRetry: () -> Unit) {
    if (delivery.problem.isEmpty()) return
    Text(delivery.problem)
    delivery.notes.firstOrNull()?.diagnostic?.takeIf { it.isNotEmpty() }?.let { Text("SMTP $it") }
    TextButton(onClick = onRetry) { Text("Retry") }
}
