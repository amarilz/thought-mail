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
        var position = 0L
        override fun play(fromMs: Long) { position = fromMs; playing = true }
        override fun playbackPositionMs() = position
        override fun seek(positionMs: Long) { position = positionMs }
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

    @Test fun reviewTracksNativePositionAndSupportsSeekingPausedOrPlaying() {
        record()
        capture.stop()
        capture.seek(500)
        assertFalse(state.playing)
        capture.togglePlayback()
        assertEquals(500L, audio.position)
        audio.position = 750
        capture.refreshPosition()
        assertEquals(750L, state.positionMs)
        capture.seek(1200)
        assertEquals(1200L, audio.position)
        capture.pause()
        assertEquals(1200L, state.positionMs)
        capture.togglePlayback()
        audio.events.playbackFinished()
        assertEquals(state.durationMs, state.positionMs)
        capture.togglePlayback()
        assertEquals(0L, audio.position)
        capture.discard()
        assertEquals(0L, state.positionMs)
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
