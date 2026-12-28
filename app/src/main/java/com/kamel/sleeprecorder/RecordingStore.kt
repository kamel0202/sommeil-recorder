package com.kamel.sleeprecorder

import android.content.Context
import org.json.JSONArray
import java.io.File

/**
 * Gère le dossier des enregistrements et l'index JSON des métadonnées.
 */
class RecordingStore(private val context: Context) {

    private val dir: File
        get() = File(context.getExternalFilesDir(null), "recordings").apply { mkdirs() }

    private val indexFile: File
        get() = File(context.filesDir, "recordings.json")

    fun recordingsDir(): File = dir

    /** Charge la liste des enregistrements, en éliminant les entrées dont le fichier a disparu. */
    fun load(): MutableList<Recording> {
        val list = mutableListOf<Recording>()
        if (indexFile.exists()) {
            runCatching {
                val arr = JSONArray(indexFile.readText())
                for (i in 0 until arr.length()) {
                    list.add(Recording.fromJson(arr.getJSONObject(i)))
                }
            }
        }
        list.removeAll { !File(dir, it.file).exists() }
        return list.sortedByDescending { it.timestamp }.toMutableList()
    }

    fun save(list: List<Recording>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        runCatching { indexFile.writeText(arr.toString()) }
    }

    fun add(r: Recording) {
        val l = load()
        l.add(0, r)
        save(l)
    }

    fun remove(file: String) {
        val l = load()
        l.removeAll { it.file == file }
        runCatching { File(dir, file).delete() }
        save(l)
    }

    fun rename(file: String, title: String) {
        val l = load()
        val idx = l.indexOfFirst { it.file == file }
        if (idx >= 0) {
            l[idx] = l[idx].copy(title = title)
            save(l)
        }
    }

    fun clearAll() {
        dir.listFiles()?.forEach { it.delete() }
        save(emptyList())
    }
}
