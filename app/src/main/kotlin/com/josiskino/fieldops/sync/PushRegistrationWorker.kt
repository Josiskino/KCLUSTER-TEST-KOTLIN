package com.josiskino.fieldops.sync

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.josiskino.fieldops.BuildConfig
import com.josiskino.fieldops.domain.DeviceRegistration
import com.josiskino.fieldops.domain.WorkspacePreferences
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import org.koin.core.context.GlobalContext

class PushRegistrationWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    @Suppress("DEPRECATION")
    override suspend fun doWork(): Result {
        val context = applicationContext
        if (FirebaseApp.getApps(context).isEmpty()) return Result.success()
        val dependencies = GlobalContext.get()
        val prefs = dependencies.get<WorkspacePreferences>()
        val messaging = FirebaseMessaging.getInstance()
        val notifications = context.getSystemService(NotificationManager::class.java)
        val enabled = messaging.isAutoInitEnabled && notifications?.areNotificationsEnabled() == true &&
            (Build.VERSION.SDK_INT < 33 ||
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
        return try {
            val token = if (enabled) messaging.token.await() else null
            val sent = dependencies.get<DeviceRegistration>().update(installationId(context), prefs.technicianId.first(), token)
            if (sent) Result.success() else Result.retry()
        } catch (_: IOException) {
            Result.retry()
        }
    }

    companion object {
        fun schedule(context: Context) {
            if (BuildConfig.SYNC_SERVER_URL.isBlank() || FirebaseApp.getApps(context).isEmpty()) return
            val request = OneTimeWorkRequestBuilder<PushRegistrationWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("fieldops-push-registration", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }

        @Synchronized
        private fun installationId(context: Context): String {
            val prefs = context.getSharedPreferences("push-installation", Context.MODE_PRIVATE)
            return prefs.getString("id", null) ?: UUID.randomUUID().toString().also {
                check(prefs.edit().putString("id", it).commit())
            }
        }
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { continuation ->
    addOnCompleteListener { task ->
        when {
            task.isCanceled -> continuation.cancel()
            task.isSuccessful -> continuation.resume(task.result)
            else -> continuation.resumeWithException(IOException("Firebase registration unavailable", task.exception))
        }
    }
}
