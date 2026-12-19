package com.rags.pace.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity
data class Txn(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amountPaise: Long,
    val bucket: String,
    val payee: String = "",
    val note: String = "",
    val timeMillis: Long,
    /** "manual" or the kind of source that captured it: upi_app, sms, email, bank_app. */
    val source: String,
    val ref: String? = null,
)

/** Raw text of a captured notification, kept so parsers can be tuned from real samples. */
@Entity
data class RawCapture(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pkg: String,
    val title: String,
    val text: String,
    val timeMillis: Long,
    val outcome: String,
)

/** Remembers which bucket a payee belongs to, so the user is asked only once. */
@Entity
data class PayeeBucket(
    @PrimaryKey val payee: String,
    val bucket: String,
)

@Dao
interface PaceDao {
    @Query("SELECT * FROM Txn ORDER BY timeMillis DESC")
    fun txns(): Flow<List<Txn>>

    @Query("SELECT * FROM Txn")
    suspend fun allTxns(): List<Txn>

    @Insert
    suspend fun insertTxn(t: Txn): Long

    @Update
    suspend fun updateTxn(t: Txn)

    @Delete
    suspend fun deleteTxn(t: Txn)

    @Query("SELECT COUNT(*) FROM Txn WHERE ref = :ref")
    suspend fun countByRef(ref: String): Int

    @Query("SELECT COUNT(*) FROM Txn WHERE amountPaise = :paise AND timeMillis BETWEEN :from AND :to")
    suspend fun countSimilar(paise: Long, from: Long, to: Long): Int

    @Query("SELECT * FROM RawCapture ORDER BY timeMillis DESC LIMIT 300")
    fun captures(): Flow<List<RawCapture>>

    @Insert
    suspend fun insertCapture(c: RawCapture)

    @Query("SELECT COUNT(*) FROM RawCapture WHERE pkg = :pkg AND text = :text AND timeMillis >= :since")
    suspend fun countCapture(pkg: String, text: String, since: Long): Int

    @Query("DELETE FROM RawCapture")
    suspend fun clearCaptures()

    @Query("SELECT bucket FROM PayeeBucket WHERE payee = :payee")
    suspend fun bucketFor(payee: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun rememberPayee(p: PayeeBucket)
}

@Database(entities = [Txn::class, RawCapture::class, PayeeBucket::class], version = 1, exportSchema = false)
abstract class PaceDb : RoomDatabase() {
    abstract fun dao(): PaceDao
}
