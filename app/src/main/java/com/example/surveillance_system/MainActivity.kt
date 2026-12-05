package com.example.surveillance_system

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private lateinit var etServerIp: EditText
    private lateinit var btnSaveIp: Button
    private lateinit var tvConnection: TextView
    private lateinit var tvPeopleCount: TextView
    private lateinit var webViewCamera: WebView
    private lateinit var progressBarStream: ProgressBar
    private lateinit var tvFcmToken: TextView
    private lateinit var btnCopyToken: Button

    private var serverUrl = ""
    private var currentFcmToken = ""

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            Toast.makeText(this, "Notification permission granted", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Notifications disabled. Alerts won't appear when app is closed.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        etServerIp = findViewById(R.id.etServerIp)
        btnSaveIp = findViewById(R.id.btnSaveIp)
        tvConnection = findViewById(R.id.tvConnection)
        tvPeopleCount = findViewById(R.id.tvPeopleCount)
        webViewCamera = findViewById(R.id.webViewCamera)
        progressBarStream = findViewById(R.id.progressBarStream)
        tvFcmToken = findViewById(R.id.tvFcmToken)
        btnCopyToken = findViewById(R.id.btnCopyToken)

        // Request Android 13+ notification permission
        askNotificationPermission()

        // Fetch FCM Token
        fetchFcmToken()

        // Copy FCM Token button
        btnCopyToken.setOnClickListener {
            if (currentFcmToken.isNotEmpty()) {
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                val clip = ClipData.newPlainText("FCM Device Token", currentFcmToken)
                clipboard.setPrimaryClip(clip)
                Toast.makeText(this, "FCM Token copied to clipboard!", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Token not available yet", Toast.LENGTH_SHORT).show()
            }
        }

        // Configure WebView for smooth MJPEG streaming & HTTP cleartext support
        webViewCamera.settings.javaScriptEnabled = true
        webViewCamera.settings.loadWithOverviewMode = true
        webViewCamera.settings.useWideViewPort = true
        webViewCamera.settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        webViewCamera.settings.mediaPlaybackRequiresUserGesture = false

        webViewCamera.webViewClient = object : WebViewClient() {}

        webViewCamera.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                super.onProgressChanged(view, newProgress)
                if (newProgress > 20) {
                    progressBarStream.visibility = View.GONE
                }
            }
        }

        val preferences = getSharedPreferences(
            "SmartGuardSettings",
            MODE_PRIVATE
        )

        val savedIp = preferences.getString("server_ip", "10.20.21.10")
        etServerIp.setText(savedIp)

        serverUrl = "http://$savedIp:5000"

        btnSaveIp.setOnClickListener {
            val enteredIp = etServerIp.text.toString().trim()

            if (enteredIp.isEmpty()) {
                Toast.makeText(this, "Enter laptop IP", Toast.LENGTH_SHORT).show()
            } else {
                val cleanUrl = enteredIp
                    .removePrefix("http://")
                    .removePrefix("https://")
                    .trimEnd('/')

                serverUrl = if (cleanUrl.contains(":")) {
                    "http://$cleanUrl"
                } else {
                    "http://$cleanUrl:5000"
                }

                preferences.edit()
                    .putString("server_ip", cleanUrl.substringBefore(":"))
                    .apply()

                Toast.makeText(this, "Server IP saved", Toast.LENGTH_SHORT).show()
                checkServer()
                loadVideoStream()
            }
        }

        startStatusUpdates()
        loadVideoStream()
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun fetchFcmToken() {
        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            if (!task.isSuccessful) {
                tvFcmToken.text = "Failed to fetch FCM token"
                return@addOnCompleteListener
            }

            val token = task.result ?: ""
            currentFcmToken = token
            tvFcmToken.text = token
        }
    }

    private fun loadVideoStream() {
        progressBarStream.visibility = View.VISIBLE
        webViewCamera.loadUrl("$serverUrl/video_feed")

        lifecycleScope.launch {
            delay(2000)
            progressBarStream.visibility = View.GONE
        }
    }

    private fun startStatusUpdates() {
        lifecycleScope.launch {
            while (isActive) {
                checkServer()
                delay(2000)
            }
        }
    }

    private fun checkServer() {
        if (serverUrl.isEmpty()) return

        lifecycleScope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    val request = Request.Builder()
                        .url("$serverUrl/status")
                        .get()
                        .build()

                    client.newCall(request).execute().use {
                        if (!it.isSuccessful) {
                            throw Exception("HTTP ${it.code}")
                        }
                        it.body?.string() ?: throw Exception("Empty response")
                    }
                }

                val json = JSONObject(response)
                val count = json.optInt("count", 0)

                tvConnection.text = "Server: Connected"
                tvPeopleCount.text = "People Now: $count"

            } catch (e: Exception) {
                tvConnection.text = "Server: Cannot reach server"
                tvPeopleCount.text = "People Now: --"
            }
        }
    }
}
