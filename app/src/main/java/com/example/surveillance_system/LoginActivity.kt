package com.example.surveillance_system

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class LoginActivity : AppCompatActivity() {

    private lateinit var etUsername: EditText
    private lateinit var etPassword: EditText
    private lateinit var cbRememberMe: CheckBox
    private lateinit var tvForgotPassword: TextView
    private lateinit var btnLogin: Button
    private lateinit var btnRegister: Button
    private lateinit var progressBarLogin: ProgressBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)

        etUsername = findViewById(R.id.etUsername)
        etPassword = findViewById(R.id.etPassword)
        cbRememberMe = findViewById(R.id.cbRememberMe)
        tvForgotPassword = findViewById(R.id.tvForgotPassword)
        btnLogin = findViewById(R.id.btnLogin)
        btnRegister = findViewById(R.id.btnRegister)
        progressBarLogin = findViewById(R.id.progressBarLogin)

        val prefs = getSharedPreferences("SmartGuardAuth", MODE_PRIVATE)
        val rememberMe = prefs.getBoolean("remember_me", false)
        if (rememberMe) {
            val savedUser = prefs.getString("saved_username", "")
            etUsername.setText(savedUser)
            cbRememberMe.isChecked = true
        }

        btnLogin.setOnClickListener {
            val username = etUsername.text.toString().trim()
            val password = etPassword.text.toString().trim()

            if (username.isEmpty()) {
                etUsername.error = "Please enter username or agent ID"
                etUsername.requestFocus()
                return@setOnClickListener
            }

            if (password.isEmpty()) {
                etPassword.error = "Please enter password"
                etPassword.requestFocus()
                return@setOnClickListener
            }

            // Show loading animation
            btnLogin.isEnabled = false
            btnLogin.text = ""
            progressBarLogin.visibility = View.VISIBLE

            lifecycleScope.launch {
                delay(1000) // simulate secure authentication handshake

                val registeredPass = prefs.getString("reg_pass_$username", null)

                // If registered, check password. Otherwise allow any non-empty credentials for demo/testing or enforce registered check.
                val isValid = if (registeredPass != null) {
                    password == registeredPass
                } else {
                    username.length >= 3 && password.length >= 4
                }

                progressBarLogin.visibility = View.GONE
                btnLogin.isEnabled = true
                btnLogin.text = "LOGIN"

                if (isValid) {
                    val editor = prefs.edit()
                    if (cbRememberMe.isChecked) {
                        editor.putBoolean("remember_me", true)
                        editor.putString("saved_username", username)
                    } else {
                        editor.remove("remember_me")
                        editor.remove("saved_username")
                    }
                    editor.apply()

                    Toast.makeText(this@LoginActivity, "Authentication Successful. Welcome Agent.", Toast.LENGTH_SHORT).show()
                    val intent = Intent(this@LoginActivity, MainActivity::class.java)
                    startActivity(intent)
                    finish()
                } else {
                    Toast.makeText(this@LoginActivity, "Invalid credentials. Access Denied.", Toast.LENGTH_SHORT).show()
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
}
