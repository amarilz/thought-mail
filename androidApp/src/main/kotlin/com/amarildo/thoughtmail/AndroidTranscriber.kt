package com.amarildo.thoughtmail

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import org.json.JSONArray
import java.io.File
import java.nio.ByteOrder

internal class AndroidTranscriber(private val context: Context) : Transcriber {
    private external fun recognize(model: String, vad: String, lid: String, samples: FloatArray): ByteArray?

    override fun transcribe(path: String): String {
        System.loadLibrary("thoughtasr")
        val samples = decode(path)
        val chunks = checkNotNull(recognize(asset("en-es-it-pt.tzf"), asset("silero_vad.onnx"), asset("tinylid.bin"), samples))
        return buildString {
            for (chunk in chunks.decodeToString().lineSequence().filter { it.isNotBlank() }) {
                val words = JSONArray(chunk)
                for (index in 0 until words.length()) {
                    val word = words.getJSONObject(index)
                    if (isNotEmpty() && !word.optBoolean("join")) append(' ')
                    append(word.getString("text"))
                }
            }
        }
    }

    private fun asset(name: String): String {
        val file = File(context.cacheDir, name)
        if (!file.exists()) {
            val temp = File(context.cacheDir, "$name.tmp")
            context.assets.open(name).use { input -> temp.outputStream().use { input.copyTo(it) } }
            check(temp.renameTo(file))
        }
        return file.absolutePath
    }

    private fun decode(path: String): FloatArray {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(path)
            val track = (0 until extractor.trackCount).first {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == "audio/mp4a-latm"
            }
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val decoder = MediaCodec.createDecoderByType("audio/mp4a-latm")
            try {
                decoder.configure(format, null, null, 0)
                decoder.start()
                return readSamples(extractor, decoder)
            } finally {
                decoder.release()
            }
        } finally {
            extractor.release()
        }
    }

    private fun readSamples(extractor: MediaExtractor, decoder: MediaCodec): FloatArray {
        val info = MediaCodec.BufferInfo()
        val samples = FloatArray(65 * 16000)
        var count = 0
        var finished = false
        var rate = 0
        var channels = 0
        var phase = 0
        var sum = 0f
        var frames = 0
        var idle = 0
        while (true) {
            if (!finished) {
                val index = decoder.dequeueInputBuffer(10000)
                if (index >= 0) {
                    val size = extractor.readSampleData(checkNotNull(decoder.getInputBuffer(index)), 0)
                    finished = size < 0
                    if (finished) decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    else {
                        decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val index = decoder.dequeueOutputBuffer(info, 10000)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val format = decoder.outputFormat
                rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                check(rate >= 16000 && channels > 0)
                check(format.getInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT) == AudioFormat.ENCODING_PCM_16BIT)
            }
            if (index < 0) {
                check(++idle < 500)
                continue
            }
            idle = 0
            if (info.size > 0) {
                val pcm = checkNotNull(decoder.getOutputBuffer(index)).order(ByteOrder.nativeOrder()).asShortBuffer()
                check(channels > 0 && pcm.remaining() % channels == 0)
                while (pcm.hasRemaining()) {
                    repeat(channels) { sum += pcm.get().toFloat() }
                    frames++
                    phase += 16000
                    if (phase >= rate) {
                        samples[count++] = sum / (frames * channels * 32768f)
                        phase -= rate
                        frames = 0
                        sum = 0f
                    }
                }
            }
            decoder.releaseOutputBuffer(index, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return samples.copyOf(count)
        }
    }
}
