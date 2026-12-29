package com.dragon.files

import android.app.Application

class DragonApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLogger.install(this)
        CrashLogger.mark(this, "application onCreate")
    }
}
