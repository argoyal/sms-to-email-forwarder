package com.otpforwarder.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(message: Message): Long

    @Query("SELECT * FROM messages WHERE status = :status ORDER BY timestamp ASC")
    suspend fun byStatus(status: MessageStatus): List<Message>

    @Query("SELECT * FROM messages WHERE status IN ('PENDING','FAILED') ORDER BY timestamp ASC")
    suspend fun pendingOrFailed(): List<Message>

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun byId(id: Long): Message?

    @Query("UPDATE messages SET status = :status, lastError = :error, attemptCount = attemptCount + :attemptDelta WHERE id = :id")
    suspend fun updateStatus(id: Long, status: MessageStatus, error: String?, attemptDelta: Int)

    @Query("SELECT * FROM messages ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<Message>>
}
