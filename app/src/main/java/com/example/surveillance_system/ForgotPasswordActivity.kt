package com.example.surveillance_system

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class ForgotPasswordActivity : AppCompatActivity() {

    private lateinit var etRecoveryEmail: EditText
    private lateinit var btnSubmitReset: Button
    private lateinit var btnBackToLoginForgot: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_forgot_password)

        etRecoveryEmail = findViewById(R.id.etRecoveryEmail)
        btnSubmitReset = findViewById(R.id.btnSubmitReset)
        btnBackToLoginForgot = findViewById(R.id.btnBackToLoginForgot)

        btnSubmitReset.setOnClickListener {
            val recoveryInput = etRecoveryEmail.text.toString().trim()
            if (recoveryInput.isEmpty()) {
                etRecoveryEmail.error = "Enter username or email"
                return@setOnClickListener
            }

            Toast.makeText(this, "Password reset instructions sent to registered security channel.", Toast.LENGTH_LONG).show()
            finish()
        }

        btnBackToLoginForgot.setOnClickListener {
            finish()
        }
    }
}
