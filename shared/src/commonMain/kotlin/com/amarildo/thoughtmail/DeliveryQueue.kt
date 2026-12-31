package com.amarildo.thoughtmail

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import kotlin.time.Instant

// A same-directory rename commits both the payload and its state in one operation.
// Unadorned .m4a files are also the format written by the original capture release.
internal enum class Stage(val problem: String = "") {
    PENDING, RETRY, SENDING, AWAITING, RESENDING, AWAITING_AGAIN, SENT,
    TRANSCRIPTION("Transcription failed"), INTERRUPTED("Send interrupted"), CONNECTION("Connection failed"),
    AUTH("Authentication failed"), REJECTED("Message rejected by server"),
    MISSING("Server confirmation missing"), TLS("Secure connection failed"),
    UNAVAILABLE("Mail server temporarily unavailable"), UNSUPPORTED("SMTP authentication method unavailable")
}

internal data class Entry(val name: String, val stage: Stage, val diagnostic: String = "", val size: Long? = null) {
    val created = name.substringBefore('-').toLong()
    val timestamp: String get() = Instant.fromEpochMilliseconds(created).toString().take(19).replace('T', ' ')
    val id get() = name.substringBeforeLast('-').substringAfter('-')
    val duration get() = name.removeSuffix(".m4a").substringAfterLast('-').toLong()
    val filename get() = if (stage == Stage.PENDING) name else "$name.${stage.name}" + if (diagnostic.isEmpty()) "" else "~$diagnostic"
}

private class QueuePersistenceFailure(cause: Exception) : Exception(cause)

fun interface Transcriber {
    @Throws(Exception::class)
    fun transcribe(path: String): String
}

internal class Outbox(directory: String) {
    private val dir = directory.toPath()
    private val fs = FileSystem.SYSTEM
    private fun path(entry: Entry): Path = dir / entry.filename
    fun entries(): List<Entry> {
        if (!fs.exists(dir)) return emptyList()
        return fs.list(dir).mapNotNull { file ->
            val name = file.name
            val end = name.indexOf(".m4a")
            if (end < 0) return@mapNotNull null
            val base = name.take(end + 4)
            val suffix = name.removePrefix(base).removePrefix(".")
            val stage = if (suffix.isEmpty()) Stage.PENDING else Stage.valueOf(suffix.substringBefore('~'))
            // The worker can rename the active file after it is listed, so its metadata may be missing.
            Entry(base, stage, suffix.substringAfter('~', ""), fs.metadataOrNull(file)?.size)
        }.sortedWith(compareBy({ it.stage == Stage.PENDING }, { it.created }, { it.name }))
    }
    fun move(entry: Entry, stage: Stage, diagnostic: String = ""): Entry {
        val next = entry.copy(stage = stage, diagnostic = diagnostic)
        try {
            fs.atomicMove(path(entry), path(next))
        } catch (e: Exception) {
            throw QueuePersistenceFailure(e)
        }
        return next
    }
    fun audio(entry: Entry) = fs.read(path(entry)) { readByteArray() }
    private fun transcript(entry: Entry) = dir / (entry.id + ".txt")

    fun transcription(entry: Entry, transcriber: Transcriber): String {
        val target = transcript(entry)
        if (fs.exists(target)) return fs.read(target) { readUtf8() }.also { require(it.isNotBlank()) }
        val text = transcriber.transcribe(path(entry).toString()).trim()
        require(text.isNotBlank())
        val temporary = dir / (entry.id + ".tmp")
        fs.write(temporary) { writeUtf8(text) }
        fs.atomicMove(temporary, target)
        return text
    }

    fun remove(entry: Entry) {
        fs.delete(dir / (entry.id + ".tmp"))
        fs.delete(transcript(entry))
        fs.delete(path(entry), mustExist = true)
    }
}

data class WaitingNote(val name: String, val created: Long, val duration: Long, val status: String,
                       val diagnostic: String = "", val size: Long? = null)
data class QueueState(val notes: List<WaitingNote> = emptyList(), val problem: String = "",
                      val configured: Boolean = false, val sending: String? = null, val sent: Boolean = false)

/** Public actions run on the main thread. The active file belongs exclusively to the sending worker. */
class DeliveryQueue internal constructor(directory: String, private val vault: SettingsVault,
    private val factory: SmtpConnectionFactory, private val transcriber: Transcriber, main: CoroutineDispatcher, private val worker: CoroutineDispatcher) {
    constructor(directory: String, vault: SettingsVault, factory: SmtpConnectionFactory, transcriber: Transcriber) :
        this(directory, vault, factory, transcriber, Dispatchers.Main.immediate, Dispatchers.IO)

    private val files = Outbox(directory)
    private val scope = CoroutineScope(SupervisorJob() + main)
    private val current = MutableStateFlow(QueueState())
    val state = current.asStateFlow()
    private var foreground = false
    private var active: String? = null
    private var storageError = false
    private var settingsRevision = 0

    fun setForeground(value: Boolean) {
        foreground = value
        if (value) refresh()
    }

    fun settingsSaved() {
        settingsRevision++
        update {
            val head = files.entries().firstOrNull { it.stage != Stage.SENT }
            if (head != null && head.name != active && head.stage == Stage.AUTH) files.move(head, Stage.RETRY)
        }
    }

    fun retry() {
        update {
            storageError = false
            val head = files.entries().firstOrNull { it.stage != Stage.SENT }
            if (head != null && head.name != active && head.stage.problem.isNotEmpty()) files.move(head, Stage.RETRY)
        }
    }

    fun delete(name: String) {
        if (name == active) return
        update { files.entries().firstOrNull { it.name == name }?.let(files::remove) }
    }

    private fun update(action: () -> Unit) {
        try { action(); refresh() } catch (_: Exception) { storageFailure() }
    }

    private fun storageFailure() {
        storageError = true
        current.value = current.value.copy(problem = "Couldn’t update queue", sending = active)
    }

    fun refresh() {
        try {
            val entries = files.entries().mapNotNull { entry ->
                if (entry.name == active) return@mapNotNull entry
                when (entry.stage) {
                    Stage.SENT -> { files.remove(entry); null }
                    Stage.SENDING, Stage.RESENDING -> files.move(entry, Stage.INTERRUPTED)
                    Stage.AWAITING_AGAIN -> files.move(entry, Stage.MISSING)
                    else -> entry
                }
            }
            // The iOS Keychain can be locked while an already-started delivery finishes.
            val settings = if (foreground) vault.read().takeIf(String::isNotEmpty)?.let(::unpack) else null
            val configured = if (foreground) settings != null else current.value.configured
            val head = entries.firstOrNull()
            val notes = entries.map {
                val status = when {
                    it.name == active -> "Sending"
                    it.stage.problem.isNotEmpty() -> "Failed"
                    else -> "Pending"
                }
                WaitingNote(it.name, it.created, it.duration, status, it.diagnostic, it.size)
            }
            current.value = QueueState(notes, if (storageError) "Couldn’t update queue" else head?.stage?.problem.orEmpty(),
                configured, active, current.value.sent && notes.isEmpty())
            if (!foreground || active != null || settings == null || head == null || storageError) return
            if (head.stage !in setOf(Stage.PENDING, Stage.RETRY, Stage.AWAITING)) return
            val second = head.stage == Stage.AWAITING
            val attempt = files.move(head, if (second) Stage.RESENDING else Stage.SENDING)
            active = attempt.name
            current.value = current.value.copy(sending = active, sent = false,
                notes = notes.map { if (it.name == active) it.copy(status = "Sending") else it })
            val revision = settingsRevision
            scope.launch {
                try {
                    val result = withContext(worker) { transmit(attempt, settings, second) }
                    if (result.stage == Stage.AUTH && revision != settingsRevision) files.move(result, Stage.RETRY)
                    current.value = current.value.copy(sent = result.stage == Stage.SENT)
                } catch (_: Exception) { storageFailure() }
                active = null
                refresh()
            }
        } catch (_: Exception) { storageFailure() }
    }

    private fun transmit(attempt: Entry, settings: MailSettings, second: Boolean): Entry {
        var entry = attempt
        val audio = files.audio(entry)
        val text = try {
            files.transcription(entry, transcriber)
        } catch (_: Exception) {
            return files.move(entry, Stage.TRANSCRIPTION)
        }
        var diagnostic = ""
        val outcome = try {
            val channel = factory.connect(settings)
            SmtpSender().deliver(channel, settings, audio, entry.id, entry.timestamp, text,
                transmitted = { entry = files.move(entry, if (second) Stage.AWAITING_AGAIN else Stage.AWAITING) },
                accepted = { entry = files.move(entry, Stage.SENT) })
            return entry
        } catch (e: QueuePersistenceFailure) {
            throw e
        } catch (e: SmtpRejection) {
            // Persist only protocol codes. A provider may echo sensitive data in free-form text.
            diagnostic = listOfNotNull(e.code.toString(), e.status).joinToString(" ")
            when {
                e.authenticating && e.code in 500..599 || e.code == 530 -> Stage.AUTH
                e.code in 400..499 -> Stage.UNAVAILABLE
                else -> Stage.REJECTED
            }
        } catch (_: SmtpUploadInterrupted) {
            Stage.INTERRUPTED
        } catch (_: SmtpTlsFailure) {
            Stage.TLS
        } catch (_: SmtpAuthUnavailable) {
            Stage.UNSUPPORTED
        } catch (_: Exception) {
            when (entry.stage) {
                Stage.AWAITING -> return entry
                Stage.AWAITING_AGAIN -> Stage.MISSING
                else -> Stage.CONNECTION
            }
        }
        return files.move(entry, outcome, diagnostic)
    }
}
