package com.example.surveillance_system

import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream

class MainActivity : AppCompatActivity() {

    private val client = OkHttpClient()

    private lateinit var etServerIp: EditText
    private lateinit var btnSaveIp: Button
    private lateinit var btnArm: Button
    private lateinit var btnDisarm: Button
    private lateinit var tvConnection: TextView
    private lateinit var tvPeopleCount: TextView
    private lateinit var tvArmed: TextView
    private lateinit var ivCameraFeed: ImageView
    private lateinit var progressBarStream: ProgressBar
    private lateinit var tvStreamStatus: TextView

    private var serverUrl = ""
    private var streamingJob: Job? = null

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
        ivCameraFeed = findViewById(R.id.ivCameraFeed)
        progressBarStream = findViewById(R.id.progressBarStream)
        tvStreamStatus = findViewById(R.id.tvStreamStatus)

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
                startVideoStreaming()
            }
        }

        btnArm.setOnClickListener {
            sendCommand("/arm")
        }

        btnDisarm.setOnClickListener {
            sendCommand("/disarm")
        }

        startStatusUpdates()
        startVideoStreaming()
    }

    override fun onDestroy() {
        super.onDestroy()
        streamingJob?.cancel()
    }

    private fun startStatusUpdates() {
        lifecycleScope.launch {
            while (isActive) {
                checkServer()
                delay(2000)
            }
        }
    }

    private fun startVideoStreaming() {
        streamingJob?.cancel()
        streamingJob = lifecycleScope.launch(Dispatchers.IO) {
            while (isActive) {
                try {
                    withContext(Dispatchers.Main) {
                        progressBarStream.visibility = View.VISIBLE
                        tvStreamStatus.text = "Connecting to camera..."
                        tvStreamStatus.visibility = View.VISIBLE
                    }

                    val request = Request.Builder()
                        .url("$serverUrl/video_feed")
                        .get()
                        .build()

                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            throw Exception("HTTP ${response.code}")
                        }

                        val body = response.body ?: throw Exception("Empty response body")
                        val inputStream = body.byteStream()
                        val bufferedInput = BufferedInputStream(inputStream)

                        withContext(Dispatchers.Main) {
                            progressBarStream.visibility = View.GONE
                            tvStreamStatus.visibility = View.GONE
                        }

                        // Universal MJPEG parser using JPEG SOI (0xFFD8) and EOI (0xFFD9) markers
                        val buffer = ByteArrayOutputStream()
                        var lastByte = -1
                        var inJpeg = false

                        while (isActive) {
                            val b = bufferedInput.read()
                            if (b == -1) break

                            if (!inJpeg) {
                                if (lastByte == 0xFF && b == 0xD8) {
                                    inJpeg = true
                                    buffer.reset()
                                    buffer.write(0xFF)
                                    buffer.write(0xD8)
                                }
                            } else {
                                buffer.write(b)
                                if (lastByte == 0xFF && b == 0xD9) {
                                    inJpeg = false
                                    val bytes = buffer.toByteArray()
                                    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                    if (bitmap != null) {
                                        withContext(Dispatchers.Main) {
                                            ivCameraFeed.setImageBitmap(bitmap)
                                        }
                                    }
                                    buffer.reset()
                                }
                            }
                            lastByte = b
                        }
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        progressBarStream.visibility = View.VISIBLE
                        tvStreamStatus.text = "Camera stream unavailable. Reconnecting..."
                        tvStreamStatus.visibility = View.VISIBLE
                    }
                    delay(3000) // Wait before attempting reconnection
                }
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
