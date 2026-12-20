package world.dmc.worker

/** Conservative local defaults; the executor must enforce, not just display, them. */
data class WorkerPolicy(
    val wifiOnly: Boolean = true,
    val chargingOnly: Boolean = true,
    val minimumBatteryPercent: Int = 40,
    val maximumConcurrentTasks: Int = 1,
    val maximumTaskWallTimeSeconds: Int = 60,
    val allowCpuTasks: Boolean = true,
    val allowAiTasks: Boolean = false
) {
    init {
        require(minimumBatteryPercent in 0..100)
        require(maximumConcurrentTasks == 1) { "Prototype supports one task at a time" }
        require(maximumTaskWallTimeSeconds in 1..3600)
    }
}

enum class WorkerStopReason {
    USER_PAUSED, NOT_CHARGING, BATTERY_TOO_LOW, WIFI_UNAVAILABLE,
    THERMAL_LIMIT, MEMORY_PRESSURE, DEVICE_REVOKED
}
