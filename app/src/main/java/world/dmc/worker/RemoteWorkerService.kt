package world.dmc.worker

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.app.ActivityManager
import android.util.Base64
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * User-started foreground worker. It never runs compute unless all owner safety
 * gates pass. Network polling is serialized and the service can be stopped by
 * the owner from the app or Android's foreground-service controls.
 */
class RemoteWorkerService : Service() {
    private val executor = Executors.newSingleThreadExecutor()
    private val running = AtomicBoolean(false)
    private val busy = AtomicBoolean(false)
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var pollSeconds = 60

    private val poll = object : Runnable {
        override fun run() {
            if (!running.get() || !busy.compareAndSet(false, true)) return
            executor.execute {
                try {
                    performPoll()
                } catch (e: Exception) {
                    updateNotification("Ошибка: ${e.message ?: "сбой соединения"}")
                } finally {
                    busy.set(false)
                    if (running.get()) handler.postDelayed(this, pollSeconds * 1000L)
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (running.compareAndSet(false, true)) {
            createChannel()
            startForeground(NOTIFICATION_ID, notification("Запуск и проверка условий…"))
            handler.post(poll)
        }
        return START_STICKY
    }

    private fun performPoll() {
        val prefs = getSharedPreferences("dmc_server", MODE_PRIVATE)
        val url = prefs.getString("base_url", null)?.trim()?.trimEnd('/')
            ?: error("Сначала подключите DMC-сервер в приложении")
        val token = SecureTokenStore.load(this) ?: error("Токен устройства не найден. Повторите регистрацию")
        val keyId = prefs.getString("key_id", null) ?: error("Не найден key ID устройства")
        if (!hasWifi()) {
            updateNotification("Ожидание Wi-Fi · мобильная сеть не используется")
            return
        }
        val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val percent = if (scale > 0) level * 100 / scale else 0
        val charging = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val memory = ActivityManager.MemoryInfo()
        (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
        val api = DmcApiClient(url)
        val heartbeat = api.heartbeat(token, "waiting_for_safe_conditions", percent, charging, thermal(), networkClass(),
            (memory.availMem / 1048576).toInt())
        pollSeconds = heartbeat.optInt("poll_after_seconds", 60).coerceIn(30, 300)
        val gate = safetyGate()
        if (gate != null) {
            updateNotification("Телеметрия отправлена · вычисления на паузе: $gate")
            return
        }
        val lease = api.lease(token)
        val task = lease.optJSONObject("task")
        if (task == null) {
            val deferred = lease.optString("deferred_reason")
            updateNotification(if (deferred == "DEVICE_SAFETY_GATE")
                "Сервер отложил выдачу: проверьте зарядку, заряд ≥40%, Wi-Fi и температуру"
            else "На сервере нет заданий · следующий опрос через ${pollSeconds} с")
            return
        }

        updateNotification("Выполняется серверное задание…")
        val taskId = task.getString("task_id")
        val attemptId = task.getString("attempt_id")
        val moduleId = task.getString("module_id")
        val moduleVersion = task.getString("module_version")
        val moduleDigest = hex(MessageDigest.getInstance("SHA-256")
            .digest("dmc.cpu.sha256@1.0.0".toByteArray(Charsets.UTF_8)))
        require(moduleId == "dmc.cpu.sha256" && moduleVersion == "1.0.0") { "Модуль отсутствует в allow-list" }
        require(task.getString("module_digest") == moduleDigest) { "Digest модуля не совпал" }
        val input = Base64.decode(task.getString("input_inline_base64"), Base64.DEFAULT)
        val inputHash = task.getString("input_sha256")
        val thermalStart = thermal()
        val started = System.currentTimeMillis()
        val output = CpuSha256Module.execute(input, inputHash)
        val duration = System.currentTimeMillis() - started
        val thermalEnd = thermal()
        val proof = ResultProofSigner.sign(this, ResultProofPayload(
            keyId, taskId, attemptId, moduleId, moduleVersion, inputHash, output.outputSha256,
            duration, 32, "0.3.6", thermalStart, thermalEnd
        ))
        val result = JSONObject()
            .put("protocol_version", 1).put("task_id", taskId).put("attempt_id", attemptId)
            .put("module_id", moduleId).put("module_version", moduleVersion)
            .put("input_sha256", inputHash)
            .put("output_inline_base64", Base64.encodeToString(output.outputBytes, Base64.NO_WRAP))
            .put("output_sha256", output.outputSha256)
            .put("execution", JSONObject().put("duration_ms", duration).put("peak_memory_mb", 32)
                .put("worker_runtime_version", "0.3.6")
                .put("thermal_status_at_start", thermalStart).put("thermal_status_at_end", thermalEnd))
            .put("worker_proof", JSONObject().put("key_id", keyId).put("signature", proof))
        val accepted = api.submitResult(token, taskId, result)
        val verification = accepted.optString("verification_state", "unknown")
        updateNotification(if (verification == "verified") "Задание подтверждено сервером · ${duration} мс"
            else "Результат отправлен · проверка: $verification")
    }

    private fun hasWifi(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        return caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }

    private fun networkClass(): String {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        return when {
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "wifi"
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "cellular"
            else -> "offline"
        }
    }

    private fun safetyGate(): String? {
        val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val percent = if (scale > 0) level * 100 / scale else 0
        val charging = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        if (!charging) return "подключите зарядку"
        if (percent < 40) return "заряд ниже 40%"
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true) return "ожидание Wi-Fi"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val power = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (power.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE) return "температура выше нормы"
        }
        val memory = ActivityManager.MemoryInfo()
        (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
        if (memory.lowMemory) return "нехватка свободной памяти"
        return null
    }

    private fun hex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun thermal(): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return "unknown"
        val value = (getSystemService(Context.POWER_SERVICE) as PowerManager).currentThermalStatus
        return when (value) {
            PowerManager.THERMAL_STATUS_NONE -> "none"
            PowerManager.THERMAL_STATUS_LIGHT -> "light"
            PowerManager.THERMAL_STATUS_MODERATE -> "moderate"
            PowerManager.THERMAL_STATUS_SEVERE -> "severe"
            else -> "critical"
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "DMC Worker", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun notification(message: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(this, CHANNEL_ID) else Notification.Builder(this)
        return builder.setContentTitle("DMC · Mobile Worker")
            .setContentText(message)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(message))
    }

    // Android 15 limits dataSync foreground services to a finite runtime window.
    // Stop cleanly when the platform reports that budget has expired.
    override fun onTimeout(startId: Int, fgsType: Int) {
        running.set(false)
        handler.removeCallbacksAndMessages(null)
        stopSelf(startId)
    }

    override fun onDestroy() {
        running.set(false)
        handler.removeCallbacksAndMessages(null)
        executor.shutdownNow()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "world.dmc.worker.action.START_REMOTE_WORKER"
        const val ACTION_STOP = "world.dmc.worker.action.STOP_REMOTE_WORKER"
        private const val CHANNEL_ID = "dmc_worker_status"
        private const val NOTIFICATION_ID = 7301
    }
}
