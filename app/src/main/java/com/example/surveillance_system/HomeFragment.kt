package com.example.surveillance_system

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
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

class HomeFragment : Fragment() {

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    private lateinit var tvConnection: TextView
    private lateinit var tvStatTotal: TextView
    private lateinit var tvStatKnown: TextView
    private lateinit var tvStatUnknown: TextView
    private lateinit var tvStatAlerts: TextView

    private var serverUrl = "http://10.20.21.10:5000"

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.fragment_home, container, false)

        tvConnection = view.findViewById(R.id.tvConnection)
        tvStatTotal = view.findViewById(R.id.tvStatTotal)
        tvStatKnown = view.findViewById(R.id.tvStatKnown)
        tvStatUnknown = view.findViewById(R.id.tvStatUnknown)
        tvStatAlerts = view.findViewById(R.id.tvStatAlerts)

        loadServerUrl()
        startStatusPolling()

        return view
    }

    private fun loadServerUrl() {
        val prefs = requireActivity().getSharedPreferences("SmartGuardSettings", Context.MODE_PRIVATE)
        val savedIp = prefs.getString("server_ip", "10.20.21.10") ?: "10.20.21.10"
        serverUrl = if (savedIp.startsWith("http")) savedIp else "http://$savedIp:5000"
    }

    private fun startStatusPolling() {
        viewLifecycleOwner.lifecycleScope.launch {
            while (isActive) {
                loadServerUrl()
                fetchStatus()
                delay(2000)
            }
        }
    }

    private suspend fun fetchStatus() {
        try {
            val responseJson = withContext(Dispatchers.IO) {
                val request = Request.Builder()
                    .url("$serverUrl/status")
                    .get()
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw Exception("HTTP ${response.code}")
                    response.body?.string() ?: "{}"
                }
            }

            val json = JSONObject(responseJson)
            val totalCount = json.optInt("count", 0)
            val knownCount = json.optInt("known_count", 0)
            val unknownCount = json.optInt("unknown_count", totalCount - knownCount)
            val alertsToday = json.optInt("alerts_today", 0)

            withContext(Dispatchers.Main) {
                tvConnection.text = "Server: Connected ($serverUrl)"
                tvStatTotal.text = totalCount.toString()
                tvStatKnown.text = knownCount.coerceAtLeast(0).toString()
                tvStatUnknown.text = unknownCount.coerceAtLeast(0).toString()
                tvStatAlerts.text = alertsToday.toString()
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                tvConnection.text = "Server: Cannot reach $serverUrl"
                tvStatTotal.text = "--"
                tvStatKnown.text = "--"
                tvStatUnknown.text = "--"
                tvStatAlerts.text = "--"
            }
        }
    }
}
