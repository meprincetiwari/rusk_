package com.example.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RuskDao {
    // Network connections
    @Query("SELECT * FROM network_connections ORDER BY name COLLATE NOCASE ASC")
    fun observeConnections(): Flow<List<NetworkConnectionEntity>>

    @Query("SELECT * FROM network_connections ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAllConnections(): List<NetworkConnectionEntity>

    @Query("SELECT * FROM network_connections WHERE id = :id LIMIT 1")
    suspend fun getConnectionById(id: String): NetworkConnectionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConnection(entity: NetworkConnectionEntity)

    @Query("DELETE FROM network_connections WHERE id = :id")
    suspend fun deleteConnection(id: String)

    // SSH host keys (TOFU)
    @Query("SELECT * FROM ssh_host_keys ORDER BY trustedAtMs DESC")
    fun observeHostKeys(): Flow<List<HostKeyEntity>>

    @Query("SELECT * FROM ssh_host_keys WHERE hostPort = :hostPort LIMIT 1")
    suspend fun getHostKey(hostPort: String): HostKeyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHostKey(entity: HostKeyEntity)

    @Query("DELETE FROM ssh_host_keys WHERE hostPort = :hostPort")
    suspend fun deleteHostKey(hostPort: String)

    // Transfer tasks
    @Query("SELECT * FROM transfer_tasks ORDER BY createdAtMs DESC")
    fun observeTransfers(): Flow<List<TransferTaskEntity>>

    @Query("SELECT * FROM transfer_tasks WHERE id = :id LIMIT 1")
    suspend fun getTransfer(id: String): TransferTaskEntity?

    @Query("SELECT * FROM transfer_tasks WHERE status IN ('RUNNING', 'CONNECTING', 'RECONNECTING', 'VERIFYING', 'QUEUED')")
    suspend fun getActiveOrQueuedTransfers(): List<TransferTaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransfer(task: TransferTaskEntity)

    @Query("DELETE FROM transfer_tasks WHERE id = :id")
    suspend fun deleteTransfer(id: String)

    @Query("DELETE FROM transfer_tasks WHERE status IN ('COMPLETED', 'FAILED', 'CANCELLED')")
    suspend fun clearFinishedTransfers()

    // Trash
    @Query("SELECT * FROM trash_entries ORDER BY deletedAtMs DESC")
    fun observeTrash(): Flow<List<TrashEntryEntity>>

    @Query("SELECT * FROM trash_entries WHERE deletedAtMs < :cutoffMs")
    suspend fun getExpiredTrash(cutoffMs: Long): List<TrashEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrashEntry(entry: TrashEntryEntity)

    @Query("DELETE FROM trash_entries WHERE id = :id")
    suspend fun deleteTrashEntry(id: String)

    @Query("DELETE FROM trash_entries")
    suspend fun clearTrashEntries()

    // Bookmarks
    @Query("SELECT * FROM bookmarks ORDER BY createdAtMs DESC")
    fun observeBookmarks(): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookmark(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE uri = :uri")
    suspend fun deleteBookmark(uri: String)

    // Recents
    @Query("SELECT * FROM recent_entries ORDER BY accessedAtMs DESC LIMIT 50")
    fun observeRecents(): Flow<List<RecentEntryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecent(entry: RecentEntryEntity)

    @Query("DELETE FROM recent_entries")
    suspend fun clearRecents()

    // SAF grants
    @Query("SELECT * FROM saf_grants ORDER BY grantedAtMs DESC")
    fun observeSafGrants(): Flow<List<SafGrantEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSafGrant(grant: SafGrantEntity)

    @Query("DELETE FROM saf_grants WHERE treeUri = :treeUri")
    suspend fun deleteSafGrant(treeUri: String)

    // Per-location preferences
    @Query("SELECT * FROM location_preferences WHERE locationKey = :key LIMIT 1")
    suspend fun getLocationPreference(key: String): LocationPreferenceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLocationPreference(pref: LocationPreferenceEntity)

    // File index
    @Query("SELECT * FROM file_index WHERE nameLower LIKE '%' || :queryLower || '%' ORDER BY isDirectory DESC, nameLower ASC LIMIT :limit")
    suspend fun searchIndex(queryLower: String, limit: Int = 250): List<FileIndexEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertIndexBatch(entries: List<FileIndexEntity>)

    @Query("DELETE FROM file_index")
    suspend fun clearIndex()
}
