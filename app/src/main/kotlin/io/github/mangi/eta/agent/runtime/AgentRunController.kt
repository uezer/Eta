package io.github.mangi.eta.agent.runtime

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.ArrayDeque
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

internal class AgentRunController {
    private val resources = CopyOnWriteArraySet<CancellableResource>()

    @Volatile
    private var cancelled = false

    val isCancelled: Boolean
        get() = cancelled

    private val lock = ReentrantLock()
    private val pauseCondition = lock.newCondition()
    data class PendingSteer(
        val id: Int,
        val text: String,
        val explicitId: Boolean = false,
    )

    private val steeringMessages = ArrayDeque<PendingSteer>()
    private var nextAutoSteerId = 1
    private var acceptingSteering = true
    @Volatile
    private var paused = false

    val isPaused: Boolean
        get() = paused

    fun cancel() {
        lock.withLock {
            cancelled = true
            acceptingSteering = false
            steeringMessages.clear()
            paused = false
            pauseCondition.signalAll()
        }
        resources.forEach { resource ->
            runCatching { resource.cancel() }
        }
    }

    /**
     * 将补充指令排入下一个 turn。steering 不取消当前模型请求或工具批次。
     */
    fun steer(text: String): Boolean {
        val prompt = text.trim()
        if (prompt.isBlank()) return false
        lock.withLock {
            if (cancelled || !acceptingSteering) return false
            steeringMessages.addLast(PendingSteer(id = nextAutoSteerId++, text = prompt, explicitId = false))
        }
        return true
    }

    /** 以显式索引将补充指令排入队列，便于模型消费前按 ID 撤回或编辑（对齐 Mika RunInbox）。 */
    fun steer(id: Int, text: String): Boolean {
        val prompt = text.trim()
        if (id <= 0 || prompt.isBlank()) return false
        lock.withLock {
            if (cancelled || !acceptingSteering) return false
            if (id >= nextAutoSteerId) nextAutoSteerId = id + 1
            steeringMessages.addLast(PendingSteer(id = id, text = prompt, explicitId = true))
        }
        return true
    }

    /**
     * 在模型尚未消费前原子撤回一条插话；若已被模型读走、已取消或已关闭则返回 null。
     */
    fun withdrawSteer(id: Int): String? =
        lock.withLock {
            if (cancelled || !acceptingSteering) return null
            val iter = steeringMessages.iterator()
            while (iter.hasNext()) {
                val entry = iter.next()
                if (entry.id == id) {
                    iter.remove()
                    return entry.text
                }
            }
            null
        }

    /**
     * 在模型尚未消费前原地修改队列中某条插话的文本；若已消费或已关闭返回 false。
     */
    fun editSteer(id: Int, newText: String): Boolean {
        val prompt = newText.trim()
        if (prompt.isBlank()) return false
        return lock.withLock {
            if (cancelled || !acceptingSteering) return false
            val items = steeringMessages.toMutableList()
            val idx = items.indexOfFirst { it.id == id }
            if (idx < 0) return false
            items[idx] = items[idx].copy(text = prompt)
            steeringMessages.clear()
            items.forEach(steeringMessages::addLast)
            true
        }
    }

    /** 默认逐条消费，避免后来的补充指令越过前一条的模型回合。 */
    fun pollSteeringEntry(): PendingSteer? =
        lock.withLock { steeringMessages.pollFirst() }

    fun pollSteeringMessage(): String? = pollSteeringEntry()?.text

    /**
     * 自然结束前原子地消费最后一条 steering；若队列为空则永久关闭本 run 的接收入口。
     * 这样 Service 不会在 loop 已返回后仍把补充指令误报为已接收。
     */
    fun pollSteeringEntryOrSeal(): PendingSteer? =
        lock.withLock {
            steeringMessages.pollFirst()?.let { return it }
            acceptingSteering = false
            null
        }

    fun pollSteeringOrSeal(): String? = pollSteeringEntryOrSeal()?.text

    val hasPendingSteering: Boolean
        get() = lock.withLock { steeringMessages.isNotEmpty() }

    /**
     * 暂停执行：后续 [throwIfCancelled] 调用会阻塞挂起，直到 [resume] 或 [cancel]。
     * 在工作线程的检查点调用，不会阻塞调用方线程。
     */
    fun pause() {
        lock.withLock { paused = true }
    }

    /**
     * 恢复执行：唤醒被 [throwIfCancelled] 阻塞的工作线程，从挂起点继续。
     */
    fun resume() {
        lock.withLock {
            paused = false
            pauseCondition.signalAll()
        }
    }

    /**
     * 检查点：若已取消则抛异常；若已暂停则阻塞挂起直到恢复或取消。
     * 在 agent 循环的每轮/每步调用，实现暂停可恢复、取消即终止。
     */
    fun throwIfCancelled() {
        lock.withLock {
            while (paused && !cancelled) {
                try {
                    pauseCondition.await()
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    cancelled = true
                }
            }
        }
        if (cancelled) throw AgentRunCancelledException()
    }

    fun awaitRetryDelay(delayMs: Long) {
        throwIfCancelled()
        val cancelledLatch = CountDownLatch(1)
        val binding = register { cancelledLatch.countDown() }
        try {
            cancelledLatch.await(delayMs, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw AgentRunCancelledException()
        } finally {
            binding.close()
        }
        throwIfCancelled()
    }

    fun register(cancel: () -> Unit): ResourceBinding {
        val resource = CancellableResource(cancel)
        resources.add(resource)
        if (cancelled) resource.cancel()
        return ResourceBinding { resources.remove(resource) }
    }

    inner class ResourceBinding internal constructor(private val closeBlock: () -> Unit) {
        fun close() {
            closeBlock()
        }
    }

    private class CancellableResource(private val cancelBlock: () -> Unit) {
        private val cancelled = AtomicBoolean(false)

        fun cancel() {
            if (cancelled.compareAndSet(false, true)) cancelBlock()
        }
    }
}

internal class AgentRunCancelledException : RuntimeException("Agent run cancelled")
