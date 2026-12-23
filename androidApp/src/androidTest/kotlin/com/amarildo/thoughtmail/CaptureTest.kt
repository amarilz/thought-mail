package com.amarildo.thoughtmail

import android.Manifest
import android.content.Intent
import android.media.MediaExtractor
import android.media.MediaFormat
import android.graphics.Rect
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

    private fun waitUntilGone(label: String) {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        while (SystemClock.elapsedRealtime() < deadline) {
            val root = ui.rootInActiveWindow
            if (root != null && find(root, label) == null) return
            SystemClock.sleep(100)
        }
        throw AssertionError("Still visible: $label")
    }

    private fun tap(label: String) {
        // A closing dialog can briefly expose a stale node with the same label, so look it up again after a failed click.
        val deadline = SystemClock.elapsedRealtime() + 10_000
        do {
            var node: AccessibilityNodeInfo? = waitFor(label)
            while (node != null) {
                if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
                node = node.parent
            }
            SystemClock.sleep(100)
        } while (SystemClock.elapsedRealtime() < deadline)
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
        waitUntilGone("Discard this recording?")
        tap("Discard")
        waitFor("Discard this recording?")
        tap("Discard")
        waitFor("Record")
        assertEquals(before, queue)
    }

    private fun checkReviewSeek() {
        val app = context.applicationContext as ThoughtMailApplication
        fun verifyPlaybackNear(expected: LongRange) {
            var nativePosition = 0L
            val deadline = SystemClock.elapsedRealtime() + 5000
            do {
                instrumentation.runOnMainSync { nativePosition = app.audio.playbackPositionMs() }
                val displayed = app.capture.state.value.positionMs
                if (nativePosition in expected && displayed in expected &&
                    find(ui.rootInActiveWindow, "0:%02d".format(java.util.Locale.ROOT, displayed / 1000)) != null) return
                SystemClock.sleep(100)
            } while (SystemClock.elapsedRealtime() < deadline)
            fail("Expected player and elapsed label in $expected ms, player was $nativePosition ms")
        }

        tap("Play")
        verifyPlaybackNear(1000L..8000L)
        tap("Pause")
        waitFor("Play")
        val track = Rect().also { waitFor("Playback position").getBoundsInScreen(it) }
        ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(
            "input tap ${track.centerX()} ${track.centerY()}"
        )).use { it.read() }
        val state = app.capture.state
        val deadline = SystemClock.elapsedRealtime() + 3000
        while (state.value.positionMs !in 27_000L..32_000L && SystemClock.elapsedRealtime() < deadline)
            SystemClock.sleep(100)
        val selected = state.value.positionMs
        assertTrue("Expected a seek to the middle, got $selected ms", selected in 27_000L..32_000L)
        SystemClock.sleep(500)
        assertFalse(state.value.playing)
        assertEquals(selected, state.value.positionMs)
        tap("Play")
        verifyPlaybackNear(selected + 1000..selected + 5000)
        tap("Pause")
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
        checkReviewSeek()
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
        waitFor("Pending notes")
        tap("Delete")
        tap("Cancel")
        waitFor("Record")
        assertTrue(note.exists())
    }
}
