package com.example.surveillance_system

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.google.firebase.messaging.FirebaseMessaging

class SettingsFragment : Fragment() {

    private lateinit var etServerIp: EditText
    private lateinit var btnSaveIp: Button
    private lateinit var etRegToken: EditText
    private lateinit var btnSaveToken: Button
    private lateinit var tvFcmToken: TextView
    private lateinit var btnCopyToken: Button

    private var currentFcmToken = ""

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.fragment_settings, container, false)

        etServerIp = view.findViewById(R.id.etServerIp)
        btnSaveIp = view.findViewById(R.id.btnSaveIp)
        etRegToken = view.findViewById(R.id.etRegToken)
        btnSaveToken = view.findViewById(R.id.btnSaveToken)
        tvFcmToken = view.findViewById(R.id.tvFcmToken)
        btnCopyToken = view.findViewById(R.id.btnCopyToken)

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

                Toast.makeText(requireContext(), "Server configuration saved successfully!", Toast.LENGTH_SHORT).show()
            }
        }

        btnSaveToken.setOnClickListener {
            val token = etRegToken.text.toString().trim()
            prefs.edit()
                .putString("registration_token", token)
                .apply()
            Toast.makeText(requireContext(), "Registration token saved securely!", Toast.LENGTH_SHORT).show()
        }

        fetchFcmToken()

        btnCopyToken.setOnClickListener {
            if (currentFcmToken.isNotEmpty()) {
                val clipboard = requireActivity().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clip = ClipData.newPlainText("FCM Device Token", currentFcmToken)
                clipboard.setPrimaryClip(clip)
                Toast.makeText(requireContext(), "FCM Token copied to clipboard!", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(requireContext(), "Token not available yet", Toast.LENGTH_SHORT).show()
            }
        }

        return view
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
}
