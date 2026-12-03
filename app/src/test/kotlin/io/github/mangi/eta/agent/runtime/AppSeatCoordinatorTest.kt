package io.github.mangi.eta.agent.runtime

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSeatCoordinatorTest {

    @Test
    fun samePackage_queuesFifoAndWakesOnRelease() {
        val coordinator = AppSeatCoordinator()
        coordinator.acquire("run-1", "com.tencent.mm")
        assertEquals("run-1", coordinator.ownerOf("com.tencent.mm"))

        val waitingLatch = CountDownLatch(1)
        val acquiredLatch = CountDownLatch(1)
        val worker = thread {
            coordinator.acquire(
                runId = "run-2",
                packageName = "com.tencent.mm",
                onWaiting = { waitingLatch.countDown() },
                onAcquired = { acquiredLatch.countDown() },
            )
        }

        assertTrue(waitingLatch.await(2, TimeUnit.SECONDS))
        assertEquals("com.tencent.mm", coordinator.snapshotFor("run-2").waitingForPackage)

        coordinator.releaseAll("run-1")
        assertTrue(acquiredLatch.await(2, TimeUnit.SECONDS))
        assertEquals("run-2", coordinator.ownerOf("com.tencent.mm"))
        assertNull(coordinator.snapshotFor("run-2").waitingForPackage)

        coordinator.releaseAll("run-2")
        worker.join(2_000)
        assertNull(coordinator.ownerOf("com.tencent.mm"))
    }

    @Test
    fun differentPackages_runConcurrentlyWithoutBlocking() {
        val coordinator = AppSeatCoordinator()
        coordinator.acquire("run-1", "com.tencent.mm")
        coordinator.acquire("run-2", "com.eg.android.AlipayGphone")

        assertEquals("run-1", coordinator.ownerOf("com.tencent.mm"))
        assertEquals("run-2", coordinator.ownerOf("com.eg.android.AlipayGphone"))
    }

    @Test
    fun mutualWait_detectsDeadlockImmediately() {
        val coordinator = AppSeatCoordinator()
        coordinator.acquire("run-A", "pkg.one")
        coordinator.acquire("run-B", "pkg.two")

        val waitingLatch = CountDownLatch(1)
        val workerA = thread {
            runCatching {
                coordinator.acquire(
                    runId = "run-A",
                    packageName = "pkg.two",
                    onWaiting = { waitingLatch.countDown() },
                )
            }
        }
        assertTrue(waitingLatch.await(2, TimeUnit.SECONDS))

        val deadlockRef = AtomicReference<AppSeatDeadlockException?>()
        try {
            coordinator.acquire("run-B", "pkg.one")
        } catch (e: AppSeatDeadlockException) {
            deadlockRef.set(e)
        }
        val ex = deadlockRef.get()
        assertNotNull(ex)
        assertEquals("run-B", ex?.runId)
        assertEquals("pkg.one", ex?.requestedPackage)
        assertEquals("run-A", ex?.blockingRunId)

        coordinator.releaseAll("run-B")
        workerA.join(2_000)
        coordinator.releaseAll("run-A")
    }
}
