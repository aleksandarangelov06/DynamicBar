package com.alek.dynamicbar

import android.app.Application
import com.alek.dynamicbar.service.ShizukuSetup
import com.alek.dynamicbar.settings.SettingsStore
import com.alek.dynamicbar.update.AppUpdater
import com.alek.dynamicbar.update.UpdateWorker

class DynamicBarApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SettingsStore.init(this)
        ShizukuSetup.init()
        if (AppUpdater.autoEnabled(this)) UpdateWorker.schedule(this)
    }
}
