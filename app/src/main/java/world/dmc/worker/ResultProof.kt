package world.dmc.worker

import android.content.Context
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/**
 * Builds a deterministic, domain-separated proof over the result fields.
 *
 * The control plane must implement the exact same binary encoding before
 * accepting a signature. This is an integrity proof, not proof that the
 * computation itself was honest; deterministic recomputation remains required.
 */
data class ResultProofPayload(
    val keyId: String,
    val taskId: String,
    val attemptId: String,
    val moduleId: String,
    val moduleVersion: String,
    val inputSha256: String,
    val outputSha256: String,
    val durationMs: Long,
    val peakMemoryMb: Int,
    val workerRuntimeVersion: String,
    val thermalStatusAtStart: String,
    val thermalStatusAtEnd: String
)

object ResultProofSigner {
    private val domain = "DMC-RESULT-PROOF-V1".toByteArray(Charsets.UTF_8)

    /**
     * Binary format: domain bytes, then protocol version (int32 big-endian),
     * then each string as int32 byte length + UTF-8 bytes, followed by
     * duration (int64) and peak memory (int32), all big-endian.
     */
    fun canonicalBytes(payload: ResultProofPayload): ByteArray {
        require(payload.keyId.isNotBlank())
        require(payload.taskId.isNotBlank())
        require(payload.attemptId.isNotBlank())
        require(payload.moduleId.isNotBlank())
        require(payload.moduleVersion.isNotBlank())
        require(payload.inputSha256.matches(Regex("^[a-f0-9]{64}$")))
        require(payload.outputSha256.matches(Regex("^[a-f0-9]{64}$")))
        require(payload.durationMs in 0..3_600_000)
        require(payload.peakMemoryMb in 0..32_768)
        require(payload.workerRuntimeVersion.isNotBlank())
        require(payload.thermalStatusAtStart in THERMAL_STATES)
        require(payload.thermalStatusAtEnd in THERMAL_STATES)

        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.write(domain)
            out.writeInt(1)
            listOf(
                payload.keyId,
                payload.taskId,
                payload.attemptId,
                payload.moduleId,
                payload.moduleVersion,
                payload.inputSha256,
                payload.outputSha256
            ).forEach { value ->
                val encoded = value.toByteArray(Charsets.UTF_8)
                out.writeInt(encoded.size)
                out.write(encoded)
            }
            out.writeLong(payload.durationMs)
            out.writeInt(payload.peakMemoryMb)
            listOf(
                payload.workerRuntimeVersion,
                payload.thermalStatusAtStart,
                payload.thermalStatusAtEnd
            ).forEach { value ->
                val encoded = value.toByteArray(Charsets.UTF_8)
                out.writeInt(encoded.size)
                out.write(encoded)
            }
        }
        return bytes.toByteArray()
    }

    /** Returns a URL-safe, unpadded Base64 ECDSA signature. */
    fun sign(context: Context, payload: ResultProofPayload): String {
        val signature = DeviceKeyManager.sign(context, canonicalBytes(payload))
        return Base64.encodeToString(signature, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private val THERMAL_STATES = setOf("none", "light", "moderate", "severe", "critical", "unknown")
}
