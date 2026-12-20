package world.dmc.worker

import java.util.ArrayDeque

enum class LocalWorkerState { STOPPED, READY, RUNNING, PAUSED }

data class LocalComputeTask(
    val id: String,
    val input: ByteArray,
    val expectedInputSha256: String
)

data class LocalTaskRecord(
    val taskId: String,
    val status: String,
    val durationMs: Long
)

class LocalWorkerRuntime(private val maximumQueueSize: Int = 10) {
    private val queue = ArrayDeque<LocalComputeTask>()
    private val records = mutableListOf<LocalTaskRecord>()
    private var sequence = 0L
    @Volatile var state: LocalWorkerState = LocalWorkerState.STOPPED
        private set

    @Synchronized fun start() {
        if (state == LocalWorkerState.STOPPED || state == LocalWorkerState.PAUSED || state == LocalWorkerState.READY) {
            state = LocalWorkerState.RUNNING
        }
    }

    @Synchronized fun pause() {
        if (state == LocalWorkerState.RUNNING || state == LocalWorkerState.READY) state = LocalWorkerState.PAUSED
    }

    @Synchronized fun stop(clearQueue: Boolean) {
        state = LocalWorkerState.STOPPED
        if (clearQueue) queue.clear()
    }

    @Synchronized fun enqueue(input: ByteArray, expectedInputSha256: String): String {
        require(input.size <= CpuSha256Module.MAX_INPUT_BYTES)
        require(expectedInputSha256.matches(Regex("^[a-f0-9]{64}$")))
        require(queue.size < maximumQueueSize) { "Local queue is full" }
        sequence++
        val id = "local-%06d".format(sequence)
        queue.addLast(LocalComputeTask(id, input.copyOf(), expectedInputSha256))
        return id
    }

    @Synchronized fun claimNext(): LocalComputeTask? {
        if (state != LocalWorkerState.RUNNING) return null
        return queue.pollFirst()
    }

    @Synchronized fun complete(taskId: String, outputSha256: String, durationMs: Long) {
        require(outputSha256.matches(Regex("^[a-f0-9]{64}$")))
        records.add(LocalTaskRecord(taskId, "SUCCESS", durationMs.coerceAtLeast(0)))
        trimHistory()
    }

    @Synchronized fun fail(taskId: String, reason: String) {
        records.add(LocalTaskRecord(taskId, "FAILED: ${reason.take(80)}", 0))
        trimHistory()
    }

    @Synchronized fun pendingCount(): Int = queue.size
    @Synchronized fun history(): List<LocalTaskRecord> = records.toList()

    private fun trimHistory() {
        while (records.size > 20) records.removeAt(0)
    }
}
