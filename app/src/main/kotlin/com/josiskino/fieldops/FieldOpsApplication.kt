package com.josiskino.fieldops

import android.app.Application
import com.google.android.gms.maps.MapsInitializer
import android.content.Context
import android.content.pm.PackageManager
import java.security.MessageDigest
import com.josiskino.fieldops.data.FieldOpsData
import com.josiskino.fieldops.domain.DeviceRegistration
import com.josiskino.fieldops.domain.OperationsRepository
import com.josiskino.fieldops.domain.RouteRepository
import com.josiskino.fieldops.domain.WorkspacePreferences
import com.josiskino.fieldops.sync.ConnectivityMonitor
import com.josiskino.fieldops.sync.FieldOpsNotifications
import com.josiskino.fieldops.sync.SyncScheduler
import com.josiskino.fieldops.sync.PushRegistrationWorker
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.dsl.module

class FieldOpsApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val scheduler = SyncScheduler(this)
        val connectivity = ConnectivityMonitor(this, scheduler::request)
        val data = FieldOpsData(
            this, scheduler::request, BuildConfig.SYNC_SERVER_URL,
            mapsApiKey = BuildConfig.GOOGLE_MAPS_API_KEY,
            certificateSha1 = signingCertificateSha1(),
        )

        startKoin {
            androidContext(this@FieldOpsApplication)
            modules(module {
                single<OperationsRepository> { data.operations }
                single<RouteRepository> { data.routes }
                single<DeviceRegistration> { data.deviceRegistration }
                single<WorkspacePreferences> { data.preferences }
                single { scheduler }
                single { connectivity }
            })
        }

        // Warm up the Maps SDK at launch so the first map opens without a blank pause.
        MapsInitializer.initialize(this, MapsInitializer.Renderer.LATEST) {}
        FieldOpsNotifications(this).createChannels()
        PushRegistrationWorker.schedule(this)
        scheduler.request()
        scheduler.scheduleRecovery()
    }
}

/** Uppercase hex SHA-1 of the signing certificate, as Google API key restrictions expect. */
private fun Context.signingCertificateSha1(): String? = try {
    val info = packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
    val signer = info.signingInfo?.apkContentsSigners?.firstOrNull() ?: return null
    MessageDigest.getInstance("SHA-1").digest(signer.toByteArray()).joinToString("") { "%02X".format(it) }
} catch (_: PackageManager.NameNotFoundException) {
    null
}
