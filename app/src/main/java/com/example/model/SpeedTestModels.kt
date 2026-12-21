package com.example.model

enum class SpeedTestPhase {
    IDLE,
    PING,
    DOWNLOAD,
    UPLOAD,
    COMPLETED,
    ERROR
}

data class SpeedTestState(
    val phase: SpeedTestPhase = SpeedTestPhase.IDLE,
    val currentSpeedMbps: Double = 0.0,
    val pingMs: Long? = null,
    val jitterMs: Long? = null,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    val progress: Float = 0f,
    val exitIp: String? = null,
    val serverLocation: String? = null,
    val exitCountryCode: String? = null,
    val errorMessage: String? = null
) {
    val isRunning: Boolean
        get() = phase == SpeedTestPhase.PING ||
            phase == SpeedTestPhase.DOWNLOAD ||
            phase == SpeedTestPhase.UPLOAD
}
