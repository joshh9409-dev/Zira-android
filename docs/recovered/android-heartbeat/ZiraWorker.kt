package com.nexoron.zira

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * Periodic check-in. WorkManager persists the work while offline and runs it
 * when the network constraint is met. Timing is approximate, not an alarm.
 *
 * Configure ZIRA_BASE_URL (HTTPS) and ZIRA_HEARTBEAT_TOKEN through
 * secure app configuration. Never hard-code provider API keys in Android.
 */
class ZiraWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val baseUrl = BuildConfig.ZIRA_BASE_URL.trimEnd('/')
            val token = BuildConfig.ZIRA_HEARTBEAT_TOKEN
            if (baseUrl.isBlank() || token.isBlank()) return@withContext Result.failure()

            val connection = (URL("$baseUrl/heartbeat").openConnection() as HttpURLConnection)
            try {
                connection.requestMethod = "GET"
                connection.connectTimeout = 10_000
                connection.readTimeout = 15_000
                connection.setRequestProperty("Authorization", "Bearer $token")
                connection.setRequestProperty("Accept", "application/json")
                val code = connection.responseCode
                if (code == 401 || code == 403) return@withContext Result.failure()
                if (code == 429 || code >= 500) return@withContext Result.retry()
                if (code !in 200..299) return@withContext Result.failure()

                val body = connection.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                if (json.optBoolean("isImportant", false)) {
                    ZiraNotifications.show(
                        applicationContext,
                        "Zira",
                        json.optString("summary", "NEXORON needs your attention.")
                    )
                }
                Result.success()
            } finally {
                connection.disconnect()
            }
        } catch (_: java.io.IOException) {
            Result.retry()
        } catch (_: Exception) {
            Result.failure()
        }
    }
}

fun scheduleZira(context: Context) {
    val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()
    val request = PeriodicWorkRequestBuilder<ZiraWorker>(30, TimeUnit.MINUTES)
        .setConstraints(constraints)
        .setBackoffCriteria(
            androidx.work.BackoffPolicy.EXPONENTIAL,
            30,
            TimeUnit.SECONDS
        )
        .build()

    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        "zira_heartbeat",
        ExistingPeriodicWorkPolicy.KEEP,
        request
    )
}
