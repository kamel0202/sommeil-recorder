package com.kamel.sleeprecorder

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.kamel.sleeprecorder.databinding.ItemRecordingBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RecordingsAdapter(
    private var items: List<Recording>,
    private val onPlay: (Recording) -> Unit,
    private val onShare: (Recording) -> Unit,
    private val onEdit: (Recording) -> Unit,
    private val onDelete: (Recording) -> Unit
) : RecyclerView.Adapter<RecordingsAdapter.VH>() {

    /** Fichier en cours de lecture (pour basculer l'icône play/pause). */
    var playingFile: String? = null
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    inner class VH(val binding: ItemRecordingBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemRecordingBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val r = items[position]
        val b = holder.binding
        val ctx = holder.itemView.context
        val df = SimpleDateFormat("d MMMM · HH:mm", Locale.FRENCH)
        b.title.text = r.title.ifBlank { ctx.getString(R.string.recording_default_title) }
        b.date.text = df.format(Date(r.timestamp))
        b.duration.text = formatDuration(r.durationMs)
        b.btnPlay.setImageResource(
            if (playingFile == r.file) R.drawable.ic_pause else R.drawable.ic_play
        )
        b.btnPlay.setOnClickListener { onPlay(r) }
        b.btnShare.setOnClickListener { onShare(r) }
        b.btnEdit.setOnClickListener { onEdit(r) }
        b.btnDelete.setOnClickListener { onDelete(r) }
    }

    override fun getItemCount(): Int = items.size

    fun submit(list: List<Recording>) {
        items = list
        notifyDataSetChanged()
    }
}

fun formatDuration(ms: Long): String {
    val totalSec = ms / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}
