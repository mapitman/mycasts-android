package com.bugzapperlabs.mycasts.wear

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

/**
 * The watch app's Hilt entry point, separate from `:app`'s `MyCastsApp` since they're independent
 * processes on independent devices (issue #276). Provides WorkManager's configuration so that the
 * download worker (issue #324) can be injected.
 */
@HiltAndroidApp
class MyCastsWearApp : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()
}
