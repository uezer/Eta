package io.github.mangi.eta.agent.runtime

import java.util.ArrayDeque
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

internal class AppSeatDeadlockException(
    val runId: String,
    val requestedPackage: String,
    val blockingRunId: String,
) : IllegalStateException(
    "检测到应用席位互等死锁：任务 $runId 请求 $requestedPackage，与持有者 $blockingRunId 形成等待环",
)

/**
 * 并发任务按 App 包名抢占席位协调器：
 * - 同一 App 包名同一时刻只允许一个 Run 操作，其余 Run 按 FIFO 排队等待；
 * - 不同 App 包名互不阻塞，支持多虚拟屏并发；
 * - 入队前执行 Wait-For Graph 环路检测，发现互等死锁立即拒绝并抛出 [AppSeatDeadlockException]。
 */
internal class AppSeatCoordinator {
    data class SeatSnapshot(
        val heldPackages: Set<String> = emptySet(),
        val waitingForPackage: String? = null,
    )

    private class Waiter(val runId: String) {
        var cancelled: Boolean = false
    }

    private val lock = ReentrantLock()
    private val changed = lock.newCondition()

    /** packageName -> ownerRunId */
    private val owners = linkedMapOf<String, String>()

    /** runId -> held packages */
    private val heldByRun = linkedMapOf<String, LinkedHashSet<String>>()

    /** packageName -> FIFO waiting queue */
    private val queues = linkedMapOf<String, ArrayDeque<Waiter>>()

    /** runId -> currently waiting packageName */
    private val waitingFor = linkedMapOf<String, String>()

    fun snapshotFor(runId: String): SeatSnapshot = lock.withLock {
        SeatSnapshot(
            heldPackages = heldByRun[runId]?.toSet().orEmpty(),
            waitingForPackage = waitingFor[runId],
        )
    }

    fun ownerOf(packageName: String): String? = lock.withLock {
        owners[normalizePackage(packageName)]
    }

    /**
     * 为 [runId] 申请 [packageName] 的独占操作席位。
     * 若已被自身持有则重入直接返回；若被其他任务持有则先做死锁环路检测再排队等待。
     */
    fun acquire(
        runId: String,
        packageName: String,
        onWaiting: ((String) -> Unit)? = null,
        onAcquired: ((String) -> Unit)? = null,
    ) {
        val pkg = normalizePackage(packageName)
        require(runId.isNotBlank() && pkg.isNotBlank())
        var notifiedWaiting = false
        var waiter: Waiter? = null

        lock.withLock {
            val currentOwner = owners[pkg]
            if (currentOwner == runId) return
            if (currentOwner == null && queues[pkg].isNullOrEmpty()) {
                grantLocked(runId, pkg)
                onAcquired?.invoke(pkg)
                return
            }
            if (currentOwner != null && wouldDeadlockLocked(runId, currentOwner)) {
                throw AppSeatDeadlockException(runId, pkg, currentOwner)
            }
            val queue = queues.getOrPut(pkg) { ArrayDeque() }
            val w = Waiter(runId)
            waiter = w
            queue.addLast(w)
            waitingFor[runId] = pkg
        }

        if (!notifiedWaiting) {
            notifiedWaiting = true
            onWaiting?.invoke(pkg)
        }

        lock.withLock {
            val w = waiter!!
            try {
                while (true) {
                    if (w.cancelled) {
                        throw AgentRunCancelledException()
                    }
                    val queue = queues[pkg]
                    if (owners[pkg] == null && queue?.peekFirst() === w) {
                        queue.removeFirst()
                        if (queue.isEmpty()) queues.remove(pkg)
                        if (waitingFor[runId] == pkg) waitingFor.remove(runId)
                        grantLocked(runId, pkg)
                        break
                    }
                    val currentOwner = owners[pkg]
                    if (currentOwner != null && currentOwner != runId && wouldDeadlockLocked(runId, currentOwner)) {
                        removeWaiterLocked(pkg, w)
                        throw AppSeatDeadlockException(runId, pkg, currentOwner)
                    }
                    try {
                        changed.await()
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        removeWaiterLocked(pkg, w)
                        throw AgentRunCancelledException()
                    }
                }
            } finally {
                if (owners[pkg] != runId && waitingFor[runId] == pkg) {
                    waitingFor.remove(runId)
                }
            }
        }
        onAcquired?.invoke(pkg)
    }

    fun releasePackage(runId: String, packageName: String) {
        val pkg = normalizePackage(packageName)
        lock.withLock {
            if (owners[pkg] == runId) {
                owners.remove(pkg)
                heldByRun[runId]?.remove(pkg)
                if (heldByRun[runId].isNullOrEmpty()) heldByRun.remove(runId)
                changed.signalAll()
            }
        }
    }

    /** 任务结束或取消时调用：释放所有已持有席位并取消其排队等待。 */
    fun releaseAll(runId: String) {
        lock.withLock {
            val held = heldByRun.remove(runId)
            held?.forEach { pkg ->
                if (owners[pkg] == runId) owners.remove(pkg)
            }
            waitingFor.remove(runId)?.let { waitingPkg ->
                queues[waitingPkg]?.forEach { w ->
                    if (w.runId == runId) w.cancelled = true
                }
            }
            queues.entries.removeIf { (_, q) ->
                q.removeIf { it.runId == runId && it.cancelled }
                q.isEmpty()
            }
            changed.signalAll()
        }
    }

    private fun grantLocked(runId: String, pkg: String) {
        owners[pkg] = runId
        heldByRun.getOrPut(runId) { LinkedHashSet() }.add(pkg)
    }

    private fun removeWaiterLocked(pkg: String, waiter: Waiter) {
        queues[pkg]?.remove(waiter)
        if (queues[pkg].isNullOrEmpty()) queues.remove(pkg)
        if (waitingFor[waiter.runId] == pkg) waitingFor.remove(waiter.runId)
        changed.signalAll()
    }

    /** 从 [blockingRunId] 沿 waitingFor -> owners 边追踪，看是否能回到 [requesterRunId]。 */
    private fun wouldDeadlockLocked(requesterRunId: String, blockingRunId: String): Boolean {
        val visited = HashSet<String>()
        var cursor: String? = blockingRunId
        while (cursor != null && visited.add(cursor)) {
            if (cursor == requesterRunId) return true
            val nextPkg = waitingFor[cursor] ?: return false
            cursor = owners[nextPkg]
        }
        return false
    }

    private fun normalizePackage(packageName: String): String = packageName.trim()
}
