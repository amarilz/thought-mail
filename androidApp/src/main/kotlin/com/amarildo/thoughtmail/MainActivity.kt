package com.amarildo.thoughtmail

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts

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
        val systemBar = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = systemBar, navigationBarStyle = systemBar)
        super.onCreate(savedInstanceState)
        app.audio.requestPermission = requestMic
        setContent {
            val version = remember { packageManager.getPackageInfo(packageName, 0).versionName.orEmpty() }
            App(app.vault, app.capture, app.queue, version) { enabled, action ->
                BackHandler(enabled, action)
            }
        }
    }
    override fun onResume() {
        super.onResume()
        app.queue.setForeground(true)
    }

    override fun onPause() {
        app.queue.setForeground(false)
        app.capture.pause()
        super.onPause()
    }
}
