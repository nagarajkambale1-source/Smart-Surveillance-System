package com.example.surveillance_system

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.example.surveillance_system.data.AlertEntity
import com.example.surveillance_system.data.SmartGuardDatabaseHelper
import com.google.android.material.card.MaterialCardView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class AlertsFragment : Fragment() {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private lateinit var swipeRefreshAlerts: SwipeRefreshLayout
    private lateinit var tvTotalAlertsCount: TextView
    private lateinit var tvUnreadAlertsCount: TextView
    private lateinit var btnMarkAllRead: Button
    private lateinit var btnFilterAllAlerts: TextView
    private lateinit var btnFilterUnreadAlerts: TextView
    private lateinit var spinnerCameraAlertFilter: Spinner
    private lateinit var containerAlertsList: LinearLayout
    private lateinit var layoutAlertsEmpty: LinearLayout

    private var filterUnreadOnly = false
    private var selectedCameraFilter = "All Cameras"
    private val availableCameraNames = mutableListOf("All Cameras")

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.fragment_alerts, container, false)

        swipeRefreshAlerts = view.findViewById(R.id.swipeRefreshAlerts)
        tvTotalAlertsCount = view.findViewById(R.id.tvTotalAlertsCount)
        tvUnreadAlertsCount = view.findViewById(R.id.tvUnreadAlertsCount)
        btnMarkAllRead = view.findViewById(R.id.btnMarkAllRead)
        btnFilterAllAlerts = view.findViewById(R.id.btnFilterAllAlerts)
        btnFilterUnreadAlerts = view.findViewById(R.id.btnFilterUnreadAlerts)
        spinnerCameraAlertFilter = view.findViewById(R.id.spinnerCameraAlertFilter)
        containerAlertsList = view.findViewById(R.id.containerAlertsList)
        layoutAlertsEmpty = view.findViewById(R.id.layoutAlertsEmpty)

        swipeRefreshAlerts.setOnRefreshListener {
            syncAndRenderAlerts()
        }

        btnFilterAllAlerts.setOnClickListener {
            filterUnreadOnly = false
            updateFilterButtonsUI()
            loadAndRenderLocalAlerts()
        }

        btnFilterUnreadAlerts.setOnClickListener {
            filterUnreadOnly = true
            updateFilterButtonsUI()
            loadAndRenderLocalAlerts()
        }

        btnMarkAllRead.setOnClickListener {
            markAllAlertsAsRead()
        }

        fetchCameraFilterList()
        syncAndRenderAlerts()

        return view
    }

    override fun onResume() {
        super.onResume()
        syncAndRenderAlerts()
    }

    private fun updateFilterButtonsUI() {
        if (!isAdded) return
        if (filterUnreadOnly) {
            btnFilterUnreadAlerts.setBackgroundResource(R.drawable.bg_sg_button_primary)
            btnFilterUnreadAlerts.setTextColor(ContextCompat.getColor(requireContext(), R.color.white))

            btnFilterAllAlerts.background = null
            btnFilterAllAlerts.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary))
        } else {
            btnFilterAllAlerts.setBackgroundResource(R.drawable.bg_sg_button_primary)
            btnFilterAllAlerts.setTextColor(ContextCompat.getColor(requireContext(), R.color.white))

            btnFilterUnreadAlerts.background = null
            btnFilterUnreadAlerts.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary))
        }
    }

    private fun fetchCameraFilterList() {
        if (!isAdded) return
        val prefs = requireActivity().getSharedPreferences("SmartGuardSettings", Context.MODE_PRIVATE)
        val savedIp = prefs.getString("server_ip", "10.20.21.10") ?: "10.20.21.10"
        val serverUrl = if (savedIp.startsWith("http")) savedIp else "http://$savedIp:5000"

        viewLifecycleOwner.lifecycleScope.launch {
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

                val dbHelper = SmartGuardDatabaseHelper.getInstance(requireContext())
                val localAlerts = withContext(Dispatchers.IO) { dbHelper.getAllAlerts() }
                val dbCamNames = localAlerts.mapNotNull { it.cameraName }.filter { it.isNotEmpty() }

                availableCameraNames.clear()
                availableCameraNames.add("All Cameras")

                try {
                    val jsonObj = JSONObject(responseJson)
                    val array = jsonObj.optJSONArray("cameras") ?: JSONArray()
                    for (i in 0 until array.length()) {
                        val obj = array.optJSONObject(i) ?: continue
                        val name = obj.optString("camera_name", "")
                        if (name.isNotEmpty() && !availableCameraNames.contains(name)) {
                            availableCameraNames.add(name)
                        }
                    }
                } catch (e: Exception) {
                    // Ignore JSON parse error
                }

                for (name in dbCamNames) {
                    if (!availableCameraNames.contains(name)) {
                        availableCameraNames.add(name)
                    }
                }

                if (isAdded) {
                    val adapter = ArrayAdapter(
                        requireContext(),
                        android.R.layout.simple_spinner_dropdown_item,
                        availableCameraNames
                    )
                    spinnerCameraAlertFilter.adapter = adapter

                    spinnerCameraAlertFilter.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                        override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                            selectedCameraFilter = availableCameraNames[position]
                            loadAndRenderLocalAlerts()
                        }

                        override fun onNothingSelected(parent: AdapterView<*>?) {}
                    }
                }
            } catch (e: Exception) {
                // Ignore filter setup failure
            }
        }
    }

    private fun syncAndRenderAlerts() {
        if (::swipeRefreshAlerts.isInitialized) swipeRefreshAlerts.isRefreshing = true

        val prefs = requireActivity().getSharedPreferences("SmartGuardSettings", Context.MODE_PRIVATE)
        val savedIp = prefs.getString("server_ip", "10.20.21.10") ?: "10.20.21.10"
        val serverUrl = if (savedIp.startsWith("http")) savedIp else "http://$savedIp:5000"
        val regToken = prefs.getString("registration_token", "") ?: ""

        viewLifecycleOwner.lifecycleScope.launch {
            loadAndRenderLocalAlerts()

            try {
                val responseJson = withContext(Dispatchers.IO) {
                    val requestBuilder = Request.Builder()
                        .url("$serverUrl/api/unknown_alerts")
                        .header("Cache-Control", "no-cache, no-store")
                        .get()

                    if (regToken.isNotEmpty()) {
                        requestBuilder.addHeader("Authorization", "Bearer $regToken")
                    }

                    client.newCall(requestBuilder.build()).execute().use { response ->
                        if (!response.isSuccessful) return@withContext "[]"
                        response.body?.string() ?: "[]"
                    }
                }

                val fetchedEntities = parseAlertsJson(responseJson)
                if (fetchedEntities.isNotEmpty() && isAdded) {
                    val dbHelper = SmartGuardDatabaseHelper.getInstance(requireContext())
                    withContext(Dispatchers.IO) {
                        for (entity in fetchedEntities) {
                            val existing = dbHelper.getAlertById(entity.eventId)
                            if (existing == null) {
                                dbHelper.insertOrUpdate(entity)
                            } else {
                                dbHelper.insertOrUpdate(entity.copy(isRead = existing.isRead))
                            }
                        }
                    }
                }

            } catch (e: Exception) {
                // Ignore network failure
            }

            if (isAdded) {
                swipeRefreshAlerts.isRefreshing = false
                loadAndRenderLocalAlerts()
            }
        }
    }

    private fun parseAlertsJson(jsonStr: String): List<AlertEntity> {
        val list = mutableListOf<AlertEntity>()

        try {
            val array = JSONArray(jsonStr)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val alert = parseSingleAlertObject(obj) ?: continue
                list.add(alert)
            }
        } catch (e: Exception) {
            try {
                val jsonObj = JSONObject(jsonStr)
                val array = jsonObj.optJSONArray("alerts") ?: jsonObj.optJSONArray("events")
                if (array != null) {
                    for (i in 0 until array.length()) {
                        val obj = array.optJSONObject(i) ?: continue
                        val alert = parseSingleAlertObject(obj) ?: continue
                        list.add(alert)
                    }
                }
            } catch (ex: Exception) {
                // Parse failed
            }
        }
        return list
    }

    private fun parseSingleAlertObject(obj: JSONObject): AlertEntity? {
        val eventId = obj.optString("event_id", "")
        if (eventId.isEmpty()) return null

        val title = obj.optString("title", "UNKNOWN PERSON DETECTED")
        val isRead = obj.optBoolean("read_status", obj.optBoolean("is_read", false))
        val camId = obj.optString("camera_id", "front")
        val camName = obj.optString("camera_name", "Main Camera")

        val (timestamp, dateText) = parseTimestampData(obj)
        val imageUrl = "$eventId/image"

        return AlertEntity(
            eventId = eventId,
            title = title,
            timestamp = timestamp,
            dateText = dateText,
            isRead = isRead,
            imageUrl = imageUrl,
            cameraId = camId,
            cameraName = camName
        )
    }

    private fun parseTimestampData(obj: JSONObject): Pair<Long, String> {
        val captureDate = obj.optString("capture_date", "")
        val captureTime = obj.optString("capture_time", "")
        val isoStr = obj.optString("timestamp", obj.optString("created_at", ""))

        if (captureDate.isNotEmpty() && captureTime.isNotEmpty()) {
            val displayStr = "$captureDate · $captureTime"
            val millis = parseIsoToMillis(isoStr)
            return Pair(millis, displayStr)
        }

        if (isoStr.isNotEmpty()) {
            val millis = parseIsoToMillis(isoStr)
            val sdf = SimpleDateFormat("MMM dd, yyyy · hh:mm a", Locale.getDefault())
            return Pair(millis, sdf.format(Date(millis)))
        }

        val rawLong = obj.optLong("timestamp", System.currentTimeMillis())
        val sdf = SimpleDateFormat("MMM dd, yyyy · hh:mm a", Locale.getDefault())
        return Pair(rawLong, sdf.format(Date(rawLong)))
    }

    private fun parseIsoToMillis(isoStr: String): Long {
        if (isoStr.isEmpty()) return System.currentTimeMillis()
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault())
            sdf.parse(isoStr)?.time ?: System.currentTimeMillis()
        } catch (e: Exception) {
            try {
                isoStr.toLong()
            } catch (ex: Exception) {
                System.currentTimeMillis()
            }
        }
    }

    private fun loadAndRenderLocalAlerts() {
        if (!isAdded) return

        viewLifecycleOwner.lifecycleScope.launch {
            val dbHelper = SmartGuardDatabaseHelper.getInstance(requireContext())
            val allAlerts = withContext(Dispatchers.IO) { dbHelper.getAllAlerts() }
            val sortedAlerts = allAlerts.sortedByDescending { it.timestamp }

            // Filter by Camera
            val cameraFilteredAlerts = if (selectedCameraFilter == "All Cameras") {
                sortedAlerts
            } else {
                sortedAlerts.filter { it.cameraName == selectedCameraFilter || it.cameraId == selectedCameraFilter }
            }

            val unreadAlerts = cameraFilteredAlerts.filter { !it.isRead }
            val alertsToDisplay = if (filterUnreadOnly) unreadAlerts else cameraFilteredAlerts

            tvTotalAlertsCount.text = "Total: ${cameraFilteredAlerts.size}"
            tvUnreadAlertsCount.text = "Unread: ${unreadAlerts.size}"

            containerAlertsList.removeAllViews()

            if (alertsToDisplay.isEmpty()) {
                layoutAlertsEmpty.visibility = View.VISIBLE
                return@launch
            }

            layoutAlertsEmpty.visibility = View.GONE

            for (alert in alertsToDisplay) {
                if (!isAdded) return@launch
                val cardView = MaterialCardView(requireContext()).apply {
                    radius = resources.getDimension(R.dimen.radius_card)
                    strokeColor = ContextCompat.getColor(context, if (!alert.isRead) R.color.danger else R.color.stroke_subtle)
                    strokeWidth = if (!alert.isRead) 3 else 2
                    setCardBackgroundColor(ContextCompat.getColor(context, R.color.bg_surface))

                    val params = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = 16
                    }
                    layoutParams = params

                    setOnClickListener {
                        val intent = Intent(requireContext(), AlertDetailActivity::class.java).apply {
                            putExtra("event_id", alert.eventId)
                        }
                        startActivity(intent)
                    }
                }

                val rowLayout = LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(20, 20, 20, 20)
                    gravity = android.view.Gravity.CENTER_VERTICAL
                }

                // Thumbnail Image Frame with Event ID tag binding
                val thumbnailView = ImageView(requireContext()).apply {
                    contentDescription = "Alert Image Thumbnail"
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setImageResource(R.drawable.ic_sg_shield_logo)
                    tag = alert.eventId
                    val imgParams = LinearLayout.LayoutParams(140, 140).apply {
                        marginEnd = 16
                    }
                    layoutParams = imgParams
                }

                // Async fetch image specifically for this event ID
                loadAlertThumbnailAsync(alert.eventId, thumbnailView)

                val textLayout = LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }

                val titleView = TextView(requireContext()).apply {
                    text = alert.title
                    setTextColor(ContextCompat.getColor(context, if (!alert.isRead) R.color.danger else R.color.text_primary))
                    textSize = 15f
                    setTypeface(null, if (!alert.isRead) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
                }

                val locationView = TextView(requireContext()).apply {
                    text = "Location: ${alert.cameraName ?: "Main Camera"}"
                    setTextColor(ContextCompat.getColor(context, R.color.brand_glow))
                    textSize = 12f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    setPadding(0, 2, 0, 0)
                }

                val dateView = TextView(requireContext()).apply {
                    text = alert.dateText
                    setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                    textSize = 12f
                    setPadding(0, 2, 0, 0)
                }

                val eventIdView = TextView(requireContext()).apply {
                    text = "ID: ${alert.eventId}"
                    setTextColor(ContextCompat.getColor(context, R.color.text_tertiary))
                    textSize = 11f
                    setPadding(0, 2, 0, 0)
                }

                textLayout.addView(titleView)
                textLayout.addView(locationView)
                textLayout.addView(dateView)
                textLayout.addView(eventIdView)

                rowLayout.addView(thumbnailView)
                rowLayout.addView(textLayout)

                if (!alert.isRead) {
                    val unreadBadge = TextView(requireContext()).apply {
                        text = "● NEW"
                        setTextColor(ContextCompat.getColor(context, R.color.danger))
                        textSize = 11f
                        setTypeface(null, android.graphics.Typeface.BOLD)
                    }
                    rowLayout.addView(unreadBadge)
                }

                cardView.addView(rowLayout)
                containerAlertsList.addView(cardView)
            }
        }
    }

    private fun loadAlertThumbnailAsync(eventId: String, imageView: ImageView) {
        if (!isAdded) return
        val prefs = requireActivity().getSharedPreferences("SmartGuardSettings", Context.MODE_PRIVATE)
        val savedIp = prefs.getString("server_ip", "10.20.21.10") ?: "10.20.21.10"
        val serverUrl = if (savedIp.startsWith("http")) savedIp else "http://$savedIp:5000"
        val regToken = prefs.getString("registration_token", "") ?: ""

        viewLifecycleOwner.lifecycleScope.launch {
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

            if (bitmap != null && isAdded && imageView.tag == eventId) {
                imageView.setImageBitmap(bitmap)
            } else if (bitmap == null && isAdded && imageView.tag == eventId) {
                imageView.setImageResource(R.drawable.ic_sg_shield_logo)
            }
        }
    }

    private fun markAllAlertsAsRead() {
        if (!isAdded) return
        val prefs = requireActivity().getSharedPreferences("SmartGuardSettings", Context.MODE_PRIVATE)
        val savedIp = prefs.getString("server_ip", "10.20.21.10") ?: "10.20.21.10"
        val serverUrl = if (savedIp.startsWith("http")) savedIp else "http://$savedIp:5000"
        val regToken = prefs.getString("registration_token", "") ?: ""

        viewLifecycleOwner.lifecycleScope.launch {
            val dbHelper = SmartGuardDatabaseHelper.getInstance(requireContext())
            withContext(Dispatchers.IO) {
                dbHelper.markAllAsRead()
                try {
                    val jsonBody = JSONObject().put("mark_all", true).toString()
                    val requestBody = jsonBody.toRequestBody("application/json".toMediaTypeOrNull())

                    val requestBuilder = Request.Builder()
                        .url("$serverUrl/api/unknown_alerts/mark_all_read")
                        .post(requestBody)

                    if (regToken.isNotEmpty()) {
                        requestBuilder.addHeader("Authorization", "Bearer $regToken")
                    }

                    client.newCall(requestBuilder.build()).execute().close()
                } catch (e: Exception) {
                    // Ignore offline sync failure
                }
            }

            if (isAdded) {
                loadAndRenderLocalAlerts()
                Toast.makeText(requireContext(), "All alerts marked as read", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
