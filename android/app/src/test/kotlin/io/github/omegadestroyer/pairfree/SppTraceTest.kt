package io.github.omegadestroyer.pairfree

import io.github.omegadestroyer.pairfree.bluetooth.SppTrace
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.IOException

class SppTraceTest {
    private fun bytes(hex: String) = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test fun capturesOriginalHeadersAndReassemblesSplitAndCombinedReplies() {
        val lines = mutableListOf<String>()
        val trace = SppTrace(lines::add) { 123L }
        val reply = bytes("ff030001001d8e0100")
        trace.receive(reply.copyOfRange(0, 5))
        assertFalse(lines.any { "RX_FRAME" in it })
        trace.receive(reply.copyOfRange(5, reply.size) + reply)
        assertEquals(2, lines.count { "RX_FRAME" in it && "hex=ff030001001d8e0100" in it })
        assertTrue(lines.last().contains("vendor=001d command=8e01"))
    }

    @Test fun distinguishesWriteAttemptSuccessAndFailureAndKeepsEveryByte() {
        val lines = mutableListOf<String>()
        val trace = SppTrace(lines::add) { 456L }
        val frame = bytes("ff04000a001d0e01a1fe980bb8fd300b330d")
        val first = trace.begin(frame)
        assertFalse(lines.any { "TX_OK" in it })
        trace.success(first)
        val second = trace.begin(frame)
        trace.failure(second, IOException("private details"))
        assertTrue(lines.any { "TX_OK id=$first" in it })
        assertTrue(lines.any { "TX_FAILED id=$second error=IOException" in it })
        assertFalse(lines.any { "private details" in it })
        assertEquals(2, lines.count { "hex=ff04000a001d0e01a1fe980bb8fd300b330d" in it })
        lines.clear()
        trace.receive(ByteArray(1300) { 1 })
        assertEquals(listOf(0, 512, 1024), lines.map { it.substringAfter("offset=").substringBefore(' ').toInt() })
        assertEquals(2600, lines.sumOf { it.substringAfter("hex=").length })
    }
}
