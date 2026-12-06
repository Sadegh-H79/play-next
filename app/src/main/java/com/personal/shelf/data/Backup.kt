package com.personal.shelf.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.personal.shelf.data.local.CollectionEntity
import com.personal.shelf.data.local.CollectionItem
import com.personal.shelf.data.local.CollectionSection
import com.personal.shelf.data.local.SavedItem
import com.personal.shelf.data.local.ShelfDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * The library as a JSON file. Kept separate from the Room entities so the file format stays
 * stable even if the database schema changes later.
 */
@Serializable
data class LibraryBackup(
    val format: Int = BackupRepository.FORMAT,
    val exportedAt: Long = 0,
    val items: List<BackupItem> = emptyList(),
    val collections: List<BackupCollection> = emptyList(),
)

@Serializable
data class BackupItem(
    val id: String,
    val type: String,
    val sourceId: String,
    val title: String,
    val year: String? = null,
    val posterUrl: String? = null,
    val releaseDate: String? = null,
    val status: String,
    val rating: Int? = null,
    val addedAt: Long = 0,
    val updatedAt: Long = 0,
    val nextEpisodeDate: String? = null,
    val nextEpisodeLabel: String? = null,
    val notifiedFor: String? = null,
    // Added later; optional, so older backup files still import (and older app versions ignore them).
    val watchedSeason: Int? = null,
    val watchedEpisode: Int? = null,
    val priority: Int? = null,
    val followNewEpisodes: Boolean = false,
    val completedAt: Long? = null,
)

/** Collections are matched by name on import, since their database ids differ between installs. */
@Serializable
data class BackupCollection(
    val name: String,
    val createdAt: Long = 0,
    val itemIds: List<String> = emptyList(),
    val coverItemId: String? = null,
    /** Sections inside the collection, in order, with the items filed under each. */
    val sections: List<BackupSection> = emptyList(),
)

@Serializable
data class BackupSection(val name: String, val itemIds: List<String> = emptyList())

data class ImportResult(val itemsAdded: Int, val itemsUpdated: Int, val collectionsAdded: Int)

class BackupException(message: String) : Exception(message)

/** Exports the library to a file the user picks, and merges a backup file back in. */
class BackupRepository(
    private val database: ShelfDatabase,
    private val library: LibraryRepository,
    private val context: Context,
) {
    private val dao = database.libraryDao()

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    /** Writes every item, collection and membership to [uri]. Returns the number of items. */
    suspend fun export(uri: Uri): Int = withContext(Dispatchers.IO) {
        val items = dao.getAll()
        val memberships = dao.getCollectionItems()
        val members = memberships.groupBy({ it.collectionId }, { it.itemId })
        val filed = memberships.filter { it.sectionId != null }.groupBy({ it.sectionId }, { it.itemId })
        val sections = dao.getSections().groupBy { it.collectionId }
        val backup = LibraryBackup(
            exportedAt = System.currentTimeMillis(),
            items = items.map { it.toBackup() },
            collections = dao.getCollections().map { c ->
                BackupCollection(
                    c.name, c.createdAt, members[c.id].orEmpty(), c.coverItemId,
                    sections[c.id].orEmpty().map { BackupSection(it.name, filed[it.id].orEmpty()) },
                )
            },
        )
        val stream = context.contentResolver.openOutputStream(uri, "wt")
            ?: throw BackupException("Couldn't open the file for writing.")
        stream.bufferedWriter().use { it.write(json.encodeToString(LibraryBackup.serializer(), backup)) }
        items.size
    }

    /**
     * Merges the backup at [uri] into the library without deleting anything. An item that exists
     * in both keeps whichever copy was changed more recently; collections are created when missing.
     */
    suspend fun import(uri: Uri): ImportResult {
        val backup = withContext(Dispatchers.IO) { read(uri) }
        var added = 0
        var updated = 0
        var collectionsAdded = 0
        database.withTransaction {
            // Books were removed from the app, so book items in older backups are skipped.
            backup.items.filter { it.id.isNotBlank() && it.type != "BOOK" }.forEach { incoming ->
                val existing = dao.get(incoming.id)
                when {
                    existing == null -> { dao.upsert(incoming.toSaved()); added++ }
                    incoming.updatedAt > existing.updatedAt -> { dao.upsert(incoming.toSaved()); updated++ }
                }
            }
            val current = dao.getCollections()
            val byName = current.associateBy({ it.name }, { it.id }).toMutableMap()
            val withCover = current.filter { it.coverItemId != null }.map { it.id }.toSet()
            backup.collections.filter { it.name.isNotBlank() }.forEach { collection ->
                val id = byName.getOrPut(collection.name) {
                    collectionsAdded++
                    dao.insertCollection(
                        CollectionEntity(name = collection.name, createdAt = collection.createdAt, coverItemId = collection.coverItemId)
                    )
                }
                // A cover chosen on this phone wins over the one in the file.
                if (collection.coverItemId != null && id !in withCover) dao.setCollectionCover(id, collection.coverItemId)
                collection.itemIds
                    .filter { dao.get(it) != null }
                    .forEach { dao.addToCollection(CollectionItem(id, it)) }
                // Sections are matched by name too; items already filed on this phone stay where they are.
                if (collection.sections.isNotEmpty()) {
                    val existing = dao.getSections().filter { it.collectionId == id }.associateBy({ it.name }, { it.id }).toMutableMap()
                    val alreadyFiled = dao.getCollectionItems().filter { it.collectionId == id && it.sectionId != null }.map { it.itemId }.toSet()
                    collection.sections.filter { it.name.isNotBlank() }.forEach { section ->
                        val sectionId = existing.getOrPut(section.name) {
                            dao.insertSection(CollectionSection(collectionId = id, name = section.name, position = dao.nextSectionPosition(id)))
                        }
                        section.itemIds.filter { it !in alreadyFiled }.forEach { dao.setItemSection(id, it, sectionId) }
                    }
                }
            }
        }
        library.refreshWidget()
        return ImportResult(added, updated, collectionsAdded)
    }

    private fun read(uri: Uri): LibraryBackup {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw BackupException("Couldn't open the file.")
        val text = stream.bufferedReader().use { it.readText() }
        val backup = try {
            json.decodeFromString(LibraryBackup.serializer(), text)
        } catch (e: SerializationException) {
            throw BackupException("That file isn't a Play Next backup.")
        } catch (e: IllegalArgumentException) {
            throw BackupException("That file isn't a Play Next backup.")
        }
        if (backup.format > FORMAT) {
            throw BackupException("This backup was made by a newer version of Play Next.")
        }
        return backup
    }

    companion object {
        /** Bump when the file layout changes in a way older versions can't read. */
        const val FORMAT = 1
    }
}

private fun SavedItem.toBackup() = BackupItem(
    id, type, sourceId, title, year, posterUrl, releaseDate, status, rating,
    addedAt, updatedAt, nextEpisodeDate, nextEpisodeLabel, notifiedFor,
    watchedSeason, watchedEpisode, priority, followNewEpisodes, completedAt,
)

private fun BackupItem.toSaved() = SavedItem(
    id, type, sourceId, title, year, posterUrl, releaseDate, status, rating,
    addedAt, updatedAt, nextEpisodeDate, nextEpisodeLabel, notifiedFor,
    watchedSeason, watchedEpisode, priority?.takeIf { it in 1..10 && it != 5 }, followNewEpisodes,
    // Backups from before completion dates: a finished item's last change is the best guess.
    completedAt ?: updatedAt.takeIf { status == "DONE" && it > 0 },
)
