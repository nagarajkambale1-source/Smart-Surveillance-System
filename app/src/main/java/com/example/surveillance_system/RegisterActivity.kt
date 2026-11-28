package com.example.surveillance_system

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class RegisterActivity : AppCompatActivity() {

    private lateinit var etRegFullName: EditText
    private lateinit var etRegUsername: EditText
    private lateinit var etRegPassword: EditText
    private lateinit var btnSubmitRegister: Button
    private lateinit var btnBackToLogin: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_register)

        etRegFullName = findViewById(R.id.etRegFullName)
        etRegUsername = findViewById(R.id.etRegUsername)
        etRegPassword = findViewById(R.id.etRegPassword)
        btnSubmitRegister = findViewById(R.id.btnSubmitRegister)
        btnBackToLogin = findViewById(R.id.btnBackToLogin)

        btnSubmitRegister.setOnClickListener {
            val fullName = etRegFullName.text.toString().trim()
            val username = etRegUsername.text.toString().trim()
            val password = etRegPassword.text.toString().trim()

            if (fullName.isEmpty()) {
                etRegFullName.error = "Enter full name"
                return@setOnClickListener
            }
            if (username.isEmpty()) {
                etRegUsername.error = "Enter username"
                return@setOnClickListener
            }
            if (password.length < 4) {
                etRegPassword.error = "Password must be at least 4 characters"
                return@setOnClickListener
            }

            val prefs = getSharedPreferences("SmartGuardAuth", MODE_PRIVATE)
            prefs.edit()
                .putString("reg_pass_$username", password)
                .putString("reg_name_$username", fullName)
                .apply()

            Toast.makeText(this, "Registration successful! Please login.", Toast.LENGTH_SHORT).show()
            finish()
        }

        btnBackToLogin.setOnClickListener {
            finish()
        }
    }
}
