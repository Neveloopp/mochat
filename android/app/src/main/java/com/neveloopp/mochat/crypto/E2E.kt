package com.neveloopp.mochat.crypto

import android.util.Base64
import com.neveloopp.mochat.data.Db
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.SessionBuilder
import org.signal.libsignal.protocol.SessionCipher
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.ecc.ECKeyPair
import org.signal.libsignal.protocol.ecc.ECPublicKey
import org.signal.libsignal.protocol.fingerprint.NumericFingerprintGenerator
import org.signal.libsignal.protocol.groups.GroupCipher
import org.signal.libsignal.protocol.groups.GroupSessionBuilder
import org.signal.libsignal.protocol.kem.KEMKeyPair
import org.signal.libsignal.protocol.kem.KEMKeyType
import org.signal.libsignal.protocol.kem.KEMPublicKey
import org.signal.libsignal.protocol.message.CiphertextMessage
import org.signal.libsignal.protocol.message.PreKeySignalMessage
import org.signal.libsignal.protocol.message.SenderKeyDistributionMessage
import org.signal.libsignal.protocol.message.SignalMessage
import org.signal.libsignal.protocol.state.KyberPreKeyRecord
import org.signal.libsignal.protocol.state.PreKeyBundle
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.SignedPreKeyRecord
import org.signal.libsignal.protocol.util.KeyHelper

fun ByteArray.b64(): String = Base64.encodeToString(this, Base64.NO_WRAP)

fun String.unb64(): ByteArray = Base64.decode(this, Base64.NO_WRAP)

data class Sealed(val kind: Int, val body: String)

class E2E(private val db: Db) {
    private val store = SignalStore(db)

    private fun address(userId: String) = SignalProtocolAddress(userId, 1)

    val ready get() = db.get("self", "identity") != null

    fun publishableKeys(): JSONObject {
        if (!ready) {
            db.put("self", "identity", IdentityKeyPair.generate().serialize())
            db.putText("self", "registration", KeyHelper.generateRegistrationId(false).toString())
        }
        val identity = store.identityKeyPair

        if (!store.containsSignedPreKey(1)) {
            val pair = ECKeyPair.generate()
            val signature = identity.privateKey.calculateSignature(pair.publicKey.serialize())
            store.storeSignedPreKey(1, SignedPreKeyRecord(1, System.currentTimeMillis(), pair, signature))
        }
        if (!store.containsKyberPreKey(1)) {
            val pair = KEMKeyPair.generate(KEMKeyType.KYBER_1024)
            val signature = identity.privateKey.calculateSignature(pair.publicKey.serialize())
            store.storeKyberPreKey(1, KyberPreKeyRecord(1, System.currentTimeMillis(), pair, signature))
        }
        val signed = store.loadSignedPreKey(1)
        val kyber = store.loadKyberPreKey(1)

        return JSONObject()
            .put("registrationId", store.localRegistrationId)
            .put("identityKey", identity.publicKey.serialize().b64())
            .put("signed", JSONObject().put("id", 1).put("key", signed.keyPair.publicKey.serialize().b64()).put("signature", signed.signature.b64()))
            .put("kyber", JSONObject().put("id", 1).put("key", kyber.keyPair.publicKey.serialize().b64()).put("signature", kyber.signature.b64()))
            .put("preKeys", createPreKeys())
    }

    fun createPreKeys(count: Int = 100): JSONArray {
        val start = db.text("self", "nextPreKey")?.toInt() ?: 1
        db.putText("self", "nextPreKey", "${start + count}")
        return JSONArray(
            (start until start + count).map { id ->
                val pair = ECKeyPair.generate()
                store.storePreKey(id, PreKeyRecord(id, pair))
                JSONObject().put("id", id).put("key", pair.publicKey.serialize().b64())
            },
        )
    }

    fun hasSession(userId: String) = store.containsSession(address(userId))

    fun openSession(me: String, userId: String, bundle: JSONObject) {
        val signed = bundle.getJSONObject("signed")
        val kyber = bundle.getJSONObject("kyber")
        val oneTime = bundle.optJSONObject("preKey")
        val preKeyBundle = PreKeyBundle(
            bundle.getInt("registrationId"),
            1,
            oneTime?.getInt("id") ?: PreKeyBundle.NULL_PRE_KEY_ID,
            oneTime?.let { ECPublicKey(it.getString("key").unb64()) },
            signed.getInt("id"),
            ECPublicKey(signed.getString("key").unb64()),
            signed.getString("signature").unb64(),
            IdentityKey(bundle.getString("identityKey").unb64()),
            kyber.getInt("id"),
            KEMPublicKey(kyber.getString("key").unb64()),
            kyber.getString("signature").unb64(),
        )
        SessionBuilder(store, address(userId), address(me)).process(preKeyBundle)
    }

    fun encrypt(me: String, userId: String, plain: String): Sealed {
        val message = SessionCipher(store, address(me), address(userId)).encrypt(plain.toByteArray())
        return Sealed(message.type, message.serialize().b64())
    }

    fun decrypt(me: String, userId: String, kind: Int, body: String): String {
        val bytes = body.unb64()
        val cipher = SessionCipher(store, address(me), address(userId))
        return when (kind) {
            CiphertextMessage.PREKEY_TYPE -> cipher.decrypt(PreKeySignalMessage(bytes))
            CiphertextMessage.WHISPER_TYPE -> cipher.decrypt(SignalMessage(bytes))
            CiphertextMessage.SENDERKEY_TYPE -> GroupCipher(store, address(userId)).decrypt(bytes)
            else -> error("kind $kind")
        }.decodeToString()
    }

    private fun distribution(chatId: String): UUID =
        db.text("distribution", chatId)?.let(UUID::fromString)
            ?: UUID.randomUUID().also { db.putText("distribution", chatId, it.toString()) }

    fun senderKey(me: String, chatId: String): String =
        GroupSessionBuilder(store).create(address(me), distribution(chatId)).serialize().b64()

    fun acceptSenderKey(userId: String, key: String) {
        GroupSessionBuilder(store).process(address(userId), SenderKeyDistributionMessage(key.unb64()))
    }

    fun encryptGroup(me: String, chatId: String, plain: String): Sealed {
        val message = GroupCipher(store, address(me)).encrypt(distribution(chatId), plain.toByteArray())
        return Sealed(message.type, message.serialize().b64())
    }

    fun rotateSenderKey(chatId: String) {
        db.remove("distribution", chatId)
        db.remove("shared", chatId)
    }

    fun forget(userId: String) {
        store.deleteSession(address(userId))
        db.remove("identity", "$userId.1")
    }

    fun safetyNumber(me: String, userId: String): String? {
        val theirs = store.getIdentity(address(userId)) ?: return null
        return NumericFingerprintGenerator(5200)
            .createFor(2, me.toByteArray(), store.identityKeyPair.publicKey, userId.toByteArray(), theirs)
            .displayableFingerprint
            .displayText
    }
}
