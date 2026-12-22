package com.amarildo.thoughtmail

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.remember

class MainActivity : ComponentActivity() {
    private val app get() = application as ThoughtMailApplication
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        app.audio.permissionResult(granted)
    }
    private val requestMic: () -> Unit = { permission.launch(Manifest.permission.RECORD_AUDIO) }

    override fun onDestroy() {
        if (app.audio.requestPermission === requestMic) app.audio.requestPermission = null
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        app.audio.requestPermission = requestMic
        setContent {
            App(remember { AndroidSettingsVault(applicationContext) }, app.capture) { enabled, action ->
                BackHandler(enabled, action)
            }
        }
    }
    override fun onPause() {
        app.capture.pause()
        super.onPause()
    }
}
