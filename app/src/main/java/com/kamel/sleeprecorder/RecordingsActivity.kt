package com.kamel.sleeprecorder

import android.content.Intent
import android.media.MediaPlayer
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.LinearLayoutManager
import com.kamel.sleeprecorder.databinding.ActivityRecordingsBinding
import java.io.File

class RecordingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRecordingsBinding
    private lateinit var store: RecordingStore
    private lateinit var adapter: RecordingsAdapter
    private var player: MediaPlayer? = null
    private var playingFile: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRecordingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        store = RecordingStore(this)
        adapter = RecordingsAdapter(
            store.load(),
            onPlay = ::onPlay,
            onShare = ::onShare,
            onEdit = ::onEdit,
            onDelete = ::onDelete
        )
        binding.recycler.layoutManager = LinearLayoutManager(this)
        binding.recycler.adapter = adapter

        refresh()
    }

    private fun refresh() {
        val list = store.load()
        adapter.submit(list)
        binding.emptyText.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun onPlay(r: Recording) {
        if (playingFile == r.file) {
            stopPlayback()
            return
        }
        stopPlayback()
        runCatching {
            player = MediaPlayer().apply {
                setDataSource(File(store.recordingsDir(), r.file).absolutePath)
                setOnCompletionListener { stopPlayback() }
                prepare()
                start()
            }
            playingFile = r.file
            adapter.playingFile = r.file
        }
    }

    private fun stopPlayback() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        playingFile = null
        if (::adapter.isInitialized) {
            adapter.playingFile = null
        }
    }

    private fun onShare(r: Recording) {
        runCatching {
            val uri = FileProvider.getUriForFile(
                this,
                "$packageName.fileprovider",
                File(store.recordingsDir(), r.file)
            )
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "audio/wav"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, getString(R.string.share_via)))
        }
    }

    private fun onEdit(r: Recording) {
        val input = EditText(this)
        input.setText(r.title)
        AlertDialog.Builder(this)
            .setTitle(R.string.rename)
            .setView(input)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                store.rename(r.file, input.text.toString())
                refresh()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun onDelete(r: Recording) {
        AlertDialog.Builder(this)
            .setTitle(R.string.delete)
            .setMessage(R.string.delete_confirm)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                if (playingFile == r.file) stopPlayback()
                store.remove(r.file)
                refresh()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_recordings, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            android.R.id.home -> {
                finish()
                true
            }
            R.id.action_delete_all -> {
                AlertDialog.Builder(this)
                    .setTitle(R.string.delete_all)
                    .setMessage(R.string.delete_all_confirm)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        stopPlayback()
                        store.clearAll()
                        refresh()
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    override fun onDestroy() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        super.onDestroy()
    }
}
