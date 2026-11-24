package io.github.hisham1404.kanakku.data.crypto

import org.junit.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class WrappedKeyFileTest {
    private val iv = ByteArray(12) { (it + 1).toByte() }
    private val wrapped = ByteArray(WrappedKeyFile.WRAPPED_KEY_SIZE) { (100 + it).toByte() }

    @Test
    fun `a file reads back as it was written`() {
        val contents = WrappedKeyFile.decode(WrappedKeyFile.encode(iv, wrapped))
        assertContentEquals(iv, contents.iv)
        assertContentEquals(wrapped, contents.wrappedKey)
    }

    @Test
    fun `the file is the version, the IV length, the IV and the wrapped key`() {
        val bytes = WrappedKeyFile.encode(iv, wrapped)
        assertEquals(2 + 12 + 48, bytes.size)
        assertEquals(WrappedKeyFile.VERSION, bytes[0])
        assertEquals(12, bytes[1].toInt())
        assertContentEquals(iv, bytes.copyOfRange(2, 14))
        assertContentEquals(wrapped, bytes.copyOfRange(14, bytes.size))
    }

    @Test
    fun `bytes that are not such a file are refused`() {
        val good = WrappedKeyFile.encode(iv, wrapped)
        val bad = listOf(
            ByteArray(0),
            byteArrayOf(1),
            good.copyOf().also { it[0] = 2 }, // unknown version
            good.copyOf().also { it[1] = 5 }, // IV length out of range
            good.copyOf(good.size - 1), // cut short
            good + 0, // one byte too many
        )
        bad.forEach { bytes -> assertFailsWith<IllegalArgumentException> { WrappedKeyFile.decode(bytes) } }
    }

    @Test
    fun `wrong sizes are refused when writing`() {
        assertFailsWith<IllegalArgumentException> { WrappedKeyFile.encode(ByteArray(8), wrapped) }
        assertFailsWith<IllegalArgumentException> { WrappedKeyFile.encode(iv, ByteArray(32)) }
    }
}
