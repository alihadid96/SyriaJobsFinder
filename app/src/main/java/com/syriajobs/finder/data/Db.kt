package com.syriajobs.finder.data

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
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/** Offline cache: the last downloaded feed plus every job detail the user opened. */
@Entity(tableName = "jobs")
data class JobEntity(
    @PrimaryKey val id: String,
    val json: String,          // FeedJob as JSON (keeps the schema flexible)
    val sortTime: Long,
)

@Entity(tableName = "details")
data class DetailEntity(
    @PrimaryKey val id: String,
    val json: String,
    val fetchedAt: Long,
)

@Entity(tableName = "sources")
data class SourceEntity(
    @PrimaryKey val id: String,
    val json: String,
    val position: Int,
)

@Dao
interface JobDao {
    @Query("SELECT * FROM jobs ORDER BY sortTime DESC")
    fun observeAll(): Flow<List<JobEntity>>

    @Query("SELECT * FROM jobs ORDER BY sortTime DESC")
    suspend fun all(): List<JobEntity>

    @Query("SELECT * FROM jobs WHERE id = :id")
    suspend fun get(id: String): JobEntity?

    @Query("SELECT id FROM jobs")
    suspend fun ids(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<JobEntity>)

    @Query("DELETE FROM jobs")
    suspend fun clear()

    @Transaction
    suspend fun replaceAll(items: List<JobEntity>) {
        clear()
        items.chunked(500).forEach { insertAll(it) }
    }

    @Query("SELECT * FROM details WHERE id = :id")
    suspend fun detail(id: String): DetailEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putDetail(d: DetailEntity)

    @Query("DELETE FROM details WHERE id NOT IN (SELECT id FROM jobs)")
    suspend fun pruneDetails()

    @Query("SELECT * FROM sources ORDER BY position")
    fun observeSources(): Flow<List<SourceEntity>>

    @Query("DELETE FROM sources")
    suspend fun clearSources()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSources(items: List<SourceEntity>)

    @Transaction
    suspend fun replaceSources(items: List<SourceEntity>) {
        clearSources()
        insertSources(items)
    }
}

@Database(entities = [JobEntity::class, DetailEntity::class, SourceEntity::class], version = 1, exportSchema = true)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): JobDao

    companion object {
        @Volatile private var inst: AppDb? = null
        fun get(ctx: Context): AppDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(ctx.applicationContext, AppDb::class.java, "syriajobs.db")
                .fallbackToDestructiveMigration()
                .build().also { inst = it }
        }
    }
}
