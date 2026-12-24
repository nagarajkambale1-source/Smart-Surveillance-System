package com.example.surveillance_system

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.surveillance_system.data.AlertEntity
import com.example.surveillance_system.data.SmartGuardDatabaseHelper
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MyFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val prefs = getSharedPreferences("SmartGuardAuth", Context.MODE_PRIVATE)
        prefs.edit().putString("latest_fcm_token", token).apply()
        Log.i("FCM", "New FCM token saved.")
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)

        val data = remoteMessage.data
        val eventId = data["event_id"] ?: data["eventId"] ?: "evt_${System.currentTimeMillis()}"
        val timestamp = data["timestamp"]?.toLongOrNull() ?: System.currentTimeMillis()
        val cameraId = data["camera_id"] ?: data["cameraId"] ?: "front"
        val cameraName = data["camera_name"] ?: data["cameraName"] ?: "Main Camera"

        val title = remoteMessage.notification?.title 
            ?: data["title"] 
            ?: "UNKNOWN PERSON DETECTED"

        val dateFormat = SimpleDateFormat("MMM dd, yyyy · hh:mm a", Locale.getDefault())
        val dateText = dateFormat.format(Date(timestamp))

        val alert = AlertEntity(
            eventId = eventId,
            title = title,
            timestamp = timestamp,
            dateText = dateText,
            isRead = false,
            imageUrl = "$eventId/image",
            cameraId = cameraId,
            cameraName = cameraName
        )

        // Save to SQLite DB asynchronously on IO thread & prevent duplicate notification
        CoroutineScope(Dispatchers.IO).launch {
            val dbHelper = SmartGuardDatabaseHelper.getInstance(applicationContext)
            val existing = dbHelper.getAlertById(eventId)
            if (existing == null) {
                dbHelper.insertOrUpdate(alert)
                showNotification(eventId, title, "Location: $cameraName · $dateText")
            }
        }
    }

    private fun showNotification(eventId: String, title: String, message: String) {
        val channelId = "smart_guard_surveillance_alerts"
        val intent = Intent(this, AlertDetailActivity::class.java).apply {
            putExtra("event_id", eventId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            this, eventId.hashCode(), intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Surveillance Security Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifications when an unknown person is detected"
            }
            notificationManager.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText(message)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .build()

        // Use stable eventId.hashCode() to prevent duplicate notifications for the same event!
        notificationManager.notify(eventId.hashCode(), notification)
    }
}
