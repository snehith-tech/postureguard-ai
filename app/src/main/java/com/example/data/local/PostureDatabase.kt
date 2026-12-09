package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "users",
    indices = [Index(value = ["email"], unique = true)]
)
data class UserEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fullName: String,
    val email: String,
    val passwordHash: String,
    val salt: String,
    val roleTitle: String = "Knowledge Worker",
    val dailyGoalMinutes: Int = 240,
    val workHoursPerDay: Int = 8,
    val joinedDate: String
)

@Entity(tableName = "posture_sessions")
data class PostureSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userEmail: String = "",
    val timestampLabel: String,
    val dominantState: String,
    val primaryCategory: String,
    val durationSeconds: Long,
    val goodSeconds: Long = 0L,
    val poorSeconds: Long = 0L,
    val alertCount: Int = 0,
    val complianceScore: Int,
    val avgRsiScore: Float,
    val avgNeckAngleDeg: Float,
    val summary: String,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "exercise_completions")
data class ExerciseCompletionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userEmail: String = "",
    val exerciseId: String,
    val exerciseTitle: String,
    val targetRegion: String,
    val durationSeconds: Int,
    val completedAtLabel: String,
    val completedAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "rsi_screenings")
data class RsiScreeningEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userEmail: String = "",
    val riskScore: Int,
    val riskCategory: String,
    val factorsSummary: String,
    val recommendationsSummary: String,
    val timestampLabel: String,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Dao
interface UserDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertUser(user: UserEntity): Long

    @Query("SELECT * FROM users WHERE LOWER(email) = LOWER(:email) LIMIT 1")
    suspend fun findByEmail(email: String): UserEntity?

    @Query("UPDATE users SET passwordHash = :hash, salt = :salt WHERE LOWER(email) = LOWER(:email)")
    suspend fun updatePassword(email: String, hash: String, salt: String): Int

    @Query(
        "UPDATE users SET fullName = :fullName, roleTitle = :roleTitle, dailyGoalMinutes = :dailyGoalMinutes, workHoursPerDay = :workHoursPerDay WHERE LOWER(email) = LOWER(:email)"
    )
    suspend fun updateProfile(
        email: String,
        fullName: String,
        roleTitle: String,
        dailyGoalMinutes: Int,
        workHoursPerDay: Int
    ): Int
}

@Dao
interface PostureSessionDao {
    @Query("SELECT * FROM posture_sessions WHERE userEmail = :email ORDER BY createdAtEpochMs DESC")
    fun observeSessionsForUser(email: String): Flow<List<PostureSessionEntity>>

    @Query("SELECT * FROM posture_sessions ORDER BY createdAtEpochMs DESC")
    fun observeAllSessions(): Flow<List<PostureSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: PostureSessionEntity): Long

    @Query("DELETE FROM posture_sessions WHERE id = :id")
    suspend fun deleteSessionById(id: Long)

    @Query("DELETE FROM posture_sessions WHERE userEmail = :email")
    suspend fun clearSessionsForUser(email: String)

    @Query("DELETE FROM posture_sessions")
    suspend fun clearAllSessions()

    @Query("SELECT COUNT(*) FROM posture_sessions")
    suspend fun countSessions(): Int
}

@Dao
interface ExerciseCompletionDao {
    @Query("SELECT * FROM exercise_completions WHERE userEmail = :email ORDER BY completedAtEpochMs DESC")
    fun observeForUser(email: String): Flow<List<ExerciseCompletionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: ExerciseCompletionEntity): Long

    @Query("DELETE FROM exercise_completions WHERE userEmail = :email")
    suspend fun clearForUser(email: String)
}

@Dao
interface RsiScreeningDao {
    @Query("SELECT * FROM rsi_screenings WHERE userEmail = :email ORDER BY createdAtEpochMs DESC")
    fun observeForUser(email: String): Flow<List<RsiScreeningEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: RsiScreeningEntity): Long

    @Query("DELETE FROM rsi_screenings WHERE userEmail = :email")
    suspend fun clearForUser(email: String)
}

@Database(
    entities = [
        UserEntity::class,
        PostureSessionEntity::class,
        ExerciseCompletionEntity::class,
        RsiScreeningEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class PostureAppDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun postureSessionDao(): PostureSessionDao
    abstract fun exerciseCompletionDao(): ExerciseCompletionDao
    abstract fun rsiScreeningDao(): RsiScreeningDao

    companion object {
        @Volatile
        private var INSTANCE: PostureAppDatabase? = null

        fun getInstance(context: Context): PostureAppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    PostureAppDatabase::class.java,
                    "postureguard_sessions.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
