package io.github.tuhinsu.corecommunication.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import io.github.tuhinsu.corecommunication.data.db.entity.OnionServiceEntity
import io.github.tuhinsu.corecommunication.data.db.entity.OnionServiceStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface OnionServiceDao {
    @Query("SELECT * FROM onion_services WHERE peerId = :peerId ORDER BY serviceKeyVersion DESC")
    fun observeForPeer(peerId: String): Flow<List<OnionServiceEntity>>

    @Query("SELECT * FROM onion_services WHERE peerId = :peerId AND status = 'ACTIVE' LIMIT 1")
    suspend fun getActiveForPeer(peerId: String): OnionServiceEntity?

    @Query("SELECT * FROM onion_services WHERE status = 'ACTIVE'")
    suspend fun getAllActive(): List<OnionServiceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(service: OnionServiceEntity)

    @Query("UPDATE onion_services SET status = :status, retiredAt = :retiredAt WHERE serviceId = :serviceId")
    suspend fun updateStatus(serviceId: String, status: OnionServiceStatus, retiredAt: Long?)
}
