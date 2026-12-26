package com.neveloopp.mochat.crypto

import com.neveloopp.mochat.data.Db
import java.util.UUID
import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.InvalidKeyIdException
import org.signal.libsignal.protocol.NoSessionException
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.ecc.ECPublicKey
import org.signal.libsignal.protocol.groups.state.SenderKeyRecord
import org.signal.libsignal.protocol.state.IdentityKeyStore
import org.signal.libsignal.protocol.state.KyberPreKeyRecord
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.SessionRecord
import org.signal.libsignal.protocol.state.SignalProtocolStore
import org.signal.libsignal.protocol.state.SignedPreKeyRecord

class SignalStore(private val db: Db) : SignalProtocolStore {
    private fun key(address: SignalProtocolAddress) = "${address.name}.${address.deviceId}"

    override fun getIdentityKeyPair() = IdentityKeyPair(db.get("self", "identity")!!)

    override fun getLocalRegistrationId() = db.text("self", "registration")!!.toInt()

    override fun saveIdentity(address: SignalProtocolAddress, identityKey: IdentityKey): IdentityKeyStore.IdentityChange {
        val previous = getIdentity(address)
        db.put("identity", key(address), identityKey.serialize())
        return if (previous == null || previous == identityKey) {
            IdentityKeyStore.IdentityChange.NEW_OR_UNCHANGED
        } else {
            IdentityKeyStore.IdentityChange.REPLACED_EXISTING
        }
    }

    override fun isTrustedIdentity(address: SignalProtocolAddress, identityKey: IdentityKey, direction: IdentityKeyStore.Direction) =
        getIdentity(address).let { it == null || it == identityKey }

    override fun getIdentity(address: SignalProtocolAddress) = db.get("identity", key(address))?.let { IdentityKey(it) }

    override fun loadPreKey(preKeyId: Int) =
        db.get("prekey", "$preKeyId")?.let { PreKeyRecord(it) } ?: throw InvalidKeyIdException("prekey $preKeyId")

    override fun storePreKey(preKeyId: Int, record: PreKeyRecord) = db.put("prekey", "$preKeyId", record.serialize())

    override fun containsPreKey(preKeyId: Int) = db.get("prekey", "$preKeyId") != null

    override fun removePreKey(preKeyId: Int) = db.remove("prekey", "$preKeyId")

    override fun loadSession(address: SignalProtocolAddress): SessionRecord? =
        db.get("session", key(address))?.let { SessionRecord(it) }

    override fun loadExistingSessions(addresses: List<SignalProtocolAddress>): List<SessionRecord> =
        addresses.map { loadSession(it) ?: throw NoSessionException(it, "no session") }

    override fun getSubDeviceSessions(name: String): List<Int> = emptyList()

    override fun storeSession(address: SignalProtocolAddress, record: SessionRecord) =
        db.put("session", key(address), record.serialize())

    override fun containsSession(address: SignalProtocolAddress) = db.get("session", key(address)) != null

    override fun deleteSession(address: SignalProtocolAddress) = db.remove("session", key(address))

    override fun deleteAllSessions(name: String) = db.remove("session", "$name.1")

    override fun loadSignedPreKey(signedPreKeyId: Int) =
        db.get("signed", "$signedPreKeyId")?.let { SignedPreKeyRecord(it) } ?: throw InvalidKeyIdException("signed $signedPreKeyId")

    override fun loadSignedPreKeys() = db.all("signed").values.map { SignedPreKeyRecord(it) }

    override fun storeSignedPreKey(signedPreKeyId: Int, record: SignedPreKeyRecord) =
        db.put("signed", "$signedPreKeyId", record.serialize())

    override fun containsSignedPreKey(signedPreKeyId: Int) = db.get("signed", "$signedPreKeyId") != null

    override fun removeSignedPreKey(signedPreKeyId: Int) = db.remove("signed", "$signedPreKeyId")

    override fun loadKyberPreKey(kyberPreKeyId: Int) =
        db.get("kyber", "$kyberPreKeyId")?.let { KyberPreKeyRecord(it) } ?: throw InvalidKeyIdException("kyber $kyberPreKeyId")

    override fun loadKyberPreKeys() = db.all("kyber").values.map { KyberPreKeyRecord(it) }

    override fun storeKyberPreKey(kyberPreKeyId: Int, record: KyberPreKeyRecord) =
        db.put("kyber", "$kyberPreKeyId", record.serialize())

    override fun containsKyberPreKey(kyberPreKeyId: Int) = db.get("kyber", "$kyberPreKeyId") != null

    override fun markKyberPreKeyUsed(kyberPreKeyId: Int, signedPreKeyId: Int, baseKey: ECPublicKey) = Unit

    override fun storeSenderKey(sender: SignalProtocolAddress, distributionId: UUID, record: SenderKeyRecord) =
        db.put("senderkey", "${key(sender)}/$distributionId", record.serialize())

    override fun loadSenderKey(sender: SignalProtocolAddress, distributionId: UUID): SenderKeyRecord? =
        db.get("senderkey", "${key(sender)}/$distributionId")?.let { SenderKeyRecord(it) }
}
