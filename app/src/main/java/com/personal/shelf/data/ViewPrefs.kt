package com.personal.shelf.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** How a list of collections or titles is laid out. */
enum class ViewMode(val label: String) {
    LARGE("Large"),
    GRID("Grid"),
    LIST("List"),
}

/**
 * Small display choices (like view modes) kept in the app's private settings file, so they survive
 * restarts. Not part of the database or backups: they're about this phone's screen, not your library.
 */
class ViewPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("view", Context.MODE_PRIVATE)
    private val modes = mutableMapOf<String, MutableStateFlow<ViewMode>>()

    fun mode(key: String, default: ViewMode): StateFlow<ViewMode> = synchronized(modes) {
        modes.getOrPut(key) {
            val stored = prefs.getString(key, null)?.let { runCatching { ViewMode.valueOf(it) }.getOrNull() }
            MutableStateFlow(stored ?: default)
        }.asStateFlow()
    }

    fun setMode(key: String, mode: ViewMode) {
        synchronized(modes) { modes[key] }?.value = mode
        prefs.edit().putString(key, mode.name).apply()
    }

    private val folded = MutableStateFlow(prefs.getStringSet(FOLDED, emptySet()).orEmpty().toSet())

    /** Library sections you've folded away (by name, like "WANT"). */
    val foldedSections: StateFlow<Set<String>> = folded.asStateFlow()

    fun setFolded(section: String, fold: Boolean) {
        val next = if (fold) folded.value + section else folded.value - section
        folded.value = next
        prefs.edit().putStringSet(FOLDED, next).apply()
    }

    companion object {
        private const val FOLDED = "library-folded"
        const val COLLECTIONS = "collections"
        const val COLLECTION_ITEMS = "collection-items"
    }
}
