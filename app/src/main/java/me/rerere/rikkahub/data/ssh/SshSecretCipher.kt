package me.rerere.rikkahub.data.ssh

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val TAG = "SshSecretCipher"

/**
 * String-level encryption for saved SSH credentials (password, private key, passphrase),
 * matching the Keystore-backed AES/GCM posture of the provider credential stores and
 * [me.rerere.rikkahub.skills.js.SkillSecretsStore].
 *
 * A stored value is `ssh1:` + base64(iv || ciphertext). Anything without that prefix is
 * treated as a plaintext row written by an older build and returned verbatim, so upgrades
 * keep working; the row is re-written encrypted the next time it is saved (see
 * [me.rerere.rikkahub.data.repository.SshHostRepository]).
 *
 * The master key never leaves the Android Keystore, which means a backup restored on a
 * different device cannot decrypt these rows — that is intended, the ciphertext is useless
 * there and [decrypt] returns null instead of handing a garbage string to the SSH client.
 */
class SshSecretCipher {

    /** Encrypts [plain]; null / empty values stay null. Already-encrypted input is returned as-is. */
    fun encrypt(plain: String?): String? {
        if (plain.isNullOrEmpty() || plain.startsWith(PREFIX)) return plain
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            PREFIX + Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
        }.getOrElse {
            // Same fail-open as SkillSecretsStore: a broken Keystore must not cost the user
            // their saved credential. Logged without any part of the value.
            Log.w(TAG, "Keystore encrypt failed; storing the credential unchanged", it)
            plain
        }
    }

    /**
     * Decrypts a stored value. A value without the [PREFIX] is legacy plaintext and is
     * returned as-is. A prefixed value that cannot be decrypted (key regenerated, row
     * restored from another device) yields null: returning the ciphertext would feed it to
     * the SSH client as if it were a password.
     */
    fun decrypt(stored: String?): String? {
        if (stored.isNullOrEmpty()) return null
        if (!stored.startsWith(PREFIX)) return stored
        return runCatching {
            val raw = Base64.decode(stored.removePrefix(PREFIX), Base64.NO_WRAP)
            require(raw.size > IV_SIZE) { "ciphertext too short" }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateKey(),
                GCMParameterSpec(TAG_BITS, raw.copyOfRange(0, IV_SIZE)),
            )
            String(cipher.doFinal(raw.copyOfRange(IV_SIZE, raw.size)), Charsets.UTF_8)
        }.getOrElse {
            Log.w(TAG, "Keystore decrypt failed; treating the saved credential as absent")
            null
        }
    }

    /** True when [value] is already ciphertext (used to detect legacy plaintext rows). */
    fun isEncrypted(value: String?): Boolean = value?.startsWith(PREFIX) == true

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            generateKey()
        }
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "rikkahub_ssh_hosts_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
        const val TAG_BITS = 128

        /** Marks a value as our ciphertext; keeps legacy plaintext readable. */
        const val PREFIX = "ssh1:"
    }
}
