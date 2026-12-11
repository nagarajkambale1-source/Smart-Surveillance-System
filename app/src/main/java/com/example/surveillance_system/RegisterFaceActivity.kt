package com.example.surveillance_system

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.os.Bundle
import android.util.Log
import android.view.HapticFeedbackConstants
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
import com.google.android.material.card.MaterialCardView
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
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class RegisterFaceActivity : AppCompatActivity() {

    private lateinit var tvStep1Indicator: TextView
    private lateinit var tvStep2Indicator: TextView
    private lateinit var tvStep3Indicator: TextView

    private lateinit var panelStep1: MaterialCardView
    private lateinit var panelStep2: MaterialCardView

    private lateinit var etPersonName: EditText
    private lateinit var btnStep1Next: Button

    private lateinit var viewFinder: PreviewView
    private lateinit var viewFaceGuideOval: View
    private lateinit var tvCaptureGuidance: TextView
    private lateinit var tvSampleCount: TextView
    private lateinit var btnCaptureSample: Button
    private lateinit var btnClearSamples: Button
    private lateinit var btnSubmitRegistration: Button
    private lateinit var btnBack: Button
    private lateinit var progressBarUpload: ProgressBar

    private var imageCapture: ImageCapture? = null
    private lateinit var cameraExecutor: ExecutorService
    private val capturedSampleFiles = mutableListOf<File>()

    private val guidancePrompts = arrayOf(
        "Look straight into the camera",
        "Turn your face slightly to the left",
        "Turn your face slightly to the right",
        "Tilt your face slightly upward",
        "Tilt your face slightly downward"
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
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

        tvStep1Indicator = findViewById(R.id.tvStep1Indicator)
        tvStep2Indicator = findViewById(R.id.tvStep2Indicator)
        tvStep3Indicator = findViewById(R.id.tvStep3Indicator)

        panelStep1 = findViewById(R.id.panelStep1)
        panelStep2 = findViewById(R.id.panelStep2)

        etPersonName = findViewById(R.id.etPersonName)
        btnStep1Next = findViewById(R.id.btnStep1Next)

        viewFinder = findViewById(R.id.viewFinder)
        viewFaceGuideOval = findViewById(R.id.viewFaceGuideOval)
        tvCaptureGuidance = findViewById(R.id.tvCaptureGuidance)
        tvSampleCount = findViewById(R.id.tvSampleCount)
        btnCaptureSample = findViewById(R.id.btnCaptureSample)
        btnClearSamples = findViewById(R.id.btnClearSamples)
        btnSubmitRegistration = findViewById(R.id.btnSubmitRegistration)
        btnBack = findViewById(R.id.btnBack)
        progressBarUpload = findViewById(R.id.progressBarUpload)

        cameraExecutor = Executors.newSingleThreadExecutor()

        btnStep1Next.setOnClickListener {
            val name = etPersonName.text.toString().trim()
            if (name.isEmpty()) {
                etPersonName.error = "Please enter person's name"
                etPersonName.requestFocus()
                return@setOnClickListener
            }

            panelStep1.visibility = View.GONE
            panelStep2.visibility = View.VISIBLE

            tvStep1Indicator.background = ContextCompat.getDrawable(this, R.drawable.bg_sg_pill_success)
            tvStep1Indicator.setTextColor(ContextCompat.getColor(this, R.color.sg_success))

            tvStep2Indicator.background = ContextCompat.getDrawable(this, R.drawable.bg_sg_pill_success)
            tvStep2Indicator.setTextColor(ContextCompat.getColor(this, R.color.sg_success))

            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                startCamera()
            } else {
                requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }

        btnCaptureSample.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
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

        updateSampleCountDisplay()
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)

        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()

            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(viewFinder.surfaceProvider)
            }

            imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .build()

            val cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    this, cameraSelector, preview, imageCapture
                )
            } catch (exc: Exception) {
                Log.e("RegisterFace", "Use case binding failed")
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
            cameraExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onError(exc: ImageCaptureException) {
                    Log.e("RegisterFace", "Photo capture failed")
                    runOnUiThread {
                        Toast.makeText(baseContext, "Capture failed", Toast.LENGTH_SHORT).show()
                    }
                }

                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    optimizeImageFile(photoFile)

                    capturedSampleFiles.add(photoFile)
                    runOnUiThread {
                        updateSampleCountDisplay()
                        val promptIndex = capturedSampleFiles.size % guidancePrompts.size
                        tvCaptureGuidance.text = guidancePrompts[promptIndex]
                    }
                }
            }
        )
    }

    private fun optimizeImageFile(file: File) {
        try {
            val bitmap = BitmapFactory.decodeFile(file.absolutePath) ?: return

            val exif = ExifInterface(file.absolutePath)
            val orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )

            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            }

            val width = bitmap.width
            val height = bitmap.height
            val maxDim = maxOf(width, height)
            val scale = if (maxDim > 1920) 1920f / maxDim else 1f

            if (scale < 1f || !matrix.isIdentity) {
                matrix.postScale(scale, scale)
            }

            val rotatedBitmap = Bitmap.createBitmap(bitmap, 0, 0, width, height, matrix, true)
            if (rotatedBitmap != bitmap) {
                bitmap.recycle()
            }

            FileOutputStream(file).use { fos ->
                rotatedBitmap.compress(Bitmap.CompressFormat.JPEG, 92, fos)
            }
            rotatedBitmap.recycle()
        } catch (e: Exception) {
            Log.e("RegisterFace", "Image optimization failed")
        }
    }

    private fun updateSampleCountDisplay() {
        var totalBytes = 0L
        for (file in capturedSampleFiles) {
            if (file.exists()) totalBytes += file.length()
        }
        val sizeMb = totalBytes / (1024f * 1024f)
        tvSampleCount.text = String.format(Locale.getDefault(), "Samples Captured: %d / 25 (Total: %.2f MB)", capturedSampleFiles.size, sizeMb)
    }

    private fun clearCapturedSamples() {
        for (file in capturedSampleFiles) {
            if (file.exists()) file.delete()
        }
        capturedSampleFiles.clear()
        tvCaptureGuidance.text = guidancePrompts[0]
        updateSampleCountDisplay()
        Toast.makeText(this, "Captured samples cleared", Toast.LENGTH_SHORT).show()
    }

    private fun submitRegistration() {
        val name = etPersonName.text.toString().trim()
        if (name.isEmpty()) {
            etPersonName.error = "Enter person's name"
            etPersonName.requestFocus()
            return
        }

        if (capturedSampleFiles.isEmpty()) {
            Toast.makeText(this, "Please capture face samples first", Toast.LENGTH_SHORT).show()
            return
        }

        var totalBytes = 0L
        for (file in capturedSampleFiles) {
            if (file.exists()) totalBytes += file.length()
        }
        val totalMb = totalBytes / (1024f * 1024f)

        if (totalBytes > 30 * 1024 * 1024) {
            Toast.makeText(this, String.format(Locale.getDefault(), "Total upload size (%.1f MB) exceeds 30 MB limit.", totalMb), Toast.LENGTH_LONG).show()
            return
        }

        val prefs = getSharedPreferences("SmartGuardSettings", Context.MODE_PRIVATE)
        val savedIp = prefs.getString("server_ip", "10.20.21.10") ?: "10.20.21.10"
        val serverUrl = if (savedIp.startsWith("http")) savedIp else "http://$savedIp:5000"
        val rawRegToken = prefs.getString("registration_token", "") ?: ""

        if (rawRegToken.isEmpty()) {
            showErrorDialog("Registration Token Missing", "Registration token is not configured in Settings. Please set your token first.")
            return
        }

        val cleanRegToken = rawRegToken.replace("\r", "").replace("\n", "").trim()

        // Switch indicator to Step 3
        tvStep3Indicator.background = ContextCompat.getDrawable(this, R.drawable.bg_sg_pill_success)
        tvStep3Indicator.setTextColor(ContextCompat.getColor(this, R.color.sg_success))

        progressBarUpload.visibility = View.VISIBLE
        btnSubmitRegistration.isEnabled = false
        btnCaptureSample.isEnabled = false
        btnClearSamples.isEnabled = false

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
                        .addHeader("Authorization", "Bearer $cleanRegToken")
                        .post(requestBody)
                        .build()

                    client.newCall(request).execute().use { response ->
                        val respBody = response.body?.string() ?: "{}"
                        if (response.code == 401) {
                            throw Exception("HTTP 401: Unauthorized Registration Token")
                        }
                        if (response.code == 422) {
                            throw Exception("HTTP 422: Some images were rejected. No clear face was found in the samples.")
                        }
                        if (!response.isSuccessful) {
                            throw Exception("HTTP ${response.code}: $respBody")
                        }
                        respBody
                    }
                }

                progressBarUpload.visibility = View.GONE
                btnSubmitRegistration.isEnabled = true
                btnCaptureSample.isEnabled = true
                btnClearSamples.isEnabled = true

                val json = JSONObject(responseJson)
                val status = json.optString("status", "success")
                val accepted = json.optInt("accepted", 0)
                val rejected = json.optInt("rejected", 0)
                val profileCount = json.optInt("profile_sample_count", accepted)
                val message = json.optString("message", "Registration completed successfully.")

                showResultDialog(status == "success" || accepted > 0, message, accepted, rejected, profileCount)

            } catch (e: Exception) {
                progressBarUpload.visibility = View.GONE
                btnSubmitRegistration.isEnabled = true
                btnCaptureSample.isEnabled = true
                btnClearSamples.isEnabled = true

                val errorMsg = e.localizedMessage ?: "Unknown error"
                if (errorMsg.contains("422")) {
                    showErrorDialog("Face Quality Rejected (HTTP 422)", "Some captured images were rejected because no clear face was detected. Please ensure good lighting and retake photos.")
                } else if (errorMsg.contains("401")) {
                    showErrorDialog("Unauthorized (HTTP 401)", "Invalid or expired Registration Token. Please update your token in Settings.")
                } else {
                    showErrorDialog("Registration Failed", errorMsg)
                }
            }
        }
    }

    private fun showResultDialog(isSuccess: Boolean, message: String, accepted: Int, rejected: Int, profileCount: Int) {
        val title = if (isSuccess) "Registration Successful" else "Registration Failed"
        val details = "$message\n\nAccepted Samples: $accepted\nRejected Samples: $rejected\nTotal Profile Samples: $profileCount"

        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(details)
            .setPositiveButton("Done") { dialog, _ ->
                dialog.dismiss()
                if (isSuccess) {
                    clearCapturedSamples()
                    finish()
                }
            }
            .show()
    }

    private fun showErrorDialog(title: String, message: String) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("Retake / Retry") { dialog, _ ->
                dialog.dismiss()
            }
            .show()
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
        clearCapturedSamples()
    }
}
