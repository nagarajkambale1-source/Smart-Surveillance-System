package com.example.surveillance_system

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.example.surveillance_system.data.CameraItem
import com.google.android.material.card.MaterialCardView
import com.google.android.material.bottomnavigation.BottomNavigationView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class HomeFragment : Fragment() {

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    private lateinit var swipeRefreshLayout: SwipeRefreshLayout
    private lateinit var tvSystemStatusChip: TextView
    private lateinit var tvTotalCamerasCount: TextView
    private lateinit var tvActiveCamerasCount: TextView
    private lateinit var tvOfflineCamerasCount: TextView
    private lateinit var containerCameraGrid: LinearLayout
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
    private val camerasList = mutableListOf<CameraItem>()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.fragment_home, container, false)

        swipeRefreshLayout = view.findViewById(R.id.swipeRefreshLayout)
        tvSystemStatusChip = view.findViewById(R.id.tvSystemStatusChip)
        tvTotalCamerasCount = view.findViewById(R.id.tvTotalCamerasCount)
        tvActiveCamerasCount = view.findViewById(R.id.tvActiveCamerasCount)
        tvOfflineCamerasCount = view.findViewById(R.id.tvOfflineCamerasCount)
        containerCameraGrid = view.findViewById(R.id.containerCameraGrid)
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
                fetchMultiCameraDashboard()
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
                    fetchMultiCameraDashboard()
                    fetchStatus()
                    fetchRegisteredPeopleCount()
                }
                delay(3000)
            }
        }
    }

    private suspend fun fetchMultiCameraDashboard() {
        val act = activity ?: context ?: return
        val prefs = act.getSharedPreferences("SmartGuardSettings", Context.MODE_PRIVATE)
        val regToken = prefs.getString("registration_token", "") ?: ""

        try {
            val responseJson = withContext(Dispatchers.IO) {
                val requestBuilder = Request.Builder()
                    .url("$serverUrl/api/cameras")
                    .get()

                if (regToken.isNotEmpty()) {
                    requestBuilder.addHeader("Authorization", "Bearer $regToken")
                }

                client.newCall(requestBuilder.build()).execute().use { response ->
                    if (!response.isSuccessful) return@withContext "[]"
                    response.body?.string() ?: "[]"
                }
            }

            val fetchedCameras = parseCamerasJson(responseJson)
            withContext(Dispatchers.Main) {
                if (isAdded) {
                    camerasList.clear()
                    camerasList.addAll(fetchedCameras)
                    renderCameraGridCards()
                }
            }
        } catch (e: Exception) {
            // Ignore camera dashboard fetch error and fallback to single camera status
        }
    }

    private fun parseCamerasJson(jsonStr: String): List<CameraItem> {
        val list = mutableListOf<CameraItem>()
        try {
            val jsonObj = JSONObject(jsonStr)
            val array = jsonObj.optJSONArray("cameras") ?: JSONArray()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("camera_id", "front")
                val name = obj.optString("camera_name", "Main Camera")
                val isOnline = obj.optBoolean("camera", true)
                val count = obj.optInt("count", 0)
                val err = if (obj.isNull("camera_error")) null else obj.optString("camera_error", null)

                list.add(CameraItem(id, name, isOnline, count, err))
            }
        } catch (e: Exception) {
            // Fallback default single camera
            list.add(CameraItem("front", "Front Door", true, 0, null))
        }
        return list
    }

    private fun renderCameraGridCards() {
        if (!isAdded || !::containerCameraGrid.isInitialized) return

        val totalCams = camerasList.size
        val activeCams = camerasList.count { it.isOnline }
        val offlineCams = totalCams - activeCams
        val totalPeople = camerasList.sumOf { it.personCount }

        tvTotalCamerasCount.text = totalCams.toString()
        tvActiveCamerasCount.text = activeCams.toString()
        tvOfflineCamerasCount.text = offlineCams.toString()
        tvStatPeopleCount.text = totalPeople.toString()

        containerCameraGrid.removeAllViews()

        if (camerasList.isEmpty()) return

        for (cam in camerasList) {
            val cardView = MaterialCardView(requireContext()).apply {
                radius = resources.getDimension(R.dimen.radius_card)
                strokeColor = ContextCompat.getColor(context, if (cam.isOnline) R.color.stroke_subtle else R.color.danger)
                strokeWidth = 2
                setCardBackgroundColor(ContextCompat.getColor(context, R.color.bg_surface))

                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = 16
                }
                layoutParams = params

                setOnClickListener {
                    val intent = Intent(requireContext(), CameraMonitorActivity::class.java).apply {
                        putExtra("camera_id", cam.cameraId)
                        putExtra("camera_name", cam.cameraName)
                    }
                    startActivity(intent)
                }
            }

            val cardContent = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(20, 20, 20, 20)
            }

            // Top Camera Name & Status Pill
            val headerRow = android.widget.RelativeLayout(requireContext())

            val titleView = TextView(requireContext()).apply {
                text = cam.cameraName
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            val statusView = TextView(requireContext()).apply {
                val params = android.widget.RelativeLayout.LayoutParams(
                    android.widget.RelativeLayout.LayoutParams.WRAP_CONTENT,
                    android.widget.RelativeLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    addRule(android.widget.RelativeLayout.ALIGN_PARENT_END)
                }
                layoutParams = params

                if (cam.isOnline) {
                    text = "● ONLINE"
                    background = ContextCompat.getDrawable(context, R.drawable.bg_sg_pill_success)
                    setTextColor(ContextCompat.getColor(context, R.color.success))
                } else {
                    text = "● OFFLINE"
                    background = ContextCompat.getDrawable(context, R.drawable.bg_sg_pill_danger)
                    setTextColor(ContextCompat.getColor(context, R.color.danger))
                }
                textSize = 11f
                setPadding(24, 8, 24, 8)
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            headerRow.addView(titleView)
            headerRow.addView(statusView)

            // Camera Frame Preview
            val previewFrame = android.widget.FrameLayout(requireContext()).apply {
                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    360
                ).apply {
                    topMargin = 16
                }
                layoutParams = params
                setBackgroundColor(ContextCompat.getColor(context, R.color.black))
            }

            val previewImageView = ImageView(requireContext()).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageResource(R.drawable.ic_sg_brand_logo)
                tag = cam.cameraId
            }
            previewFrame.addView(previewImageView)

            // Async poll preview frame for camera card
            if (cam.isOnline) {
                fetchCameraFramePreview(cam.cameraId, previewImageView)
            }

            // Bottom Info Row (Person Count)
            val infoRow = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = 12
                }
                layoutParams = params
                gravity = android.view.Gravity.CENTER_VERTICAL
            }

            val countView = TextView(requireContext()).apply {
                text = "${cam.personCount} People Detected"
                setTextColor(ContextCompat.getColor(context, R.color.brand_glow))
                textSize = 13f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            val openMonitorBtn = TextView(requireContext()).apply {
                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    weight = 1f
                    gravity = android.view.Gravity.END
                }
                layoutParams = params
                text = "Tap to Monitor →"
                setTextColor(ContextCompat.getColor(context, R.color.brand_primary))
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            infoRow.addView(countView)
            infoRow.addView(openMonitorBtn)

            cardContent.addView(headerRow)
            cardContent.addView(previewFrame)
            cardContent.addView(infoRow)
            cardView.addView(cardContent)

            containerCameraGrid.addView(cardView)
        }
    }

    private fun fetchCameraFramePreview(cameraId: String, imageView: ImageView) {
        if (!isAdded) return
        viewLifecycleOwner.lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                try {
                    val request = Request.Builder()
                        .url("$serverUrl/frame?camera_id=$cameraId")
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

            if (bitmap != null && isAdded && imageView.tag == cameraId) {
                imageView.setImageBitmap(bitmap)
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

                    if (camerasList.isEmpty()) {
                        tvStatPeopleCount.text = totalCount.toString()
                    }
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

                    if (camerasList.isEmpty()) {
                        tvStatPeopleCount.text = "--"
                    }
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
