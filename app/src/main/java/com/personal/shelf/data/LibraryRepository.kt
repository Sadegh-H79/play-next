package com.personal.shelf.data

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.personal.shelf.data.local.CollectionEntity
import com.personal.shelf.data.local.CollectionItem
import com.personal.shelf.data.local.CollectionWithCount
import com.personal.shelf.data.local.LibraryDao
import com.personal.shelf.data.local.SavedItem
import com.personal.shelf.model.MediaSummary
import com.personal.shelf.model.PRIORITY_DEFAULT
import com.personal.shelf.model.PRIORITY_MAX
import com.personal.shelf.model.PRIORITY_MIN
import com.personal.shelf.model.ReleaseInfo
import com.personal.shelf.model.Status
import com.personal.shelf.widget.NextUpWidget
import com.personal.shelf.widget.UpNextWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.shareIn

/** Everything the user has saved: items, statuses, ratings and collections (stored on-device). */
class LibraryRepository(
    private val dao: LibraryDao,
    private val context: Context,
    scope: CoroutineScope,
) {
    /**
     * The whole library, shared: several screens (Library, Discover, search, details) watch it at
     * once, and sharing means one database query per change instead of one per screen.
     */
    val items: Flow<List<SavedItem>> = dao.observeAll()
        .shareIn(scope, SharingStarted.WhileSubscribed(5_000), replay = 1)
    val collections: Flow<List<CollectionWithCount>> = dao.observeCollections()

    fun observe(id: String): Flow<SavedItem?> = dao.observe(id)
    fun observeMembership(id: String): Flow<List<Long>> = dao.observeMembership(id)
    fun observeCollection(id: Long): Flow<CollectionEntity?> = dao.observeCollection(id)
    fun observeCollectionItems(id: Long): Flow<List<SavedItem>> = dao.observeCollectionItems(id)

    suspend fun allOnce(): List<SavedItem> = dao.getAll()

    suspend fun save(summary: MediaSummary, status: Status, release: ReleaseInfo? = null) {
        val existing = dao.get(summary.key)
        val now = System.currentTimeMillis()
        dao.upsert(
            SavedItem(
                id = summary.key,
                type = summary.type.name,
                sourceId = summary.sourceId,
                title = summary.title.ifBlank { existing?.title.orEmpty() },
                year = summary.year ?: existing?.year,
                posterUrl = summary.posterUrl ?: existing?.posterUrl,
                releaseDate = release?.releaseDate ?: summary.releaseDate ?: existing?.releaseDate,
                status = status.name,
                rating = existing?.rating,
                addedAt = existing?.addedAt ?: now,
                updatedAt = now,
                nextEpisodeDate = release?.nextEpisodeDate ?: existing?.nextEpisodeDate,
                nextEpisodeLabel = release?.nextEpisodeLabel ?: existing?.nextEpisodeLabel,
                notifiedFor = existing?.notifiedFor,
                watchedSeason = existing?.watchedSeason,
                watchedEpisode = existing?.watchedEpisode,
                priority = existing?.priority,
                followNewEpisodes = existing?.followNewEpisodes ?: false,
            )
        )
        refreshWidget()
    }

    /** Sets a to watch/play priority (1–10); the default 5 is stored as null. */
    suspend fun setPriority(id: String, priority: Int) {
        val value = priority.coerceIn(PRIORITY_MIN, PRIORITY_MAX).takeIf { it != PRIORITY_DEFAULT }
        dao.get(id)?.let { dao.upsert(it.copy(priority = value)) }
    }

    /** Whether a finished series should come back to Watching when new episodes are announced. */
    suspend fun setFollowNewEpisodes(id: String, follow: Boolean) {
        dao.get(id)?.let { dao.upsert(it.copy(followNewEpisodes = follow)) }
    }

    /** Series progress: the last episode watched, or null to clear it. */
    suspend fun setProgress(id: String, season: Int?, episode: Int?) {
        dao.get(id)?.let {
            dao.upsert(
                it.copy(
                    watchedSeason = season,
                    watchedEpisode = episode.takeIf { season != null },
                    updatedAt = System.currentTimeMillis(),
                )
            )
        }
    }

    suspend fun setStatus(id: String, status: Status) {
        dao.get(id)?.let { dao.upsert(it.copy(status = status.name, updatedAt = System.currentTimeMillis())) }
        refreshWidget()
    }

    suspend fun setRating(id: String, rating: Int?) {
        dao.get(id)?.let { dao.upsert(it.copy(rating = rating)) }
    }

    suspend fun remove(id: String) {
        dao.delete(id)
        dao.removeFromAllCollections(id)
        refreshWidget()
    }

    suspend fun updateRelease(id: String, info: ReleaseInfo) {
        dao.get(id)?.let {
            dao.upsert(
                it.copy(
                    releaseDate = info.releaseDate ?: it.releaseDate,
                    nextEpisodeDate = info.nextEpisodeDate,
                    nextEpisodeLabel = info.nextEpisodeLabel,
                )
            )
        }
    }

    suspend fun markNotified(id: String, tag: String) {
        dao.get(id)?.let { dao.upsert(it.copy(notifiedFor = tag)) }
    }

    // ---- Collections ----

    suspend fun createCollection(name: String): Long =
        dao.insertCollection(CollectionEntity(name = name.trim(), createdAt = System.currentTimeMillis()))

    suspend fun renameCollection(id: Long, name: String) = dao.renameCollection(id, name.trim())

    suspend fun setCollectionCover(id: Long, itemId: String?) = dao.setCollectionCover(id, itemId)

    suspend fun deleteCollection(id: Long) {
        dao.clearCollection(id)
        dao.deleteCollection(id)
    }

    suspend fun addToCollection(collectionId: Long, itemId: String) =
        dao.addToCollection(CollectionItem(collectionId, itemId))

    /**
     * Adds several titles to a collection at once. Titles not in the library yet are saved as
     * "To watch/play" first, since a collection only holds library items.
     */
    suspend fun addAllToCollection(collectionId: Long, summaries: Collection<MediaSummary>) {
        summaries.forEach { summary ->
            if (dao.get(summary.key) == null) save(summary, Status.WANT)
            dao.addToCollection(CollectionItem(collectionId, summary.key))
        }
    }

    suspend fun removeFromCollection(collectionId: Long, itemId: String) =
        dao.removeFromCollection(collectionId, itemId)

    suspend fun refreshWidget() {
        runCatching { UpNextWidget().updateAll(context) }
        runCatching { NextUpWidget().updateAll(context) }
    }
}
