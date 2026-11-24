package io.github.hisham1404.kanakku.data.db

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EncryptionCheckTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val plainHeader = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

    /** 16 bytes in the shape of a SQLCipher salt. Made up. */
    private val saltLike = ByteArray(16) { (it * 37 + 11).toByte() }

    @Test
    fun `the plain SQLite header is seen as not encrypted`() {
        assertTrue(EncryptionCheck.isPlainSqlite(plainHeader))
        assertTrue(EncryptionCheck.isPlainSqlite(plainHeader + ByteArray(4080)))
    }

    @Test
    fun `a salt, a short start or a near miss is not the plain header`() {
        assertFalse(EncryptionCheck.isPlainSqlite(saltLike))
        assertFalse(EncryptionCheck.isPlainSqlite(ByteArray(0)))
        assertFalse(EncryptionCheck.isPlainSqlite(plainHeader.copyOf(15)))
        // "SQLite format 3" followed by something other than the zero byte.
        assertFalse(EncryptionCheck.isPlainSqlite(plainHeader.copyOf(15) + '!'.code.toByte()))
    }

    @Test
    fun `a plain database file fails the check`() {
        val file = write("plain.db", plainHeader + ByteArray(4080))
        assertFailsWith<DatabaseNotEncryptedException> { EncryptionCheck.requireEncrypted(file) }
    }

    @Test
    fun `an encrypted file passes`() {
        EncryptionCheck.requireEncrypted(write("encrypted.db", saltLike + ByteArray(4080) { 7 }))
    }

    @Test
    fun `a missing or empty file holds no data yet and passes`() {
        EncryptionCheck.requireEncrypted(File(folder.root, "missing.db"))
        EncryptionCheck.requireEncrypted(write("empty.db", ByteArray(0)))
    }

    @Test
    fun `only the start of the file is read`() {
        assertContentEquals(saltLike, EncryptionCheck.readStart(write("long.db", saltLike + ByteArray(100))))
        assertEquals(5, EncryptionCheck.readStart(write("short.db", ByteArray(5))).size)
        assertEquals(0, EncryptionCheck.readStart(File(folder.root, "none.db")).size)
    }

    private fun write(name: String, bytes: ByteArray): File = File(folder.root, name).apply { writeBytes(bytes) }
}
