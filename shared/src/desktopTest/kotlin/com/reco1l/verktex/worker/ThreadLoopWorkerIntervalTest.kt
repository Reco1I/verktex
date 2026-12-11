package com.reco1l.verktex.worker

import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.milliseconds

class ThreadLoopWorkerIntervalTest {

    @Test
    fun `changing the interval while looping changes the rate`() {
        val loops = AtomicInteger()
        val worker = object : ThreadLoopWorker("interval_test", 50.milliseconds) {
            override fun onLoop() {
                loops.incrementAndGet()
            }
        }
        worker.start()
        try {
            Thread.sleep(300)
            val slow = loops.getAndSet(0)

            worker.minimumInterval = 2.milliseconds
            Thread.sleep(300)
            val fast = loops.get()

            // About 6 loops at 50 ms, about 150 at 2 ms: far apart whatever the machine's timing.
            assertTrue("$slow loops at 50 ms", slow in 2..10)
            assertTrue("$fast loops at 2 ms", fast > 50)
        } finally {
            worker.stop()
        }
    }
}
