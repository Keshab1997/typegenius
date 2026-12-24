package com.keshabstudios.typegenius

import android.content.Context

/** Loads the bundled word lists (assets/dict) off the main thread. Fully offline. */
internal object Dictionaries {
    private val loaded = java.util.concurrent.ConcurrentHashMap<String, FrequencyDictionary>()
    private val loading = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** Returns null until the list is ready; typing never waits for it. */
    fun get(context: Context, language: String): FrequencyDictionary? {
        loaded[language]?.let { return it }
        if (loading.add(language)) {
            val assets = context.applicationContext.assets
            Thread {
                try {
                    val words = assets.open("dict/$language.txt").bufferedReader().use { it.readLines() }
                    loaded[language] = FrequencyDictionary(words)
                } catch (_: Exception) {
                    loading.remove(language)
                }
            }.start()
        }
        return null
    }
}
