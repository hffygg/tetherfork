package app.tether.client.screen

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The Android phone's unlock PIN, password or pattern, remembered on request so Unlock is one tap: encrypted with a key that
 * lives in this phone's Android Keystore (never leaves it, not in backups), the ciphertext in the app's preferences.
 */
class PinStore(context: Context) {
    private val prefs = context.getSharedPreferences("remote_screen", Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    val has: Boolean get() = prefs.contains(PREF)

    fun save(secret: String) = runCatching {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val sealed = c.iv + c.doFinal(secret.toByteArray())
        prefs.edit().putString(PREF, Base64.encodeToString(sealed, Base64.NO_WRAP)).apply()
    }.isSuccess

    fun load(): String? = runCatching {
        val b = Base64.decode(prefs.getString(PREF, null) ?: return null, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12)) }
        String(c.doFinal(b, 12, b.size - 12))
    }.getOrNull()

    fun forget() = prefs.edit().remove(PREF).remove(PREF_PATTERN).apply()

    /** The remembered secret is a pattern (its dots, [app.tether.core.screen.Up.Pattern]), not a PIN or password. */
    var isPattern: Boolean
        get() = prefs.getBoolean(PREF_PATTERN, false)
        set(v) = prefs.edit().putBoolean(PREF_PATTERN, v).apply()

    private companion object {
        const val ALIAS = "tether-remote-screen-unlock"; const val PREF = "unlock"; const val PREF_PATTERN = "unlock_pattern"
    }
}
