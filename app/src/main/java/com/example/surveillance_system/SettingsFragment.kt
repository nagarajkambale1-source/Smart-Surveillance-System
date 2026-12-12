package com.example.surveillance_system

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class SettingsFragment : Fragment() {

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    private lateinit var etServerIp: EditText
    private lateinit var btnSaveIp: Button
    private lateinit var tvTestResultChip: TextView
    private lateinit var etRegToken: EditText
    private lateinit var btnSaveToken: Button
    private lateinit var btnClearToken: Button
    private lateinit var tvFcmToken: TextView
    private lateinit var btnCopyToken: Button
    private lateinit var btnLogout: Button

    private var currentFcmToken = ""

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.fragment_settings, container, false)

        etServerIp = view.findViewById(R.id.etServerIp)
        btnSaveIp = view.findViewById(R.id.btnSaveIp)
        tvTestResultChip = view.findViewById(R.id.tvTestResultChip)
        etRegToken = view.findViewById(R.id.etRegToken)
        btnSaveToken = view.findViewById(R.id.btnSaveToken)
        btnClearToken = view.findViewById(R.id.btnClearToken)
        tvFcmToken = view.findViewById(R.id.tvFcmToken)
        btnCopyToken = view.findViewById(R.id.btnCopyToken)
        btnLogout = view.findViewById(R.id.btnLogout)

        val prefs = requireActivity().getSharedPreferences("SmartGuardSettings", Context.MODE_PRIVATE)
        
        val savedIp = prefs.getString("server_ip", "10.20.21.10")
        etServerIp.setText(savedIp)

        val savedToken = prefs.getString("registration_token", "")
        etRegToken.setText(savedToken)

        btnSaveIp.setOnClickListener {
            val enteredIp = etServerIp.text.toString().trim()
            if (enteredIp.isEmpty()) {
                Toast.makeText(requireContext(), "Enter server IP / URL", Toast.LENGTH_SHORT).show()
            } else {
                val cleanUrl = enteredIp
                    .removePrefix("http://")
                    .removePrefix("https://")
                    .trimEnd('/')

                val serverIpOnly = cleanUrl.substringBefore(":")

                prefs.edit()
                    .putString("server_ip", serverIpOnly)
                    .apply()

                testServerConnection(serverIpOnly)
            }
        }

        btnSaveToken.setOnClickListener {
            val rawToken = etRegToken.text.toString()
            val cleanToken = rawToken.replace("\r", "").replace("\n", "").trim()

            if (cleanToken.contains("\r") || cleanToken.contains("\n") || cleanToken.contains(" ")) {
                Toast.makeText(requireContext(), "Invalid token format. Please ensure no spaces or line breaks are included.", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }

            prefs.edit()
                .putString("registration_token", cleanToken)
                .apply()
            
            etRegToken.setText(cleanToken)
            Toast.makeText(requireContext(), "Registration token saved successfully!", Toast.LENGTH_SHORT).show()
        }

        btnClearToken.setOnClickListener {
            prefs.edit()
                .remove("registration_token")
                .apply()
            etRegToken.setText("")
            Toast.makeText(requireContext(), "Registration token cleared.", Toast.LENGTH_SHORT).show()
        }

        btnLogout.setOnClickListener {
            AlertDialog.Builder(requireContext())
                .setTitle("Sign Out")
                .setMessage("Are you sure you want to sign out of your security console?")
                .setPositiveButton("Sign Out") { dialog, _ ->
                    dialog.dismiss()
                    val authPrefs = requireActivity().getSharedPreferences("SmartGuardAuth", Context.MODE_PRIVATE)
                    authPrefs.edit().clear().apply()
                    val intent = Intent(requireContext(), LoginActivity::class.java)
                    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    startActivity(intent)
                }
                .setNegativeButton("Cancel") { dialog, _ ->
                    dialog.dismiss()
                }
                .show()
        }

        fetchFcmToken()

        btnCopyToken.setOnClickListener {
            if (currentFcmToken.isNotEmpty()) {
                val clipboard = requireActivity().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clip = ClipData.newPlainText("FCM Device Token", currentFcmToken)
                clipboard.setPrimaryClip(clip)
                Toast.makeText(requireContext(), "FCM Token copied to clipboard!", Toast.LENGTH_SHORT).show()
            } else {
                fetchFcmToken()
                Toast.makeText(requireContext(), "Retrying FCM token fetch...", Toast.LENGTH_SHORT).show()
            }
        }

        return view
    }

    private fun testServerConnection(serverIp: String) {
        tvTestResultChip.visibility = View.VISIBLE
        tvTestResultChip.text = "Testing..."
        tvTestResultChip.background = ContextCompat.getDrawable(requireContext(), R.drawable.bg_sg_card)
        tvTestResultChip.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary))

        val serverUrl = "http://$serverIp:5000"
        val startTime = System.currentTimeMillis()

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val request = Request.Builder()
                        .url("$serverUrl/status")
                        .get()
                        .build()

                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) throw Exception("HTTP ${response.code}")
                    }
                }
                val latency = System.currentTimeMillis() - startTime
                if (isAdded) {
                    tvTestResultChip.text = "Connected · ${latency} ms"
                    tvTestResultChip.background = ContextCompat.getDrawable(requireContext(), R.drawable.bg_sg_pill_success)
                    tvTestResultChip.setTextColor(ContextCompat.getColor(requireContext(), R.color.success))
                }
            } catch (e: Exception) {
                if (isAdded) {
                    tvTestResultChip.text = "Unreachable"
                    tvTestResultChip.background = ContextCompat.getDrawable(requireContext(), R.drawable.bg_sg_pill_danger)
                    tvTestResultChip.setTextColor(ContextCompat.getColor(requireContext(), R.color.danger))
                }
            }
        }
    }

    private fun fetchFcmToken() {
        val authPrefs = requireActivity().getSharedPreferences("SmartGuardAuth", Context.MODE_PRIVATE)
        val cachedToken = authPrefs.getString("latest_fcm_token", "") ?: ""

        if (cachedToken.isNotEmpty()) {
            currentFcmToken = cachedToken
            tvFcmToken.text = cachedToken
        }

        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            if (!task.isSuccessful) {
                val errorMsg = task.exception?.localizedMessage ?: "Check internet & Play Services"
                if (currentFcmToken.isEmpty()) {
                    tvFcmToken.text = "Failed to fetch token ($errorMsg)"
                }
                return@addOnCompleteListener
            }

            val token = task.result ?: ""
            if (token.isNotEmpty()) {
                currentFcmToken = token
                tvFcmToken.text = token
                authPrefs.edit().putString("latest_fcm_token", token).apply()
            }
        }
    }
}
