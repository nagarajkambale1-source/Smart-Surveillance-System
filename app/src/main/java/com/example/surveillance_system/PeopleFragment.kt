package com.example.surveillance_system

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.card.MaterialCardView
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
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

    private lateinit var swipeRefreshPeople: SwipeRefreshLayout
    private lateinit var etSearchPeople: EditText
    private lateinit var containerPeopleList: LinearLayout
    private lateinit var layoutPeopleEmpty: LinearLayout
    private lateinit var btnEnrollFirst: View
    private lateinit var fabEnrollFace: ExtendedFloatingActionButton

    private val peopleList = mutableListOf<PersonItem>()
    private var filterQuery = ""

    data class PersonItem(val name: String, val samples: Int)

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.fragment_people, container, false)

        swipeRefreshPeople = view.findViewById(R.id.swipeRefreshPeople)
        etSearchPeople = view.findViewById(R.id.etSearchPeople)
        containerPeopleList = view.findViewById(R.id.containerPeopleList)
        layoutPeopleEmpty = view.findViewById(R.id.layoutPeopleEmpty)
        btnEnrollFirst = view.findViewById(R.id.btnEnrollFirst)
        fabEnrollFace = view.findViewById(R.id.fabEnrollFace)

        swipeRefreshPeople.setOnRefreshListener {
            fetchRegisteredPeople()
        }

        val openEnrollListener = View.OnClickListener {
            val intent = Intent(requireContext(), RegisterFaceActivity::class.java)
            startActivity(intent)
        }

        fabEnrollFace.setOnClickListener(openEnrollListener)
        btnEnrollFirst.setOnClickListener(openEnrollListener)

        etSearchPeople.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterQuery = s?.toString()?.trim() ?: ""
                renderPeopleCards()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        fetchRegisteredPeople()

        return view
    }

    override fun onResume() {
        super.onResume()
        fetchRegisteredPeople()
    }

    private fun fetchRegisteredPeople() {
        if (::swipeRefreshPeople.isInitialized) swipeRefreshPeople.isRefreshing = true

        val prefs = requireActivity().getSharedPreferences("SmartGuardSettings", Context.MODE_PRIVATE)
        val savedIp = prefs.getString("server_ip", "10.20.21.10") ?: "10.20.21.10"
        val serverUrl = if (savedIp.startsWith("http")) savedIp else "http://$savedIp:5000"
        val regToken = prefs.getString("registration_token", "") ?: ""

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
                        if (!response.isSuccessful) throw Exception("HTTP ${response.code}")
                        response.body?.string() ?: "[]"
                    }
                }

                peopleList.clear()
                try {
                    val jsonArray = JSONArray(responseJson)
                    for (i in 0 until jsonArray.length()) {
                        val obj = jsonArray.optJSONObject(i)
                        if (obj != null) {
                            val name = obj.optString("name", "Unknown")
                            val samples = obj.optInt("samples", 25)
                            peopleList.add(PersonItem(name, samples))
                        } else {
                            val name = jsonArray.optString(i)
                            if (name.isNotEmpty()) {
                                peopleList.add(PersonItem(name, 25))
                            }
                        }
                    }
                } catch (e: Exception) {
                    val jsonObj = JSONObject(responseJson)
                    val peopleObj = jsonObj.optJSONObject("people") ?: jsonObj.optJSONObject("profiles")
                    if (peopleObj != null) {
                        val keys = peopleObj.keys()
                        while (keys.hasNext()) {
                            val name = keys.next()
                            val count = peopleObj.optInt(name, 25)
                            peopleList.add(PersonItem(name, count))
                        }
                    }
                }

                withContext(Dispatchers.Main) {
                    if (isAdded) {
                        swipeRefreshPeople.isRefreshing = false
                        renderPeopleCards()
                    }
                }

            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (isAdded) {
                        swipeRefreshPeople.isRefreshing = false
                        renderPeopleCards()
                    }
                }
            }
        }
    }

    private fun renderPeopleCards() {
        if (!::containerPeopleList.isInitialized) return
        containerPeopleList.removeAllViews()

        val filtered = peopleList.filter {
            filterQuery.isEmpty() || it.name.contains(filterQuery, ignoreCase = true)
        }

        if (filtered.isEmpty()) {
            layoutPeopleEmpty.visibility = View.VISIBLE
            return
        }

        layoutPeopleEmpty.visibility = View.GONE

        for (person in filtered) {
            val cardView = MaterialCardView(requireContext()).apply {
                radius = resources.getDimension(R.dimen.sg_card_radius)
                strokeColor = ContextCompat.getColor(context, R.color.sg_divider)
                strokeWidth = 2
                setCardBackgroundColor(ContextCompat.getColor(context, R.color.sg_surface))

                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = 16
                }
                layoutParams = params
            }

            val rowLayout = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(24, 24, 24, 24)
                gravity = android.view.Gravity.CENTER_VERTICAL
            }

            // Initials Avatar Circle
            val avatarView = TextView(requireContext()).apply {
                val initial = if (person.name.isNotEmpty()) person.name.substring(0, 1).uppercase() else "P"
                text = initial
                setTextColor(ContextCompat.getColor(context, R.color.white))
                textSize = 18f
                setTypeface(null, android.graphics.Typeface.BOLD)
                gravity = android.view.Gravity.CENTER
                background = ContextCompat.getDrawable(context, R.drawable.bg_sg_pill_success)
                val avatarParams = LinearLayout.LayoutParams(96, 96).apply {
                    marginEnd = 24
                }
                layoutParams = avatarParams
            }

            val textLayout = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val nameView = TextView(requireContext()).apply {
                text = person.name
                setTextColor(ContextCompat.getColor(context, R.color.sg_text_primary))
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            val subtitleView = TextView(requireContext()).apply {
                text = "${person.samples} face samples enrolled"
                setTextColor(ContextCompat.getColor(context, R.color.sg_text_secondary))
                textSize = 13f
            }

            textLayout.addView(nameView)
            textLayout.addView(subtitleView)

            rowLayout.addView(avatarView)
            rowLayout.addView(textLayout)
            cardView.addView(rowLayout)

            containerPeopleList.addView(cardView)
        }
    }
}
