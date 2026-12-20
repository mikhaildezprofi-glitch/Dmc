package world.dmc.worker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkerPolicyTest {
    @Test fun defaultsAreConservative() {
        val policy = WorkerPolicy()
        assertTrue(policy.wifiOnly)
        assertTrue(policy.chargingOnly)
        assertEquals(40, policy.minimumBatteryPercent)
        assertEquals(1, policy.maximumConcurrentTasks)
        assertTrue(policy.allowCpuTasks)
        assertTrue(!policy.allowAiTasks)
    }

    @Test(expected = IllegalArgumentException::class)
    fun batteryThresholdMustBeValid() {
        WorkerPolicy(minimumBatteryPercent = 101)
    }
}
