package world.dmc.worker

import org.junit.Assert.*
import org.junit.Test
import java.security.MessageDigest

class LocalWorkerRuntimeTest {
    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    @Test fun tasksRunOnlyWhenRuntimeIsRunning() {
        val runtime = LocalWorkerRuntime()
        val input = "abc".toByteArray()
        runtime.enqueue(input, digest(input))
        assertNull(runtime.claimNext())
        runtime.start()
        assertEquals("local-000001", runtime.claimNext()?.id)
    }

    @Test fun pausePreventsClaimingAndResumeContinues() {
        val runtime = LocalWorkerRuntime()
        val input = byteArrayOf(1)
        runtime.enqueue(input, digest(input))
        runtime.start()
        runtime.pause()
        assertNull(runtime.claimNext())
        runtime.start()
        assertNotNull(runtime.claimNext())
    }

    @Test fun stopCanClearQueue() {
        val runtime = LocalWorkerRuntime()
        val input = byteArrayOf(1)
        runtime.enqueue(input, digest(input))
        runtime.start()
        runtime.stop(clearQueue = true)
        assertEquals(0, runtime.pendingCount())
        assertNull(runtime.claimNext())
    }

    @Test(expected = IllegalArgumentException::class)
    fun queueRejectsInvalidDigest() {
        LocalWorkerRuntime().enqueue(byteArrayOf(1), "invalid")
    }
}
