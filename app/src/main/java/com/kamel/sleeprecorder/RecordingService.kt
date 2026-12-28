package com.kamel.sleeprecorder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.preference.PreferenceManager
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.sqrt

/**
 * Service de premier plan qui écoute le micro en continu et enregistre
 * automatiquement des extraits WAV lorsque des sons sont détectés
 * (paroles, ronflements…) ou en mode continu.
 */
class RecordingService : Service() {

    companion object {
        const val ACTION_START = "com.kamel.sleeprecorder.action.START"
        const val ACTION_STOP = "com.kamel.sleeprecorder.action.STOP"
        private const val CHANNEL_ID = "sleep_recorder"
        private const val NOTIF_ID = 42
        private const val SAMPLE_RATE = 16000

        /** True tant que le service d'enregistrement tourne. */
        @Volatile
        var isRunning = false
            private set
    }

    private lateinit var store: RecordingStore
    private val prefs by lazy { PreferenceManager.getDefaultSharedPreferences(this) }
    private val handler = Handler(Looper.getMainLooper())

    private var worker: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var stopRunnable: Runnable? = null
    private var eventCount = 0
    private var totalMs = 0L

    // ------------------------------------------------------------------ cycle de vie

    override fun onCreate() {
        super.onCreate()
        store = RecordingStore(this)
        createChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopEverything()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> startEverything()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopEverything()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ démarrage / arrêt

    private fun startEverything() {
        if (isRunning) return
        isRunning = true
        eventCount = 0
        totalMs = 0L

        startForegroundCompat(buildNotification(getString(R.string.notif_listening)))

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SleepRecorder:record")
        wakeLock?.acquire(12 * 60 * 60 * 1000L)

        // Arrêt automatique optionnel
        val autoHours = (prefs.getString("autoStopHours", "0") ?: "0").toIntOrNull() ?: 0
        if (autoHours > 0) {
            stopRunnable = Runnable {
                stopEverything()
                stopSelf()
            }
            handler.postDelayed(stopRunnable!!, autoHours * 3600_000L)
        }

        worker = Thread({ recordLoop() }, "sleep-recorder").apply { start() }
    }

    private fun stopEverything() {
        if (!isRunning && worker == null) return
        isRunning = false
        stopRunnable?.let { handler.removeCallbacks(it) }
        stopRunnable = null
        val t = worker
        worker = null
        try {
            t?.join(4000) // laisse le fil terminar et clôturer l'extrait en cours
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        @Suppress("DEPRECATION")
        stopForeground(true)
    }

    // ------------------------------------------------------------------ boucle d'enregistrement

    private fun recordLoop() {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            failAndStop()
            return
        }
        val samplesCount = SAMPLE_RATE // ~1 seconde par lecture
        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf, samplesCount * 2) * 2
            )
        } catch (t: Throwable) {
            null
        }
        if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) {
            rec?.release()
            failAndStop()
            return
        }
        try {
            rec.startRecording()
        } catch (t: Throwable) {
            rec.release()
            failAndStop()
            return
        }

        val continuous = prefs.getString("mode", "voice") == "continuous"
        val sensitivity = prefs.getInt("sensitivity", 60)
        val threshold = (3200 - sensitivity * 30).coerceIn(120, 3200).toDouble()
        val triggerMs = ((prefs.getString("triggerDelay", "2") ?: "2").toIntOrNull() ?: 2) * 1000L
        val silenceMs = ((prefs.getString("silenceDelay", "6") ?: "6").toIntOrNull() ?: 6) * 1000L
        val maxClipMs = ((prefs.getString("maxClip", "10") ?: "10").toIntOrNull() ?: 10) * 60_000L

        val samples = ShortArray(samplesCount)
        var out: RandomAccessFile? = null
        var clipName = ""
        var clipStart = 0L
        var clipDataBytes = 0L
        var loudMs = 0L
        var quietMs = 0L

        try {
            while (isRunning) {
                val n = rec.read(samples, 0, samples.size)
                if (n <= 0) continue

                var sum = 0.0
                for (i in 0 until n) {
                    val v = samples[i].toInt()
                    sum += v.toDouble() * v
                }
                val rms = sqrt(sum / n)
                val ms = n * 1000L / SAMPLE_RATE

                if (rms >= threshold) {
                    loudMs += ms
                    quietMs = 0
                } else {
                    quietMs += ms
                    loudMs = 0
                }

                if (out == null) {
                    // Pas d'extract en cours : déclenche sur son loud (ou toujours en mode continu)
                    if (continuous || loudMs >= triggerMs) {
                        val clipF = newClipFile()
                        clipName = clipF.name
                        val raf = RandomAccessFile(clipF, "rw")
                        raf.setLength(44) // réserve l'emplacement de l'en-tête WAV
                        out = raf
                        clipStart = System.currentTimeMillis()
                        clipDataBytes = 0
                        loudMs = 0
                        quietMs = 0
                        writeSamples(out, samples, n)
                        clipDataBytes += n * 2L
                    }
                } else {
                    writeSamples(out, samples, n)
                    clipDataBytes += n * 2L
                    val elapsed = System.currentTimeMillis() - clipStart
                    val shouldClose =
                        (!continuous && quietMs >= silenceMs) || elapsed >= maxClipMs
                    if (shouldClose) {
                        closeClip(out, clipName, clipStart, clipDataBytes)
                        out = null
                    }
                }
            }
        } catch (t: Throwable) {
            // Erreur inattendue : on tente de clôturer proprement dans le finally
        } finally {
            runCatching {
                if (out != null && clipDataBytes >= 64_000) {
                    closeClip(out, clipName, clipStart, clipDataBytes)
                } else {
                    out?.close()
                }
            }
            runCatching { rec.stop() }
            runCatching { rec.release() }
        }
    }

    // ------------------------------------------------------------------ fichiers WAV

    private fun newClipFile(): File {
        val sdf = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        var f = File(store.recordingsDir(), "REC_${sdf.format(Date())}.wav")
        var i = 1
        while (f.exists()) {
            f = File(store.recordingsDir(), "REC_${sdf.format(Date())}_$i.wav")
            i++
        }
        return f
    }

    private fun writeSamples(out: RandomAccessFile, samples: ShortArray, n: Int) {
        val bb = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until n) bb.putShort(samples[i])
        out.write(bb.array())
    }

    private fun writeWavHeader(out: RandomAccessFile, dataSize: Long) {
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray())
        h.putInt((36 + dataSize).toInt())
        h.put("WAVE".toByteArray())
        h.put("fmt ".toByteArray())
        h.putInt(16)
        h.putShort(1) // PCM
        h.putShort(1) // mono
        h.putInt(SAMPLE_RATE)
        h.putInt(SAMPLE_RATE * 2) // débit d'octets
        h.putShort(2) // alignement par bloc
        h.putShort(16) // bits par échantillon
        h.put("data".toByteArray())
        h.putInt(dataSize.toInt())
        out.seek(0)
        out.write(h.array())
    }

    private fun closeClip(out: RandomAccessFile, name: String, start: Long, dataBytes: Long) {
        runCatching {
            writeWavHeader(out, dataBytes)
            out.close()
            if (dataBytes >= 64_000) { // au moins ~2 secondes
                val durationMs = dataBytes * 1000 / 32
                store.add(Recording(name, start, durationMs, "", 44 + dataBytes))
                eventCount++
                totalMs += durationMs
                updateNotification()
            }
        }
    }

    private fun failAndStop() {
        isRunning = false
        @Suppress("DEPRECATION")
        stopForeground(true)
        stopSelf()
    }

    // ------------------------------------------------------------------ notification

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel),
            NotificationManager.IMPORTANCE_LOW
        )
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, RecordingService::class.java).setAction(ACTION_STOP)
        val stopPi = PendingIntent.getService(this, 1, stopIntent, PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openApp)
            .addAction(0, getString(R.string.stop), stopPi)
            .build()
    }

    private fun updateNotification() {
        val text = if (eventCount == 0) {
            getString(R.string.notif_listening)
        } else {
            getString(R.string.notif_events, eventCount)
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ID, buildNotification(text))
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }
}
