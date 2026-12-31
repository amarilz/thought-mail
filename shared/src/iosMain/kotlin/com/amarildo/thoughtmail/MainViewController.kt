package com.amarildo.thoughtmail

import androidx.compose.ui.window.ComposeUIViewController

import platform.Foundation.NSBundle

fun MainViewController(vault: SettingsVault, controller: CaptureController, queue: DeliveryQueue) =
    ComposeUIViewController {
        val version = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String
        App(vault, controller, queue, version.orEmpty())
    }
