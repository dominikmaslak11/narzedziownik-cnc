package pl.narzedziownik.cnc.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface TokenStore {
    fun read(): String?
    fun write(token: String?)
}

/** Sekret (token danych albo klucz API) zaszyfrowany kluczem z Android Keystore; klucz nie opuszcza telefonu. */
class SecretStore(context: Context, private val entry: String = "token") : TokenStore {
    private val prefs = context.getSharedPreferences("sekrety", Context.MODE_PRIVATE)

    override fun read(): String? {
        val stored = prefs.getString(entry, null) ?: return null
        return try {
            val (iv, data) = stored.split(":").map { Base64.decode(it, Base64.NO_WRAP) }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            cipher.doFinal(data).decodeToString()
        } catch (e: Exception) {
            Log.w("Dane", "Nie można odczytać zapisanego tokena", e)
            null
        }
    }

    override fun write(token: String?) {
        if (token == null) {
            prefs.edit().remove(entry).apply()
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val data = cipher.doFinal(token.encodeToByteArray())
        val encode = { bytes: ByteArray -> Base64.encodeToString(bytes, Base64.NO_WRAP) }
        prefs.edit().putString(entry, "${encode(cipher.iv)}:${encode(data)}").apply()
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (store.getKey(ALIAS, null) as SecretKey?)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "token-danych"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

class PrefsSyncMemory(context: Context) : SyncMemory {
    private val prefs = context.getSharedPreferences("synchronizacja", Context.MODE_PRIVATE)

    override var entries: Map<String, Pair<String, String>>
        get() = prefs.all.mapNotNull { (name, value) ->
            val parts = (value as? String)?.split("|", limit = 2)
            if (parts?.size == 2) name to (parts[0] to parts[1]) else null
        }.toMap()
        set(value) {
            val editor = prefs.edit().clear()
            value.forEach { (name, entry) -> editor.putString(name, "${entry.first}|${entry.second}") }
            editor.apply()
        }
}
