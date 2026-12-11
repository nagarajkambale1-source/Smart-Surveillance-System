package com.example.surveillance_system

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ProgressBar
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

class LiveFragment : Fragment() {

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    private lateinit var webViewCamera: WebView
    private lateinit var progressBarStream: ProgressBar
    private lateinit var tvLivePeopleCount: TextView

    private var serverUrl = "http://10.20.21.10:5000"

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.fragment_live, container, false)

        webViewCamera = view.findViewById(R.id.webViewCamera)
        progressBarStream = view.findViewById(R.id.progressBarStream)
        tvLivePeopleCount = view.findViewById(R.id.tvLivePeopleCount)

        loadServerUrl()

        // Configure WebView for MJPEG streaming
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

        loadVideoStream()
        startLivePolling()

        return view
    }

    override fun onResume() {
        super.onResume()
        loadServerUrl()
        loadVideoStream()
    }

    private fun loadServerUrl() {
        val prefs = requireActivity().getSharedPreferences("SmartGuardSettings", Context.MODE_PRIVATE)
        val savedIp = prefs.getString("server_ip", "10.20.21.10") ?: "10.20.21.10"
        serverUrl = if (savedIp.startsWith("http")) savedIp else "http://$savedIp:5000"
    }

    private fun loadVideoStream() {
        if (!::webViewCamera.isInitialized) return
        progressBarStream.visibility = View.VISIBLE
        webViewCamera.loadUrl("$serverUrl/video_feed")

        viewLifecycleOwner.lifecycleScope.launch {
            delay(2000)
            if (::progressBarStream.isInitialized) {
                progressBarStream.visibility = View.GONE
            }
        }
    }

    private fun startLivePolling() {
        viewLifecycleOwner.lifecycleScope.launch {
            while (isActive) {
                loadServerUrl()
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
                    val count = json.optInt("count", 0)

                    withContext(Dispatchers.Main) {
                        if (::tvLivePeopleCount.isInitialized) {
                            tvLivePeopleCount.text = "People Now: $count"
                        }
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        if (::tvLivePeopleCount.isInitialized) {
                            tvLivePeopleCount.text = "People Now: -- (Offline)"
                        }
                    }
                }
                delay(2000)
            }
        }
    }
}
