package io.github.hisham1404.kanakku.data.crypto

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The key store's logic, with a software AES key standing in for the Android Keystore, which the
 * laptop does not have. On the phone the same code runs with KeystoreWrappingKey.
 */
class DatabaseKeyStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    /** Counts how often a wrapping key is made, so the tests can see that none is made over old data. */
    private class SoftwareWrappingKeys : WrappingKeyProvider {
        var key: SecretKey? = null
        var made = 0

        override fun existing(): SecretKey? = key

        override fun getOrCreate(): SecretKey = key ?: newAesKey().also {
            key = it
            made++
        }
    }

    private val wrappingKeys = SoftwareWrappingKeys()
    private val keyFile get() = File(folder.root, "no_backup/kanakku-db.key")
    private val databaseFile get() = File(folder.root, "databases/kanakku.db")

    private fun store() = DatabaseKeyStore(keyFile, databaseFile, wrappingKeys)

    @Test
    fun `first run makes a 32-byte key and saves only its wrapped form`() {
        val key = store().loadOrCreate()
        assertEquals(32, key.size)
        assertTrue(keyFile.isFile)
        val saved = keyFile.readBytes()
        assertEquals(2 + 12 + WrappedKeyFile.WRAPPED_KEY_SIZE, saved.size)
        assertFalse(saved.containsRun(key), "the plain key must not be in the file")
        assertFalse(File(keyFile.parentFile, keyFile.name + ".tmp").exists())
        assertEquals(1, wrappingKeys.made)
    }

    @Test
    fun `later starts unwrap the same key`() {
        val first = store().loadOrCreate()
        val second = store().loadOrCreate()
        assertContentEquals(first, second)
        assertEquals(1, wrappingKeys.made)
    }

    @Test
    fun `each new install gets its own random key`() {
        val first = store().loadOrCreate()
        val other = DatabaseKeyStore(File(folder.root, "other.key"), File(folder.root, "other.db"), SoftwareWrappingKeys())
        assertFalse(first.contentEquals(other.loadOrCreate()))
    }

    @Test
    fun `a missing Keystore key fails loudly and no new key replaces the saved one`() {
        store().loadOrCreate()
        val savedBefore = keyFile.readBytes()
        wrappingKeys.key = null

        assertFailsWith<DatabaseKeyException> { store().loadOrCreate() }
        assertContentEquals(savedBefore, keyFile.readBytes())
        assertEquals(1, wrappingKeys.made)
    }

    @Test
    fun `a different wrapping key cannot unwrap the saved key`() {
        store().loadOrCreate()
        wrappingKeys.key = newAesKey()
        assertFailsWith<DatabaseKeyException> { store().loadOrCreate() }
    }

    @Test
    fun `a damaged key file fails loudly`() {
        store().loadOrCreate()
        val saved = keyFile.readBytes()

        keyFile.writeBytes(saved.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() })
        assertFailsWith<DatabaseKeyException> { store().loadOrCreate() }

        keyFile.writeBytes(saved.copyOf(10))
        assertFailsWith<DatabaseKeyException> { store().loadOrCreate() }
    }

    @Test
    fun `a database whose key file is gone is never given a new key`() {
        databaseFile.parentFile!!.mkdirs()
        databaseFile.writeBytes(ByteArray(4096) { 3 })

        assertFailsWith<DatabaseKeyException> { store().loadOrCreate() }
        assertFalse(keyFile.exists())
        assertEquals(0, wrappingKeys.made)
    }

    private fun ByteArray.containsRun(run: ByteArray): Boolean =
        (0..size - run.size).any { start -> run.indices.all { this[start + it] == run[it] } }

    private companion object {
        fun newAesKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    }
}
