package com.amarildo.thoughtmail

import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.test.runner.AndroidJUnitRunner
import org.json.JSONObject

/** Mirrors AndroidX test status events for the terminal runner while Gradle runs the suite. */
class ProgressAndroidJUnitRunner : AndroidJUnitRunner() {
    private var progressToken: String? = null

    override fun onCreate(arguments: Bundle) {
        progressToken = arguments.getString("thoughtmailProgressToken")
        super.onCreate(arguments)
    }

    override fun sendStatus(resultCode: Int, results: Bundle) {
        super.sendStatus(resultCode, results)
        val token = progressToken ?: return
        if (results.getString("id") != "AndroidJUnitRunner") return
        val testClass = results.getString("class") ?: return
        val test = results.getString("test") ?: return
        val event = JSONObject()
            .put("token", token)
            .put("class", testClass)
            .put("test", test)
            .put("current", results.getInt("current"))
            .put("total", results.getInt("numtests"))
            .put("status", resultCode)
            .put("time", SystemClock.elapsedRealtime())
            .put("detail", results.getString("stack")?.lineSequence()?.firstOrNull()?.take(400))
        Log.i("ThoughtMailTestProgress", event.toString())
    }
}
