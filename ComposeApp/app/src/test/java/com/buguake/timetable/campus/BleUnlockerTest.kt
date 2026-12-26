package com.buguake.timetable.campus

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * 官方客户端按 20 字节一包写特征值；整包直写会在部分门锁上返回
 * GATT_INVALID_ATTRIBUTE_LENGTH（状态 13）。这里锁住分包边界。
 */
class BleUnlockerTest {

    private fun payload(size: Int) = ByteArray(size) { it.toByte() }

    @Test
    fun `26 byte unlock command splits into 20 plus 6`() {
        val payload = payload(26)

        val chunks = splitBleCommand(payload)

        assertEquals(2, chunks.size)
        assertEquals(20, chunks[0].size)
        assertEquals(6, chunks[1].size)
        assertArrayEquals(payload, chunks.fold(ByteArray(0)) { acc, bytes -> acc + bytes })
    }

    @Test
    fun `payload up to 20 bytes stays in one write`() {
        assertEquals(1, splitBleCommand(payload(20)).size)
        assertEquals(1, splitBleCommand(payload(1)).size)
    }

    @Test
    fun `payload over 20 bytes gets another chunk`() {
        assertEquals(2, splitBleCommand(payload(21)).size)
        assertEquals(3, splitBleCommand(payload(41)).size)
    }

    @Test
    fun `secret threshold matches 20 byte characteristic limit`() {
        // buildUnlockPayload 长度 = secret.length + 14
        assertEquals(1, splitBleCommand(payload(6 + 14)).size)
        assertEquals(2, splitBleCommand(payload(7 + 14)).size)
    }

    @Test
    fun `invalid chunk size is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            splitBleCommand(payload(26), chunkSize = 0)
        }
    }
}
