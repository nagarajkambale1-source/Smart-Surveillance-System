package com.example.surveillance_system

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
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
    private lateinit var layoutStreamError: LinearLayout
    private lateinit var btnRetryStream: Button
    private lateinit var tvLivePeopleCount: TextView
    private lateinit var tvLiveKnownCount: TextView
    private lateinit var tvLiveUnknownCount: TextView

    private var serverUrl = "http://10.20.21.10:5000"

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.fragment_live, container, false)

        webViewCamera = view.findViewById(R.id.webViewCamera)
        progressBarStream = view.findViewById(R.id.progressBarStream)
        layoutStreamError = view.findViewById(R.id.layoutStreamError)
        btnRetryStream = view.findViewById(R.id.btnRetryStream)
        tvLivePeopleCount = view.findViewById(R.id.tvLivePeopleCount)
        tvLiveKnownCount = view.findViewById(R.id.tvLiveKnownCount)
        tvLiveUnknownCount = view.findViewById(R.id.tvLiveUnknownCount)

        loadServerUrl()

        // Configure WebView for MJPEG streaming
        webViewCamera.settings.javaScriptEnabled = true
        webViewCamera.settings.loadWithOverviewMode = true
        webViewCamera.settings.useWideViewPort = true
        webViewCamera.settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        webViewCamera.settings.mediaPlaybackRequiresUserGesture = false

        webViewCamera.webViewClient = object : WebViewClient() {
            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    layoutStreamError.visibility = View.VISIBLE
                }
            }
        }

        webViewCamera.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                super.onProgressChanged(view, newProgress)
                if (newProgress > 20) {
                    progressBarStream.visibility = View.GONE
                    layoutStreamError.visibility = View.GONE
                }
            }
        }

        btnRetryStream.setOnClickListener {
            layoutStreamError.visibility = View.GONE
            loadVideoStream()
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
        layoutStreamError.visibility = View.GONE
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
                    val knownCount = json.optInt("known_count", 0)
                    val unknownCount = json.optInt("unknown_count", (count - knownCount).coerceAtLeast(0))

                    withContext(Dispatchers.Main) {
                        if (isAdded) {
                            tvLivePeopleCount.text = "Detected: $count"
                            tvLiveKnownCount.text = "Known: $knownCount"
                            tvLiveUnknownCount.text = "Unknown: $unknownCount"
                        }
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        if (isAdded) {
                            tvLivePeopleCount.text = "Detected: --"
                            tvLiveKnownCount.text = "Known: --"
                            tvLiveUnknownCount.text = "Unknown: --"
                        }
                    }
                }
                delay(2000)
            }
        }
    }
}
