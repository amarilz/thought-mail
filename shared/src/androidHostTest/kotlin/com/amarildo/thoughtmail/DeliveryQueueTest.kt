package com.amarildo.thoughtmail

import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.EOFException
import java.io.File
import kotlin.test.*

class DeliveryQueueTest {
    @get:Rule val folder = TemporaryFolder()
    private val first = "1767262272000-first-5000.m4a"
    private val next = "1767262273000-next-3000.m4a"
    private val attempts = mutableListOf<String>()
    private val messages = mutableListOf<String>()
    private var reply = "250 Accepted"
    private var offline = false
    private var rejectAuth = false
    private var partial = false
    private var duringData: (() -> Unit)? = null
    private fun settings(address: String) = MailSettings(false, address, "localhost", 465, false, address, "fixture")
    private val vault = object : SettingsVault {
        var locked = false
        var value = settings("a@example.test").pack()
        override fun read(): String { check(!locked); return value }
        override fun save(value: String) { this.value = value }
    }

    private fun queue(text: String = "Città") = DeliveryQueue(folder.root.path, vault, object : SmtpConnectionFactory {
        override fun connect(settings: MailSettings): SmtpChannel {
            attempts += settings.address
            if (offline) throw EOFException()
            return object : SmtpChannel {
                val replies = ArrayDeque(listOf("220 Hello", "250 AUTH PLAIN",
                    if (rejectAuth) "535-5.7.8 Username and Password not accepted: fixture" else "235 OK", "250 OK", "250 OK", "354 DATA", reply))
                override fun secure() {}
                override fun close() {}
                override fun line(): String = replies.removeFirst().also { if (it == "EOF") throw EOFException() }
                override fun write(text: String) {
                    if (text.startsWith("Date:")) {
                        messages += text
                        duringData?.invoke()
                        if (partial) throw EOFException()
                    }
                }
            }
        }
    }, Transcriber { text }, Dispatchers.Unconfined, Dispatchers.Unconfined)

    private fun seed(name: String) = File(folder.root, name).apply { writeText("test audio") }

    @Test fun messageBodyShowsRoundedAudioSize() {
        seed(first).writeBytes(ByteArray(482_350))
        seed(next).writeBytes(ByteArray(49))
        queue().setForeground(true)
        val bodies = messages.map {
            val encoded = it.substringAfter("base64\r\n\r\n").substringBefore("--thoughtmail")
            java.util.Base64.getMimeDecoder().decode(encoded).decodeToString()
        }
        assertEquals(listOf("Audio size: 482.4 KB\r\n\r\nCittà", "Audio size: 0.0 KB\r\n\r\nCittà"), bodies)
    }

    @Test fun blankTranscriptStopsBeforeConnecting() {
        seed(first)
        val queue = queue(" ")
        queue.setForeground(true)
        assertEquals("Transcription failed", queue.state.value.problem)
        assertTrue(attempts.isEmpty())
        assertTrue(File(folder.root, "$first.TRANSCRIPTION").exists())
    }

    @Test fun retriesReuseSavedTranscriptAfterRelaunch() {
        seed(first)
        offline = true
        queue().setForeground(true)
        offline = false
        val restored = queue("")
        restored.setForeground(true)
        restored.retry()
        assertEquals(1, messages.size)
        assertTrue(folder.root.list()!!.isEmpty())
    }

    @Test fun waitingNotesExposeAudioSizeAcrossStages() {
        seed("$first.CONNECTION").writeBytes(ByteArray(482_350))
        seed(next).writeBytes(ByteArray(1_200))
        val queue = queue()
        queue.setForeground(true)
        assertEquals(listOf<Long?>(482_350, 1_200), queue.state.value.notes.map { it.size })
    }

    @Test fun connectionFailureAndPartialUploadWaitForManualRetryAcrossLaunches() {
        seed(next); seed(first)
        offline = true
        val initial = queue()
        initial.setForeground(true)
        assertEquals("Connection failed", initial.state.value.problem)
        val restored = queue()
        offline = false
        restored.setForeground(true)
        assertEquals(1, attempts.size)
        partial = true
        restored.retry()
        assertEquals(2, attempts.size)
        assertEquals("Send interrupted", restored.state.value.problem)
        assertEquals(first, restored.state.value.notes.first().name)
        partial = false
        restored.retry()
        assertEquals(4, attempts.size)
        assertTrue(folder.root.list()!!.isEmpty())
    }

    @Test fun authFailureWaitsForSettingsSaveOrRetry() {
        seed(first); seed(next)
        rejectAuth = true
        val queue = queue()
        queue.setForeground(true)
        assertEquals("Authentication failed", queue.state.value.problem)
        assertEquals("535 5.7.8", queue.state.value.notes.first().diagnostic)
        assertEquals("535 5.7.8", queue().also { it.setForeground(true) }.state.value.notes.first().diagnostic)
        assertTrue(folder.root.list()!!.none { it.contains("fixture") })
        queue.setForeground(false)
        queue.setForeground(true)
        assertEquals(1, attempts.size)
        rejectAuth = false
        vault.save(settings("b@example.test").pack())
        queue.settingsSaved()
        assertEquals(listOf("a@example.test", "b@example.test", "b@example.test"), attempts)
    }

    @Test fun inFlightAttemptFinishesInBackgroundAndNextUsesUpdatedSettings() {
        seed(next); seed(first)
        val queue = queue()
        duringData = {
            duringData = null
            queue.delete(first)
            queue.setForeground(false)
            vault.locked = true
            vault.save(settings("b@example.test").pack())
            queue.settingsSaved()
        }
        queue.setForeground(true)
        assertEquals(listOf("a@example.test"), attempts)
        assertEquals(listOf(next), folder.root.list()!!.toList())
        vault.locked = false
        queue.setForeground(true)
        assertEquals(listOf("a@example.test", "b@example.test"), attempts)
    }

    @Test fun uncertainFirstAttemptGetsOnlyOneAutomaticRetryAfterRelaunch() {
        seed("$first.AWAITING"); seed(next)
        reply = "EOF"
        val queue = queue()
        queue.setForeground(true)
        assertEquals(1, attempts.size)
        assertEquals("Server confirmation missing", queue.state.value.problem)
        val restored = queue()
        restored.setForeground(true)
        assertEquals(1, attempts.size)
        reply = "250 OK"
        restored.retry()
        assertTrue(folder.root.list()!!.isEmpty())
    }

    @Test fun interruptedAndAcceptedRecordsRecoverWithoutSending() {
        seed("$next.SENT")
        for (stage in listOf("SENDING", "RESENDING", "AWAITING_AGAIN")) {
            seed("$first.$stage")
            val queue = queue()
            queue.setForeground(true)
            assertEquals(if (stage == "AWAITING_AGAIN") "Server confirmation missing" else "Send interrupted",
                queue.state.value.problem)
            assertEquals(1, queue.state.value.notes.size)
            queue.delete(first)
        }
        assertTrue(attempts.isEmpty())
        assertTrue(folder.root.list()!!.isEmpty())
    }

    @Test fun acceptedFileCleanupFailureNeverResendsAudio() {
        val accepted = File(folder.root, "$first.SENT")
        assertTrue(accepted.mkdir())
        val obstacle = File(accepted, "child").apply { writeText("fixture") }
        seed(next)
        val queue = queue()
        queue.setForeground(true)
        assertEquals("Couldn’t update queue", queue.state.value.problem)
        assertTrue(attempts.isEmpty())
        assertTrue(obstacle.delete())
        queue.retry()
        assertEquals(1, attempts.size)
        assertTrue(folder.root.list()!!.isEmpty())
    }

    @Test fun unexpectedFinalReplyUsesTheBoundedConfirmationRetry() {
        seed(first); seed(next)
        reply = "354 Unexpected reply to end of data"
        val queue = queue()
        queue.setForeground(true)
        assertEquals(2, attempts.size)
        assertEquals("Server confirmation missing", queue.state.value.problem)
        assertEquals(2, queue.state.value.notes.size)
    }

    @Test fun explicitTransientReplyRequiresManualRetryEvenAfterFullUpload() {
        seed(first); seed(next)
        reply = "451 Temporarily refused"
        val queue = queue()
        queue.setForeground(true)
        assertEquals("Mail server temporarily unavailable", queue.state.value.problem)
        assertEquals(1, attempts.size)
        reply = "250 OK"
        queue.retry()
        assertEquals(3, attempts.size)
    }

    @Test fun noteConfirmedBeforeSetupWaitsUntilSettingsSaved() {
        vault.value = ""
        val queue = queue()
        queue.setForeground(true)
        seed(first)
        queue.refresh()
        assertEquals(1, queue.state.value.notes.size)
        assertTrue(attempts.isEmpty())
        vault.save(settings("a@example.test").pack())
        queue.settingsSaved()
        assertTrue(queue.state.value.sent)
        assertTrue(folder.root.list()!!.isEmpty())
    }
}
