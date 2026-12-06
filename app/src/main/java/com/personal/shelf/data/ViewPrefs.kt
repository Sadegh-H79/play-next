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

    private val choices = mutableMapOf<String, MutableStateFlow<*>>()

    /** A stored choice such as a sort order, kept by name (an unknown name falls back to [default]). */
    @Suppress("UNCHECKED_CAST")
    fun <E : Enum<E>> choice(key: String, default: E, parse: (String) -> E): StateFlow<E> = synchronized(choices) {
        choices.getOrPut(key) {
            MutableStateFlow(prefs.getString(key, null)?.let { runCatching { parse(it) }.getOrNull() } ?: default)
        } as MutableStateFlow<E>
    }.asStateFlow()

    @Suppress("UNCHECKED_CAST")
    fun <E : Enum<E>> setChoice(key: String, value: E) {
        (synchronized(choices) { choices[key] } as MutableStateFlow<E>?)?.value = value
        prefs.edit().putString(key, value.name).apply()
    }

    fun flag(key: String): StateFlow<Boolean> = synchronized(flags) {
        flags.getOrPut(key) { MutableStateFlow(prefs.getBoolean(key, false)) }.asStateFlow()
    }

    fun setFlag(key: String, value: Boolean) {
        synchronized(flags) { flags.getOrPut(key) { MutableStateFlow(value) } }.value = value
        prefs.edit().putBoolean(key, value).apply()
    }

    private val flags = mutableMapOf<String, MutableStateFlow<Boolean>>()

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
        const val LIBRARY_SORT = "library-sort"
        const val LIBRARY_TYPE = "library-type"
        fun collectionSort(id: Long) = "collection-sort-$id"
        fun collectionHideDone(id: Long) = "collection-hide-done-$id"
    }
}
