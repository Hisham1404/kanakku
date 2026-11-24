package io.github.hisham1404.kanakku.data.crypto

/** Turns the 32-byte database key into the passphrase SQLCipher is given. */
object SqlCipherKey {
    private const val KEY_SIZE = 32
    private val HEX_DIGITS = "0123456789ABCDEF".toByteArray(Charsets.US_ASCII)

    /**
     * SQLCipher's "raw key" form: the ASCII text x'…' around the key's 64 hex digits, 67 bytes in
     * all. Given this form, SQLCipher uses the bytes as the encryption key directly and skips its
     * slow passphrase stretching (PBKDF2), which only helps with a passphrase a person chose. This
     * key is already 32 random bytes.
     *
     * The text is built straight into a byte array, never a String, because a String cannot be
     * wiped from memory. Never change this form: the same key in another form opens nothing.
     */
    fun rawKeyPassphrase(key: ByteArray): ByteArray {
        require(key.size == KEY_SIZE) { "The database key must be $KEY_SIZE bytes" }
        val passphrase = ByteArray(2 + KEY_SIZE * 2 + 1)
        passphrase[0] = 'x'.code.toByte()
        passphrase[1] = '\''.code.toByte()
        for (i in key.indices) {
            val b = key[i].toInt() and 0xFF
            passphrase[2 + i * 2] = HEX_DIGITS[b ushr 4]
            passphrase[3 + i * 2] = HEX_DIGITS[b and 0x0F]
        }
        passphrase[passphrase.size - 1] = '\''.code.toByte()
        return passphrase
    }
}
