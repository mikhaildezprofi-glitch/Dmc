package world.dmc.worker

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Lightweight, persistent device telemetry only. It never leases or executes
 * compute tasks. WorkManager persists this schedule across app/device restarts.
 */
class DmcHeartbeatWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences("dmc_server", Context.MODE_PRIVATE)
        val baseUrl = prefs.getString("base_url", null)?.trim()?.trimEnd('/') ?: return Result.success()
        val token = SecureTokenStore.load(applicationContext) ?: return Result.success()
        if (prefs.getString("device_id", null).isNullOrBlank()) return Result.success()

        if (!hasWifi()) {
            prefs.edit().putString("heartbeat_state", "waiting_for_wifi")
                .putString("heartbeat_updated_at", java.time.Instant.now().toString()).apply()
            return Result.success()
        }

        return try {
            val battery = applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
            val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val percent = if (scale > 0) level * 100 / scale else 0
            val charging = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
            val memory = ActivityManager.MemoryInfo()
            (applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
            val response = DmcApiClient(baseUrl).heartbeat(
                token, "waiting_for_safe_conditions", percent, charging,
                thermal(), "wifi", (memory.availMem / 1048576).toInt()
            )
            prefs.edit().putString("heartbeat_state", "sent")
                .putString("heartbeat_updated_at", java.time.Instant.now().toString())
                .putInt("heartbeat_poll_after_seconds", response.optInt("poll_after_seconds", 60))
                .apply()
            Result.success()
        } catch (error: Exception) {
            prefs.edit().putString("heartbeat_state", "error")
                .putString("heartbeat_error", error.message ?: "network_error")
                .putString("heartbeat_updated_at", java.time.Instant.now().toString()).apply()
            Result.retry()
        }
    }

    private fun hasWifi(): Boolean {
        val manager = applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val capabilities = manager.activeNetwork?.let { manager.getNetworkCapabilities(it) }
        return capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }

    private fun thermal(): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return "unknown"
        val status = (applicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager).currentThermalStatus
        return when (status) {
            PowerManager.THERMAL_STATUS_NONE -> "none"
            PowerManager.THERMAL_STATUS_LIGHT -> "light"
            PowerManager.THERMAL_STATUS_MODERATE -> "moderate"
            PowerManager.THERMAL_STATUS_SEVERE -> "severe"
            else -> "critical"
        }
    }
}

object DmcHeartbeatScheduler {
    private const val UNIQUE_NAME = "dmc-persistent-heartbeat"

    fun schedule(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<DmcHeartbeatWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            UNIQUE_NAME, ExistingPeriodicWorkPolicy.UPDATE, request
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_NAME)
    }
}
