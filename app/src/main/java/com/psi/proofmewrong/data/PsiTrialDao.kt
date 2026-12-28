package com.psi.proofmewrong.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PsiTrialDao {
    @Query("SELECT * FROM psi_trials ORDER BY timestampMillis DESC")
    fun observeAll(): Flow<List<PsiTrialEntity>>

    @Query("SELECT * FROM psi_trials ORDER BY timestampMillis ASC")
    suspend fun getAllAscending(): List<PsiTrialEntity>

    @Insert
    suspend fun insert(entity: PsiTrialEntity): Long

    @Query("DELETE FROM psi_trials")
    suspend fun deleteAll()
}
