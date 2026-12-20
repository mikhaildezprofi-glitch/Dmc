package world.dmc.worker

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

class DmcApiClient(private val baseUrl: String) {
    init {
        require(baseUrl.startsWith("https://")) { "Для DMC требуется HTTPS" }
        require(baseUrl.length <= 256)
    }

    fun health(): JSONObject = request("GET", "/health", null, null)
    fun enroll(code: String, publicKey: String): JSONObject {
        val body = JSONObject()
            .put("enrollment_code", code)
            .put("app_version", "0.3.5")
            .put("platform", "android")
            .put("device_public_key_spki_base64", publicKey)
            .put("capability_profile", JSONObject().put("abis", android.os.Build.SUPPORTED_ABIS.toList()))
            .put("owner_policy", JSONObject().put("wifi_only", true).put("charging_only", true).put("min_battery_percent", 40))
        return request("POST", "/v1/devices/enroll", null, body)
    }

    fun rotateRecovery(token: String): JSONObject =
        request("POST", "/v1/devices/recovery/rotate", token, JSONObject())

    fun recover(recoveryCode: String, newPublicKey: String): JSONObject {
        val body = JSONObject()
            .put("recovery_code", recoveryCode)
            .put("device_public_key_spki_base64", newPublicKey)
            .put("app_version", "0.3.5")
            .put("platform", "android")
        return request("POST", "/v1/devices/recover", null, body)
    }

    fun heartbeat(token: String, state: String, battery: Int, charging: Boolean, thermal: String, network: String, memoryMb: Int): JSONObject {
        val body = JSONObject()
            .put("app_version", "0.3.5")
            .put("worker_state", state)
            .put("capability_profile_version", "1")
            .put("available_resources", JSONObject().put("memory_mb", memoryMb.coerceAtLeast(0)).put("cpu_slots", 1))
            .put("thermal_status", thermal)
            .put("battery_percent", battery.coerceIn(0, 100))
            .put("charging", charging)
            .put("network_class", network)
            .put("observed_at", java.time.Instant.now().toString())
        return request("POST", "/v1/devices/heartbeat", token, body)
    }

    fun lease(token: String): JSONObject {
        val moduleDigest = java.security.MessageDigest.getInstance("SHA-256")
            .digest("dmc.cpu.sha256@1.0.0".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val body = JSONObject()
            .put("capability_profile", JSONObject().put("runtime", "dmc-cpu-v1"))
            .put("available_resources", JSONObject().put("memory_mb", 256).put("cpu_slots", 1))
            .put("owner_policy_revision", "1")
            .put("supported_protocol_versions", org.json.JSONArray().put(1))
            .put("supported_modules", org.json.JSONArray().put(
                JSONObject().put("module_id", "dmc.cpu.sha256")
                    .put("module_version", "1.0.0").put("module_digest", moduleDigest)
            ))
        return request("POST", "/v1/tasks/lease", token, body)
    }

    fun submitResult(token: String, taskId: String, body: JSONObject): JSONObject =
        request("POST", "/v1/tasks/$taskId/result", token, body)

    private fun request(method: String, path: String, token: String?, body: JSONObject?): JSONObject {
        val connection = (URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/json")
            if (token != null) setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        try {
            if (body != null) {
                val bytes = body.toString().toByteArray(Charsets.UTF_8)
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { it.readText() }
            } ?: "{}"
            val response = try { JSONObject(text) } catch (_: Exception) { JSONObject() }
            if (status !in 200..299) {
                val error = response.optJSONObject("error")
                val code = error?.optString("code", "HTTP_$status") ?: "HTTP_$status"
                val message = error?.optString("message", "Ошибка сервера") ?: "Ошибка сервера"
                throw IllegalStateException("$code: $message")
            }
            return response
        } finally {
            connection.disconnect()
        }
    }
}
