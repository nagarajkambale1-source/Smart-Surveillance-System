package com.example.surveillance_system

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
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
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
    private lateinit var btnArm: Button
    private lateinit var btnDisarm: Button
    private lateinit var tvConnection: TextView
    private lateinit var tvPeopleCount: TextView
    private lateinit var tvArmed: TextView
    private lateinit var webViewCamera: WebView
    private lateinit var progressBarStream: ProgressBar

    private var serverUrl = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        etServerIp = findViewById(R.id.etServerIp)
        btnSaveIp = findViewById(R.id.btnSaveIp)
        btnArm = findViewById(R.id.btnArm)
        btnDisarm = findViewById(R.id.btnDisarm)
        tvConnection = findViewById(R.id.tvConnection)
        tvPeopleCount = findViewById(R.id.tvPeopleCount)
        tvArmed = findViewById(R.id.tvArmed)
        webViewCamera = findViewById(R.id.webViewCamera)
        progressBarStream = findViewById(R.id.progressBarStream)

        // Configure WebView for smooth MJPEG streaming & HTTP cleartext support
        webViewCamera.settings.javaScriptEnabled = true
        webViewCamera.settings.loadWithOverviewMode = true
        webViewCamera.settings.useWideViewPort = true
        webViewCamera.settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        webViewCamera.settings.mediaPlaybackRequiresUserGesture = false

        webViewCamera.webViewClient = object : WebViewClient() {}

        // Use WebChromeClient to dismiss loading spinner as soon as stream data arrives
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

        btnArm.setOnClickListener {
            sendCommand("/arm")
        }

        btnDisarm.setOnClickListener {
            sendCommand("/disarm")
        }

        startStatusUpdates()
        loadVideoStream()
    }

    private fun loadVideoStream() {
        progressBarStream.visibility = View.VISIBLE
        webViewCamera.loadUrl("$serverUrl/video_feed")

        // Fallback safety: hide progress bar after 2 seconds regardless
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
                val armed = json.optBoolean("armed", false)

                tvConnection.text = "Server: Connected"
                tvPeopleCount.text = "People Now: $count"

                if (armed) {
                    tvArmed.text = "SECURITY: ARMED"
                    tvArmed.setTextColor(0xFF16803C.toInt())
                } else {
                    tvArmed.text = "SECURITY: DISARMED"
                    tvArmed.setTextColor(0xFFD32F2F.toInt())
                }

            } catch (e: Exception) {
                tvConnection.text = "Server: Cannot reach server"
                tvPeopleCount.text = "People Now: --"
            }
        }
    }

    private fun sendCommand(endpoint: String) {
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val request = Request.Builder()
                        .url("$serverUrl$endpoint")
                        .get()
                        .build()

                    client.newCall(request).execute().use {
                        if (!it.isSuccessful) {
                            throw Exception("HTTP ${it.code}")
                        }
                    }
                }

                Toast.makeText(
                    this@MainActivity,
                    "Command sent successfully",
                    Toast.LENGTH_SHORT
                ).show()

                checkServer()

            } catch (e: Exception) {
                Toast.makeText(
                    this@MainActivity,
                    "Cannot reach server",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }
}
