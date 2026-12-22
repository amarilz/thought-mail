package com.amarildo.thoughtmail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private fun timer(ms: Long): String {
    val seconds = ms / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

@Composable
fun App(vault: SettingsVault, controller: CaptureController,
        backHandler: @Composable (Boolean, () -> Unit) -> Unit = { _, _ -> }) {
    val state by controller.state.collectAsState()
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
    MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xff195748), background = Color(0xfffaf7ef))) {
        if (settings) {
            EmailSettings(vault) { settings = false }
            return@MaterialTheme
        }
        val configured = remember(settings, state.pending) { runCatching { vault.read().isNotEmpty() }.getOrDefault(false) }
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeContentPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Text("ThoughtMail", style = MaterialTheme.typography.titleLarge)
                if (state.phase == CapturePhase.READY) TextButton(onClick = { settings = true }) { Text("Email settings") }
            }
            Spacer(Modifier.weight(1f))
            when (state.phase) {
                CapturePhase.READY, CapturePhase.STARTING -> Button(onClick = controller::record,
                    enabled = state.phase == CapturePhase.READY, modifier = Modifier.size(148.dp), shape = CircleShape) {
                    Text("Record", fontSize = 24.sp)
                }
                CapturePhase.RECORDING -> {
                    Text("${timer(elapsed)} / 1:00", style = MaterialTheme.typography.displaySmall)
                    Spacer(Modifier.height(24.dp))
                    Button(onClick = controller::stop, modifier = Modifier.size(148.dp), shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xff963c32))) { Text("Stop", fontSize = 24.sp) }
                }
                CapturePhase.REVIEW -> {
                    Text(timer(state.durationMs), style = MaterialTheme.typography.displaySmall)
                    Spacer(Modifier.height(24.dp))
                    OutlinedButton(onClick = controller::togglePlayback) { Text(if (state.playing) "Pause" else "Play") }
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton(onClick = controller::discard) { Text("Discard") }
                        Button(onClick = controller::confirm) { Text("Confirm") }
                    }
                }
            }
            if (state.message.isNotEmpty()) Text(state.message, modifier = Modifier.padding(top = 16.dp))
            Spacer(Modifier.weight(1f))
            if (state.pending > 0) {
                Text(if (state.pending == 1) "1 note waiting" else "${state.pending} notes waiting")
                if (!configured && state.phase == CapturePhase.READY)
                    TextButton(onClick = { settings = true }) { Text("Set up email") }
            }
        }
        if (discardDialog) AlertDialog(onDismissRequest = { discardDialog = false },
            title = { Text("Discard this recording?") },
            confirmButton = { TextButton(onClick = { discardDialog = false; controller.discard() }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { discardDialog = false }) { Text("Keep draft") } })
    }
}
