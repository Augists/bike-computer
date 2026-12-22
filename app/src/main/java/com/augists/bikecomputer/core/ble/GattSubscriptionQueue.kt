package com.augists.bikecomputer.core.ble

/** 一条 GATT 连接一次只提交一次 CCCD 写入。 */
internal class GattSubscriptionQueue<T : Any>(
    private val write: (T) -> Boolean,
    private val onResult: (T, Boolean) -> Unit,
    private val onComplete: () -> Unit,
) {
    private val pending = ArrayDeque<T>()
    private var active: T? = null

    fun start(targets: List<T>) {
        clear()
        pending.addAll(targets)
        writeNext()
    }

    fun onWriteComplete(target: T, success: Boolean) {
        if (target != active) return
        active = null
        onResult(target, success)
        writeNext()
    }

    fun clear() {
        active = null
        pending.clear()
    }

    private fun writeNext() {
        while (pending.isNotEmpty()) {
            val target = pending.removeFirst()
            active = target
            if (write(target)) return
            active = null
            onResult(target, false)
        }
        onComplete()
    }
}
