package com.promptphotos.app.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaItemDao {
    @Query("SELECT * FROM media_item")
    fun all(): List<MediaItemEntity>

    @Query("SELECT COUNT(*) FROM media_item WHERE indexedAt > 0")
    fun indexedCount(): Int

    @Upsert
    fun upsert(items: List<MediaItemEntity>)

    /** Call with at most ~500 uris; SQLite limits the number of query parameters. */
    @Query("DELETE FROM media_item WHERE uri IN (:uris)")
    fun deleteChunk(uris: List<String>)

    @Query("DELETE FROM media_item")
    fun clear()
}

data class AlbumSummary(
    val id: Long,
    val name: String,
    val description: String,
    val updatedAt: Long,
)

@Dao
interface AlbumDao {
    @Query("SELECT id, name, description, updatedAt FROM album ORDER BY updatedAt DESC")
    fun observeAlbums(): Flow<List<AlbumSummary>>

    @Query("SELECT * FROM album_media ORDER BY addedAt DESC")
    fun observeLinks(): Flow<List<AlbumMediaEntity>>

    @Query("SELECT * FROM album WHERE id = :id")
    suspend fun get(id: Long): AlbumEntity?

    @Insert
    suspend fun insert(album: AlbumEntity): Long

    @Query("UPDATE album SET name = :name, updatedAt = :now WHERE id = :id")
    suspend fun rename(id: Long, name: String, now: Long)

    @Query("UPDATE album SET updatedAt = :now WHERE id = :id")
    suspend fun touch(id: Long, now: Long)

    @Query("DELETE FROM album WHERE id = :id")
    suspend fun delete(id: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addMedia(links: List<AlbumMediaEntity>)

    @Query("DELETE FROM album_media WHERE albumId = :albumId AND mediaUri IN (:uris)")
    suspend fun removeMedia(albumId: Long, uris: List<String>)

    @Query("SELECT mediaUri FROM album_media WHERE albumId = :albumId")
    suspend fun mediaOf(albumId: Long): List<String>
}

@Dao
interface HistoryDao {
    @Insert
    fun insertScan(s: ScanHistoryEntity): Long

    @Query("SELECT * FROM scan_history WHERE id = :id")
    fun scan(id: Long): ScanHistoryEntity?

    @Upsert
    fun updateScan(s: ScanHistoryEntity)

    /** A scan whose process was killed is still RUNNING; mark it so the UI is honest. */
    @Query("UPDATE scan_history SET status = 'INTERRUPTED' WHERE status = 'RUNNING' AND id != :currentId")
    fun markInterrupted(currentId: Long)

    @Query("SELECT * FROM scan_history ORDER BY startTime DESC LIMIT :limit")
    fun observeScans(limit: Int): Flow<List<ScanHistoryEntity>>

    @Insert
    suspend fun insertCleanup(e: CleanupEventEntity): Long

    @Query("SELECT * FROM cleanup_event ORDER BY createdAt DESC LIMIT :limit")
    fun observeCleanups(limit: Int): Flow<List<CleanupEventEntity>>

    @Query("DELETE FROM scan_history")
    fun clearScans()
}

@Database(
    entities = [
        MediaItemEntity::class, AlbumEntity::class, AlbumMediaEntity::class,
        ScanHistoryEntity::class, CleanupEventEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun media(): MediaItemDao
    abstract fun albums(): AlbumDao
    abstract fun history(): HistoryDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun get(ctx: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(ctx.applicationContext, AppDatabase::class.java, "photo_organiser.db")
                // Version 1 is the first Room schema. Future schema changes add Migration objects here;
                // v1.x data (JSON files) is imported once by LegacyImport.
                .build().also { instance = it }
        }
    }
}
