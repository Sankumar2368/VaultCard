package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CardDao {
    @Query("SELECT * FROM encrypted_cards ORDER BY updatedAt DESC")
    fun observeAllCards(): Flow<List<EncryptedCardEntity>>

    @Query("SELECT * FROM encrypted_cards WHERE id = :id")
    suspend fun getCardById(id: Long): EncryptedCardEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCard(card: EncryptedCardEntity): Long

    @Update
    suspend fun updateCard(card: EncryptedCardEntity)

    @Query("DELETE FROM encrypted_cards WHERE id = :id")
    suspend fun deleteCardById(id: Long)
}

@Dao
interface AuditLogDao {
    @Query("SELECT * FROM encrypted_audit_logs ORDER BY timestampMillis DESC")
    fun observeAllLogs(): Flow<List<EncryptedAuditLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: EncryptedAuditLogEntity): Long
}
