package com.josiskino.fieldops

import android.app.Application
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
        val data = FieldOpsData(this, scheduler::request, BuildConfig.SYNC_SERVER_URL)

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

        FieldOpsNotifications(this).createChannels()
        PushRegistrationWorker.schedule(this)
        scheduler.request()
        scheduler.scheduleRecovery()
    }
}
