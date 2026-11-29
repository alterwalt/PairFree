package io.github.omegadestroyer.pairfree.bluetooth

import java.util.concurrent.atomic.AtomicLong

/** Development-only transport trace, gated by BuildConfig.DEBUG in SppLink. GAIA decoding is only an annotation. */
internal class SppTrace(private val log: (String) -> Unit, private val nanos: () -> Long) {
    private val link = links.incrementAndGet()
    private var writes = 0L
    private var incoming = ByteArray(0)

    fun begin(bytes: ByteArray): Long = (++writes).also { record("TX_BEGIN id=$it", bytes) }
    fun success(id: Long) = record("TX_OK id=$id")
    fun failure(id: Long, failure: Exception) = record("TX_FAILED id=$id error=${failure.javaClass.simpleName}")
    fun receive(bytes: ByteArray) {
        record("RX_CHUNK", bytes)
        incoming += bytes
        while (incoming.isNotEmpty()) {
            if (incoming[0].toInt() and 255 != 255) { incoming = incoming.drop(1).toByteArray(); continue }
            if (incoming.size < 3) break
            val version = incoming[1].toInt() and 255
            if (version !in 3..4 || incoming[2].toInt() and 254 != 0) {
                incoming = incoming.drop(1).toByteArray(); continue
            }
            if (incoming.size < 8) break
            val size = 8 + (incoming[3].toInt() and 255) + (incoming[2].toInt() and 1)
            if (incoming.size < size) break
            record("RX_FRAME", incoming.copyOfRange(0, size))
            incoming = incoming.copyOfRange(size, incoming.size)
        }
    }

    private fun record(event: String, bytes: ByteArray? = null) {
        val stamp = "SPP link=$link mono_ns=${nanos()} $event"
        if (bytes == null) { log(stamp); return }
        val gaia = if (bytes.size >= 8 && bytes[0].toInt() and 255 == 255 && (bytes[1].toInt() and 255) in 3..4) {
            " vendor=${bytes.copyOfRange(4, 6).hex()} command=${bytes.copyOfRange(6, 8).hex()}"
        } else ""
        // Stay below Logcat's entry limit even for other brands' larger packets. Offsets preserve every byte.
        bytes.toList().chunked(512).forEachIndexed { i, part ->
            log("$stamp bytes=${bytes.size} offset=${i * 512}$gaia hex=${part.toByteArray().hex()}")
        }
    }

    private fun ByteArray.hex() = joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
    private companion object { val links = AtomicLong() }
}
