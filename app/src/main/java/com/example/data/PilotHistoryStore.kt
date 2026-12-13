package com.example.data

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

@Entity(tableName = "mission_history")
data class MissionHistoryEntity(
    @PrimaryKey val id: String,
    val prompt: String,
    val planTitle: String,
    val summary: String,
    val safetyNote: String,
    val sourceLabel: String,
    val stepCount: Int,
    val stepsJson: String,
    val latencyMs: Long,
    val timestampMillis: Long
)

@Entity(tableName = "saved_workflows")
data class SavedWorkflowEntity(
    @PrimaryKey val id: String,
    val title: String,
    val category: String,
    val iconName: String,
    val promptTemplate: String,
    val stepsJson: String,
    val variablesCsv: String,
    val reminderHour: Int = -1,
    val reminderMinute: Int = -1,
    val createdAtMillis: Long
)

@Entity(tableName = "textnow_point_logs")
data class TextNowPointLogEntity(
    @PrimaryKey val id: String,
    val activityType: String,
    val pointsEarned: Int,
    val note: String,
    val loggedDay: String,
    val timestampMillis: Long
)

@Dao
interface MissionHistoryDao {
    @Query("SELECT * FROM mission_history ORDER BY timestampMillis DESC LIMIT 30")
    fun observeRecentMissions(): Flow<List<MissionHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMission(entry: MissionHistoryEntity)

    @Query("UPDATE mission_history SET stepsJson = :stepsJson WHERE id = :id")
    suspend fun updateStepsJson(id: String, stepsJson: String)

    @Query("DELETE FROM mission_history")
    suspend fun clearAll()
}

@Dao
interface SavedWorkflowDao {
    @Query("SELECT * FROM saved_workflows ORDER BY createdAtMillis DESC")
    fun observeSavedWorkflows(): Flow<List<SavedWorkflowEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWorkflow(workflow: SavedWorkflowEntity)

    @Query("DELETE FROM saved_workflows WHERE id = :id")
    suspend fun deleteWorkflow(id: String)
}

@Dao
interface TextNowPointLogDao {
    @Query("SELECT * FROM textnow_point_logs ORDER BY timestampMillis DESC LIMIT 50")
    fun observeLogs(): Flow<List<TextNowPointLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: TextNowPointLogEntity)

    @Query("DELETE FROM textnow_point_logs WHERE id = :id")
    suspend fun deleteLog(id: String)
}

@Database(
    entities = [
        MissionHistoryEntity::class,
        SavedWorkflowEntity::class,
        TextNowPointLogEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class PocketPilotDatabase : RoomDatabase() {
    abstract fun missionHistoryDao(): MissionHistoryDao
    abstract fun savedWorkflowDao(): SavedWorkflowDao
    abstract fun textNowPointLogDao(): TextNowPointLogDao

    companion object {
        @Volatile
        private var INSTANCE: PocketPilotDatabase? = null

        fun getInstance(context: Context): PocketPilotDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PocketPilotDatabase::class.java,
                    "pocket_pilot_cache.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
