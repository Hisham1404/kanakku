package io.github.hisham1404.kanakku.data.crypto

/**
 * The layout of the small file that holds the wrapped (encrypted) database key. The plain key is
 * never written anywhere.
 *
 *     byte 0          format version, always 1
 *     byte 1          length of the IV, n (AES-GCM uses 12)
 *     bytes 2..n+1    the IV that AES-GCM used to wrap the key
 *     the other 48    the wrapped 32-byte key, then GCM's 16-byte authentication tag
 *
 * The IV ("initialisation vector") is a random value that must be different every time a key
 * encrypts something. It is not secret, so it is stored beside the wrapped key.
 */
object WrappedKeyFile {
    /** The only format version so far. A new layout would get a new number and code to read the old one. */
    const val VERSION: Byte = 1

    /** A 32-byte key wrapped with AES-GCM is 48 bytes: the key and the 16-byte tag. */
    const val WRAPPED_KEY_SIZE = 48

    private val IV_SIZES = 12..16

    /**
     * What the file holds, read back by [decode].
     *
     * @property iv the IV that AES-GCM used to wrap the key.
     * @property wrappedKey the wrapped key followed by GCM's tag.
     */
    class Contents(val iv: ByteArray, val wrappedKey: ByteArray)

    /** The file's bytes for this [iv] and [wrappedKey]. */
    fun encode(iv: ByteArray, wrappedKey: ByteArray): ByteArray {
        require(iv.size in IV_SIZES) { "Unexpected IV length: ${iv.size}" }
        require(wrappedKey.size == WRAPPED_KEY_SIZE) { "Unexpected wrapped key length: ${wrappedKey.size}" }
        return byteArrayOf(VERSION, iv.size.toByte()) + iv + wrappedKey
    }

    /** Reads a file written by [encode]. Throws IllegalArgumentException when the bytes are not such a file. */
    fun decode(bytes: ByteArray): Contents {
        require(bytes.size >= 2) { "The key file is too short" }
        require(bytes[0] == VERSION) { "Unknown key file version: ${bytes[0]}" }
        val ivSize = bytes[1].toInt()
        require(ivSize in IV_SIZES) { "Unexpected IV length: $ivSize" }
        require(bytes.size == 2 + ivSize + WRAPPED_KEY_SIZE) { "The key file has the wrong length: ${bytes.size}" }
        return Contents(
            iv = bytes.copyOfRange(2, 2 + ivSize),
            wrappedKey = bytes.copyOfRange(2 + ivSize, bytes.size),
        )
    }
}
