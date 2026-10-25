package com.personal.shelf.data.local

import androidx.room.Dao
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
import com.personal.shelf.model.Status
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "items")
data class SavedItem(
    /** "MOVIE:603", "GAME:1942", "BOOK:OL45804W" */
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
)

// Kept outside the entity so Room never mistakes them for columns.
val SavedItem.mediaType: MediaType
    get() = runCatching { MediaType.valueOf(type) }.getOrDefault(MediaType.MOVIE)

val SavedItem.statusValue: Status
    get() = runCatching { Status.valueOf(status) }.getOrDefault(Status.WANT)

fun SavedItem.toSummary() = MediaSummary(mediaType, sourceId, title, year, posterUrl, releaseDate)

@Entity(tableName = "collections")
data class CollectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
)

@Entity(tableName = "collection_items", primaryKeys = ["collectionId", "itemId"])
data class CollectionItem(
    val collectionId: Long,
    val itemId: String,
)

data class CollectionWithCount(
    val id: Long,
    val name: String,
    val count: Int,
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

    @Query(
        "SELECT c.id AS id, c.name AS name, COUNT(ci.itemId) AS count FROM collections c " +
            "LEFT JOIN collection_items ci ON c.id = ci.collectionId GROUP BY c.id ORDER BY c.createdAt"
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

    @Query("DELETE FROM collections WHERE id = :id")
    suspend fun deleteCollection(id: Long)

    @Query("DELETE FROM collection_items WHERE collectionId = :id")
    suspend fun clearCollection(id: Long)

    @Query(
        "SELECT items.* FROM items INNER JOIN collection_items ON items.id = collection_items.itemId " +
            "WHERE collection_items.collectionId = :id ORDER BY items.updatedAt DESC"
    )
    fun observeCollectionItems(id: Long): Flow<List<SavedItem>>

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
    entities = [SavedItem::class, CollectionEntity::class, CollectionItem::class],
    version = 2,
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
