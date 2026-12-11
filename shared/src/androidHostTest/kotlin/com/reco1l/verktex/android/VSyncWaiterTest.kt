package com.reco1l.verktex.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * The cases of osu-droid#675's and #676's tests, with a source the test answers by hand.
 */
class VSyncWaiterTest {

    private class ManualSource : VSyncWaiter.VSyncSource {
        var callback: VSyncWaiter.VSyncSource.Callback? = null
        val requests = mutableListOf<Long>()

        override fun requestVSync(callback: VSyncWaiter.VSyncSource.Callback, request: Long) {
            this.callback = callback
            requests += request
        }

        override fun quit() {}

        fun answer(request: Long) = callback!!.onVSync(request)
    }

    private val timeoutNanos = TimeUnit.MILLISECONDS.toNanos(200)
    private val source = ManualSource()
    private val waiter = VSyncWaiter(source, timeoutNanos)

    // How long a wait took, in nanoseconds.
    private fun timeWait(): Long {
        val start = System.nanoTime()
        waiter.waitForVSync()
        return System.nanoTime() - start
    }

    @Test
    fun `the first wait doesn't wait, and requests the next refresh`() {
        assertTrue(timeWait() < timeoutNanos / 2)
        assertEquals(listOf(1L), source.requests)
    }

    @Test
    fun `a wait ends once its request is answered`() {
        waiter.waitForVSync()
        source.answer(1)
        assertTrue(timeWait() < timeoutNanos / 2)
        assertEquals(listOf(1L, 2L), source.requests)
    }

    @Test
    fun `a wait gives up after the timeout`() {
        waiter.waitForVSync()
        assertTrue(timeWait() >= timeoutNanos)
    }

    @Test
    fun `a late callback of a wait that timed out doesn't end the next wait`() {
        waiter.waitForVSync()
        // Nothing answers request 1: the wait times out and requests 2.
        waiter.waitForVSync()
        // Request 1's callback arrives late, reporting request 1.
        source.answer(1)
        assertTrue(timeWait() >= timeoutNanos)
    }

    @Test
    fun `a lost callback doesn't stall the later waits`() {
        waiter.waitForVSync()
        waiter.waitForVSync()
        // Request 1's callback was lost, the next one answers request 2, covering it.
        source.answer(2)
        assertTrue(timeWait() < timeoutNanos / 2)
        source.answer(3)
        assertTrue(timeWait() < timeoutNanos / 2)
    }
}
