package com.otpforwarder.data

import kotlinx.coroutines.flow.Flow

class MessageRepository(private val dao: MessageDao) {

    suspend fun recordIfNew(
        sender: String,
        body: String,
        timestamp: Long,
        status: MessageStatus,
    ): Long = dao.insert(
        Message(sender = sender, body = body, timestamp = timestamp, status = status),
    )

    suspend fun pending(): List<Message> = dao.pendingOrFailed()

    suspend fun markSent(id: Long) =
        dao.updateStatus(id, MessageStatus.SENT, null, attemptDelta = 0)

    suspend fun markFailed(id: Long, error: String) =
        dao.updateStatus(id, MessageStatus.FAILED, error, attemptDelta = 1)

    fun observeAll(): Flow<List<Message>> = dao.observeAll()
}
