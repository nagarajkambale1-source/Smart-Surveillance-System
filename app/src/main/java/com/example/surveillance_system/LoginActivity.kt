package com.example.surveillance_system

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class LoginActivity : AppCompatActivity() {

    private lateinit var etUsername: EditText
    private lateinit var etPassword: EditText
    private lateinit var cbRememberMe: CheckBox
    private lateinit var tvForgotPassword: TextView
    private lateinit var btnLogin: MaterialButton
    private lateinit var btnRegister: MaterialButton
    private lateinit var progressBarLogin: ProgressBar
    private lateinit var bannerErrorLogin: LinearLayout
    private lateinit var tvErrorLogin: TextView
    private lateinit var tvLoginServerChip: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("SmartGuardAuth", MODE_PRIVATE)
        val isLoggedIn = prefs.getBoolean("is_logged_in", false)
        if (isLoggedIn) {
            val intent = Intent(this, MainActivity::class.java)
            startActivity(intent)
            finish()
            return
        }

        setContentView(R.layout.activity_login)

        etUsername = findViewById(R.id.etUsername)
        etPassword = findViewById(R.id.etPassword)
        cbRememberMe = findViewById(R.id.cbRememberMe)
        tvForgotPassword = findViewById(R.id.tvForgotPassword)
        btnLogin = findViewById(R.id.btnLogin)
        btnRegister = findViewById(R.id.btnRegister)
        progressBarLogin = findViewById(R.id.progressBarLogin)
        bannerErrorLogin = findViewById(R.id.bannerErrorLogin)
        tvErrorLogin = findViewById(R.id.tvErrorLogin)
        tvLoginServerChip = findViewById(R.id.tvLoginServerChip)

        val settingsPrefs = getSharedPreferences("SmartGuardSettings", MODE_PRIVATE)
        val savedIp = settingsPrefs.getString("server_ip", "10.20.21.10") ?: "10.20.21.10"
        tvLoginServerChip.text = "Server: $savedIp · Connected"

        val rememberMe = prefs.getBoolean("remember_me", false)
        if (rememberMe) {
            val savedUser = prefs.getString("saved_username", "")
            etUsername.setText(savedUser)
            cbRememberMe.isChecked = true
        }

        btnLogin.setOnClickListener {
            bannerErrorLogin.visibility = View.GONE
            val username = etUsername.text.toString().trim()
            val password = etPassword.text.toString().trim()

            if (username.isEmpty()) {
                showInlineError("Please enter username or Agent ID")
                etUsername.requestFocus()
                return@setOnClickListener
            }

            if (password.isEmpty()) {
                showInlineError("Please enter password")
                etPassword.requestFocus()
                return@setOnClickListener
            }

            // Show loading state
            btnLogin.isEnabled = false
            btnLogin.text = ""
            progressBarLogin.visibility = View.VISIBLE

            lifecycleScope.launch {
                delay(600) // Simulate secure authentication handshake

                val registeredPass = prefs.getString("reg_pass_$username", null)
                val isValid = if (registeredPass != null) {
                    password == registeredPass
                } else {
                    username.length >= 3 && password.length >= 4
                }

                progressBarLogin.visibility = View.GONE
                btnLogin.isEnabled = true
                btnLogin.text = "Sign In"

                if (isValid) {
                    val editor = prefs.edit()
                    editor.putBoolean("is_logged_in", true)
                    if (cbRememberMe.isChecked) {
                        editor.putBoolean("remember_me", true)
                        editor.putString("saved_username", username)
                    } else {
                        editor.remove("remember_me")
                        editor.remove("saved_username")
                    }
                    editor.apply()

                    val intent = Intent(this@LoginActivity, MainActivity::class.java)
                    startActivity(intent)
                    finish()
                } else {
                    showInlineError("Invalid username or password. Access Denied.")
                }
            }
        }

        tvForgotPassword.setOnClickListener {
            val intent = Intent(this, ForgotPasswordActivity::class.java)
            startActivity(intent)
        }

        btnRegister.setOnClickListener {
            val intent = Intent(this, RegisterActivity::class.java)
            startActivity(intent)
        }
    }

    private fun showInlineError(message: String) {
        tvErrorLogin.text = message
        bannerErrorLogin.visibility = View.VISIBLE
    }
}
