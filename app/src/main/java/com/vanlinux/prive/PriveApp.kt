package com.vanlinux.prive

import android.app.Application
import androidx.work.Configuration
import com.vanlinux.prive.security.createDevicePolicyStore
import java.io.File

class PriveApp : Application(), Configuration.Provider {
    val devicePolicy by lazy { createDevicePolicyStore(this) }
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setMinimumLoggingLevel(android.util.Log.ERROR).build()

    override fun onCreate() {
        super.onCreate()
        File(noBackupFilesDir, "backup-staging").deleteRecursively()
    }
}
