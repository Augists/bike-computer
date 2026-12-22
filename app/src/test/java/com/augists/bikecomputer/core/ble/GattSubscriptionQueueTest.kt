package com.augists.bikecomputer.core.ble

import org.junit.Assert.assertEquals
import org.junit.Test

class GattSubscriptionQueueTest {
    @Test
    fun `第一项确认后才写第二项并忽略无关回调`() {
        val writes = mutableListOf<String>()
        val results = mutableListOf<Pair<String, Boolean>>()
        var finished = 0
        val queue = GattSubscriptionQueue<String>(
            write = { writes.add(it) },
            onResult = { target, success -> results += target to success },
            onComplete = { finished++ },
        )
        queue.start(listOf("CSC", "HR"))
        queue.onWriteComplete("HR", true)
        assertEquals(listOf("CSC"), writes)
        assertEquals(emptyList<Pair<String, Boolean>>(), results)

        queue.onWriteComplete("CSC", true)
        assertEquals(listOf("CSC", "HR"), writes)
        assertEquals(0, finished)
        queue.onWriteComplete("HR", false)
        assertEquals(listOf("CSC" to true, "HR" to false), results)
        assertEquals(1, finished)
    }

    @Test
    fun `写入立即失败时继续下一项且断开后忽略迟到回调`() {
        val writes = mutableListOf<String>()
        val results = mutableListOf<Pair<String, Boolean>>()
        var finished = 0
        val queue = GattSubscriptionQueue<String>(
            write = { target ->
                writes += target
                target == "HR"
            },
            onResult = { target, success -> results += target to success },
            onComplete = { finished++ },
        )
        queue.start(listOf("CSC", "HR"))
        assertEquals(listOf("CSC", "HR"), writes)
        assertEquals(listOf("CSC" to false), results)

        queue.clear()
        queue.onWriteComplete("HR", true)
        assertEquals(listOf("CSC" to false), results)
        assertEquals(0, finished)
    }
}
