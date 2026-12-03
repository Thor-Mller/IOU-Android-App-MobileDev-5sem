package com.freaky.iou.ui.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.freaky.iou.ui.data.models.Expense
import com.freaky.iou.ui.data.models.Group
import com.freaky.iou.ui.data.models.Transaction
import com.freaky.iou.ui.data.models.User
import com.freaky.iou.ui.offline.ExpenseDao
import com.freaky.iou.ui.offline.ExpenseProvider
import com.freaky.iou.ui.offline.ExpenseProviderDao
import com.freaky.iou.ui.offline.GroupDao
import com.freaky.iou.ui.offline.GroupUser
import com.freaky.iou.ui.offline.PendingRequest
import com.freaky.iou.ui.offline.PendingRequestDao
import com.freaky.iou.ui.offline.TransactionDao
import com.freaky.iou.ui.offline.UserDao
import com.google.firebase.Timestamp
import java.util.Date
import java.util.UUID

@Database(
    entities = [
        PendingRequest::class,
        Expense::class,
        Group::class,
        User::class,
        Transaction::class,
        GroupUser::class,
        ExpenseProvider::class
    ],
    version = 2,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun pendingRequestDao(): PendingRequestDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun groupDao(): GroupDao
    abstract fun userDao(): UserDao
    abstract fun transactionDao(): TransactionDao
    abstract fun expenseProviderDao(): ExpenseProviderDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "iou_local_db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

class Converters {
    @TypeConverter
    fun fromUuid(uuid: UUID?): String? = uuid?.toString()

    @TypeConverter
    fun toUuid(value: String?): UUID? = value?.let { UUID.fromString(it) }

    @TypeConverter
    fun fromTimestamp(timestamp: Timestamp?): Long? = timestamp?.toDate()?.time

    @TypeConverter
    fun toTimestamp(millis: Long?): Timestamp? = millis?.let { Timestamp(Date(it)) }
}