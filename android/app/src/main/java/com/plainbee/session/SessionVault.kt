package com.plainbee.session

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import com.plainbee.data.Site
import com.plainbee.data.ninovaJson
import kotlinx.serialization.Serializable
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Serializable
data class Credentials(val username: String, val password: String) {
    /** Keeps the password out of logs and crash reports. */
    override fun toString() = "Credentials"
}

/**
 * The user's credentials, kept only with their consent. They are encrypted with a key that never leaves
 * this phone's Android Keystore. Session cookies need no copy: Android's WebView keeps them itself.
 */
class SessionVault(context: Context, private val name: String = "vault") {
    private val preferences = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    var credentials: Credentials?
        get() = preferences.getString(CREDENTIALS, null)?.let { stored -> runCatching { ninovaJson.decodeFromString<Credentials>(decrypt(stored)) }.getOrNull() }
        set(value) {
            val stored = value?.let { runCatching { encrypt(ninovaJson.encodeToString(it)) }.getOrNull() }
            preferences.edit(commit = true) {
                if (stored == null) remove(CREDENTIALS) else putString(CREDENTIALS, stored)
                remove(REFUSALS)
            }
        }

    /**
     * The sites that refused these credentials. Kept between launches so a refused password is not submitted
     * again on every start, which could lock the account. Any newly set credentials get a fresh chance.
     */
    var refusals: Set<Site>
        get() = preferences.getStringSet(REFUSALS, null).orEmpty().mapNotNull { name -> Site.entries.firstOrNull { it.name == name } }.toSet()
        set(value) = preferences.edit(commit = true) { putStringSet(REFUSALS, value.map { it.name }.toSet()) }

    fun clear() {
        preferences.edit(commit = true) { clear() }
        runCatching { keyStore().deleteEntry(name) }
    }

    private fun encrypt(text: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val bytes = Base64.decode(stored, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_SIZE)) }
        return cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE).decodeToString()
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private fun key(): SecretKey = keyStore().getKey(name, null) as? SecretKey
        ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).apply {
            init(
                KeyGenParameterSpec.Builder(name, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
        }.generateKey()

    private companion object {
        const val CREDENTIALS = "credentials"
        const val REFUSALS = "refusals"
        const val PROVIDER = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
    }
}
