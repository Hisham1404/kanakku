package io.github.hisham1404.kanakku.data.crypto

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SqlCipherKeyTest {
    @Test
    fun `the passphrase is x, a quote, 64 hex digits and a quote`() {
        val key = ByteArray(32) { it.toByte() }
        val passphrase = SqlCipherKey.rawKeyPassphrase(key)
        assertEquals(67, passphrase.size)
        assertEquals(
            "x'000102030405060708090A0B0C0D0E0F101112131415161718191A1B1C1D1E1F'",
            passphrase.toString(Charsets.US_ASCII),
        )
    }

    @Test
    fun `bytes above 127 become the right hex digits`() {
        val key = ByteArray(32) { if (it % 2 == 0) 0xFF.toByte() else 0x80.toByte() }
        val hex = SqlCipherKey.rawKeyPassphrase(key).toString(Charsets.US_ASCII).removePrefix("x'").removeSuffix("'")
        assertEquals("FF80".repeat(16), hex)
    }

    @Test
    fun `only a 32-byte key is accepted`() {
        assertFailsWith<IllegalArgumentException> { SqlCipherKey.rawKeyPassphrase(ByteArray(16)) }
        assertFailsWith<IllegalArgumentException> { SqlCipherKey.rawKeyPassphrase(ByteArray(0)) }
    }
}
