package com.personal.shelf.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/** A value read back from [DiskCache], with when it was saved. */
data class Cached<T>(val value: T, val savedAt: Long) {
    fun isOlderThan(millis: Long) = System.currentTimeMillis() - savedAt > millis
}

/**
 * Small JSON file cache for API results (Discover rows, details, people), so screens can show
 * what they showed last time right away and refresh in the background. Lives in the app's
 * cache folder: Android may clear it when storage is low, which only costs a reload.
 */
class DiskCache(private val dir: File, private val json: Json) {

    suspend fun <T> read(key: String, serializer: KSerializer<T>): Cached<T>? = withContext(Dispatchers.IO) {
        val file = fileFor(key)
        if (!file.exists()) return@withContext null
        runCatching { Cached(json.decodeFromString(serializer, file.readText()), file.lastModified()) }
            .onFailure { file.delete() } // Unreadable (e.g. the model changed): drop it and reload.
            .getOrNull()
    }

    suspend fun <T> write(key: String, serializer: KSerializer<T>, value: T) = withContext(Dispatchers.IO) {
        runCatching {
            dir.mkdirs()
            val file = fileFor(key)
            val tmp = File(dir, file.name + ".tmp")
            tmp.writeText(json.encodeToString(serializer, value))
            tmp.renameTo(file) || run { file.delete(); tmp.renameTo(file) }
        }
        Unit
    }

    /** Deletes entries nobody has refreshed in [maxAgeMillis], so the folder doesn't grow forever. */
    suspend fun trim(maxAgeMillis: Long) = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - maxAgeMillis
        dir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
        Unit
    }

    private fun fileFor(key: String): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(key.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(dir, "$hash.json")
    }
}
