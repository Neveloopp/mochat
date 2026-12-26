package com.neveloopp.mochat.crypto

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import org.json.JSONObject
import java.security.*
import java.security.spec.*
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object BotCrypto {
    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        prefs = context.getSharedPreferences("botkeys", Context.MODE_PRIVATE)
        if (prefs.contains("private")) return
        val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        prefs.edit().putString("private", pair.private.encoded.b64()).putString("public", pair.public.encoded.b64()).commit()
    }

    val publicKey get() = prefs.getString("public", "").orEmpty()
    private fun bytes(value: String) = Base64.decode(value, Base64.NO_WRAP)

    private fun cipher(mode: Int, other: String, iv: ByteArray): Cipher {
        val factory = KeyFactory.getInstance("EC")
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(factory.generatePrivate(PKCS8EncodedKeySpec(bytes(prefs.getString("private", "")!!))))
        agreement.doPhase(factory.generatePublic(X509EncodedKeySpec(bytes(other))), true)
        val key = SecretKeySpec(MessageDigest.getInstance("SHA-256").digest(agreement.generateSecret()), "AES")
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, key, GCMParameterSpec(128, iv)) }
    }

    fun seal(other: String, text: String): JSONObject {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        return JSONObject().put("iv", iv.b64()).put("data", cipher(Cipher.ENCRYPT_MODE, other, iv).doFinal(text.toByteArray()).b64())
    }

    fun open(other: String, box: JSONObject) =
        cipher(Cipher.DECRYPT_MODE, other, bytes(box.getString("iv"))).doFinal(bytes(box.getString("data"))).decodeToString()

    /** La primera clave vista de cada bot queda fijada; si el servidor la cambia, no se acepta. */
    fun pinned(bot: String) = prefs.getString("pin:$bot", null)
    fun pin(bot: String, key: String) { if (key.isNotEmpty() && pinned(bot) == null) prefs.edit().putString("pin:$bot", key).apply() }
}
