package com.amarildo.thoughtmail

import android.Manifest
import android.content.Intent
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File

class CaptureTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val ui = instrumentation.uiAutomation
    private val queue get() = File(context.noBackupFilesDir, "pending").listFiles().orEmpty().toSet()
    private lateinit var activity: MainActivity

    @Before fun launch() {
        ui.grantRuntimePermission(context.packageName, Manifest.permission.RECORD_AUDIO)
        activity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
    }

    private fun find(node: AccessibilityNodeInfo?, label: String): AccessibilityNodeInfo? {
        node ?: return null
        if (node.text?.toString() == label || node.contentDescription?.toString() == label) return node
        for (i in 0 until node.childCount) find(node.getChild(i), label)?.let { return it }
        return null
    }

    private fun waitFor(label: String): AccessibilityNodeInfo {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        while (SystemClock.elapsedRealtime() < deadline) {
            find(ui.rootInActiveWindow, label)?.let { return it }
            SystemClock.sleep(100)
        }
        throw AssertionError("Missing control: $label")
    }

    private fun tap(label: String) {
        var node: AccessibilityNodeInfo? = waitFor(label)
        while (node != null) {
            if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
            node = node.parent
        }
        throw AssertionError("Cannot tap $label")
    }

    @Test fun reviewAndDiscard() {
        val before = queue
        tap("Record")
        waitFor("Stop")
        SystemClock.sleep(2000)
        tap("Stop")
        tap("Play")
        waitFor("Pause")
        instrumentation.runOnMainSync { activity.onBackPressedDispatcher.onBackPressed() }
        tap("Keep draft")
        tap("Discard")
        waitFor("Record")
        assertEquals(before, queue)
    }

    @Test fun confirmAfterBackgroundDurationLimit() {
        val before = queue
        tap("Record")
        waitFor("Stop")
        instrumentation.runOnMainSync { activity.moveTaskToBack(true) }
        SystemClock.sleep(62_000)
        // Launch as the user would from the launcher. Android restricts activity starts by background apps.
        val command = "am start -W -f 0x30000000 -n ${context.packageName}/${MainActivity::class.java.name}"
        val launch = ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(command)).bufferedReader().use { it.readText() }
        assertFalse(launch, launch.contains("Error:"))
        val controller = (context.applicationContext as ThoughtMailApplication).capture
        assertEquals(controller.state.value.toString(), CapturePhase.REVIEW, controller.state.value.phase)
        tap("Confirm")
        waitFor("Record")
        val note = (queue - before).single()
        val media = MediaExtractor()
        try {
            media.setDataSource(note.absolutePath)
            val track = media.getTrackFormat(0)
            assertEquals("audio/mp4a-latm", track.getString(MediaFormat.KEY_MIME))
            assertTrue(track.getLong(MediaFormat.KEY_DURATION) in 59_000_000L..60_200_000L)
        } finally {
            media.release()
        }
        val count = queue.size
        tap(if (count == 1) "1 note waiting" else "$count notes waiting")
        waitFor("Pending notes")
        tap("Delete")
        tap("Cancel")
        tap("Back")
        waitFor("Record")
        assertTrue(note.exists())
    }
}
