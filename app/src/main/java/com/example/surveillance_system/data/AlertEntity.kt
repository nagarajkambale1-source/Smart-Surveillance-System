package com.example.surveillance_system.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "unknown_alerts")
data class AlertEntity(
    @PrimaryKey val eventId: String,
    val title: String,
    val timestamp: Long,
    val dateText: String,
    val isRead: Boolean = false,
    val imageUrl: String? = null,
    val cameraId: String? = null,
    val cameraName: String? = null
)
