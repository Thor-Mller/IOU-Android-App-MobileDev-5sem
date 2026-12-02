package com.freaky.iou.ui.offline

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.WorkerParameters
import com.freaky.iou.ui.data.AppDatabase
import com.freaky.iou.ui.data.Database
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

object SyncAction {
    // Expenses
    const val DELETE_EXPENSE = "DELETE_EXPENSE"
    const val ADD_DEBTOR = "ADD_DEBTOR"
    const val REMOVE_DEBTOR = "REMOVE_DEBTOR"
    const val ADD_PAYMENT = "ADD_PAYMENT"

    // Groups
    const val UPDATE_GROUP = "UPDATE_GROUP"
    const val DELETE_GROUP = "DELETE_GROUP"
    const val ADD_USER_TO_GROUP = "ADD_USER_TO_GROUP"
    const val REMOVE_USER_FROM_GROUP = "REMOVE_USER_FROM_GROUP"

    // User
    const val UPDATE_FCM_TOKEN = "UPDATE_FCM_TOKEN"
}

class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val dao = AppDatabase.getInstance(applicationContext).pendingRequestDao()
        val pending = dao.getAllPending()

        for (request in pending) {
            val apiResult = executeRequest(request)

            if (apiResult.isSuccess) {
                dao.remove(request)
            } else {
                return Result.retry()
            }
        }
        return Result.success()
    }

    private suspend fun executeRequest(request: PendingRequest): kotlin.Result<Any> {
        val json = JSONObject(request.payload)

        return when (request.actionType) {
            SyncAction.DELETE_EXPENSE -> Database.deleteExpense(
                expenseId = UUID.fromString(json.getString("expenseId"))
            )

            SyncAction.ADD_DEBTOR -> Database.addDebtorToExpense(
                expenseId = UUID.fromString(json.getString("expenseId")),
                debtorUserId = json.getString("debtorUserId"),
                shareAmount = json.getInt("shareAmount")
            )

            SyncAction.REMOVE_DEBTOR -> Database.removeDebtorFromExpense(
                expenseId = UUID.fromString(json.getString("expenseId")),
                debtorUserId = json.getString("debtorUserId")
            )

            SyncAction.ADD_PAYMENT -> Database.addPaymentToExpense(
                expenseId = UUID.fromString(json.getString("expenseId")),
                paymentAmount = json.getInt("paymentAmount"),
                groupId = UUID.fromString(json.getString("groupId"))
            )

            SyncAction.UPDATE_GROUP -> Database.updateGroup(
                groupId = UUID.fromString(json.getString("groupId")),
                name = json.getString("name")
            )

            SyncAction.DELETE_GROUP -> Database.deleteGroup(
                groupId = UUID.fromString(json.getString("groupId"))
            )

            SyncAction.ADD_USER_TO_GROUP -> Database.addUserToGroup(
                groupId = UUID.fromString(json.getString("groupId")),
                userId = json.getString("userId")
            )

            SyncAction.REMOVE_USER_FROM_GROUP -> Database.removeUserFromGroup(
                groupId = UUID.fromString(json.getString("groupId")),
                userId = json.getString("userId")
            )

            SyncAction.UPDATE_FCM_TOKEN -> Database.updateUserToken(
                token = json.getString("token")
            )

            else -> kotlin.Result.success(Unit)
        }
    }

    companion object {
        fun enqueue(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    WorkRequest.MIN_BACKOFF_MILLIS,
                    TimeUnit.MILLISECONDS
                )
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                "offline_sync_queue",
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request
            )
        }
    }
}