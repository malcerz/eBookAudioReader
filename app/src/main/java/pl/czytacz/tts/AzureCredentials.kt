package pl.czytacz.tts

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The API key never enters TtsSettings, diagnostics, exports or GitHub. */
object AzureCredentials {
    private const val ALIAS = "czytacz.azure.speech.v1"
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun key(): SecretKey {
        (store().getKey(ALIAS,null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    private fun prefs(c:Context)=c.getSharedPreferences("azure_credentials",Context.MODE_PRIVATE)
    @Synchronized fun save(c:Context,value:String) {
        val v=value.trim()
        require(v.length in 16..256 && v.all { it.code in 33..126 }) {"Invalid Azure key"}
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key())
        val encoded=Base64.encodeToString(cipher.iv+cipher.doFinal(v.toByteArray(Charsets.UTF_8)),Base64.NO_WRAP)
        check(prefs(c).edit().putString("key",encoded).commit())
    }
    @Synchronized fun load(c:Context):String? {
        val saved=prefs(c).getString("key",null)?:return null
        return runCatching {
            val bytes=Base64.decode(saved,Base64.NO_WRAP)
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE,store().getKey(ALIAS,null) as SecretKey,GCMParameterSpec(128,bytes.copyOfRange(0,12)))
            String(cipher.doFinal(bytes.copyOfRange(12,bytes.size)),Charsets.UTF_8)
        }.getOrNull()
    }
    fun hasKey(c:Context)=load(c)!=null
    @Synchronized fun clear(c:Context){prefs(c).edit().remove("key").commit();runCatching{store().deleteEntry(ALIAS)}}
}
