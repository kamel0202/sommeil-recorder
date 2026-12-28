package com.kamel.sleeprecorder

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.kamel.sleeprecorder.databinding.ActivityMainBinding
import java.util.Calendar

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var store: RecordingStore
    private val handler = Handler(Looper.getMainLooper())
    private var hasMicPermission = false

    private val micPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            hasMicPermission = granted
            if (granted) startRecordingService() else refreshUi()
        }

    private val ticker = object : Runnable {
        override fun run() {
            refreshUi()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        store = RecordingStore(this)
        hasMicPermission = ContextCompat.checkSelfPermission(
            this, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        binding.btnStartStop.setOnClickListener {
            when {
                RecordingService.isRunning -> {
                    val i = Intent(this, RecordingService::class.java)
                        .setAction(RecordingService.ACTION_STOP)
                    startService(i)
                    handler.postDelayed({ refreshUi() }, 300)
                }
                hasMicPermission -> startRecordingService()
                else -> micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
        binding.btnRecordings.setOnClickListener {
            startActivity(Intent(this, RecordingsActivity::class.java))
        }
        binding.btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
    }

    private fun startRecordingService() {
        val i = Intent(this, RecordingService::class.java)
            .setAction(RecordingService.ACTION_START)
        startForegroundService(i)
        handler.postDelayed({ refreshUi() }, 500)
    }

    override fun onResume() {
        super.onResume()
        hasMicPermission = ContextCompat.checkSelfPermission(
            this, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    private fun refreshUi() {
        if (RecordingService.isRunning) {
            binding.serviceStatus.text = getString(R.string.service_running)
            binding.btnStartStop.setText(R.string.stop)
        } else {
            binding.serviceStatus.text = getString(R.string.service_stopped)
            binding.btnStartStop.setText(R.string.start)
        }
        val recs = store.load().filter { it.timestamp >= tonightStart() }
        val minutes = recs.sumOf { it.durationMs } / 60000
        binding.statsText.text = getString(R.string.stats_tonight, recs.size, minutes)
    }

    /** Début de « la nuit » : 18 h hier si nous sommes avant midi, sinon 18 h aujourd'hui. */
    private fun tonightStart(): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 18)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        if (cal.timeInMillis > System.currentTimeMillis()) {
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        return cal.timeInMillis
    }
}
