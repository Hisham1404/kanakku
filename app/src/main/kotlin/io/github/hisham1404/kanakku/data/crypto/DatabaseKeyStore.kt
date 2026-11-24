package io.github.hisham1404.kanakku.data.crypto

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Thrown when the database key cannot be made or read. The database cannot be opened without it. */
class DatabaseKeyException(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)

/** Where the AES key that wraps the database key lives. On the phone it is the Android Keystore. */
interface WrappingKeyProvider {
    /** The wrapping key, or null when it does not exist. */
    fun existing(): SecretKey?

    /** The wrapping key, made first if it does not exist yet. Never replaces one that exists. */
    fun getOrCreate(): SecretKey
}

/**
 * Gives the app the key that opens the encrypted database (CLAUDE.md rule 7).
 *
 * On first run it makes 32 random bytes, encrypts ("wraps") them with an AES-256 key held by
 * [wrappingKeys], and saves the result in [keyFile]. On every later start it reads the file and
 * decrypts ("unwraps") the key again. The plain key is never written to disk.
 *
 * It never makes a new key over existing data. When [databaseFile] exists but [keyFile] does not,
 * or the saved key cannot be unwrapped, it throws [DatabaseKeyException] instead: a new key would
 * lock the old data away for good.
 */
class DatabaseKeyStore(
    private val keyFile: File,
    private val databaseFile: File,
    private val wrappingKeys: WrappingKeyProvider,
    private val random: SecureRandom = SecureRandom(),
) {
    /**
     * Returns the 32-byte database key, making and saving it on first run. The caller owns the
     * array and should fill it with zeros once it is no longer needed.
     */
    fun loadOrCreate(): ByteArray = if (keyFile.exists()) unwrapSavedKey() else createKey()

    private fun unwrapSavedKey(): ByteArray {
        try {
            val saved = WrappedKeyFile.decode(keyFile.readBytes())
            val wrappingKey = wrappingKeys.existing() ?: throw DatabaseKeyException(
                "The Keystore key that protects the database key is missing, so the database cannot be opened. " +
                    "No new key is made, because it could not open the existing data.",
            )
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, wrappingKey, GCMParameterSpec(GCM_TAG_BITS, saved.iv))
            val key = cipher.doFinal(saved.wrappedKey)
            if (key.size != KEY_SIZE) {
                key.fill(0)
                throw DatabaseKeyException("The unwrapped database key has the wrong length.")
            }
            return key
        } catch (e: DatabaseKeyException) {
            throw e
        } catch (e: Exception) {
            // A damaged key file, a Keystore key that no longer works, or a wrapped key that fails
            // GCM's check all end here, with the cause attached.
            throw DatabaseKeyException("The database key could not be unwrapped, so the database cannot be opened.", e)
        }
    }

    private fun createKey(): ByteArray {
        if (databaseFile.exists()) {
            throw DatabaseKeyException(
                "The database exists but its key file is missing. No new key is made, because it could not open the existing data.",
            )
        }
        val key = ByteArray(KEY_SIZE)
        random.nextBytes(key)
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            // No IV is passed in: the cipher makes a fresh random one. The Keystore insists on this
            // and refuses an IV chosen by the app.
            cipher.init(Cipher.ENCRYPT_MODE, wrappingKeys.getOrCreate())
            val wrapped = cipher.doFinal(key)
            writeAtomically(keyFile, WrappedKeyFile.encode(cipher.iv, wrapped))

            // Read the file back before any data depends on it, so a key that cannot be unwrapped
            // fails now, while there is nothing to lose.
            val check = unwrapSavedKey()
            val same = check.contentEquals(key)
            check.fill(0)
            if (!same) throw DatabaseKeyException("The saved database key does not read back the same.")
            return key
        } catch (e: Exception) {
            key.fill(0)
            keyFile.delete()
            if (e is DatabaseKeyException) throw e
            throw DatabaseKeyException("The database key could not be made and saved.", e)
        }
    }

    /** Writes [bytes] to a temporary file first, then renames it, so a crash never leaves half a key file. */
    private fun writeAtomically(file: File, bytes: ByteArray) {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, file.name + ".tmp")
        FileOutputStream(temp).use { out ->
            out.write(bytes)
            out.fd.sync()
        }
        if (!temp.renameTo(file)) {
            temp.delete()
            throw IOException("Could not save the database key file.")
        }
    }

    private companion object {
        const val KEY_SIZE = 32
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
    }
}
