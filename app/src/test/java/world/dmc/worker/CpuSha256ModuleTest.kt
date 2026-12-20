package world.dmc.worker

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.security.MessageDigest

class CpuSha256ModuleTest {
    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    @Test fun hashesEmptyInputDeterministically() {
        val input = ByteArray(0)
        val result = CpuSha256Module.execute(input, sha256(input))
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            result.inputSha256
        )
        assertEquals(64, result.outputBytes.size)
        assertEquals(sha256(result.outputBytes), result.outputSha256)
    }

    @Test fun hashesAbcToKnownSha256Vector() {
        val input = "abc".toByteArray(Charsets.UTF_8)
        val result = CpuSha256Module.execute(input, sha256(input))
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            result.inputSha256
        )
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            String(result.outputBytes, Charsets.US_ASCII)
        )
        assertEquals(
            "dfe7a23fefeea519e9bbfdd1a6be94c4b2e4529dd6b7cbea83f9959c2621b13c",
            result.outputSha256
        )
        assertEquals(CpuSha256Module.MODULE_ID, result.moduleId)
        assertEquals(CpuSha256Module.MODULE_VERSION, result.moduleVersion)
    }

    @Test fun outputIsExactAsciiDigestBytes() {
        val input = "DMC".toByteArray(Charsets.UTF_8)
        val result = CpuSha256Module.execute(input, sha256(input))
        assertArrayEquals(result.inputSha256.toByteArray(Charsets.US_ASCII), result.outputBytes)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInputDigestMismatch() {
        CpuSha256Module.execute("abc".toByteArray(), "0".repeat(64))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMalformedExpectedDigest() {
        CpuSha256Module.execute(byteArrayOf(), "not-a-digest")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInputAboveOneMiB() {
        val input = ByteArray(CpuSha256Module.MAX_INPUT_BYTES + 1)
        CpuSha256Module.execute(input, sha256(input))
    }
}
