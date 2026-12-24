package com.example.surveillance_system.data

data class CameraItem(
    val cameraId: String,
    val cameraName: String,
    val isOnline: Boolean,
    val personCount: Int,
    val cameraError: String? = null
)
