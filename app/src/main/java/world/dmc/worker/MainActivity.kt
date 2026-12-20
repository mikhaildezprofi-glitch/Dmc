package world.dmc.worker

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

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
    private var publicKey: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render()
        refreshDeviceStatus()
        restoreIdentity()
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
            setPadding(pad, dp(24), pad, dp(32))
        }
        scroll.addView(content)
        root.addView(scroll)
        setContentView(root)

        content.addView(label("DMC / MOBILE WORKER", accent, 12f, true))
        content.addView(label("Узел вычислительной сети", primary, 25f, true).apply {
            setPadding(0, dp(8), 0, dp(6))
        })
        content.addView(label("Тестовый клиент · версия 0.1.0", muted, 14f, false))
        content.addView(sectionTitle("Состояние узла"))
        val stateCard = card()
        stateCard.addView(label("●  Локальный режим", accent, 17f, true))
        stateCard.addView(label(
            "Устройство ещё не зарегистрировано. Сервер и удалённые задания пока не подключены.",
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
            "Важно: это диагностическая сборка. Фоновое выполнение, регистрация на сервере, получение заданий и выплаты ещё не реализованы.",
            muted, 12f, false
        ).apply { setPadding(dp(2), dp(18), dp(2), 0) })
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
        deviceStatus.text = "Модель: ${Build.MANUFACTURER} ${Build.MODEL}\n" +
            "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
            "Батарея: $batteryText\n" +
            "Зарядка: ${if (charging) "подключена" else "не подключена"}\n" +
            "Температура батареи: $temp\n" +
            "Режим вычислений: ${if (charging && percent >= 40) "условия питания подходят" else "ожидание подходящих условий"}"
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
