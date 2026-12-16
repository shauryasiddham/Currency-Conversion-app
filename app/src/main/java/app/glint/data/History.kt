package app.glint.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "scans")
data class ScanRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long,
    val amount: Double,
    val fromCode: String,
    val toCode: String,
    val converted: Double,
    val rate: Double,
    /** Path to a small JPEG of the frozen camera frame, inside app storage. */
    val imagePath: String?,
    /** OCR text around the price, used for search and as context for the AI. */
    val contextText: String,
    val product: String? = null,
    val verdict: String? = null,
    val score: Int? = null,
    val reasoning: String? = null,
    val tip: String? = null,
    val typicalLow: Double? = null,
    val typicalHigh: Double? = null,
    val confidence: String? = null,
)

@Dao
interface ScanDao {
    @Query("SELECT * FROM scans ORDER BY createdAt DESC")
    fun all(): Flow<List<ScanRecord>>

    @Query(
        """SELECT * FROM scans WHERE product LIKE '%' || :q || '%' OR contextText LIKE '%' || :q || '%'
           OR fromCode LIKE :q || '%' OR verdict LIKE '%' || :q || '%' ORDER BY createdAt DESC"""
    )
    fun search(q: String): Flow<List<ScanRecord>>

    @Query("SELECT * FROM scans WHERE id = :id")
    suspend fun get(id: Long): ScanRecord?

    @Insert suspend fun insert(r: ScanRecord): Long
    @Update suspend fun update(r: ScanRecord)
    @Query("DELETE FROM scans WHERE id = :id") suspend fun delete(id: Long)
    @Query("SELECT imagePath FROM scans WHERE id = :id") suspend fun imagePath(id: Long): String?
}

@Database(entities = [ScanRecord::class], version = 1, exportSchema = true)
abstract class GlintDatabase : RoomDatabase() {
    abstract fun scans(): ScanDao

    companion object {
        fun create(context: Context): GlintDatabase =
            Room.databaseBuilder(context, GlintDatabase::class.java, "glint.db").build()
    }
}
