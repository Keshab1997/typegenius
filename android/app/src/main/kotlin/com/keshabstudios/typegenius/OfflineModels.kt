package com.keshabstudios.typegenius

import android.content.Context
import com.keshabstudios.tinyasrkit.TinyasrJni
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Resolves the tinyasr model files the Flutter settings app downloads into
 * `<filesDir>/tinyasr_models/` (getApplicationSupportDirectory() == filesDir).
 *
 * Reads models.json + state.json from that directory instead of hardcoding pack
 * URLs, so the same resolve() rule as the downloader applies: highest version
 * <= tinyasr_version(), first entry wins on ties. state.json maps the pack URL
 * to its unpacked path and version.
 */
internal object OfflineModels {
    data class Resolved(val speechModel: File, val vad: File)

    private fun modelsDir(context: Context): File = File(context.filesDir, "tinyasr_models")

    /** Speech pack + silero-vad paths for [code], or null when not downloaded. */
    fun resolve(context: Context, code: String): Resolved? {
        val dir = modelsDir(context)
        val modelsJson = File(dir, "models.json")
        val stateJson = File(dir, "state.json")
        if (!modelsJson.isFile || !stateJson.isFile) return null
        val libraryVersion = runCatching { TinyasrJni.nativeVersion() }.getOrDefault(0)
        if (libraryVersion <= 0) return null

        val models = try {
            JSONArray(modelsJson.readText())
        } catch (_: Exception) {
            return null
        }
        val state = try {
            JSONObject(stateJson.readText())
        } catch (_: Exception) {
            return null
        }

        val speech = bestEntry(models, code, libraryVersion) ?: return null
        val vad = bestEntry(models, "silero-vad", libraryVersion) ?: return null
        val speechPath = downloadedPath(state, speech, libraryVersion) ?: return null
        val vadPath = downloadedPath(state, vad, libraryVersion) ?: return null
        return Resolved(speechPath, vadPath)
    }

    /** True when at least the speech pack + vad for [code] are on disk. */
    fun isReady(context: Context, code: String): Boolean = resolve(context, code) != null

    /** Best entry for [rawCode]: highest version <= libraryVersion; ties: first. */
    private fun bestEntry(models: JSONArray, rawCode: String, libraryVersion: Int): JSONObject? {
        val wanted = rawCode.lowercase().replace('_', '-')
        var best: JSONObject? = null
        for (i in 0 until models.length()) {
            val entry = models.optJSONObject(i) ?: continue
            if (entry.optInt("version", Int.MAX_VALUE) > libraryVersion) continue
            val langs = entry.optJSONArray("languages") ?: continue
            var contains = false
            for (j in 0 until langs.length()) {
                if (langs.optString(j).lowercase().replace('_', '-') == wanted) {
                    contains = true
                    break
                }
            }
            if (!contains) continue
            if (best == null || entry.optInt("version") > best.optInt("version")) best = entry
        }
        return best
    }

    private fun downloadedPath(state: JSONObject, entry: JSONObject, libraryVersion: Int): File? {
        val url = entry.optString("model")
        val saved = state.optJSONObject(url) ?: return null
        if (saved.optInt("version", Int.MAX_VALUE) > libraryVersion) return null
        val path = saved.optString("path")
        if (path.isEmpty()) return null
        val file = File(path)
        return if (file.isFile) file else null
    }
}
