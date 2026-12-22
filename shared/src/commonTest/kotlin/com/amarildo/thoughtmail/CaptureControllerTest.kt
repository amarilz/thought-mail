package com.amarildo.thoughtmail

import kotlin.test.*

class CaptureControllerTest {
    private class FakeAudio : CaptureAudio {
        lateinit var events: AudioEvents
        var waiting = 0
        var saveFails = false
        var playing = false
        override fun start(events: AudioEvents) { this.events = events }
        override fun stop() = events.finished(1500)
        override fun play() { playing = true }
        override fun pause() { playing = false }
        override fun confirm() {
            check(!playing)
            check(!saveFails)
            waiting++
        }
        override fun discard() { check(!playing) }
        override fun pendingCount() = waiting
    }

    private val audio = FakeAudio()
    private val capture = CaptureController(audio)
    private val state get() = capture.state.value

    private fun record() {
        capture.record()
        audio.events.started()
    }

    @Test fun denialReturnsToRecord() {
        capture.record()
        audio.events.denied()
        assertEquals(CapturePhase.READY, state.phase)
        assertEquals(0, state.pending)
    }

    @Test fun autoStopCreatesOneUnconfirmedDraft() {
        record()
        audio.events.finished(60_000)
        assertEquals(CapturePhase.REVIEW, state.phase)
        assertEquals(60_000L, state.durationMs)
        assertFalse(state.playing)
        capture.record()
        assertEquals(CapturePhase.REVIEW, state.phase)
        capture.togglePlayback()
        capture.discard()
        assertEquals(CapturePhase.READY, state.phase)
        assertEquals(0, state.pending)
    }

    @Test fun failedConfirmationPreservesDraftAndAllowsRetry() {
        record()
        capture.stop()
        capture.togglePlayback()
        audio.saveFails = true
        capture.confirm()
        assertFalse(state.playing)
        assertEquals(CapturePhase.REVIEW, state.phase)
        assertEquals("Couldn’t save note", state.message)
        audio.saveFails = false
        capture.confirm()
        capture.confirm()
        assertEquals(1, state.pending)
        record()
        assertEquals(CapturePhase.RECORDING, state.phase)
    }
}
