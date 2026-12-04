package com.example.notifications

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.firebase.FirestoreProvider
import com.example.data.firebase.isFirebaseInitialized
import com.example.data.local.LocalOfflineInventoryStore
import com.example.data.model.BatchStatus
import com.example.data.model.MeatBatch
import com.example.data.preferences.AppPreferences
import com.example.data.preferences.AppPreferencesRepository
import com.example.data.repository.InventoryRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

class ExpiryAlertWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = AppPreferencesRepository(applicationContext).preferencesFlow.first()
        if (!isFirebaseInitialized(applicationContext)) {
            val localStore = LocalOfflineInventoryStore.getInstance(applicationContext)
            val repo = InventoryRepository(db = null, appContext = applicationContext)
            evaluateAndNotify(localStore.getCurrentBatches(), prefs, "offline_local", repo)
            return Result.success()
        }

        val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull() ?: return Result.success()
        val db = FirestoreProvider.getDatabase(applicationContext)
        val repo = InventoryRepository(db, applicationContext)

        return try {
            val snapshot = db.collection("users")
                .document(uid)
                .collection("batches")
                .get()
                .await()

            val batches = snapshot.toObjects(
                MeatBatch::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            evaluateAndNotify(batches, prefs, uid, repo)
            Result.success()
        } catch (e: Exception) {
            Log.w(TAG, "Expiry check failed, will retry later: ${e.message}")
            Result.retry()
        }
    }

    private suspend fun evaluateAndNotify(
        batches: List<MeatBatch>,
        prefs: AppPreferences,
        uid: String,
        repo: InventoryRepository
    ) {
        val now = System.currentTimeMillis()
        batches
            .filter { it.statusEnum == BatchStatus.ACTIVE && (it.weightKg > 0.0 || it.boxCount > 0L || it.baleCount > 0L) }
            .forEach { batch ->
                val days = batch.daysRemaining(now)
                val targetThreshold: Int? = when {
                    days < 0 && prefs.notifyExpired -> 0
                    days in 0..3 && prefs.notify3Days -> 3
                    days in 4..7 && prefs.notify7Days -> 7
                    days in 8..15 && prefs.notify15Days -> 15
                    days in 16..30 && prefs.notify30Days -> 30
                    else -> null
                }

                if (targetThreshold != null && !batch.notifiedThresholds.contains(targetThreshold.toLong())) {
                    ExpiryNotificationManager.showBatchExpiryAlert(
                        context = applicationContext,
                        batch = batch,
                        thresholdDays = targetThreshold
                    )
                    val updated = (batch.notifiedThresholds + targetThreshold.toLong()).distinct()
                    repo.markThresholdsNotified(uid, batch.id, updated)
                }
            }
    }

    companion object {
        private const val TAG = "ExpiryAlertWorker"
        private const val PERIODIC_WORK_NAME = "friogest_expiry_periodic_check"
        private const val IMMEDIATE_WORK_NAME = "friogest_expiry_immediate_check"

        fun schedulePeriodic(context: Context) {
            ExpiryNotificationManager.ensureChannel(context)
            val request = PeriodicWorkRequestBuilder<ExpiryAlertWorker>(6, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun runImmediateCheck(context: Context) {
            ExpiryNotificationManager.ensureChannel(context)
            val request = OneTimeWorkRequestBuilder<ExpiryAlertWorker>().build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
