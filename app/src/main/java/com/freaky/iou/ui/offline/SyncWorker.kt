package com.freaky.iou.ui.offline

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.freaky.iou.ui.data.Database
import java.util.UUID

class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val dao = AppDatabase.getInstance(applicationContext).pendingRequestDao()
        val pending = dao.getAllPending()

        for (request in pending) {
            val apiResult = when (request.actionType) {
                "DELETE_EXPENSE" -> Database.deleteExpense(UUID.fromString(request.payload))
                // Add other actions here (e.g., "CREATE_EXPENSE", "PAY_EXPENSE")
                else -> kotlin.Result.success(Unit)
            }

            if (apiResult.isSuccess) {
                dao.remove(request)
            } else {
                // Stop and let WorkManager retry later with exponential backoff
                return Result.retry()
            }
        }
        return Result.success()
    }
}