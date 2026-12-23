package com.keshabstudios.typegenius

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/** Settings as the IME sees them — parsed from the same JSON blob the
 *  Flutter app writes (`flutter.settings_json` in FlutterSharedPreferences). */
data class ImeSettings(
    val language: String = "en",
    val themeMode: String = "system",
    val accentColor: Long = 0xFF8B5CF6,
    val heightFactor: Float = 1.0f,
    val haptics: Boolean = true,
    val sound: Boolean = false,
    val numberRow: Boolean = true,
    val suggestions: Boolean = true,
    val autocorrect: Boolean = true,
    val clipboardEnabled: Boolean = true,
    val hubUrl: String = "",
    val appId: String = "",
    val appToken: String = "",
    val model: String = "auto",
    val provider: String = "",
    val tier: String = "fast",
    val aiUsageCount: Int = 0,
) {
    val hasAiConfig: Boolean
        get() = hubUrl.isNotBlank() && appId.isNotBlank() && appToken.isNotBlank()
}

object ImePrefs {
    const val FILE = "FlutterSharedPreferences"
    private const val KEY = "flutter.settings_json"
    private const val CLIPBOARD_KEY = "flutter.clipboardHistory"
    private const val RECENT_WORDS_KEY = "typegenius_recent_words"
    private const val RECENT_EMOJI_KEY = "typegenius_recent_emojis"

    fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(context: Context): ImeSettings {
        val raw = try {
            prefs(context).getString(KEY, null)
        } catch (_: ClassCastException) {
            null
        }
        if (raw.isNullOrBlank()) return ImeSettings()
        return try {
            val json = JSONObject(raw)
            ImeSettings(
                language = json.optString("language", "en"),
                themeMode = json.optString("themeMode", "system"),
                accentColor = json.optLong("accentColorValue", 0xFF8B5CF6L),
                heightFactor = json.optDouble("keyboardHeightFactor", 1.0).toFloat(),
                haptics = json.optBoolean("haptics", true),
                sound = json.optBoolean("sound", false),
                numberRow = json.optBoolean("numberRow", true),
                suggestions = json.optBoolean("suggestions", true),
                autocorrect = json.optBoolean("autocorrect", true),
                clipboardEnabled = json.optBoolean("clipboardHistoryEnabled", true),
                hubUrl = json.optString("hubUrl", ""),
                appId = json.optString("appId", ""),
                appToken = json.optString("appToken", ""),
                model = json.optString("model", "auto").ifBlank { "auto" },
                provider = json.optString("provider", ""),
                tier = json.optString("tier", "fast").ifBlank { "fast" },
                aiUsageCount = json.optInt("aiUsageCount", 0),
            )
        } catch (_: Exception) {
            ImeSettings()
        }
    }

    /** Updates selected keys inside settings_json without disturbing the rest. */
    fun updateJson(context: Context, mutate: (JSONObject) -> Unit) {
        val raw = prefs(context).getString(KEY, null) ?: "{}"
        try {
            val json = JSONObject(raw)
            mutate(json)
            prefs(context).edit().putString(KEY, json.toString()).apply()
        } catch (_: Exception) {
            // Never crash the keyboard because of a prefs write.
        }
    }

    fun saveLanguage(context: Context, code: String) {
        updateJson(context) { it.put("language", code) }
    }

    fun saveHeightFactor(context: Context, factor: Float) {
        updateJson(context) { it.put("keyboardHeightFactor", factor.toDouble()) }
    }

    fun saveNumberRow(context: Context, enabled: Boolean) {
        updateJson(context) { it.put("numberRow", enabled) }
    }

    fun recordAiUsage(context: Context, currentCount: Int, model: String) {
        updateJson(context) {
            it.put("aiUsageCount", currentCount + 1)
            if (model.isNotBlank()) it.put("lastAiModel", model)
        }
    }

    fun clipboardHistory(context: Context): MutableList<String> {
        val set = try {
            prefs(context).getStringSet(CLIPBOARD_KEY, emptySet()) ?: emptySet()
        } catch (_: ClassCastException) {
            emptySet()
        }
        return set.toMutableList()
    }

    fun saveClipboardHistory(context: Context, items: List<String>) {
        prefs(context).edit()
            .putStringSet(CLIPBOARD_KEY, items.take(20).toSet())
            .apply()
    }

    fun recentWords(context: Context): List<String> {
        val set = try {
            prefs(context).getStringSet(RECENT_WORDS_KEY, emptySet()) ?: emptySet()
        } catch (_: ClassCastException) {
            emptySet()
        }
        return set.toList()
    }

    fun addRecentWord(context: Context, word: String) {
        if (word.isBlank()) return
        val merged = (listOf(word) + recentWords(context)).distinct().take(40)
        prefs(context).edit().putStringSet(RECENT_WORDS_KEY, merged.toSet()).apply()
    }

    fun recentEmojis(context: Context): List<String> {
        val set = try {
            prefs(context).getStringSet(RECENT_EMOJI_KEY, emptySet()) ?: emptySet()
        } catch (_: ClassCastException) {
            emptySet()
        }
        return set.toList()
    }

    fun addRecentEmoji(context: Context, emoji: String) {
        val merged = (listOf(emoji) + recentEmojis(context)).distinct().take(24)
        prefs(context).edit().putStringSet(RECENT_EMOJI_KEY, merged.toSet()).apply()
    }
}
