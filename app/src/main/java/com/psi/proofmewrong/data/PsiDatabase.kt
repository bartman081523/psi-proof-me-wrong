package com.psi.proofmewrong.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [PsiTrialEntity::class], version = 1, exportSchema = false)
abstract class PsiDatabase : RoomDatabase() {
    abstract fun trialDao(): PsiTrialDao

    companion object {
        @Volatile
        private var instance: PsiDatabase? = null

        fun getInstance(context: Context): PsiDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    PsiDatabase::class.java,
                    "psi_proof_me_wrong.db"
                ).build().also { instance = it }
            }
        }
    }
}
