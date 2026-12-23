package com.amarildo.thoughtmail

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.time.TimeSource

interface AudioEvents {
    fun started()
    fun denied()
    fun finished(durationMs: Long)
    fun failed()
    fun playbackFinished()
    fun playbackStopped()
}

interface CaptureAudio {
    fun start(events: AudioEvents)
    fun stop()
    @Throws(Exception::class)
    fun play(fromMs: Long)
    fun playbackPositionMs(): Long
    fun seek(positionMs: Long)
    fun pause()
    @Throws(Exception::class)
    fun confirm()
    fun discard()
    fun pendingCount(): Int
}

enum class CapturePhase { READY, STARTING, RECORDING, REVIEW }

data class CaptureState(
    val phase: CapturePhase = CapturePhase.READY,
    val durationMs: Long = 0,
    val positionMs: Long = 0,
    val playing: Boolean = false,
    val pending: Int = 0,
    val message: String = ""
)

/** Events and UI actions are serialized on the platform main thread. */
class CaptureController(private val audio: CaptureAudio) : AudioEvents {
    private val current = MutableStateFlow(CaptureState(pending = audio.pendingCount()))
    val state = current.asStateFlow()
    private var startTime = TimeSource.Monotonic.markNow()

    fun record() {
        if (current.value.phase != CapturePhase.READY) return
        current.value = current.value.copy(phase = CapturePhase.STARTING, message = "")
        audio.start(this)
    }

    override fun started() {
        if (current.value.phase != CapturePhase.STARTING) return
        startTime = TimeSource.Monotonic.markNow()
        current.value = current.value.copy(phase = CapturePhase.RECORDING)
    }

    fun elapsedMs() = startTime.elapsedNow().inWholeMilliseconds.coerceIn(0, 60_000)
    fun stop() {
        if (current.value.phase == CapturePhase.RECORDING) audio.stop()
    }

    override fun finished(durationMs: Long) {
        if (current.value.phase != CapturePhase.RECORDING) return
        current.value = current.value.copy(phase = CapturePhase.REVIEW, durationMs = durationMs.coerceIn(0, 60_000))
    }

    override fun denied() = ready("Microphone permission required")
    override fun failed() = ready("Recording failed")
    fun refreshPosition() {
        val state = current.value
        if (state.playing) current.value = state.copy(positionMs = audio.playbackPositionMs().coerceIn(0, state.durationMs))
    }

    fun seek(positionMs: Long) {
        val state = current.value
        if (state.phase != CapturePhase.REVIEW) return
        val target = positionMs.coerceIn(0, state.durationMs)
        if (state.playing) audio.seek(target)
        current.value = state.copy(positionMs = target)
    }

    override fun playbackFinished() {
        val state = current.value
        if (state.phase == CapturePhase.REVIEW) current.value = state.copy(playing = false, positionMs = state.durationMs)
    }

    override fun playbackStopped() {
        refreshPosition()
        current.value = current.value.copy(playing = false)
    }

    fun togglePlayback() {
        if (current.value.phase != CapturePhase.REVIEW) return
        if (current.value.playing) {
            pause()
            return
        }
        try {
            val state = current.value
            val start = if (state.positionMs >= state.durationMs) 0L else state.positionMs
            audio.play(start)
            current.value = state.copy(playing = true, positionMs = start, message = "")
        } catch (_: Exception) {
            current.value = current.value.copy(message = "Couldn’t play recording")
        }
    }

    fun pause() {
        audio.pause()
        playbackStopped()
    }

    fun confirm() {
        if (current.value.phase != CapturePhase.REVIEW) return
        pause()
        try {
            audio.confirm()
            ready("")
        } catch (_: Exception) {
            current.value = current.value.copy(message = "Couldn’t save note")
        }
    }

    fun discard() {
        if (current.value.phase != CapturePhase.REVIEW) return
        pause()
        audio.discard()
        ready("")
    }

    private fun ready(message: String) {
        current.value = CaptureState(pending = audio.pendingCount(), message = message)
    }
}
