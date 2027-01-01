package com.keshabstudios.typegenius

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Settings as the IME sees them — parsed from the same JSON blob the
 *  Flutter app writes (`flutter.settings_json` in FlutterSharedPreferences). */
data class ImeSettings(
    val language: String = "en",
    val voiceEngine: String = "google", // "google" (Android recognizer) or "offline" (tinyasr on-device)
    val bnInputMode: String = "phonetic", // "phonetic" (ABC->বাংলা) or "native" (কখ)
    val hiInputMode: String = "phonetic", // "phonetic" (ABC->हिन्दी) or "native" (कख)
    val oneHandedMode: String = "OFF", // "OFF", "LEFT", "RIGHT"
    val keyPreview: Boolean = true,
    val autoCap: Boolean = true,
    val doubleSpacePeriod: Boolean = true,
    val glideTyping: Boolean = true,
    val amoledDark: Boolean = false,
    val keyBorders: Boolean = false,
    val themePreset: String = "default", // default, amoled, ocean, forest, sunset
    val hapticStrengthMs: Int = 18,
    val clipboardExpiryHours: Int = 0, // 0 = never, 1 = 1h, 24 = 24h
    val resetHabitsAtMs: Long = 0L,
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
    private const val CLIPBOARD_JSON_KEY = "clipboardHistory"
    private const val LEGACY_CLIPBOARD_KEY = "flutter.clipboardHistory"
    private const val RECENT_WORDS_KEY = "typegenius_recent_words"
    private const val ORDERED_SUFFIX = "_ordered"
    private const val RECENT_EMOJI_KEY = "typegenius_recent_emojis"
    private const val HABITS_KEY = "typegenius_habits_v1"
    private const val MACROS_KEY = "typegenius_macros_v1"
    private const val MACROS_JSON_KEY = "macros"
    private const val PINNED_CLIPS_JSON_KEY = "pinnedClips"
    private const val CLIP_TS_KEY = "typegenius_clip_ts_v1"
    private const val LAST_HABIT_RESET_KEY = "typegenius_last_habit_reset_ms"
    private const val CUSTOM_AI_PROMPTS_JSON_KEY = "customAiPrompts"
    private const val PER_APP_LANG_KEY = "typegenius_per_app_lang_v1"
    private const val SNIPPETS_JSON_KEY = "pinnedSnippets"
    private const val MAX_CLIPBOARD_ITEMS = 20
    private const val MAX_SNIPPETS = 20

    fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun JSONObject.strictString(key: String, fallback: String): String =
        (opt(key) as? String) ?: fallback

    private fun JSONObject.strictBoolean(key: String, fallback: Boolean): Boolean =
        (opt(key) as? Boolean) ?: fallback

    private fun JSONObject.strictNumber(key: String, fallback: Double): Double =
        (opt(key) as? Number)?.toDouble()?.takeIf { it.isFinite() } ?: fallback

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
                language = json.strictString("language", "en").takeIf { it in setOf("en", "bn", "hi") } ?: "en",
                voiceEngine = json.strictString("voiceEngine", "google")
                    .takeIf { it == "google" || it == "offline" } ?: "google",
                bnInputMode = json.strictString("bnInputMode", "phonetic")
                    .takeIf { it == "phonetic" || it == "native" } ?: "phonetic",
                hiInputMode = json.strictString("hiInputMode", "phonetic")
                    .takeIf { it == "phonetic" || it == "native" } ?: "phonetic",
                oneHandedMode = json.strictString("oneHandedMode", "OFF").takeIf { it in setOf("OFF", "LEFT", "RIGHT") } ?: "OFF",
                keyPreview = json.strictBoolean("keyPreview", true),
                autoCap = json.strictBoolean("autoCap", true),
                doubleSpacePeriod = json.strictBoolean("doubleSpacePeriod", true),
                glideTyping = json.strictBoolean("glideTyping", true),
                amoledDark = json.strictBoolean("amoledDark", false),
                keyBorders = json.strictBoolean("keyBorders", false),
                themePreset = json.strictString("themePreset", "default")
                    .takeIf { it in setOf("default", "amoled", "ocean", "forest", "sunset") } ?: "default",
                hapticStrengthMs = json.strictNumber("hapticStrengthMs", 18.0).toInt().coerceIn(10, 40),
                clipboardExpiryHours = json.strictNumber("clipboardExpiryHours", 0.0).toInt().takeIf { it in setOf(0, 1, 24) } ?: 0,
                resetHabitsAtMs = json.strictNumber("resetHabitsAtMs", 0.0).toLong().coerceAtLeast(0L),
                themeMode = json.strictString("themeMode", "system"),
                accentColor = json.strictNumber("accentColorValue", 0xFF8B5CF6L.toDouble()).toLong(),
                heightFactor = json.strictNumber("keyboardHeightFactor", 1.0).toFloat().coerceIn(0.85f, 1.35f),
                haptics = json.strictBoolean("haptics", true),
                sound = json.strictBoolean("sound", false),
                numberRow = json.strictBoolean("numberRow", true),
                suggestions = json.strictBoolean("suggestions", true),
                autocorrect = json.strictBoolean("autocorrect", true),
                clipboardEnabled = json.strictBoolean("clipboardHistoryEnabled", true),
                hubUrl = json.strictString("hubUrl", ""),
                appId = json.strictString("appId", ""),
                appToken = json.strictString("appToken", ""),
                model = json.strictString("model", "auto").ifBlank { "auto" },
                provider = json.strictString("provider", ""),
                tier = json.strictString("tier", "fast").ifBlank { "fast" },
                aiUsageCount = json.strictNumber("aiUsageCount", 0.0).toInt().coerceAtLeast(0),
            )
        } catch (_: Exception) {
            ImeSettings()
        }
    }

    /** Updates selected keys inside settings_json without disturbing the rest. */
    fun updateJson(context: Context, mutate: (JSONObject) -> Unit) {
        val raw = try {
            prefs(context).getString(KEY, null) ?: "{}"
        } catch (_: ClassCastException) {
            "{}"
        }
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

    fun saveHiInputMode(context: Context, mode: String) {
        val safe = if (mode == "native") "native" else "phonetic"
        updateJson(context) { it.put("hiInputMode", safe) }
    }

    fun saveStringSetting(context: Context, key: String, value: String) {
        updateJson(context) { it.put(key, value) }
    }

    fun loadClipTimestamps(context: Context): MutableMap<String, Long> {
        val out = LinkedHashMap<String, Long>()
        val raw = try {
            prefs(context).getString(CLIP_TS_KEY, null)
        } catch (_: ClassCastException) {
            null
        } ?: return out
        return try {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            val now = System.currentTimeMillis()
            while (keys.hasNext()) {
                val k = keys.next()
                val ts = (obj.opt(k) as? Number)?.toLong() ?: continue
                if (k.isNotBlank() && k.length <= 500 && ts in (now - 30L * 24 * 60 * 60 * 1000)..now) out[k] = ts
            }
            LinkedHashMap(out.entries.sortedByDescending { it.value }
                .take(MAX_CLIPBOARD_ITEMS * 2).associate { it.key to it.value })
        } catch (_: Exception) {
            out
        }
    }

    fun recordClipTimestamp(context: Context, text: String, nowMs: Long = System.currentTimeMillis()) {
        val map = loadClipTimestamps(context)
        if (text.isBlank() || text.length > 500 || nowMs <= 0L) return
        map[text] = nowMs
        // Keep bounded so prefs never bloat.
        val trimmed = map.entries.sortedByDescending { it.value }.take(MAX_CLIPBOARD_ITEMS * 2)
        val obj = JSONObject()
        trimmed.forEach { obj.put(it.key, it.value) }
        try { prefs(context).edit().putString(CLIP_TS_KEY, obj.toString()).apply() } catch (_: Exception) {}
    }

    fun loadLastHabitResetMs(context: Context): Long = try {
        prefs(context).getLong(LAST_HABIT_RESET_KEY, 0L)
    } catch (_: ClassCastException) {
        0L
    }

    fun markHabitResetDone(context: Context, tsMs: Long) {
        prefs(context).edit().putLong(LAST_HABIT_RESET_KEY, tsMs).apply()
    }

    fun loadCustomAiPrompts(context: Context): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        val raw = try {
            prefs(context).getString(KEY, null)
        } catch (_: ClassCastException) {
            null
        } ?: return out
        return try {
            val arr = JSONObject(raw).optJSONArray(CUSTOM_AI_PROMPTS_JSON_KEY) ?: return out
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val label = obj.optString("label", "").trim()
                val prompt = obj.optString("prompt", "").trim()
                if (label.isNotEmpty() && prompt.isNotEmpty()) out.add(label to prompt)
            }
            out
        } catch (_: Exception) {
            out
        }
    }

    fun saveIntSetting(context: Context, key: String, value: Int) {
        updateJson(context) { it.put(key, value) }
    }

    fun savePinnedClips(context: Context, items: List<String>) {
        val trimmed = items.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_CLIPBOARD_ITEMS)
        updateJson(context) { json ->
            val arr = JSONArray()
            trimmed.forEach { arr.put(it) }
            json.put(PINNED_CLIPS_JSON_KEY, arr)
        }
    }

    fun loadPinnedClips(context: Context): MutableList<String> {
        val out = mutableListOf<String>()
        val raw = try {
            prefs(context).getString(KEY, null)
        } catch (_: ClassCastException) {
            null
        } ?: return out
        return try {
            val arr = JSONObject(raw).optJSONArray(PINNED_CLIPS_JSON_KEY) ?: return out
            for (i in 0 until arr.length()) {
                val item = (arr.opt(i) as? String)?.trim().orEmpty()
                if (item.isNotBlank() && item !in out && out.size < MAX_CLIPBOARD_ITEMS) out.add(item)
            }
            out
        } catch (_: Exception) {
            out
        }
    }

    fun saveMacros(context: Context, serialized: String) {
        prefs(context).edit().putString(MACROS_KEY, serialized).apply()
        // Mirror into settings_json.macros so Flutter Settings UI stays in live sync.
        val parsed = TypingExperienceEngine.restoreMacros(serialized)
        updateJson(context) { json ->
            val arr = JSONArray()
            parsed.forEach { m ->
                arr.put(JSONObject().put("trigger", m.trigger).put("expansion", m.expansion))
            }
            json.put(MACROS_JSON_KEY, arr)
        }
    }

    fun loadMacrosSynced(context: Context): MutableList<TextMacro> {
        val raw = try {
            prefs(context).getString(KEY, null)
        } catch (_: ClassCastException) {
            null
        }
        if (!raw.isNullOrBlank()) {
            try {
                val arr = JSONObject(raw).optJSONArray(MACROS_JSON_KEY)
                if (arr != null) {
                    val out = mutableListOf<TextMacro>()
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val t = obj.optString("trigger", "").trim()
                        val e = obj.optString("expansion", "").trim()
                        if (t.isNotEmpty() && e.isNotEmpty()) out.add(TextMacro(t, e))
                    }
                    return out
                }
            } catch (_: Exception) {
            }
        }
        return TypingExperienceEngine.restoreMacros(loadMacros(context))
    }

    fun saveBnInputMode(context: Context, mode: String) {
        val safe = if (mode == "native") "native" else "phonetic"
        updateJson(context) { it.put("bnInputMode", safe) }
    }

    fun saveOneHandedMode(context: Context, mode: String) {
        updateJson(context) { it.put("oneHandedMode", mode) }
    }

    fun saveBoolSetting(context: Context, key: String, value: Boolean) {
        updateJson(context) { it.put(key, value) }
    }

    fun loadMacros(context: Context): String = try {
        prefs(context).getString(MACROS_KEY, "") ?: ""
    } catch (_: ClassCastException) {
        ""
    }

    fun loadPerAppLangs(context: Context): String = try {
        prefs(context).getString(PER_APP_LANG_KEY, "") ?: ""
    } catch (_: ClassCastException) {
        ""
    }

    fun savePerAppLangs(context: Context, serialized: String) {
        prefs(context).edit().putString(PER_APP_LANG_KEY, serialized).apply()
    }

    fun saveHeightFactor(context: Context, factor: Float) {
        updateJson(context) { it.put("keyboardHeightFactor", if (factor.isFinite()) factor.coerceIn(0.85f, 1.35f).toDouble() else 1.0) }
    }

    fun saveNumberRow(context: Context, enabled: Boolean) {
        updateJson(context) { it.put("numberRow", enabled) }
    }

    fun recordAiUsage(context: Context, currentCount: Int, model: String) {
        updateJson(context) {
            it.put("aiUsageCount", if (currentCount >= Int.MAX_VALUE) Int.MAX_VALUE else (currentCount + 1).coerceAtLeast(0))
            if (model.isNotBlank()) it.put("lastAiModel", model)
        }
    }

    /**
     * Reads ordered clipboard history from `settings_json.clipboardHistory`
     * so Dart and Kotlin share the exact same JSON array (Flutter's Android
     * `setStringList` stores a prefixed Base64 string, incompatible with
     * `getStringSet`). Falls back safely to legacy entries if present.
     */
    fun clipboardHistory(context: Context): MutableList<String> {
        val out = mutableListOf<String>()
        val raw = try {
            prefs(context).getString(KEY, null)
        } catch (_: ClassCastException) {
            null
        }
        if (!raw.isNullOrBlank()) {
            try {
                val arr = JSONObject(raw).optJSONArray(CLIPBOARD_JSON_KEY)
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val item = (arr.opt(i) as? String)?.trim().orEmpty()
                        if (item.isNotBlank() && item !in out && out.size < MAX_CLIPBOARD_ITEMS) out.add(item)
                    }
                    return out
                }
            } catch (_: Exception) {
            }
        }
        // One-time safe fallback for older installs that used a StringSet.
        val legacy = try {
            prefs(context).getStringSet(LEGACY_CLIPBOARD_KEY, emptySet()) ?: emptySet()
        } catch (_: ClassCastException) {
            emptySet()
        }
        for (item in legacy) {
            if (item.isNotBlank() && item !in out) out.add(item)
        }
        return out
    }

    fun saveClipboardHistory(context: Context, items: List<String>) {
        val trimmed = items.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_CLIPBOARD_ITEMS)
        updateJson(context) { json ->
            val arr = JSONArray()
            trimmed.forEach { arr.put(it) }
            json.put(CLIPBOARD_JSON_KEY, arr)
        }
    }

    fun recentWords(context: Context): List<String> =
        readRecent(context, RECENT_WORDS_KEY)

    fun addRecentWord(context: Context, word: String) {
        if (word.isBlank()) return
        writeRecent(context, RECENT_WORDS_KEY, RecentList.push(recentWords(context), word, 40))
    }

    fun recentEmojis(context: Context): List<String> =
        readRecent(context, RECENT_EMOJI_KEY)

    fun addRecentEmoji(context: Context, emoji: String) {
        writeRecent(context, RECENT_EMOJI_KEY, RecentList.push(recentEmojis(context), emoji, 24))
    }

    /** Ordered storage, falling back to the old unordered StringSet once. */
    private fun readRecent(context: Context, key: String): List<String> = try {
        val ordered = prefs(context).getString(key + ORDERED_SUFFIX, null)
        if (ordered != null) {
            RecentList.parse(ordered)
        } else {
            prefs(context).getStringSet(key, emptySet())?.toList() ?: emptyList()
        }
    } catch (_: ClassCastException) {
        emptyList()
    }

    private fun writeRecent(context: Context, key: String, items: List<String>) {
        prefs(context).edit()
            .putString(key + ORDERED_SUFFIX, RecentList.serialize(items))
            .remove(key)
            .apply()
    }

    fun loadHabits(context: Context): String = try {
        prefs(context).getString(HABITS_KEY, "") ?: ""
    } catch (_: ClassCastException) {
        ""
    }

    fun saveHabits(context: Context, serialized: String) {
        prefs(context).edit().putString(HABITS_KEY, serialized).apply()
    }

    fun clearHabits(context: Context) {
        prefs(context).edit().remove(HABITS_KEY).remove(RECENT_WORDS_KEY)
            .remove(RECENT_WORDS_KEY + ORDERED_SUFFIX).apply()
    }

    fun loadSnippets(context: Context): MutableList<String> {
        val out = mutableListOf<String>()
        val raw = try {
            prefs(context).getString(KEY, null)
        } catch (_: ClassCastException) {
            null
        }
        if (!raw.isNullOrBlank()) {
            try {
                val arr = JSONObject(raw).optJSONArray(SNIPPETS_JSON_KEY)
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val item = (arr.opt(i) as? String)?.trim().orEmpty()
                        if (item.isNotBlank() && item !in out) out.add(item)
                    }
                }
            } catch (_: Exception) {
            }
        }
        return out
    }

    fun saveSnippets(context: Context, snippets: List<String>) {
        val trimmed = snippets.filter { it.isNotBlank() }.distinct().take(MAX_SNIPPETS)
        updateJson(context) { json ->
            val arr = JSONArray()
            trimmed.forEach { arr.put(it) }
            json.put(SNIPPETS_JSON_KEY, arr)
        }
    }
}
