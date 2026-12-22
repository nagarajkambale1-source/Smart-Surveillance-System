package com.example.surveillance_system

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.bottomnavigation.BottomNavigationView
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

    private lateinit var swipeRefreshLayout: SwipeRefreshLayout
    private lateinit var tvSystemStatusChip: TextView
    private lateinit var webViewHeroPreview: WebView
    private lateinit var btnHeroViewLive: Button
    private lateinit var tvStatPeopleCount: TextView
    private lateinit var tvStatKnownCount: TextView
    private lateinit var tvStatUnknownCount: TextView
    private lateinit var tvStatRegisteredCount: TextView
    private lateinit var btnQuickEnroll: Button
    private lateinit var btnQuickPeople: Button
    private lateinit var btnQuickSettings: Button
    private lateinit var tvSeeAllAlerts: TextView

    private var serverUrl = "http://10.20.21.10:5000"

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.fragment_home, container, false)

        swipeRefreshLayout = view.findViewById(R.id.swipeRefreshLayout)
        tvSystemStatusChip = view.findViewById(R.id.tvSystemStatusChip)
        webViewHeroPreview = view.findViewById(R.id.webViewHeroPreview)
        btnHeroViewLive = view.findViewById(R.id.btnHeroViewLive)
        tvStatPeopleCount = view.findViewById(R.id.tvStatPeopleCount)
        tvStatKnownCount = view.findViewById(R.id.tvStatKnownCount)
        tvStatUnknownCount = view.findViewById(R.id.tvStatUnknownCount)
        tvStatRegisteredCount = view.findViewById(R.id.tvStatRegisteredCount)
        btnQuickEnroll = view.findViewById(R.id.btnQuickEnroll)
        btnQuickPeople = view.findViewById(R.id.btnQuickPeople)
        btnQuickSettings = view.findViewById(R.id.btnQuickSettings)
        tvSeeAllAlerts = view.findViewById(R.id.tvSeeAllAlerts)

        // Configure Hero Preview WebView
        webViewHeroPreview.settings.javaScriptEnabled = true
        webViewHeroPreview.settings.loadWithOverviewMode = true
        webViewHeroPreview.settings.useWideViewPort = true
        webViewHeroPreview.settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        webViewHeroPreview.settings.mediaPlaybackRequiresUserGesture = false
        webViewHeroPreview.webViewClient = object : WebViewClient() {}

        swipeRefreshLayout.setOnRefreshListener {
            viewLifecycleOwner.lifecycleScope.launch {
                loadServerUrl()
                fetchStatus()
                fetchRegisteredPeopleCount()
                swipeRefreshLayout.isRefreshing = false
            }
        }

        btnHeroViewLive.setOnClickListener {
            navigateToTab(R.id.nav_live)
        }

        btnQuickEnroll.setOnClickListener {
            val ctx = context ?: return@setOnClickListener
            val intent = Intent(ctx, RegisterFaceActivity::class.java)
            startActivity(intent)
        }

        btnQuickPeople.setOnClickListener {
            navigateToTab(R.id.nav_people)
        }

        btnQuickSettings.setOnClickListener {
            (activity as? MainActivity)?.loadFragment(SettingsFragment())
        }

        tvSeeAllAlerts.setOnClickListener {
            navigateToTab(R.id.nav_alerts)
        }

        loadServerUrl()
        loadHeroPreview()
        startStatusPolling()

        return view
    }

    private fun navigateToTab(itemId: Int) {
        val bottomNav = activity?.findViewById<BottomNavigationView>(R.id.bottomNavigationView)
        bottomNav?.selectedItemId = itemId
    }

    private fun loadServerUrl() {
        val act = activity ?: context ?: return
        val prefs = act.getSharedPreferences("SmartGuardSettings", Context.MODE_PRIVATE)
        val savedIp = prefs.getString("server_ip", "10.20.21.10") ?: "10.20.21.10"
        serverUrl = if (savedIp.startsWith("http")) savedIp else "http://$savedIp:5000"
    }

    private fun loadHeroPreview() {
        if (!::webViewHeroPreview.isInitialized) return
        webViewHeroPreview.loadUrl("$serverUrl/video_feed")
    }

    private fun startStatusPolling() {
        viewLifecycleOwner.lifecycleScope.launch {
            while (isActive) {
                if (isAdded) {
                    loadServerUrl()
                    fetchStatus()
                    fetchRegisteredPeopleCount()
                }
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
            val unknownCount = json.optInt("unknown_count", (totalCount - knownCount).coerceAtLeast(0))

            withContext(Dispatchers.Main) {
                if (isAdded && context != null) {
                    tvSystemStatusChip.text = "● All systems operational"
                    tvSystemStatusChip.background = ContextCompat.getDrawable(requireContext(), R.drawable.bg_sg_pill_success)
                    tvSystemStatusChip.setTextColor(ContextCompat.getColor(requireContext(), R.color.success))

                    tvStatPeopleCount.text = totalCount.toString()
                    tvStatKnownCount.text = knownCount.toString()
                    tvStatUnknownCount.text = unknownCount.toString()
                }
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                if (isAdded && context != null) {
                    tvSystemStatusChip.text = "● Backend offline"
                    tvSystemStatusChip.background = ContextCompat.getDrawable(requireContext(), R.drawable.bg_sg_pill_danger)
                    tvSystemStatusChip.setTextColor(ContextCompat.getColor(requireContext(), R.color.danger))

                    tvStatPeopleCount.text = "--"
                    tvStatKnownCount.text = "--"
                    tvStatUnknownCount.text = "--"
                }
            }
        }
    }

    private suspend fun fetchRegisteredPeopleCount() {
        try {
            val act = activity ?: context ?: return
            val prefs = act.getSharedPreferences("SmartGuardSettings", Context.MODE_PRIVATE)
            val regToken = prefs.getString("registration_token", "") ?: ""

            val responseJson = withContext(Dispatchers.IO) {
                val requestBuilder = Request.Builder()
                    .url("$serverUrl/api/people")
                    .get()

                if (regToken.isNotEmpty()) {
                    requestBuilder.addHeader("Authorization", "Bearer $regToken")
                }

                client.newCall(requestBuilder.build()).execute().use { response ->
                    if (!response.isSuccessful) return@withContext "[]"
                    response.body?.string() ?: "[]"
                }
            }

            var count = 0
            if (responseJson.startsWith("[")) {
                val jsonArray = org.json.JSONArray(responseJson)
                count = jsonArray.length()
            } else if (responseJson.startsWith("{")) {
                val jsonObj = JSONObject(responseJson)
                val peopleObj = jsonObj.optJSONObject("people") ?: jsonObj.optJSONObject("profiles")
                if (peopleObj != null) {
                    count = peopleObj.length()
                }
            }

            withContext(Dispatchers.Main) {
                if (isAdded) {
                    tvStatRegisteredCount.text = count.toString()
                }
            }
        } catch (e: Exception) {
            // Ignore error for registered count fetch
        }
    }
}
