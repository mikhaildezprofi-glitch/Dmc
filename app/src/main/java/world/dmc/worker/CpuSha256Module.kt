package world.dmc.worker

import java.security.MessageDigest

/**
 * Built-in deterministic CPU module. It hashes exact input bytes and returns
 * the lowercase hexadecimal SHA-256 digest as 64 ASCII bytes.
 *
 * This is an allow-listed operation, never dynamically loaded customer code.
 */
data class CpuSha256Result(
    val moduleId: String,
    val moduleVersion: String,
    val inputSha256: String,
    val outputBytes: ByteArray,
    val outputSha256: String
)

object CpuSha256Module {
    const val MODULE_ID = "dmc.cpu.sha256"
    const val MODULE_VERSION = "1.0.0"
    const val MAX_INPUT_BYTES = 1_048_576

    fun execute(input: ByteArray, expectedInputSha256: String): CpuSha256Result {
        require(input.size <= MAX_INPUT_BYTES) { "Input exceeds the 1 MiB module limit" }
        require(expectedInputSha256.matches(Regex("^[a-f0-9]{64}$"))) {
            "Expected input digest must be lowercase SHA-256 hex"
        }

        val inputDigest = sha256Hex(input)
        require(inputDigest == expectedInputSha256) { "Input digest mismatch" }

        val output = inputDigest.toByteArray(Charsets.US_ASCII)
        return CpuSha256Result(
            moduleId = MODULE_ID,
            moduleVersion = MODULE_VERSION,
            inputSha256 = inputDigest,
            outputBytes = output,
            outputSha256 = sha256Hex(output)
        )
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
}
