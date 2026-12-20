package world.dmc.worker

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.util.Base64
import android.graphics.Color
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.Executors

class ServerConnectionActivity : Activity() {
    companion object {
        private const val DEFAULT_SERVER_URL = "https://dmc-control-plane.holy-sound-de98.workers.dev"
    }
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var baseUrl: EditText
    private lateinit var code: EditText
    private lateinit var recoveryCode: EditText
    private lateinit var status: TextView
    private val prefs by lazy { getSharedPreferences("dmc_server", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(15,19,28))
        }
        root.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(
                android.view.WindowInsets.Type.statusBars() or
                    android.view.WindowInsets.Type.navigationBars()
            )
            view.setPadding(dp(16), bars.top + dp(8), dp(16), bars.bottom + dp(12))
            insets
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        root.addView(scroll)
        setContentView(root)
        root.requestApplyInsets()
        content.addView(text("DMC · SERVER CONNECTION", 20, true))
        content.addView(text("Сквозной тест: Android → Cloudflare Worker → D1 → Android", 14, false))
        // Ship with the DMC control-plane endpoint preconfigured.
        // A previously saved custom URL always takes precedence.
        val configuredUrl = prefs.getString("base_url", null) ?: DEFAULT_SERVER_URL
        if (prefs.getString("base_url", null).isNullOrBlank()) {
            prefs.edit().putString("base_url", configuredUrl).apply()
        }
        baseUrl = EditText(this).apply {
            hint = DEFAULT_SERVER_URL
            setSingleLine(true); setTextColor(Color.WHITE); setHintTextColor(Color.LTGRAY)
            setText(configuredUrl)
        }
        content.addView(baseUrl)
        code = EditText(this).apply { hint = "Одноразовый код регистрации"; setSingleLine(true); setTextColor(Color.WHITE); setHintTextColor(Color.LTGRAY) }
        content.addView(code)
        recoveryCode = EditText(this).apply {
            hint = "Recovery Code для восстановления после переустановки"
            setSingleLine(true); setTextColor(Color.WHITE); setHintTextColor(Color.LTGRAY)
        }
        content.addView(recoveryCode)
        content.addView(button("Создать / обновить Recovery Code") { rotateRecovery() })
        content.addView(button("Восстановить прежнюю регистрацию") { recover() })
        content.addView(button("1 · Проверить сервер") { checkHealth() })
        content.addView(button("2 · Зарегистрировать это устройство") { enroll() })
        content.addView(button("3 · Отправить heartbeat") { heartbeat() })
        content.addView(button("4 · Получить, выполнить и отправить серверное задание") { executeRemoteTask() })
        content.addView(button("Очистить сохранённый токен") {
            SecureTokenStore.clear(this)
            prefs.edit().remove("device_id").remove("key_id").apply()
            status.text = "Токен удалён с устройства."
        })
        status = text("Ожидание подключения. Сначала разверните сервер и создайте одноразовый код.", 13, false)
        content.addView(status)
    }

    private fun base(): String {
        val value = baseUrl.text.toString().trim().trimEnd('/')
        require(value.startsWith("https://") && value.length <= 256) { "Укажите HTTPS-адрес DMC Worker." }
        prefs.edit().putString("base_url", value).apply()
        return value
    }

    private fun button(title: String, action: () -> Unit) = Button(this).apply {
        text = title; isAllCaps = false; setOnClickListener { action() }
    }
    private fun text(value: String, size: Int, bold: Boolean) = TextView(this).apply {
        text = value; textSize = size.toFloat(); setTextColor(Color.rgb(225,235,248))
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        gravity = Gravity.START; setPadding(0, 12, 0, 12)
    }
    private fun report(message: String) { runOnUiThread { status.text = message } }

    private fun checkHealth() {
        val url = try { base() } catch (e: Exception) { report(e.message ?: "Invalid URL"); return }
        report("Проверяю HTTPS-соединение…")
        executor.execute {
            try {
                val health = DmcApiClient(url).health()
                report("✓ Сервер отвечает: ${health.optString("service")} · API v${health.optInt("api_version")} · ${health.optString("server_time")}")
            } catch (e: Exception) { report("Ошибка сервера: ${e.message}") }
        }
    }

    private fun enroll() {
        val url = try { base() } catch (e: Exception) { report(e.message ?: "Invalid URL"); return }
        val enrollmentCode = code.text.toString().trim()
        if (enrollmentCode.isBlank()) { report("Введите одноразовый код регистрации."); return }
        report("Создаю/читаю ключ Android Keystore и регистрирую устройство…")
        executor.execute {
            try {
                val publicKey = DeviceKeyManager.createOrLoadPublicKey(this)
                val result = DmcApiClient(url).enroll(enrollmentCode, publicKey)
                SecureTokenStore.save(this, result.getString("access_token"))
                prefs.edit().putString("device_id", result.getString("device_id"))
                    .putString("key_id", result.getString("key_id")).apply()
                DmcHeartbeatScheduler.schedule(this)
                runOnUiThread { code.setText("") }
                report("✓ Регистрация успешна. Device ID: ${result.getString("device_id")}. Сохраните Recovery Code из следующего окна отдельно от телефона.")
                showRecoveryCode(result.getString("recovery_code"))
            } catch (e: Exception) { report("Регистрация не удалась: ${e.message}") }
        }
    }

    private fun rotateRecovery() {
        val (url, token) = credentials() ?: return
        report("Создаю новый одноразовый Recovery Code для этой регистрации…")
        executor.execute {
            try {
                val result = DmcApiClient(url).rotateRecovery(token)
                report("Recovery Code создан. Сохраните его вне телефона. Предыдущий код, если был, больше не действует.")
                showRecoveryCode(result.getString("recovery_code"))
            } catch (e: Exception) { report("Не удалось создать Recovery Code: ${e.message}") }
        }
    }

    private fun recover() {
        val url = try { base() } catch (e: Exception) { report(e.message ?: "Invalid URL"); return }
        if (!SecureTokenStore.load(this).isNullOrBlank()) {
            report("Это устройство уже зарегистрировано. Сначала создайте Recovery Code кнопкой выше. Восстановление предназначено для новой установки без сохранённого токена.")
            return
        }
        val recovery = recoveryCode.text.toString().trim()
        if (recovery.isBlank()) { report("Введите Recovery Code. Одноразовый код регистрации здесь не подходит."); return }
        report("Проверяю Recovery Code и перевыпускаю ключ устройства…")
        executor.execute {
            try {
                val publicKey = DeviceKeyManager.createNewPublicKey(this)
                val result = DmcApiClient(url).recover(recovery, publicKey)
                SecureTokenStore.clear(this)
                SecureTokenStore.save(this, result.getString("access_token"))
                prefs.edit().putString("device_id", result.getString("device_id"))
                    .putString("key_id", result.getString("key_id")).apply()
                DmcHeartbeatScheduler.schedule(this)
                runOnUiThread { recoveryCode.setText("") }
                report("✓ Регистрация восстановлена. Прежний Device ID сохранён, старый токен и ключ отозваны. Сохраните новый Recovery Code.")
                showRecoveryCode(result.getString("recovery_code"))
            } catch (e: Exception) {
                report("Восстановление не удалось: ${e.message}. Если код уже использован, нужен последний выданный Recovery Code.")
            }
        }
    }

    private fun showRecoveryCode(value: String) {
        runOnUiThread {
            val field = TextView(this).apply {
                text = value
                setTextIsSelectable(true)
                textSize = 16f
                setTextColor(Color.WHITE)
                setPadding(32, 24, 32, 24)
            }
            AlertDialog.Builder(this)
                .setTitle("Сохраните Recovery Code")
                .setMessage("Это единственная копия нового кода. Предыдущий код уже недействителен. Сохраните его в менеджере паролей или другом безопасном месте.")
                .setView(field)
                .setPositiveButton("Копировать") { _, _ ->
                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("DMC Recovery Code", value))
                    report("Recovery Code скопирован. Сохраните его вне приложения.")
                }
                .setNegativeButton("Закрыть", null)
                .show()
        }
    }

    private fun credentials(): Pair<String, String>? {
        val url = try { base() } catch (e: Exception) { report(e.message ?: "Invalid URL"); return null }
        val token = SecureTokenStore.load(this)
        if (token.isNullOrBlank()) { report("Устройство ещё не зарегистрировано."); return null }
        return url to token
    }

    private fun heartbeat() {
        val (url, token) = credentials() ?: return
        report("Отправляю телеметрию…")
        executor.execute {
            try {
                val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
                val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                val percent = if (scale > 0) level * 100 / scale else 0
                val charging = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
                val memory = ActivityManager.MemoryInfo()
                (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
                val response = DmcApiClient(url).heartbeat(token, "ready", percent, charging,
                    thermal(), network(), (memory.availMem / 1048576).toInt())
                report("✓ Heartbeat принят сервером. Poll interval: ${response.optInt("poll_after_seconds")} сек.")
            } catch (e: Exception) { report("Heartbeat error: ${e.message}") }
        }
    }

    private fun executeRemoteTask() {
        if (!safeToCompute()) { report("Сначала обеспечьте Wi-Fi, зарядку, заряд не ниже 40% и нормальную температуру."); return }
        val (url, token) = credentials() ?: return
        val keyId = prefs.getString("key_id", null)
        if (keyId.isNullOrBlank()) { report("Нет key ID. Повторите регистрацию."); return }
        report("Запрашиваю задачу из серверной очереди…")
        executor.execute {
            try {
                val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
                val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                val percent = if (scale > 0) level * 100 / scale else 0
                val charging = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
                val memory = ActivityManager.MemoryInfo()
                (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
                val api = DmcApiClient(url)
                api.heartbeat(token, "ready", percent, charging, thermal(), network(),
                    (memory.availMem / 1048576).toInt())
                val lease = api.lease(token)
                val task = lease.optJSONObject("task")
                if (task == null) { report("✓ Сервер доступен. Очередь пуста, заданий нет."); return@execute }
                val taskId = task.getString("task_id")
                val attemptId = task.getString("attempt_id")
                val moduleId = task.getString("module_id")
                val moduleVersion = task.getString("module_version")
                val expectedModuleDigest = hex(MessageDigest.getInstance("SHA-256").digest("dmc.cpu.sha256@1.0.0".toByteArray()))
                require(moduleId == "dmc.cpu.sha256" && moduleVersion == "1.0.0") { "Модуль не разрешён локальным allow-list." }
                require(task.getString("module_digest") == expectedModuleDigest) { "Digest модуля не совпал." }
                val input = Base64.decode(task.getString("input_inline_base64"), Base64.DEFAULT)
                val inputHash = task.getString("input_sha256")
                val started = System.currentTimeMillis()
                val output = CpuSha256Module.execute(input, inputHash)
                val duration = System.currentTimeMillis() - started
                val thermalState = thermal()
                val proof = ResultProofSigner.sign(this, ResultProofPayload(
                    keyId, taskId, attemptId, moduleId, moduleVersion, inputHash, output.outputSha256,
                    duration, 32, "0.3.7", thermalState, thermalState
                ))
                val result = JSONObject()
                    .put("protocol_version", 1).put("task_id", taskId).put("attempt_id", attemptId)
                    .put("module_id", moduleId).put("module_version", moduleVersion)
                    .put("input_sha256", inputHash)
                    .put("output_inline_base64", Base64.encodeToString(output.outputBytes, Base64.NO_WRAP))
                    .put("output_sha256", output.outputSha256)
                    .put("execution", JSONObject().put("duration_ms", duration).put("peak_memory_mb", 32)
                        .put("worker_runtime_version", "0.3.7")
                        .put("thermal_status_at_start", thermalState).put("thermal_status_at_end", thermalState))
                    .put("worker_proof", JSONObject().put("key_id", keyId).put("signature", proof))
                val accepted = DmcApiClient(url).submitResult(token, taskId, result)
                report("✓ УДАЛЁННОЕ ЗАДАНИЕ ВЫПОЛНЕНО. Task: $taskId · server verification: ${accepted.optString("verification_state")} · ${duration} ms.")
            } catch (e: Exception) { report("Ошибка удалённого задания: ${e.message}") }
        }
    }

    private fun safeToCompute(): Boolean {
        val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val percent = if (scale > 0) level * 100 / scale else 0
        val charging = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        return percent >= 40 && charging && network() == "wifi" && thermal() in setOf("none", "light")
    }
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
    private fun network(): String {
        val manager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = manager.activeNetwork?.let { manager.getNetworkCapabilities(it) } ?: return "offline"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            else -> "unknown"
        }
    }
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    override fun onDestroy() { executor.shutdownNow(); super.onDestroy() }
}
