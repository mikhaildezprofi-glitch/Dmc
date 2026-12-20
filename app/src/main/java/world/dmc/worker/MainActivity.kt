package world.dmc.worker

import android.app.Activity
import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.PowerManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.StatFs
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : Activity() {
    private val bg = Color.rgb(15, 19, 28)
    private val panel = Color.rgb(27, 34, 47)
    private val primary = Color.rgb(238, 243, 250)
    private val muted = Color.rgb(157, 171, 190)
    private val accent = Color.rgb(105, 184, 255)
    private lateinit var identityStatus: TextView
    private lateinit var publicKeyValue: TextView
    private lateinit var deviceStatus: TextView
    private lateinit var computeStatus: TextView
    private lateinit var runtimeStatus: TextView
    private lateinit var queueStatus: TextView
    private lateinit var historyStatus: TextView
    private lateinit var runtimeControls: LinearLayout
    private val runtime = LocalWorkerRuntime()
    private val executor = Executors.newSingleThreadExecutor()
    private val executionInProgress = AtomicBoolean(false)
    private var publicKey: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render()
        refreshDeviceStatus()
        restoreIdentity()
        refreshRuntimeUi()
        if (getSharedPreferences("dmc_server", MODE_PRIVATE).getString("device_id", null) != null) {
            DmcHeartbeatScheduler.schedule(this)
        }
    }

    override fun onResume() {
        super.onResume()
        if (::deviceStatus.isInitialized) refreshDeviceStatus()
    }

    private fun render() {
        val pad = dp(20)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, dp(16), pad, dp(24))
        }
        scroll.addView(content)
        root.addView(scroll)
        root.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(
                android.view.WindowInsets.Type.statusBars() or
                    android.view.WindowInsets.Type.navigationBars()
            )
            view.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }
        setContentView(root)
        root.requestApplyInsets()

        content.addView(label("DMC / MOBILE WORKER", accent, 12f, true))
        content.addView(label("Узел вычислительной сети", primary, 25f, true).apply {
            setPadding(0, dp(8), 0, dp(6))
        })
        content.addView(label("Тестовый клиент · версия 0.3.2", muted, 14f, false))
        content.addView(sectionTitle("Состояние узла"))
        val stateCard = card()
        stateCard.addView(label("●  Локальный режим", accent, 17f, true))
        val registered = getSharedPreferences("dmc_server", MODE_PRIVATE)
            .getString("device_id", null) != null
        stateCard.addView(label(
            if (registered) "Устройство зарегистрировано на DMC-сервере. Удалённые задания доступны при соблюдении условий безопасности."
            else "Локальный режим. Подключите устройство к DMC-серверу для получения удалённых заданий.",
            muted, 14f, false
        ).apply { setPadding(0, dp(8), 0, 0) })
        content.addView(stateCard)

        content.addView(sectionTitle("Устройство"))
        val deviceCard = card()
        deviceStatus = label("Получение параметров устройства…", primary, 14f, false)
        deviceCard.addView(deviceStatus)
        val refresh = actionButton("Обновить параметры") { refreshDeviceStatus() }
        deviceCard.addView(refresh)
        content.addView(deviceCard)

        content.addView(sectionTitle("Идентичность устройства"))
        val keyCard = card()
        identityStatus = label("Ключ ещё не создан", primary, 15f, true)
        publicKeyValue = label("Публичный ключ хранится локально в Android Keystore.", muted, 12f, false)
        keyCard.addView(identityStatus)
        keyCard.addView(publicKeyValue.apply { setPadding(0, dp(8), 0, dp(10)) })
        keyCard.addView(actionButton("Создать / проверить ключ") { createDeviceIdentity() })
        keyCard.addView(actionButton("Скопировать публичный ключ", secondary = true) { copyPublicKey() })
        content.addView(keyCard)

        content.addView(actionButton("Подключить DMC-сервер / сквозной тест") { startActivity(Intent(this, ServerConnectionActivity::class.java)) })

        content.addView(sectionTitle("Удалённый Worker · фоновый режим"))
        val remoteCard = card()
        remoteCard.addView(label(
            "Фоновая телеметрия восстанавливается WorkManager после перезапуска устройства и отправляется примерно раз в 15 минут по Wi-Fi. Вычислительная сессия запускается отдельно вручную и требует зарядку, заряд от 40% и допустимую температуру.",
            muted, 13f, false
        ))
        remoteCard.addView(actionButton("Запустить фоновый Worker") {
            val intent = Intent(this, RemoteWorkerService::class.java).setAction(RemoteWorkerService.ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
        })
        remoteCard.addView(actionButton("Остановить фоновый Worker", secondary = true) {
            stopService(Intent(this, RemoteWorkerService::class.java))
        })
        content.addView(remoteCard)


        content.addView(sectionTitle("Локальный вычислительный тест"))
        val computeCard = card()
        computeCard.addView(label("Модуль dmc.cpu.sha256 · v1.0.0", primary, 15f, true))
        computeCard.addView(label(
            "Проверяет вычисление на телефоне на контрольной строке «abc». Данные никуда не отправляются.",
            muted, 13f, false
        ).apply { setPadding(0, dp(8), 0, dp(10)) })
        computeStatus = label("Тест ещё не запускался", muted, 12f, false)
        computeCard.addView(actionButton("Запустить локальный тест") { runLocalComputeTest() })
        computeCard.addView(computeStatus.apply { setPadding(0, dp(10), 0, 0) })
        content.addView(computeCard)

        content.addView(sectionTitle("Локальный Worker Runtime"))
        val runtimeCard = card()
        runtimeStatus = label("Остановлен", accent, 16f, true)
        queueStatus = label("Очередь: 0 заданий", muted, 13f, false)
        historyStatus = label("История: пока пусто", muted, 12f, false)
        runtimeCard.addView(runtimeStatus)
        runtimeCard.addView(queueStatus.apply { setPadding(0, dp(8), 0, 0) })
        runtimeControls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        runtimeControls.addView(actionButton("Добавить тестовое задание") { enqueueDemoTask() })
        runtimeControls.addView(actionButton("Запустить Worker") { startLocalWorker() })
        runtimeControls.addView(actionButton("Пауза") { pauseLocalWorker() }, 0)
        runtimeControls.addView(actionButton("Остановить и очистить очередь") { stopLocalWorker() }, 0)
        runtimeCard.addView(runtimeControls)
        runtimeCard.addView(historyStatus.apply { setPadding(0, dp(10), 0, 0) })
        content.addView(runtimeCard)

        content.addView(sectionTitle("Политика безопасности"))
        val policyCard = card()
        listOf(
            "Только Wi-Fi",
            "Только при подключённой зарядке",
            "Минимальный заряд: 40%",
            "Одновременно: не более 1 задания",
            "Максимальное время задания: 60 секунд",
            "AI-задачи: отключены"
        ).forEach { policyCard.addView(label("✓  $it", muted, 13f, false).apply {
            setPadding(0, dp(4), 0, dp(4))
        }) }
        content.addView(policyCard)

        content.addView(label(
            "Фоновый Worker запускается вручную и затем автоматически отправляет heartbeat по Wi-Fi. Получение и выполнение заданий разрешено только при зарядке, заряде от 40%, нормальной температуре и достаточной памяти.",
            muted, 12f, false
        ).apply { setPadding(dp(2), dp(18), dp(2), 0) })
    }

    private fun enqueueDemoTask() {
        val input = "DMC local worker task".toByteArray(Charsets.UTF_8)
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(input)
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        runtime.enqueue(input, digest)
        refreshRuntimeUi()
        if (runtime.state == LocalWorkerState.RUNNING) executeNextTask()
    }

    private fun startLocalWorker() {
        val gate = localExecutionGate()
        if (gate != null) {
            runtimeStatus.text = "Ожидание: $gate"
            return
        }
        runtime.start()
        refreshRuntimeUi()
        executeNextTask()
    }

    private fun pauseLocalWorker() {
        runtime.pause()
        refreshRuntimeUi()
    }

    private fun stopLocalWorker() {
        runtime.stop(clearQueue = true)
        refreshRuntimeUi()
    }

    private fun localExecutionGate(): String? {
        val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
        val plugged = battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        if (plugged == 0) return "подключите зарядку"
        if (percent < 40) return "заряд ниже 40%"
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true) return "требуется Wi-Fi"
        val memory = ActivityManager.MemoryInfo()
        (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
        if (memory.lowMemory) return "Android сообщает о нехватке памяти"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val power = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (power.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE) return "устройство перегрето"
        }
        return null
    }

    private fun executeNextTask() {
        if (runtime.state != LocalWorkerState.RUNNING || !executionInProgress.compareAndSet(false, true)) return
        val gate = localExecutionGate()
        if (gate != null) {
            runtime.pause()
            runOnUiThread {
                runtimeStatus.text = "Пауза: $gate"
                refreshRuntimeUi()
            }
            executionInProgress.set(false)
            return
        }
        val task = runtime.claimNext()
        if (task == null) {
            executionInProgress.set(false)
            refreshRuntimeUi()
            return
        }
        executor.execute {
            val started = System.currentTimeMillis()
            try {
                val result = CpuSha256Module.execute(task.input, task.expectedInputSha256)
                val duration = System.currentTimeMillis() - started
                runtime.complete(task.id, result.outputSha256, duration)
            } catch (error: Exception) {
                runtime.fail(task.id, error.message ?: error.javaClass.simpleName)
            } finally {
                executionInProgress.set(false)
                runOnUiThread {
                    refreshRuntimeUi()
                    if (runtime.state == LocalWorkerState.RUNNING && runtime.pendingCount() > 0) executeNextTask()
                }
            }
        }
        refreshRuntimeUi()
    }

    private fun refreshRuntimeUi() {
        if (!::runtimeStatus.isInitialized) return
        runtimeStatus.text = when (runtime.state) {
            LocalWorkerState.STOPPED -> "● STOPPED"
            LocalWorkerState.READY -> "● READY"
            LocalWorkerState.RUNNING -> "● RUNNING"
            LocalWorkerState.PAUSED -> "Ⅱ PAUSED"
        }
        queueStatus.text = "Очередь: ${runtime.pendingCount()} · Выполняется: ${if (executionInProgress.get()) 1 else 0}"
        historyStatus.text = runtime.history().takeLast(5).asReversed().joinToString("\\n") {
            "${it.taskId}: ${it.status} · ${it.durationMs} мс"
        }.ifBlank { "История: пока пусто" }
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun refreshDeviceStatus() {
        if (!::deviceStatus.isInitialized) return
        val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
        val plugged = battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val charging = plugged != 0
        val tempTenths = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        val temp = if (tempTenths >= 0) String.format("%.1f°C", tempTenths / 10f) else "н/д"
        val batteryText = if (percent >= 0) "$percent%" else "н/д"
        val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memory = ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }
        val totalRam = formatBytes(memory.totalMem)
        val availableRam = formatBytes(memory.availMem)
        val stat = StatFs(Environment.getDataDirectory().absolutePath)
        val freeStorage = formatBytes(stat.availableBytes)
        val totalStorage = formatBytes(stat.totalBytes)
        val connectivity = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val capabilities = connectivity.activeNetwork?.let { connectivity.getNetworkCapabilities(it) }
        val wifi = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val validated = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val networkText = when {
            capabilities == null -> "нет активной сети"
            wifi && validated -> "Wi-Fi · интернет доступен"
            wifi -> "Wi-Fi · интернет не подтверждён"
            validated -> "мобильная / другая сеть · интернет доступен"
            else -> "сеть без подтверждённого интернета"
        }
        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val power = getSystemService(Context.POWER_SERVICE) as PowerManager
            when (power.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> "норма"
                PowerManager.THERMAL_STATUS_LIGHT -> "лёгкий нагрев"
                PowerManager.THERMAL_STATUS_MODERATE -> "умеренный нагрев"
                PowerManager.THERMAL_STATUS_SEVERE -> "сильный нагрев"
                PowerManager.THERMAL_STATUS_CRITICAL -> "критический нагрев"
                PowerManager.THERMAL_STATUS_EMERGENCY -> "аварийный нагрев"
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "система готовится к выключению"
                else -> "н/д"
            }
        } else "не поддерживается API"
        val abis = Build.SUPPORTED_ABIS.joinToString(", ")
        deviceStatus.text = "Модель: ${Build.MANUFACTURER} ${Build.MODEL}\n" +
            "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
            "CPU ABI: $abis\n" +
            "RAM: $availableRam свободно / $totalRam всего\n" +
            "Хранилище: $freeStorage свободно / $totalStorage всего\n" +
            "Сеть: $networkText\n" +
            "Батарея: $batteryText\n" +
            "Зарядка: ${if (charging) "подключена" else "не подключена"}\n" +
            "Температура батареи: $temp\n" +
            "Термосостояние Android: $thermal\n" +
            "Режим вычислений: ${if (charging && percent >= 40 && thermal in listOf("норма", "лёгкий нагрев")) "условия питания подходят" else "ожидание безопасных условий"}"
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes < 0) return "н/д"
        val units = arrayOf("Б", "КБ", "МБ", "ГБ", "ТБ")
        var value = bytes.toDouble()
        var unit = 0
        while (value >= 1024 && unit < units.lastIndex) {
            value /= 1024
            unit++
        }
        return String.format("%.1f %s", value, units[unit])
    }

    private fun restoreIdentity() {
        try {
            val key = DeviceKeyManager.createOrLoadPublicKey(this)
            publicKey = key
            identityStatus.text = "Ключ устройства доступен"
            publicKeyValue.text = "SPKI Base64 · ${key.length} символов\nSHA-256: ${fingerprint(key)}"
        } catch (error: Exception) {
            identityStatus.text = "Ключ не создан: ${error.javaClass.simpleName}"
        }
    }

    private fun createDeviceIdentity() {
        try {
            val key = DeviceKeyManager.createOrLoadPublicKey(this)
            publicKey = key
            identityStatus.text = "Ключ создан и хранится в Android Keystore"
            publicKeyValue.text = "SPKI Base64 · ${key.length} символов\nSHA-256: ${fingerprint(key)}"
        } catch (error: Exception) {
            identityStatus.text = "Ошибка создания ключа: ${error.javaClass.simpleName}"
        }
    }

    private fun copyPublicKey() {
        val key = publicKey
        if (key == null) {
            identityStatus.text = "Сначала создайте ключ устройства"
            return
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("DMC device public key", key))
        identityStatus.text = "Публичный ключ скопирован"
    }

    private fun runLocalComputeTest() {
        try {
            val input = "abc".toByteArray(Charsets.UTF_8)
            val expected = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
            val result = CpuSha256Module.execute(input, expected)
            val output = String(result.outputBytes, Charsets.US_ASCII)
            val passed = output == expected
            computeStatus.text = if (passed) {
                "✓ ТЕСТ ПРОЙДЕН\nВход: abc\nSHA-256: $output\nХеш результата: ${result.outputSha256}"
            } else {
                "✕ Контрольное значение не совпало"
            }
            computeStatus.setTextColor(if (passed) accent else Color.RED)
        } catch (error: Exception) {
            computeStatus.text = "Ошибка теста: ${error.message}"
            computeStatus.setTextColor(Color.RED)
        }
    }

    private fun fingerprint(base64: String): String {
        val bytes = android.util.Base64.decode(base64, android.util.Base64.DEFAULT)
        return java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        setBackgroundColor(panel)
    }

    private fun sectionTitle(value: String) = label(value, primary, 17f, true).apply {
        setPadding(dp(2), dp(22), 0, dp(10))
    }

    private fun label(value: String, color: Int, size: Float, bold: Boolean) =
        TextView(this).apply {
            text = value
            setTextColor(color)
            textSize = size
            if (bold) typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.START
        }

    private fun actionButton(value: String, secondary: Boolean = false, action: () -> Unit) =
        Button(this).apply {
            text = value
            isAllCaps = false
            textSize = 14f
            setOnClickListener { action() }
            if (secondary) alpha = 0.86f
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
