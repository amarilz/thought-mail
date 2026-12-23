package com.amarildo.thoughtmail

import androidx.compose.ui.window.ComposeUIViewController

fun MainViewController(vault: SettingsVault, controller: CaptureController, queue: DeliveryQueue) = ComposeUIViewController { App(vault, controller, queue) }
