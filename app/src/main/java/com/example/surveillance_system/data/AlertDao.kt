package com.example.surveillance_system.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface AlertDao {
    @Query("SELECT * FROM unknown_alerts ORDER BY timestamp DESC")
    suspend fun getAllAlerts(): List<AlertEntity>

    @Query("SELECT * FROM unknown_alerts WHERE isRead = 0 ORDER BY timestamp DESC")
    suspend fun getUnreadAlerts(): List<AlertEntity>

    @Query("SELECT * FROM unknown_alerts WHERE eventId = :eventId LIMIT 1")
    suspend fun getAlertById(eventId: String): AlertEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(alert: AlertEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(alerts: List<AlertEntity>)

    @Query("UPDATE unknown_alerts SET isRead = :isRead WHERE eventId = :eventId")
    suspend fun updateReadStatus(eventId: String, isRead: Boolean)

    @Query("UPDATE unknown_alerts SET isRead = 1")
    suspend fun markAllAsRead()
}
