package com.personal.shelf.data.local

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.personal.shelf.model.MediaSummary
import com.personal.shelf.model.MediaType
import com.personal.shelf.model.PRIORITY_DEFAULT
import com.personal.shelf.model.Status
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "items")
data class SavedItem(
    /** "MOVIE:603", "SERIES:1399", "GAME:1942" */
    @PrimaryKey val id: String,
    val type: String,
    val sourceId: String,
    val title: String,
    val year: String?,
    val posterUrl: String?,
    val releaseDate: String?,
    val status: String,
    /** 1–5 stars, null when unrated. */
    val rating: Int?,
    val addedAt: Long,
    val updatedAt: Long,
    val nextEpisodeDate: String?,
    val nextEpisodeLabel: String?,
    /** Tag of the last reminder sent, so each release only notifies once. */
    val notifiedFor: String?,
    /** Series progress: the last episode watched (season and episode number). Added in version 2. */
    val watchedSeason: Int? = null,
    val watchedEpisode: Int? = null,
    /** To watch/play priority, 1–10 (see [PRIORITY_DEFAULT]); null means the default 5. Added in version 3. */
    val priority: Int? = null,
    /** A finished series you asked to hear about when new episodes are announced. Added in version 3. */
    @ColumnInfo(defaultValue = "0") val followNewEpisodes: Boolean = false,
    /**
     * When you finished it (epoch millis), set on moving to Watched/Played and editable on the details
     * page; drives the month-by-month history. Added in version 5 (older finished items got their
     * last-changed time).
     */
    val completedAt: Long? = null,
)

// Kept outside the entity so Room never mistakes them for columns.
val SavedItem.mediaType: MediaType
    get() = runCatching { MediaType.valueOf(type) }.getOrDefault(MediaType.MOVIE)

val SavedItem.statusValue: Status
    get() = runCatching { Status.valueOf(status) }.getOrDefault(Status.WANT)

val SavedItem.priorityValue: Int
    get() = priority ?: PRIORITY_DEFAULT

fun SavedItem.toSummary() = MediaSummary(mediaType, sourceId, title, year, posterUrl, releaseDate)

@Entity(tableName = "collections")
data class CollectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
    /** The item whose poster is the collection's cover; null means its first item. Added in version 3. */
    val coverItemId: String? = null,
)

@Entity(tableName = "collection_items", primaryKeys = ["collectionId", "itemId"])
data class CollectionItem(
    val collectionId: Long,
    val itemId: String,
    /** The section of the collection it's filed under; null = not in a section. Added in version 5. */
    val sectionId: Long? = null,
)

/** A named group inside a collection ("Phase 1", "Must see"…). Added in version 5. */
@Entity(tableName = "collection_sections")
data class CollectionSection(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val collectionId: Long,
    val name: String,
    /** Sections are shown in this order (the order they were made in). */
    val position: Int,
)

/** A collection's item together with the section it's filed under. */
data class CollectionMember(
    @Embedded val item: SavedItem,
    val sectionId: Long?,
)

data class CollectionWithCount(
    val id: Long,
    val name: String,
    val count: Int,
    /** The chosen cover's poster, or the first item's. */
    val coverUrl: String?,
)

@Dao
interface LibraryDao {
    @Query("SELECT * FROM items ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<SavedItem>>

    @Query("SELECT * FROM items ORDER BY updatedAt DESC")
    suspend fun getAll(): List<SavedItem>

    @Query("SELECT * FROM items WHERE id = :id")
    fun observe(id: String): Flow<SavedItem?>

    @Query("SELECT * FROM items WHERE id = :id")
    suspend fun get(id: String): SavedItem?

    @Upsert
    suspend fun upsert(item: SavedItem)

    @Query("DELETE FROM items WHERE id = :id")
    suspend fun delete(id: String)

    // ---- Collections ----

    // Collection items keep the order they were added in (SQLite's rowid), so "first item" is stable.
    @Query(
        "SELECT c.id AS id, c.name AS name, " +
            "(SELECT COUNT(*) FROM collection_items ci JOIN items i ON i.id = ci.itemId " +
            "WHERE ci.collectionId = c.id) AS count, " +
            "COALESCE(" +
            "(SELECT i.posterUrl FROM collection_items ci JOIN items i ON i.id = ci.itemId " +
            "WHERE ci.collectionId = c.id AND ci.itemId = c.coverItemId), " +
            "(SELECT i.posterUrl FROM collection_items ci JOIN items i ON i.id = ci.itemId " +
            "WHERE ci.collectionId = c.id AND i.posterUrl IS NOT NULL ORDER BY ci.rowid LIMIT 1)" +
            ") AS coverUrl " +
            "FROM collections c ORDER BY c.createdAt"
    )
    fun observeCollections(): Flow<List<CollectionWithCount>>

    @Query("SELECT * FROM collections WHERE id = :id")
    fun observeCollection(id: Long): Flow<CollectionEntity?>

    @Query("SELECT * FROM collections ORDER BY createdAt")
    suspend fun getCollections(): List<CollectionEntity>

    @Query("SELECT * FROM collection_items")
    suspend fun getCollectionItems(): List<CollectionItem>

    @Insert
    suspend fun insertCollection(collection: CollectionEntity): Long

    @Query("UPDATE collections SET name = :name WHERE id = :id")
    suspend fun renameCollection(id: Long, name: String)

    @Query("UPDATE collections SET coverItemId = :itemId WHERE id = :id")
    suspend fun setCollectionCover(id: Long, itemId: String?)

    @Query("DELETE FROM collections WHERE id = :id")
    suspend fun deleteCollection(id: Long)

    @Query("DELETE FROM collection_items WHERE collectionId = :id")
    suspend fun clearCollection(id: Long)

    @Query(
        "SELECT items.* FROM items INNER JOIN collection_items ON items.id = collection_items.itemId " +
            "WHERE collection_items.collectionId = :id ORDER BY collection_items.rowid"
    )
    fun observeCollectionItems(id: Long): Flow<List<SavedItem>>

    @Query(
        "SELECT items.*, collection_items.sectionId AS sectionId FROM items " +
            "INNER JOIN collection_items ON items.id = collection_items.itemId " +
            "WHERE collection_items.collectionId = :id ORDER BY collection_items.rowid"
    )
    fun observeCollectionMembers(id: Long): Flow<List<CollectionMember>>

    @Query("UPDATE collection_items SET sectionId = :sectionId WHERE collectionId = :collectionId AND itemId = :itemId")
    suspend fun setItemSection(collectionId: Long, itemId: String, sectionId: Long?)

    // ---- Collection sections ----

    @Query("SELECT * FROM collection_sections WHERE collectionId = :collectionId ORDER BY position, id")
    fun observeSections(collectionId: Long): Flow<List<CollectionSection>>

    @Query("SELECT * FROM collection_sections ORDER BY collectionId, position, id")
    suspend fun getSections(): List<CollectionSection>

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM collection_sections WHERE collectionId = :collectionId")
    suspend fun nextSectionPosition(collectionId: Long): Int

    @Insert
    suspend fun insertSection(section: CollectionSection): Long

    @Query("UPDATE collection_sections SET name = :name WHERE id = :id")
    suspend fun renameSection(id: Long, name: String)

    @Query("DELETE FROM collection_sections WHERE id = :id")
    suspend fun deleteSection(id: Long)

    /** Items of a deleted section stay in the collection, just without a section. */
    @Query("UPDATE collection_items SET sectionId = NULL WHERE sectionId = :sectionId")
    suspend fun clearSection(sectionId: Long)

    @Query("DELETE FROM collection_sections WHERE collectionId = :collectionId")
    suspend fun deleteSectionsOf(collectionId: Long)

    @Query("SELECT collectionId FROM collection_items WHERE itemId = :itemId")
    fun observeMembership(itemId: String): Flow<List<Long>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addToCollection(item: CollectionItem)

    @Query("DELETE FROM collection_items WHERE collectionId = :collectionId AND itemId = :itemId")
    suspend fun removeFromCollection(collectionId: Long, itemId: String)

    @Query("DELETE FROM collection_items WHERE itemId = :itemId")
    suspend fun removeFromAllCollections(itemId: String)
}

@Database(
    entities = [SavedItem::class, CollectionEntity::class, CollectionItem::class, CollectionSection::class],
    version = 5,
    exportSchema = true,
)
abstract class ShelfDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao
}

/**
 * Version 1 → 2: adds series progress ("watched up to S2E5"). Both columns are nullable with no
 * default, matching how Room declares `Int?` fields, and existing rows keep everything they had.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `items` ADD COLUMN `watchedSeason` INTEGER")
        db.execSQL("ALTER TABLE `items` ADD COLUMN `watchedEpisode` INTEGER")
    }
}

/**
 * Version 2 → 3: to watch/play priority, "tell me about new episodes" for finished series, and a
 * chosen collection cover. Only adds columns; existing rows get null / false and keep everything else.
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `items` ADD COLUMN `priority` INTEGER")
        db.execSQL("ALTER TABLE `items` ADD COLUMN `followNewEpisodes` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `collections` ADD COLUMN `coverItemId` TEXT")
    }
}

/**
 * Version 3 → 4 changes data only, not tables:
 * - Books were removed from the app, so saved book items and their collection memberships are deleted.
 * - Priority went from three levels (1 high, 0 normal, -1 low) to 1–10 with 5 as the default (stored
 *   as null): high becomes 8, low becomes 3.
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DELETE FROM `collection_items` WHERE `itemId` IN (SELECT `id` FROM `items` WHERE `type` = 'BOOK')")
        db.execSQL("UPDATE `collections` SET `coverItemId` = NULL WHERE `coverItemId` LIKE 'BOOK:%'")
        db.execSQL("DELETE FROM `items` WHERE `type` = 'BOOK'")
        db.execSQL(
            "UPDATE `items` SET `priority` = CASE `priority` WHEN 1 THEN 8 WHEN -1 THEN 3 ELSE NULL END " +
                "WHERE `priority` IS NOT NULL"
        )
    }
}

/**
 * Version 4 → 5: completion dates (for the history), and sections inside collections.
 * - `items.completedAt`: titles already marked as watched/played get their last-changed time as a
 *   best guess (editable on the details page).
 * - `collection_items.sectionId`: null for every existing membership (no section).
 * - New `collection_sections` table.
 * Nothing existing is removed or changed.
 */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `items` ADD COLUMN `completedAt` INTEGER")
        db.execSQL("UPDATE `items` SET `completedAt` = `updatedAt` WHERE `status` = 'DONE'")
        db.execSQL("ALTER TABLE `collection_items` ADD COLUMN `sectionId` INTEGER")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `collection_sections` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`collectionId` INTEGER NOT NULL, `name` TEXT NOT NULL, `position` INTEGER NOT NULL)"
        )
    }
}
