package com.example.surveillance_system

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class PeopleFragment : Fragment() {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private lateinit var btnOpenRegisterFace: Button
    private lateinit var tvPeopleList: TextView
    private lateinit var btnRefreshPeople: Button

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.fragment_people, container, false)

        btnOpenRegisterFace = view.findViewById(R.id.btnOpenRegisterFace)
        tvPeopleList = view.findViewById(R.id.tvPeopleList)
        btnRefreshPeople = view.findViewById(R.id.btnRefreshPeople)

        btnOpenRegisterFace.setOnClickListener {
            val intent = Intent(requireContext(), RegisterFaceActivity::class.java)
            startActivity(intent)
        }

        btnRefreshPeople.setOnClickListener {
            fetchRegisteredPeople()
        }

        fetchRegisteredPeople()

        return view
    }

    override fun onResume() {
        super.onResume()
        fetchRegisteredPeople()
    }

    private fun fetchRegisteredPeople() {
        val prefs = requireActivity().getSharedPreferences("SmartGuardSettings", Context.MODE_PRIVATE)
        val savedIp = prefs.getString("server_ip", "10.20.21.10") ?: "10.20.21.10"
        val serverUrl = if (savedIp.startsWith("http")) savedIp else "http://$savedIp:5000"
        val regToken = prefs.getString("registration_token", "") ?: ""

        tvPeopleList.text = "Fetching registered people directory..."

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val responseJson = withContext(Dispatchers.IO) {
                    val requestBuilder = Request.Builder()
                        .url("$serverUrl/api/people")
                        .get()

                    if (regToken.isNotEmpty()) {
                        requestBuilder.addHeader("Authorization", "Bearer $regToken")
                    }

                    client.newCall(requestBuilder.build()).execute().use { response ->
                        if (!response.isSuccessful) {
                            throw Exception("HTTP ${response.code}")
                        }
                        response.body?.string() ?: "[]"
                    }
                }

                val sb = StringBuilder()
                try {
                    val jsonArray = JSONArray(responseJson)
                    if (jsonArray.length() == 0) {
                        sb.append("No registered people found in database.")
                    } else {
                        for (i in 0 until jsonArray.length()) {
                            val obj = jsonArray.optJSONObject(i)
                            if (obj != null) {
                                val name = obj.optString("name", "Unknown")
                                val samples = obj.optInt("samples", 0)
                                val lastSeen = obj.optString("last_seen", "N/A")
                                sb.append("• Name: $name\n  Samples: $samples | Last Seen: $lastSeen\n\n")
                            } else {
                                // Maybe it's a string array of names
                                sb.append("• ${jsonArray.optString(i)}\n")
                            }
                        }
                    }
                } catch (e: Exception) {
                    // Try parsing as JSON object if not array
                    val jsonObj = JSONObject(responseJson)
                    val peopleObj = jsonObj.optJSONObject("people") ?: jsonObj.optJSONObject("profiles")
                    if (peopleObj != null) {
                        val keys = peopleObj.keys()
                        var count = 0
                        while (keys.hasNext()) {
                            count++
                            val name = keys.next()
                            sb.append("• Name: $name\n")
                        }
                        if (count == 0) sb.append("No profiles found.")
                    } else {
                        sb.append(responseJson)
                    }
                }

                withContext(Dispatchers.Main) {
                    tvPeopleList.text = sb.toString().trim()
                }

            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    tvPeopleList.text = "Could not fetch directory: ${e.localizedMessage}\n(Ensure server is reachable and token is configured in Settings)"
                }
            }
        }
    }
}
