package com.example.wellness.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "wellness_sessions")
data class WellnessSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userEmail: String,
    val gameId: String,
    val durationSeconds: Int,
    val summary: String,
    val completedAtLabel: String,
    val completedAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "mood_check_ins")
data class MoodCheckInEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userEmail: String,
    val moodId: String,
    val note: String,
    val timestampLabel: String,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Dao
interface WellnessDao {
    @Query("SELECT * FROM wellness_sessions WHERE userEmail = :email ORDER BY completedAtEpochMs DESC")
    fun observeSessionsForUser(email: String): Flow<List<WellnessSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(entity: WellnessSessionEntity): Long

    @Query("DELETE FROM wellness_sessions WHERE userEmail = :email")
    suspend fun clearSessionsForUser(email: String)

    @Query("SELECT * FROM mood_check_ins WHERE userEmail = :email ORDER BY createdAtEpochMs DESC")
    fun observeMoodsForUser(email: String): Flow<List<MoodCheckInEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMood(entity: MoodCheckInEntity): Long

    @Query("DELETE FROM mood_check_ins WHERE userEmail = :email")
    suspend fun clearMoodsForUser(email: String)
}

/**
 * Isolated Room database exclusively for Stress Relief & Mind Wellness so existing
 * PostureGuard database tables and migrations remain completely untouched.
 */
@Database(
    entities = [
        WellnessSessionEntity::class,
        MoodCheckInEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class WellnessDatabase : RoomDatabase() {
    abstract fun wellnessDao(): WellnessDao

    companion object {
        @Volatile
        private var INSTANCE: WellnessDatabase? = null

        fun getInstance(context: Context): WellnessDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    WellnessDatabase::class.java,
                    "postureguard_wellness.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
