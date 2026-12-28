package com.kamel.sleeprecorder

import org.json.JSONObject

/**
 * Métadonnées d'un enregistrement (un extrait WAV).
 */
data class Recording(
    val file: String,          // nom du fichier dans le dossier d'enregistrements
    val timestamp: Long,       // début de l'événement (epoch millis)
    val durationMs: Long,      // durée en millisecondes
    val title: String = "",    // titre personnalisé (peut être vide)
    val bytes: Long = 0        // taille du fichier
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("file", file)
        put("timestamp", timestamp)
        put("durationMs", durationMs)
        put("title", title)
        put("bytes", bytes)
    }

    companion object {
        fun fromJson(o: JSONObject): Recording = Recording(
            file = o.getString("file"),
            timestamp = o.getLong("timestamp"),
            durationMs = o.getLong("durationMs"),
            title = o.optString("title", ""),
            bytes = o.optLong("bytes", 0)
        )
    }
}
