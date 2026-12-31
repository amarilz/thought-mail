package com.amarildo.thoughtmail

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlin.io.encoding.Base64

// Encoding preserves field boundaries. The platform vault protects the entire value.
fun MailSettings.pack() = listOf(gmail.toString(), address, host, port.toString(),
    startTls.toString(), username, password).joinToString(".") { Base64.encode(it.encodeToByteArray()) }

internal fun unpack(value: String): MailSettings {
    val fields = value.split('.').map { Base64.decode(it).decodeToString() }
    return MailSettings(fields[0].toBooleanStrict(), fields[1], fields[2], fields[3].toInt(),
        fields[4].toBooleanStrict(), fields[5], fields[6]).also { it.validate() }
}

@Composable
fun EmailSettings(vault: SettingsVault, onDone: () -> Unit, onSaved: () -> Unit) {
    val loaded = remember(vault) { runCatching { vault.read().takeIf(String::isNotEmpty)?.let(::unpack) } }
    val saved = loaded.getOrNull()
    var gmail by remember { mutableStateOf(saved?.gmail ?: true) }
    var email by remember { mutableStateOf(saved?.address.orEmpty()) }
    var host by remember { mutableStateOf(saved?.host.orEmpty()) }
    var port by remember { mutableStateOf((saved?.port ?: 465).toString()) }
    var startTls by remember { mutableStateOf(saved?.startTls ?: false) }
    var username by remember { mutableStateOf(saved?.username.orEmpty()) }
    var password by remember { mutableStateOf(saved?.password.orEmpty()) }
    var status by remember { mutableStateOf(if (loaded.isFailure) "Couldn’t load settings" else "") }
    Column(Modifier.fillMaxSize().safeContentPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onDone) {
            val color = LocalContentColor.current
            Canvas(Modifier.size(18.dp)) {
                val direction = if (layoutDirection == LayoutDirection.Ltr) 1f else -1f
                val tip = center.copy(x = center.x - direction * 6.dp.toPx())
                val tail = center.copy(x = center.x + direction * 6.dp.toPx())
                val wing = direction * 5.dp.toPx()
                val stroke = 1.8.dp.toPx()
                drawLine(color, tip, tail, stroke, StrokeCap.Round)
                drawLine(color, tip, tip + Offset(wing, -5.dp.toPx()), stroke, StrokeCap.Round)
                drawLine(color, tip, tip + Offset(wing, 5.dp.toPx()), stroke, StrokeCap.Round)
            }
            Spacer(Modifier.width(6.dp))
            Text("Back")
        }
        Text("Email settings", style = MaterialTheme.typography.headlineMedium)
        Row {
            FilterChip(gmail, { gmail = true }, { Text("Gmail") })
            Spacer(Modifier.width(8.dp))
            FilterChip(!gmail, { gmail = false }, { Text("Other provider") })
        }
        OutlinedTextField(email, {
            if (username == email) username = it
            email = it
        }, label = { Text("Email address") }, singleLine = true)
        if (!gmail) {
            OutlinedTextField(host, { host = it }, label = { Text("SMTP host") }, singleLine = true)
            Row {
                FilterChip(!startTls, { startTls = false; port = "465" }, { Text("TLS") })
                Spacer(Modifier.width(8.dp))
                FilterChip(startTls, { startTls = true; port = "587" }, { Text("STARTTLS") })
            }
            OutlinedTextField(port, { port = it }, label = { Text("Port") }, singleLine = true)
            OutlinedTextField(username, { username = it }, label = { Text("SMTP username") }, singleLine = true)
        }
        OutlinedTextField(password, { password = it }, label = { Text(if (gmail) "App password" else "Password") },
            visualTransformation = PasswordVisualTransformation(), singleLine = true)
        if (gmail) Text("Use the 16-character app password from your Google Account. This requires 2-Step Verification.")
        Button(onClick = {
            val settings = MailSettings(gmail, email.trim(), if (gmail) "smtp.gmail.com" else host.trim(),
                if (gmail) 465 else port.toIntOrNull() ?: 0, !gmail && startTls,
                if (gmail) email.trim() else username.trim(), password)
            status = try {
                settings.validate()
                vault.save(settings.pack())
                onSaved()
                "Settings saved"
            } catch (_: IllegalArgumentException) {
                "Check your email settings"
            } catch (_: Exception) {
                "Couldn’t save settings"
            }
        }) { Text("Save") }
        if (status.isNotEmpty()) Text(status)
    }
}
