package com.example.surveillance_system

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.View
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.surveillance_system.data.CameraItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class CameraMonitorActivity : AppCompatActivity() {

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    private lateinit var btnBackCameraMonitor: ImageView
    private lateinit var tvCameraTitle: TextView
    private lateinit var tvCameraStatusSubtitle: TextView
    private lateinit var spinnerCameraSelect: Spinner
    private lateinit var webViewCameraMonitor: WebView
    private lateinit var tvLiveStreamBadge: TextView
    private lateinit var tvMonitorPersonCount: TextView
    private lateinit var layoutCameraError: LinearLayout
    private lateinit var tvCameraErrorMessage: TextView
    private lateinit var btnRetryCameraStream: Button
    private lateinit var btnCaptureSnapshot: Button
    private lateinit var btnViewCameraAlerts: Button

    private var currentCameraId: String = "front"
    private var currentCameraName: String = "Front Door"
    private var serverUrl: String = "http://10.20.21.10:5000"
    private val availableCameras = mutableListOf<CameraItem>()
    private var spinnerAdapter: ArrayAdapter<String>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_camera_monitor)

        btnBackCameraMonitor = findViewById(R.id.btnBackCameraMonitor)
        tvCameraTitle = findViewById(R.id.tvCameraTitle)
        tvCameraStatusSubtitle = findViewById(R.id.tvCameraStatusSubtitle)
        spinnerCameraSelect = findViewById(R.id.spinnerCameraSelect)
        webViewCameraMonitor = findViewById(R.id.webViewCameraMonitor)
        tvLiveStreamBadge = findViewById(R.id.tvLiveStreamBadge)
        tvMonitorPersonCount = findViewById(R.id.tvMonitorPersonCount)
        layoutCameraError = findViewById(R.id.layoutCameraError)
        tvCameraErrorMessage = findViewById(R.id.tvCameraErrorMessage)
        btnRetryCameraStream = findViewById(R.id.btnRetryCameraStream)
        btnCaptureSnapshot = findViewById(R.id.btnCaptureSnapshot)
        btnViewCameraAlerts = findViewById(R.id.btnViewCameraAlerts)

        currentCameraId = intent.getStringExtra("camera_id") ?: "front"
        currentCameraName = intent.getStringExtra("camera_name") ?: "Front Door"

        tvCameraTitle.text = currentCameraName

        btnBackCameraMonitor.setOnClickListener {
            finish()
        }

        btnRetryCameraStream.setOnClickListener {
            layoutCameraError.visibility = View.GONE
            loadStreamForCamera(currentCameraId)
        }

        btnCaptureSnapshot.setOnClickListener {
            captureCurrentFrameSnapshot()
        }

        btnViewCameraAlerts.setOnClickListener {
            finish()
        }

        configureWebView()
        loadServerUrl()
        loadStreamForCamera(currentCameraId)
        fetchAvailableCameras()
        startCameraStatusPolling()
    }

    private fun loadServerUrl() {
        val prefs = getSharedPreferences("SmartGuardSettings", MODE_PRIVATE)
        val savedIp = prefs.getString("server_ip", "10.20.21.10") ?: "10.20.21.10"
        serverUrl = if (savedIp.startsWith("http")) savedIp else "http://$savedIp:5000"
    }

    private fun configureWebView() {
        webViewCameraMonitor.settings.javaScriptEnabled = true
        webViewCameraMonitor.settings.loadWithOverviewMode = true
        webViewCameraMonitor.settings.useWideViewPort = true
        webViewCameraMonitor.settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        webViewCameraMonitor.settings.mediaPlaybackRequiresUserGesture = false
        webViewCameraMonitor.webViewClient = object : WebViewClient() {
            override fun onReceivedError(
                view: WebView?,
                errorCode: Int,
                description: String?,
                failingUrl: String?
            ) {
                showCameraErrorState("Camera stream error: $description")
            }
        }
    }

    private fun loadStreamForCamera(cameraId: String) {
        val streamUrl = "$serverUrl/video_feed?camera_id=$cameraId"
        webViewCameraMonitor.loadUrl(streamUrl)
    }

    private fun fetchAvailableCameras() {
        lifecycleScope.launch {
            try {
                val responseJson = withContext(Dispatchers.IO) {
                    val request = Request.Builder()
                        .url("$serverUrl/api/cameras")
                        .get()
                        .build()

                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) return@withContext "[]"
                        response.body?.string() ?: "[]"
                    }
                }

                val cameras = parseCamerasJson(responseJson)
                if (cameras.isNotEmpty()) {
                    availableCameras.clear()
                    availableCameras.addAll(cameras)

                    val cameraNames = availableCameras.map { it.cameraName }
                    spinnerAdapter = ArrayAdapter(
                        this@CameraMonitorActivity,
                        android.R.layout.simple_spinner_dropdown_item,
                        cameraNames
                    )
                    spinnerCameraSelect.adapter = spinnerAdapter

                    // Pre-select current camera
                    val selectedIndex = availableCameras.indexOfFirst { it.cameraId == currentCameraId }
                    if (selectedIndex >= 0) {
                        spinnerCameraSelect.setSelection(selectedIndex)
                    }

                    spinnerCameraSelect.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                        override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                            val selectedCam = availableCameras[position]
                            if (selectedCam.cameraId != currentCameraId) {
                                currentCameraId = selectedCam.cameraId
                                currentCameraName = selectedCam.cameraName
                                tvCameraTitle.text = currentCameraName
                                loadStreamForCamera(currentCameraId)
                            }
                        }

                        override fun onNothingSelected(parent: AdapterView<*>?) {}
                    }
                }
            } catch (e: Exception) {
                // Ignore spinner fetch errors
            }
        }
    }

    private fun parseCamerasJson(jsonStr: String): List<CameraItem> {
        val list = mutableListOf<CameraItem>()
        try {
            val jsonObj = JSONObject(jsonStr)
            val array = jsonObj.optJSONArray("cameras") ?: JSONArray()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("camera_id", "main")
                val name = obj.optString("camera_name", "Main Camera")
                val isOnline = obj.optBoolean("camera", true)
                val count = obj.optInt("count", 0)
                val err = if (obj.isNull("camera_error")) null else obj.optString("camera_error", null)

                list.add(CameraItem(id, name, isOnline, count, err))
            }
        } catch (e: Exception) {
            list.add(CameraItem(currentCameraId, currentCameraName, true, 0, null))
        }
        return list
    }

    private fun startCameraStatusPolling() {
        lifecycleScope.launch {
            while (isActive) {
                fetchSingleCameraStatus()
                delay(2000)
            }
        }
    }

    private suspend fun fetchSingleCameraStatus() {
        try {
            val responseJson = withContext(Dispatchers.IO) {
                val request = Request.Builder()
                    .url("$serverUrl/status?camera_id=$currentCameraId")
                    .get()
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw Exception("HTTP ${response.code}")
                    response.body?.string() ?: "{}"
                }
            }

            val json = JSONObject(responseJson)
            val count = json.optInt("count", 0)
            val isCameraOnline = json.optBoolean("camera", true)
            val cameraErr = json.optString("camera_error", "")

            withContext(Dispatchers.Main) {
                tvMonitorPersonCount.text = "People Detected: $count"
                if (isCameraOnline) {
                    tvCameraStatusSubtitle.text = "● ONLINE · 1080p MJPEG"
                    tvCameraStatusSubtitle.setTextColor(ContextCompat.getColor(this@CameraMonitorActivity, R.color.success))
                    layoutCameraError.visibility = View.GONE
                } else {
                    tvCameraStatusSubtitle.text = "● OFFLINE"
                    tvCameraStatusSubtitle.setTextColor(ContextCompat.getColor(this@CameraMonitorActivity, R.color.danger))
                    showCameraErrorState(if (cameraErr.isNotEmpty()) cameraErr else "Camera is offline or unreachable.")
                }
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                tvCameraStatusSubtitle.text = "● DISCONNECTED"
                tvCameraStatusSubtitle.setTextColor(ContextCompat.getColor(this@CameraMonitorActivity, R.color.danger))
                showCameraErrorState("Cannot connect to camera stream server.")
            }
        }
    }

    private fun showCameraErrorState(message: String) {
        tvCameraErrorMessage.text = message
        layoutCameraError.visibility = View.VISIBLE
    }

    private fun captureCurrentFrameSnapshot() {
        lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                try {
                    val request = Request.Builder()
                        .url("$serverUrl/frame?camera_id=$currentCameraId")
                        .header("Cache-Control", "no-cache, no-store")
                        .get()
                        .build()

                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) return@use null
                        val bytes = response.body?.bytes() ?: return@use null
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    }
                } catch (e: Exception) {
                    null
                }
            }

            if (bitmap != null) {
                try {
                    val file = File(externalCacheDir, "snapshot_${currentCameraId}_${System.currentTimeMillis()}.jpg")
                    FileOutputStream(file).use { fos ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 95, fos)
                    }
                    Toast.makeText(this@CameraMonitorActivity, "Snapshot saved to cache: ${file.name}", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(this@CameraMonitorActivity, "Failed to save snapshot", Toast.LENGTH_SHORT).show()
                }
            } else {
                Toast.makeText(this@CameraMonitorActivity, "Could not fetch frame snapshot", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onPause() {
        super.onPause()
        webViewCameraMonitor.loadUrl("about:blank")
    }

    override fun onResume() {
        super.onResume()
        if (currentCameraId.isNotEmpty()) {
            loadStreamForCamera(currentCameraId)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        webViewCameraMonitor.destroy()
    }
}
