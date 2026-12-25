package com.rags.pace.data

import androidx.room.ColumnInfo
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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.rags.pace.core.Classifier
import kotlinx.coroutines.flow.Flow

@Entity
data class Txn(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** What left the bank account. */
    val amountPaise: Long,
    /** The user's own share of it. Equal to the amount unless the bill was split. */
    val sharePaise: Long,
    val bucket: String,
    val payee: String = "",
    val note: String = "",
    val timeMillis: Long,
    /** "manual" or the kind of source that captured it: upi_app, sms, email, bank_app. */
    val source: String,
    val ref: String? = null,
    val outingId: Long? = null,
    /** One of the KIND_ values below. Only a spend counts as spending, and only a top-up changes the budget. */
    val kind: String = KIND_SPEND,
    /** UPI ID of the payee, when known. Blank otherwise. */
    @ColumnInfo(defaultValue = "") val payeeId: String = "",
    /** The type of business stated by a scanned QR code. See MerchantCode. */
    val merchantCode: String? = null,
    /**
     * What Pace filed this as when it was logged, how it decided and how sure it was. A record for
     * measuring accuracy, never changed afterwards; the category shown is worked out afresh each time.
     * Null for entries logged before version 7.1.
     */
    val autoCategory: String? = null,
    val autoSource: String? = null,
    val autoConfidence: Float? = null,
) {
    val label: String get() = payee.ifBlank { note }.ifBlank {
        when (kind) {
            KIND_SPEND, KIND_OWN_OUT -> Classifier.NAMELESS
            KIND_TOPUP -> "Top-up"
            else -> "Money received"
        }
    }

    /** Money that came to the user from somebody else. */
    val isIncome: Boolean get() = kind == KIND_IN || kind == KIND_TOPUP || kind == KIND_REPAID

    /** Moved between the user's own accounts: neither spent nor received. */
    val isOwn: Boolean get() = kind == KIND_OWN_OUT || kind == KIND_OWN_IN

    companion object {
        const val KIND_SPEND = "spend"

        /** Money received that adds to the budget. */
        const val KIND_TOPUP = "topup"

        /** Money received that leaves the budget alone, which is how every credit starts. */
        const val KIND_IN = "in"

        /** Money received that settled a friend's share of a split bill. */
        const val KIND_REPAID = "repaid"
        const val KIND_OWN_OUT = "own_out"
        const val KIND_OWN_IN = "own_in"

        /** What an earlier entry must be for a new debit, or a new credit, to be the same payment again. */
        val SAME_AS_DEBIT = listOf(KIND_SPEND, KIND_OWN_OUT)
        val SAME_AS_CREDIT = listOf(KIND_IN, KIND_TOPUP, KIND_REPAID, KIND_OWN_IN, KIND_OWN_OUT)
    }
}

/** One friend's share of a split bill, owed back to the user. */
@Entity
data class Split(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val txnId: Long,
    val person: String,
    val paise: Long,
    val settledMillis: Long? = null,
)

/** A planned outing with a spending cap. Active while [endMillis] is null. */
@Entity
data class Outing(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val capPaise: Long,
    val startMillis: Long,
    val endMillis: Long? = null,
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

    @Query("SELECT * FROM Txn ORDER BY timeMillis DESC")
    suspend fun allTxns(): List<Txn>

    @Query("SELECT * FROM Txn WHERE id = :id")
    suspend fun txnById(id: Long): Txn?

    @Insert
    suspend fun insertTxn(t: Txn): Long

    @Update
    suspend fun updateTxn(t: Txn)

    @Delete
    suspend fun deleteTxn(t: Txn)

    @Query("SELECT * FROM Txn WHERE ref = :ref ORDER BY id LIMIT 1")
    suspend fun byRef(ref: String): Txn?

    @Query("SELECT * FROM Txn WHERE kind IN (:kinds) AND amountPaise = :paise AND timeMillis BETWEEN :from AND :to ORDER BY id")
    suspend fun similar(paise: Long, from: Long, to: Long, kinds: List<String>): List<Txn>

    @Query("SELECT * FROM Txn WHERE kind = 'spend' AND amountPaise = :paise AND timeMillis >= :since ORDER BY timeMillis DESC LIMIT 1")
    suspend fun recentSimilar(paise: Long, since: Long): Txn?

    @Query("SELECT * FROM Split ORDER BY id DESC")
    fun splits(): Flow<List<Split>>

    @Insert
    suspend fun insertSplit(s: Split)

    @Update
    suspend fun updateSplit(s: Split)

    @Query("SELECT * FROM Split WHERE txnId = :txnId")
    suspend fun splitsFor(txnId: Long): List<Split>

    @Query("DELETE FROM Split WHERE txnId = :txnId")
    suspend fun deleteSplitsFor(txnId: Long)

    @Query("SELECT * FROM Split WHERE settledMillis IS NULL AND paise = :paise ORDER BY id LIMIT 1")
    suspend fun openSplitByAmount(paise: Long): Split?

    @Query("SELECT * FROM Outing ORDER BY startMillis DESC")
    fun outings(): Flow<List<Outing>>

    @Query("SELECT * FROM Outing WHERE endMillis IS NULL ORDER BY id DESC LIMIT 1")
    suspend fun activeOuting(): Outing?

    @Insert
    suspend fun insertOuting(o: Outing): Long

    @Update
    suspend fun updateOuting(o: Outing)

    @Query("SELECT * FROM RawCapture ORDER BY timeMillis DESC LIMIT 300")
    fun captures(): Flow<List<RawCapture>>

    @Insert
    suspend fun insertCapture(c: RawCapture)

    @Query("SELECT COUNT(*) FROM RawCapture WHERE pkg = :pkg AND text = :text AND timeMillis >= :since")
    suspend fun countCapture(pkg: String, text: String, since: Long): Int

    @Query("DELETE FROM RawCapture")
    suspend fun clearCaptures()

    @Query("SELECT * FROM Split")
    suspend fun allSplits(): List<Split>

    @Query("SELECT * FROM Outing")
    suspend fun allOutings(): List<Outing>

    @Query("SELECT * FROM PayeeBucket")
    suspend fun allPayees(): List<PayeeBucket>

    @Query("DELETE FROM Txn")
    suspend fun clearTxns()

    @Query("DELETE FROM Split")
    suspend fun clearSplits()

    @Query("DELETE FROM Outing")
    suspend fun clearOutings()

    @Query("DELETE FROM PayeeBucket")
    suspend fun clearPayees()

    @Query("SELECT bucket FROM PayeeBucket WHERE payee = :payee")
    suspend fun bucketFor(payee: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun rememberPayee(p: PayeeBucket)
}

@Database(
    entities = [Txn::class, Split::class, Outing::class, RawCapture::class, PayeeBucket::class],
    version = 3,
    exportSchema = false,
)
abstract class PaceDb : RoomDatabase() {
    abstract fun dao(): PaceDao

    companion object {
        /** 7.1: who was paid, by UPI ID and type of business, and how Pace chose the category. */
        val ADD_CLASSIFIER_COLUMNS = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Txn ADD COLUMN payeeId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE Txn ADD COLUMN merchantCode TEXT")
                db.execSQL("ALTER TABLE Txn ADD COLUMN autoCategory TEXT")
                db.execSQL("ALTER TABLE Txn ADD COLUMN autoSource TEXT")
                db.execSQL("ALTER TABLE Txn ADD COLUMN autoConfidence REAL")
            }
        }
    }
}
