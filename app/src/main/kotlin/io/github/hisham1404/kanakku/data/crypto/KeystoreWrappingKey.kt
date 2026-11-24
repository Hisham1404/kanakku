package io.github.hisham1404.kanakku.data.crypto

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * The AES-256 key in the Android Keystore that wraps the database key.
 *
 * The Android Keystore is a system service that keeps keys in the phone's secure hardware. The
 * app can ask it to encrypt or decrypt with a key, but can never read the key itself, so copying
 * the app's files to another phone gives nothing that opens the database.
 */
class KeystoreWrappingKey(private val alias: String = ALIAS) : WrappingKeyProvider {

    /** The key under [alias], or null when the Keystore has none. */
    override fun existing(): SecretKey? = keyStore().getKey(alias, null) as? SecretKey

    /** The key under [alias], made first when the Keystore has none. An existing key is never replaced. */
    override fun getOrCreate(): SecretKey = existing() ?: generate()

    private fun generate(): SecretKey {
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            // Workers open the database in the background, often while the phone is locked, so the
            // key must work without you. The app lock is a screen gate, not a key gate.
            .setUserAuthenticationRequired(false)
            .setUnlockedDeviceRequired(false)
            .build()
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(spec)
        return generator.generateKey()
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    companion object {
        /** Fixed for good: a key under another alias cannot unwrap the saved database key. */
        const val ALIAS = "kanakku_database_key_wrapper"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    }
}
