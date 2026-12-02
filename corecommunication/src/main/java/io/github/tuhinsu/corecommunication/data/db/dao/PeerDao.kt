package io.github.tuhinsu.corecommunication.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import io.github.tuhinsu.corecommunication.data.db.entity.PeerEntity
import io.github.tuhinsu.corecommunication.data.db.entity.TrustedStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface PeerDao {
    @Query("SELECT * FROM peers ORDER BY displayName ASC")
    fun observeAll(): Flow<List<PeerEntity>>

    @Query("SELECT * FROM peers WHERE trustedStatus = :status ORDER BY displayName ASC")
    fun observeByStatus(status: TrustedStatus = TrustedStatus.TRUSTED): Flow<List<PeerEntity>>

    @Query("SELECT * FROM peers WHERE peerId = :peerId LIMIT 1")
    suspend fun getById(peerId: String): PeerEntity?

    @Query("SELECT * FROM peers WHERE identityPublicKey = :publicKeyBase64 LIMIT 1")
    suspend fun getByPublicKey(publicKeyBase64: String): PeerEntity?

    @Query("UPDATE peers SET identityPublicKey = :publicKey, identityFingerprint = :fingerprint, currentOnionAddress = :onionAddress, serviceKeyVersion = :version, lastSeen = :timestamp WHERE peerId = :peerId")
    suspend fun updateIdentityAndOnion(peerId: String, publicKey: String, fingerprint: String, onionAddress: String, version: Int, timestamp: Long)

    @Query("SELECT * FROM peers WHERE peerId = :peerId LIMIT 1")
    fun observeById(peerId: String): Flow<PeerEntity?>

    @Query("SELECT * FROM peers WHERE trustedStatus = 'TRUSTED'")
    suspend fun getAllTrusted(): List<PeerEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(peer: PeerEntity)

    @Update
    suspend fun update(peer: PeerEntity)

    @Query("UPDATE peers SET currentOnionAddress = :onionAddress, serviceKeyVersion = :version, lastSeen = :timestamp WHERE peerId = :peerId")
    suspend fun updateOnionAddress(peerId: String, onionAddress: String, version: Int, timestamp: Long)

    @Query("UPDATE peers SET lastSeen = :timestamp WHERE peerId = :peerId")
    suspend fun updateLastSeen(peerId: String, timestamp: Long)

    @Query("UPDATE peers SET displayName = :displayName, currentOnionAddress = :onionAddress WHERE peerId = :peerId")
    suspend fun updateContactDetails(peerId: String, displayName: String, onionAddress: String)

    @Query("UPDATE peers SET displayName = :displayName, currentOnionAddress = :onionAddress, identityPublicKey = :publicKey, identityFingerprint = :fingerprint, serviceKeyVersion = :version, lastSeen = :timestamp WHERE peerId = :peerId")
    suspend fun updateFullContact(
        peerId: String,
        displayName: String,
        onionAddress: String,
        publicKey: String,
        fingerprint: String,
        version: Int,
        timestamp: Long
    )

    @Query("UPDATE peers SET trustedStatus = :status WHERE peerId = :peerId")
    suspend fun updateStatus(peerId: String, status: TrustedStatus)

    @Query("DELETE FROM peers WHERE peerId = :peerId")
    suspend fun deleteById(peerId: String)
}
