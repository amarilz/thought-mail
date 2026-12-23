package com.amarildo.thoughtmail

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.*
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

class ThoughtMailApplication : Application() {
    val vault by lazy { AndroidSettingsVault(this) }
    val queue by lazy {
        DeliveryQueue(File(noBackupFilesDir, "pending").absolutePath, vault, object : SmtpConnectionFactory {
            override fun connect(settings: MailSettings) = AndroidSmtpChannel(settings.host, settings.port)
        })
    }
    val audio by lazy { AndroidCapture(this) }
    val capture by lazy { CaptureController(audio) }
}

class AndroidCapture(private val context: Context) : CaptureAudio {
    private val drafts = File(context.noBackupFilesDir, "drafts")
    private val pending = File(context.noBackupFilesDir, "pending")
    private var events: AudioEvents? = null
    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var file: File? = null
    private var duration = 0L
    private val main = Handler(Looper.getMainLooper())
    private val deadline = Runnable { stop() }
    var requestPermission: (() -> Unit)? = null

    init { drafts.listFiles()?.forEach { it.delete() } }

    override fun start(events: AudioEvents) {
        this.events = events
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
            permissionResult(true)
        else requestPermission?.invoke() ?: events.denied()
    }

    fun permissionResult(granted: Boolean) {
        if (!granted) { events?.denied(); return }
        try {
            context.startForegroundService(Intent(context, RecordingService::class.java))
        } catch (_: Exception) { events?.failed() }
    }

    fun begin() {
        try {
            check(drafts.isDirectory || drafts.mkdirs())
            val draft = File(drafts, "${System.currentTimeMillis()}-${UUID.randomUUID()}.m4a")
            file = draft
            @Suppress("DEPRECATION")
            val native = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
            recorder = native
            native.setOnInfoListener { source, info, _ ->
                if (source === recorder && info == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) stop()
            }
            native.setOnErrorListener { source, _, _ -> if (source === recorder) abort() }
            native.registerAudioRecordingCallback(context.mainExecutor, object : AudioManager.AudioRecordingCallback() {
                override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) {
                    if (native === recorder && native.activeRecordingConfiguration?.isClientSilenced == true) stop()
                }
            })
            native.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioChannels(1)
                setAudioSamplingRate(44100)
                setAudioEncodingBitRate(64000)
                setMaxDuration(60_000)
                setOutputFile(draft.absolutePath)
                prepare()
                start()
            }
            // The encoder can finalize the file before delivering its duration callback.
            main.postDelayed(deadline, 60_000)
            events?.started()
        } catch (_: Exception) { abort() }
    }

    override fun stop() {
        main.removeCallbacks(deadline)
        val native = recorder ?: return
        recorder = null
        // At the native duration limit MediaRecorder can already have finalized the container.
        runCatching { native.stop() }
        native.release()
        context.stopService(Intent(context, RecordingService::class.java))
        try {
            duration = MediaMetadataRetriever().use {
                it.setDataSource(requireNotNull(file).absolutePath)
                check(it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes")
                requireNotNull(it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)).toLong()
            }
            check(duration > 0)
            events?.finished(duration)
        } catch (_: Exception) { abort() }
    }

    fun abort() {
        main.removeCallbacks(deadline)
        recorder?.release()
        recorder = null
        discard()
        context.stopService(Intent(context, RecordingService::class.java))
        events?.failed()
    }

    private var seekTarget: Long? = null
    override fun playbackPositionMs() = seekTarget ?: player?.currentPosition?.toLong() ?: 0L
    override fun seek(positionMs: Long) {
        player?.let {
            seekTarget = positionMs
            it.seekTo(positionMs, MediaPlayer.SEEK_CLOSEST)
        }
    }

    override fun play(fromMs: Long) {
        val audio = player ?: MediaPlayer().also { media ->
            player = media
            try {
                media.setDataSource(requireNotNull(file).absolutePath)
                media.prepare()
                media.setOnSeekCompleteListener { if (it === player) seekTarget = null }
                media.setOnCompletionListener { if (it === player) { releasePlayer(); events?.playbackFinished() } }
                media.setOnErrorListener { _, _, _ -> releasePlayer(); events?.playbackStopped(); true }
            } catch (e: Exception) {
                releasePlayer()
                throw e
            }
        }
        if (audio.currentPosition.toLong() != fromMs || seekTarget != null) seek(fromMs)
        audio.start()
    }
    override fun pause() { player?.let { if (it.isPlaying) it.pause() } }
    private fun releasePlayer() { player?.release(); player = null; seekTarget = null }
    override fun confirm() {
        releasePlayer()
        val draft = requireNotNull(file)
        check(pending.isDirectory || pending.mkdirs())
        Files.move(draft.toPath(), File(pending, "${draft.nameWithoutExtension}-$duration.m4a").toPath(),
            StandardCopyOption.ATOMIC_MOVE)
        file = null
    }
    override fun discard() {
        releasePlayer()
        file?.delete()
        file = null
    }
    override fun pendingCount() = pending.listFiles()?.count { it.extension == "m4a" } ?: 0
}

class RecordingService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val audio = (application as ThoughtMailApplication).audio
        try {
            val channel = NotificationChannel("microphone", "Recording", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
            val open = PendingIntent.getActivity(this, 0,
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            startForeground(1, Notification.Builder(this, channel.id)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("Recording")
                .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).build())
            audio.begin()
        } catch (_: Exception) { audio.abort() }
        return START_NOT_STICKY
    }
}
