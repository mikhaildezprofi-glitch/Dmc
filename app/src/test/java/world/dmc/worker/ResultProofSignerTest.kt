package world.dmc.worker

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ResultProofSignerTest {
    private fun sample(
        outputHash: String = "c".repeat(64),
        durationMs: Long = 120
    ) = ResultProofPayload(
        keyId = "device-key-01",
        taskId = "task_00000000000001",
        attemptId = "attempt_000000000001",
        moduleId = "dmc.cpu.sha256",
        moduleVersion = "1.0.0",
        inputSha256 = "b".repeat(64),
        outputSha256 = outputHash,
        durationMs = durationMs,
        peakMemoryMb = 32,
        workerRuntimeVersion = "0.1.0",
        thermalStatusAtStart = "none",
        thermalStatusAtEnd = "light"
    )


    @Test fun canonicalEncodingMatchesCrossLanguageGoldenVector() {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(ResultProofSigner.canonicalBytes(sample()))
            .joinToString("") { "%02x".format(it) }

        assertEquals(
            "c9d3c3c5f24d9ea43dd20c3f21ff314159992898f0fe74c481eca347819eb6bd",
            digest
        )
    }

    @Test fun canonicalEncodingIsDeterministic() {
        assertArrayEquals(
            ResultProofSigner.canonicalBytes(sample()),
            ResultProofSigner.canonicalBytes(sample())
        )
    }

    @Test fun outputDigestIsCoveredBySignaturePayload() {
        assertFalse(
            ResultProofSigner.canonicalBytes(sample()) contentEquals
                ResultProofSigner.canonicalBytes(sample(outputHash = "d".repeat(64)))
        )
    }

    @Test fun executionDurationIsCoveredBySignaturePayload() {
        assertFalse(
            ResultProofSigner.canonicalBytes(sample()) contentEquals
                ResultProofSigner.canonicalBytes(sample(durationMs = 121))
        )
    }

    @Test fun validPayloadProducesNonEmptyCanonicalBytes() {
        assertTrue(ResultProofSigner.canonicalBytes(sample()).isNotEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun malformedDigestIsRejected() {
        ResultProofSigner.canonicalBytes(sample(outputHash = "not-a-digest"))
    }
}
