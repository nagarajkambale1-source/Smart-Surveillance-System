package com.example.surveillance_system

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class OnboardingActivity : AppCompatActivity() {

    private lateinit var tvSkipOnboarding: TextView
    private lateinit var tvSlideTitle: TextView
    private lateinit var tvSlideSubtitle: TextView
    private lateinit var tvPageDots: TextView
    private lateinit var btnNextOnboarding: Button

    private var currentSlide = 0

    private val titles = arrayOf(
        "AI-Powered Detection",
        "Know Who's There",
        "Instant Security Alerts"
    )

    private val subtitles = arrayOf(
        "Real-time YOLOv8 person tracking and threat analysis.",
        "YuNet & SFace facial recognition with instant identity verification.",
        "Automated push notifications dispatched when continuous unknown presence is detected."
    )

    private val dots = arrayOf(
        "● ○ ○",
        "○ ● ○",
        "○ ○ ●"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("SmartGuardAuth", MODE_PRIVATE)
        val onboardingCompleted = prefs.getBoolean("onboarding_completed", false)
        if (onboardingCompleted) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }

        setContentView(R.layout.activity_onboarding)

        tvSkipOnboarding = findViewById(R.id.tvSkipOnboarding)
        tvSlideTitle = findViewById(R.id.tvSlideTitle)
        tvSlideSubtitle = findViewById(R.id.tvSlideSubtitle)
        tvPageDots = findViewById(R.id.tvPageDots)
        btnNextOnboarding = findViewById(R.id.btnNextOnboarding)

        updateSlide()

        tvSkipOnboarding.setOnClickListener {
            finishOnboarding()
        }

        btnNextOnboarding.setOnClickListener {
            if (currentSlide < titles.size - 1) {
                currentSlide++
                updateSlide()
            } else {
                finishOnboarding()
            }
        }
    }

    private fun updateSlide() {
        tvSlideTitle.text = titles[currentSlide]
        tvSlideSubtitle.text = subtitles[currentSlide]
        tvPageDots.text = dots[currentSlide]

        if (currentSlide == titles.size - 1) {
            btnNextOnboarding.text = "Get Started"
        } else {
            btnNextOnboarding.text = "Next →"
        }
    }

    private fun finishOnboarding() {
        val prefs = getSharedPreferences("SmartGuardAuth", MODE_PRIVATE)
        prefs.edit().putBoolean("onboarding_completed", true).apply()
        startActivity(Intent(this, LoginActivity::class.java))
        finish()
    }
}
