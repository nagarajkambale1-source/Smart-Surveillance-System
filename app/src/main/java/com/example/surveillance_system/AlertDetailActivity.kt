package com.example.surveillance_system

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.surveillance_system.data.AlertEntity
import com.example.surveillance_system.data.SmartGuardDatabaseHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class AlertDetailActivity : AppCompatActivity() {

    private lateinit var btnBackDetail: Button
    private lateinit var ivDetailImage: ImageView
    private lateinit var progressBarDetailImage: ProgressBar
    private lateinit var tvDetailLocation: TextView
    private lateinit var tvDetailEventId: TextView
    private lateinit var tvDetailTimestamp: TextView
    private lateinit var tvDetailStatus: TextView
    private lateinit var btnOpenLiveCamera: Button
    private lateinit var btnToggleReadStatus: Button
    private lateinit var btnDeleteScreenshot: Button

    private var currentEventId: String = ""
    private var currentAlert: AlertEntity? = null

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_alert_detail)

        btnBackDetail = findViewById(R.id.btnBackDetail)
        ivDetailImage = findViewById(R.id.ivDetailImage)
        progressBarDetailImage = findViewById(R.id.progressBarDetailImage)
        tvDetailLocation = findViewById(R.id.tvDetailLocation)
        tvDetailEventId = findViewById(R.id.tvDetailEventId)
        tvDetailTimestamp = findViewById(R.id.tvDetailTimestamp)
        tvDetailStatus = findViewById(R.id.tvDetailStatus)
        btnOpenLiveCamera = findViewById(R.id.btnOpenLiveCamera)
        btnToggleReadStatus = findViewById(R.id.btnToggleReadStatus)
        btnDeleteScreenshot = findViewById(R.id.btnDeleteScreenshot)

        currentEventId = intent.getStringExtra("event_id") ?: ""

        btnBackDetail.setOnClickListener {
            finish()
        }

        btnToggleReadStatus.setOnClickListener {
            toggleReadStatus()
        }

        btnDeleteScreenshot.setOnClickListener {
            confirmAndDeleteScreenshot()
        }

        btnOpenLiveCamera.setOnClickListener {
            val alert = currentAlert
            val intent = Intent(this, CameraMonitorActivity::class.java).apply {
                putExtra("camera_id", alert?.cameraId ?: "front")
                putExtra("camera_name", alert?.cameraName ?: "Main Camera")
            }
            startActivity(intent)
        }

        if (currentEventId.isNotEmpty()) {
            loadAlertDetails()
        } else {
            Toast.makeText(this, "Alert event ID missing", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun loadAlertDetails() {
        val dbHelper = SmartGuardDatabaseHelper.getInstance(this)

        lifecycleScope.launch {
            currentAlert = withContext(Dispatchers.IO) {
                dbHelper.getAlertById(currentEventId)
            }

            val alert = currentAlert
            if (alert != null) {
                tvDetailLocation.text = "Location: ${alert.cameraName ?: "Main Camera"}"
                tvDetailEventId.text = "Event ID: ${alert.eventId}"
                tvDetailTimestamp.text = "Date & Time: ${alert.dateText}"

                // Automatically mark as read when opened
                if (!alert.isRead) {
                    withContext(Dispatchers.IO) {
                        dbHelper.updateReadStatus(alert.eventId, true)
                        syncReadStatusWithBackend(alert.eventId, true)
                    }
                    currentAlert = alert.copy(isRead = true)
                }

                updateStatusUI()
                loadCapturedImage(alert.eventId)
            } else {
                tvDetailLocation.text = "Location: Main Camera"
                tvDetailEventId.text = "Event ID: $currentEventId"
                tvDetailTimestamp.text = "Date & Time: --"
                loadCapturedImage(currentEventId)
            }
        }
    }

    private fun updateStatusUI() {
        val isRead = currentAlert?.isRead ?: true
        if (isRead) {
            tvDetailStatus.text = "Status: READ"
            btnToggleReadStatus.text = "Mark as Unread"
        } else {
            tvDetailStatus.text = "Status: UNREAD"
            btnToggleReadStatus.text = "Mark as Read"
        }
    }

    private fun toggleReadStatus() {
        val alert = currentAlert ?: return
        val newReadState = !alert.isRead

        lifecycleScope.launch {
            val dbHelper = SmartGuardDatabaseHelper.getInstance(this@AlertDetailActivity)
            withContext(Dispatchers.IO) {
                dbHelper.updateReadStatus(alert.eventId, newReadState)
                syncReadStatusWithBackend(alert.eventId, newReadState)
            }
            currentAlert = alert.copy(isRead = newReadState)
            updateStatusUI()
            Toast.makeText(
                this@AlertDetailActivity,
                if (newReadState) "Marked as Read" else "Marked as Unread",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun confirmAndDeleteScreenshot() {
        if (currentEventId.isEmpty()) return

        AlertDialog.Builder(this)
            .setTitle("Delete Screenshot & Alert")
            .setMessage("Are you sure you want to delete this screenshot and its alert record?")
            .setPositiveButton("Delete") { dialog, _ ->
                dialog.dismiss()
                executeDeleteAlert()
            }
            .setNegativeButton("Cancel") { dialog, _ ->
                dialog.dismiss()
            }
            .show()
    }

    private fun executeDeleteAlert() {
        val prefs = getSharedPreferences("SmartGuardSettings", Context.MODE_PRIVATE)
        val savedIp = prefs.getString("server_ip", "10.20.21.10") ?: "10.20.21.10"
        val serverUrl = if (savedIp.startsWith("http")) savedIp else "http://$savedIp:5000"
        val regToken = prefs.getString("registration_token", "") ?: ""

        progressBarDetailImage.visibility = View.VISIBLE
        btnDeleteScreenshot.isEnabled = false

        lifecycleScope.launch {
            val deleteSuccess = withContext(Dispatchers.IO) {
                try {
                    val requestBuilder = Request.Builder()
                        .url("$serverUrl/api/unknown_alerts/$currentEventId")
                        .delete()

                    if (regToken.isNotEmpty()) {
                        requestBuilder.addHeader("Authorization", "Bearer $regToken")
                    }

                    client.newCall(requestBuilder.build()).execute().use { response ->
                        response.isSuccessful
                    }
                } catch (e: Exception) {
                    false
                }
            }

            progressBarDetailImage.visibility = View.GONE
            btnDeleteScreenshot.isEnabled = true

            if (deleteSuccess) {
                withContext(Dispatchers.IO) {
                    val dbHelper = SmartGuardDatabaseHelper.getInstance(this@AlertDetailActivity)
                    dbHelper.deleteAlert(currentEventId)
                }
                Toast.makeText(this@AlertDetailActivity, "Screenshot and alert deleted successfully", Toast.LENGTH_SHORT).show()
                setResult(RESULT_OK)
                finish()
            } else {
                Toast.makeText(this@AlertDetailActivity, "Failed to delete screenshot. Check server connection.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun loadCapturedImage(eventId: String) {
        val prefs = getSharedPreferences("SmartGuardSettings", Context.MODE_PRIVATE)
        val savedIp = prefs.getString("server_ip", "10.20.21.10") ?: "10.20.21.10"
        val serverUrl = if (savedIp.startsWith("http")) savedIp else "http://$savedIp:5000"
        val regToken = prefs.getString("registration_token", "") ?: ""

        progressBarDetailImage.visibility = View.VISIBLE

        lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                try {
                    val requestBuilder = Request.Builder()
                        .url("$serverUrl/api/unknown_alerts/$eventId/image")
                        .header("Cache-Control", "no-cache, no-store")
                        .get()

                    if (regToken.isNotEmpty()) {
                        requestBuilder.addHeader("Authorization", "Bearer $regToken")
                    }

                    client.newCall(requestBuilder.build()).execute().use { response ->
                        if (!response.isSuccessful) return@use null
                        val bytes = response.body?.bytes() ?: return@use null
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    }
                } catch (e: Exception) {
                    null
                }
            }

            progressBarDetailImage.visibility = View.GONE
            if (bitmap != null) {
                ivDetailImage.setImageBitmap(bitmap)
            } else {
                ivDetailImage.setImageResource(R.drawable.ic_sg_shield_logo)
            }
        }
    }

    private suspend fun syncReadStatusWithBackend(eventId: String, isRead: Boolean) {
        val prefs = getSharedPreferences("SmartGuardSettings", Context.MODE_PRIVATE)
        val savedIp = prefs.getString("server_ip", "10.20.21.10") ?: "10.20.21.10"
        val serverUrl = if (savedIp.startsWith("http")) savedIp else "http://$savedIp:5000"
        val regToken = prefs.getString("registration_token", "") ?: ""

        try {
            val jsonBody = JSONObject().put("is_read", isRead).toString()
            val requestBody = jsonBody.toRequestBody("application/json".toMediaTypeOrNull())

            val requestBuilder = Request.Builder()
                .url("$serverUrl/api/unknown_alerts/$eventId")
                .patch(requestBody)

            if (regToken.isNotEmpty()) {
                requestBuilder.addHeader("Authorization", "Bearer $regToken")
            }

            client.newCall(requestBuilder.build()).execute().close()
        } catch (e: Exception) {
            // Ignore offline patch sync error
        }
    }
}
