package com.example.surveillance_system

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class RegisterFaceActivity : AppCompatActivity() {

    private lateinit var etPersonName: EditText
    private lateinit var viewFinder: PreviewView
    private lateinit var tvSampleCount: TextView
    private lateinit var btnCaptureSample: Button
    private lateinit var btnClearSamples: Button
    private lateinit var btnSubmitRegistration: Button
    private lateinit var btnBack: Button
    private lateinit var progressBarUpload: ProgressBar

    private var imageCapture: ImageCapture? = null
    private lateinit var cameraExecutor: ExecutorService
    private val capturedSampleFiles = mutableListOf<File>()

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val requestCameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            startCamera()
        } else {
            Toast.makeText(this, "Camera permission is required for face registration", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_register_face)

        etPersonName = findViewById(R.id.etPersonName)
        viewFinder = findViewById(R.id.viewFinder)
        tvSampleCount = findViewById(R.id.tvSampleCount)
        btnCaptureSample = findViewById(R.id.btnCaptureSample)
        btnClearSamples = findViewById(R.id.btnClearSamples)
        btnSubmitRegistration = findViewById(R.id.btnSubmitRegistration)
        btnBack = findViewById(R.id.btnBack)
        progressBarUpload = findViewById(R.id.progressBarUpload)

        cameraExecutor = Executors.newSingleThreadExecutor()

        // Check camera permission
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }

        btnCaptureSample.setOnClickListener {
            takePhotoSample()
        }

        btnClearSamples.setOnClickListener {
            clearCapturedSamples()
        }

        btnSubmitRegistration.setOnClickListener {
            submitRegistration()
        }

        btnBack.setOnClickListener {
            finish()
        }
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)

        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()

            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(viewFinder.surfaceProvider)
            }

            imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()

            val cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    this, cameraSelector, preview, imageCapture
                )
            } catch (exc: Exception) {
                Log.e("RegisterFace", "Use case binding failed", exc)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun takePhotoSample() {
        val imageCapture = imageCapture ?: return

        if (capturedSampleFiles.size >= 30) {
            Toast.makeText(this, "Maximum 30 samples reached. Ready to submit!", Toast.LENGTH_SHORT).show()
            return
        }

        val photoFile = File(
            cacheDir,
            "face_sample_${System.currentTimeMillis()}.jpg"
        )

        val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()

        imageCapture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onError(exc: ImageCaptureException) {
                    Log.e("RegisterFace", "Photo capture failed: ${exc.message}", exc)
                    Toast.makeText(baseContext, "Capture failed", Toast.LENGTH_SHORT).show()
                }

                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    capturedSampleFiles.add(photoFile)
                    tvSampleCount.text = "Samples Captured: ${capturedSampleFiles.size} / 30"
                    Toast.makeText(baseContext, "Sample ${capturedSampleFiles.size} captured", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    private fun clearCapturedSamples() {
        for (file in capturedSampleFiles) {
            if (file.exists()) file.delete()
        }
        capturedSampleFiles.clear()
        tvSampleCount.text = "Samples Captured: 0 / 30"
        Toast.makeText(this, "Samples cleared", Toast.LENGTH_SHORT).show()
    }

    private fun submitRegistration() {
        val name = etPersonName.text.toString().trim()
        if (name.isEmpty()) {
            etPersonName.error = "Enter person's name"
            etPersonName.requestFocus()
            return
        }

        if (capturedSampleFiles.isEmpty()) {
            Toast.makeText(this, "Please capture at least a few face samples first", Toast.LENGTH_SHORT).show()
            return
        }

        val prefs = getSharedPreferences("SmartGuardSettings", Context.MODE_PRIVATE)
        val savedIp = prefs.getString("server_ip", "10.20.21.10") ?: "10.20.21.10"
        val serverUrl = if (savedIp.startsWith("http")) savedIp else "http://$savedIp:5000"
        val regToken = prefs.getString("registration_token", "") ?: ""

        if (regToken.isEmpty()) {
            Toast.makeText(this, "Registration token not configured in Settings!", Toast.LENGTH_LONG).show()
            return
        }

        progressBarUpload.visibility = View.VISIBLE
        btnSubmitRegistration.isEnabled = false
        btnCaptureSample.isEnabled = false

        lifecycleScope.launch {
            try {
                val responseJson = withContext(Dispatchers.IO) {
                    val multipartBuilder = MultipartBody.Builder()
                        .setType(MultipartBody.FORM)
                        .addFormDataPart("name", name)

                    for ((index, file) in capturedSampleFiles.withIndex()) {
                        val requestBody = file.asRequestBody("image/jpeg".toMediaTypeOrNull())
                        multipartBuilder.addFormDataPart("images", "sample_$index.jpg", requestBody)
                    }

                    val requestBody = multipartBuilder.build()

                    val request = Request.Builder()
                        .url("$serverUrl/api/register_face")
                        .addHeader("Authorization", "Bearer $regToken")
                        .post(requestBody)
                        .build()

                    client.newCall(request).execute().use { response ->
                        val respBody = response.body?.string() ?: "{}"
                        if (!response.isSuccessful) {
                            throw Exception("HTTP ${response.code}: $respBody")
                        }
                        respBody
                    }
                }

                progressBarUpload.visibility = View.GONE
                btnSubmitRegistration.isEnabled = true
                btnCaptureSample.isEnabled = true

                val json = JSONObject(responseJson)
                val status = json.optString("status", "success")
                val accepted = json.optInt("accepted", 0)
                val rejected = json.optInt("rejected", 0)
                val profileCount = json.optInt("profile_sample_count", accepted)
                val message = json.optString("message", "Registration complete")

                showResultDialog(status == "success" || accepted > 0, message, accepted, rejected, profileCount)

            } catch (e: Exception) {
                progressBarUpload.visibility = View.GONE
                btnSubmitRegistration.isEnabled = true
                btnCaptureSample.isEnabled = true
                Toast.makeText(this@RegisterFaceActivity, "Registration Error: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showResultDialog(isSuccess: Boolean, message: String, accepted: Int, rejected: Int, profileCount: Int) {
        val title = if (isSuccess) "Registration Successful" else "Registration Failed"
        val details = "$message\n\nAccepted Samples: $accepted\nRejected Samples: $rejected\nTotal Profile Samples: $profileCount"

        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(details)
            .setPositiveButton("OK") { dialog, _ ->
                dialog.dismiss()
                if (isSuccess) finish()
            }
            .show()
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
        clearCapturedSamples()
    }
}
