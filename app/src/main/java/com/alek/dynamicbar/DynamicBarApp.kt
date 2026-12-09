package com.alek.dynamicbar

import android.app.Application
import com.alek.dynamicbar.service.ShizukuSetup
import com.alek.dynamicbar.settings.SettingsStore

class DynamicBarApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SettingsStore.init(this)
        ShizukuSetup.init()
    }
}
