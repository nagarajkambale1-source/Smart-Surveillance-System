package com.example.surveillance_system.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class SmartGuardDatabaseHelper(context: Context) : SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        private const val DATABASE_NAME = "smart_guard_alerts.db"
        private const val DATABASE_VERSION = 1

        const val TABLE_ALERTS = "unknown_alerts"
        const val COLUMN_EVENT_ID = "eventId"
        const val COLUMN_TITLE = "title"
        const val COLUMN_TIMESTAMP = "timestamp"
        const val COLUMN_DATE_TEXT = "dateText"
        const val COLUMN_IS_READ = "isRead"
        const val COLUMN_IMAGE_URL = "imageUrl"

        @Volatile
        private var instance: SmartGuardDatabaseHelper? = null

        fun getInstance(context: Context): SmartGuardDatabaseHelper {
            return instance ?: synchronized(this) {
                instance ?: SmartGuardDatabaseHelper(context.applicationContext).also { instance = it }
            }
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        val createTableQuery = """
            CREATE TABLE $TABLE_ALERTS (
                $COLUMN_EVENT_ID TEXT PRIMARY KEY,
                $COLUMN_TITLE TEXT NOT NULL,
                $COLUMN_TIMESTAMP INTEGER NOT NULL,
                $COLUMN_DATE_TEXT TEXT NOT NULL,
                $COLUMN_IS_READ INTEGER NOT NULL DEFAULT 0,
                $COLUMN_IMAGE_URL TEXT
            )
        """.trimIndent()
        db.execSQL(createTableQuery)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE_ALERTS")
        onCreate(db)
    }

    fun getAllAlerts(): List<AlertEntity> {
        val list = mutableListOf<AlertEntity>()
        val db = readableDatabase
        val cursor = db.query(
            TABLE_ALERTS,
            null,
            null,
            null,
            null,
            null,
            "$COLUMN_TIMESTAMP DESC"
        )
        cursor.use { c ->
            val idIndex = c.getColumnIndexOrThrow(COLUMN_EVENT_ID)
            val titleIndex = c.getColumnIndexOrThrow(COLUMN_TITLE)
            val tsIndex = c.getColumnIndexOrThrow(COLUMN_TIMESTAMP)
            val dateIndex = c.getColumnIndexOrThrow(COLUMN_DATE_TEXT)
            val readIndex = c.getColumnIndexOrThrow(COLUMN_IS_READ)
            val imgIndex = c.getColumnIndexOrThrow(COLUMN_IMAGE_URL)

            while (c.moveToNext()) {
                list.add(
                    AlertEntity(
                        eventId = c.getString(idIndex),
                        title = c.getString(titleIndex),
                        timestamp = c.getLong(tsIndex),
                        dateText = c.getString(dateIndex),
                        isRead = c.getInt(readIndex) == 1,
                        imageUrl = if (c.isNull(imgIndex)) null else c.getString(imgIndex)
                    )
                )
            }
        }
        return list
    }

    fun getUnreadAlerts(): List<AlertEntity> {
        return getAllAlerts().filter { !it.isRead }
    }

    fun getAlertById(eventId: String): AlertEntity? {
        val db = readableDatabase
        val cursor = db.query(
            TABLE_ALERTS,
            null,
            "$COLUMN_EVENT_ID = ?",
            arrayOf(eventId),
            null,
            null,
            null,
            "1"
        )
        cursor.use { c ->
            if (c.moveToFirst()) {
                val idIndex = c.getColumnIndexOrThrow(COLUMN_EVENT_ID)
                val titleIndex = c.getColumnIndexOrThrow(COLUMN_TITLE)
                val tsIndex = c.getColumnIndexOrThrow(COLUMN_TIMESTAMP)
                val dateIndex = c.getColumnIndexOrThrow(COLUMN_DATE_TEXT)
                val readIndex = c.getColumnIndexOrThrow(COLUMN_IS_READ)
                val imgIndex = c.getColumnIndexOrThrow(COLUMN_IMAGE_URL)

                return AlertEntity(
                    eventId = c.getString(idIndex),
                    title = c.getString(titleIndex),
                    timestamp = c.getLong(tsIndex),
                    dateText = c.getString(dateIndex),
                    isRead = c.getInt(readIndex) == 1,
                    imageUrl = if (c.isNull(imgIndex)) null else c.getString(imgIndex)
                )
            }
        }
        return null
    }

    fun insertOrUpdate(alert: AlertEntity) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put(COLUMN_EVENT_ID, alert.eventId)
            put(COLUMN_TITLE, alert.title)
            put(COLUMN_TIMESTAMP, alert.timestamp)
            put(COLUMN_DATE_TEXT, alert.dateText)
            put(COLUMN_IS_READ, if (alert.isRead) 1 else 0)
            put(COLUMN_IMAGE_URL, alert.imageUrl)
        }
        db.insertWithOnConflict(TABLE_ALERTS, null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun updateReadStatus(eventId: String, isRead: Boolean) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put(COLUMN_IS_READ, if (isRead) 1 else 0)
        }
        db.update(TABLE_ALERTS, values, "$COLUMN_EVENT_ID = ?", arrayOf(eventId))
    }

    fun markAllAsRead() {
        val db = writableDatabase
        val values = ContentValues().apply {
            put(COLUMN_IS_READ, 1)
        }
        db.update(TABLE_ALERTS, values, null, null)
    }

    fun deleteAlert(eventId: String): Boolean {
        val db = writableDatabase
        val rows = db.delete(TABLE_ALERTS, "$COLUMN_EVENT_ID = ?", arrayOf(eventId))
        return rows > 0
    }
}
