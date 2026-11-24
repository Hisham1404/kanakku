package io.github.hisham1404.kanakku.data.db

import java.io.File
import java.io.FileInputStream

/** Thrown when the database file turns out to be plain SQLite, readable by any tool. */
class DatabaseNotEncryptedException(message: String) : IllegalStateException(message)

/**
 * The encryption check from the PRD: a plain SQLite tool must not be able to read the database.
 *
 * Every plain SQLite file starts with the 16 bytes "SQLite format 3" and a zero byte. A file
 * encrypted by SQLCipher starts with 16 random bytes (its salt) instead. So if the file starts with
 * the plain header, encryption is not on: for example, SQLCipher quietly skips encryption when it
 * is given an empty key.
 */
object EncryptionCheck {
    private val PLAIN_HEADER = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

    /** How many bytes from the start of the file the check reads. */
    val HEADER_SIZE = PLAIN_HEADER.size

    /** True when [fileStart] begins with the plain SQLite header, so the file is not encrypted. */
    fun isPlainSqlite(fileStart: ByteArray): Boolean =
        fileStart.size >= HEADER_SIZE && PLAIN_HEADER.indices.all { fileStart[it] == PLAIN_HEADER[it] }

    /**
     * Throws [DatabaseNotEncryptedException] when [file] starts with the plain SQLite header. A file
     * that does not exist, or is shorter than the header, holds no data yet and passes.
     */
    fun requireEncrypted(file: File) {
        if (isPlainSqlite(readStart(file))) {
            throw DatabaseNotEncryptedException(
                "The database file is plain SQLite, not encrypted. Kanakku stops here rather than keep your data unencrypted.",
            )
        }
    }

    /** Up to the first [HEADER_SIZE] bytes of [file]: fewer when the file is shorter, none when it does not exist. */
    fun readStart(file: File): ByteArray {
        if (!file.isFile) return ByteArray(0)
        FileInputStream(file).use { input ->
            val buffer = ByteArray(HEADER_SIZE)
            var count = 0
            while (count < HEADER_SIZE) {
                val read = input.read(buffer, count, HEADER_SIZE - count)
                if (read < 0) break
                count += read
            }
            return buffer.copyOf(count)
        }
    }
}
