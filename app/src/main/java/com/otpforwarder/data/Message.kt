package com.otpforwarder.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class MessageStatus { PENDING, SENT, FAILED, IGNORED }

@Entity(
    tableName = "messages",
    indices = [Index(value = ["sender", "body", "timestamp"], unique = true)],
)
data class Message(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sender: String,
    val body: String,
    val timestamp: Long,
    val status: MessageStatus,
    val attemptCount: Int = 0,
    val lastError: String? = null,
)
