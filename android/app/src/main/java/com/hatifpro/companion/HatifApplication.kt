package com.hatifpro.companion

import android.app.Application
import com.hatifpro.companion.data.AppLock
import com.hatifpro.companion.data.Cache
import com.hatifpro.companion.data.CrashLog
import com.hatifpro.companion.data.Net
import com.hatifpro.companion.data.SaleQueue

/** Keeps the lock state across activity re-creation (rotation), so turning the phone does not re-lock. */
class HatifApplication : Application() {
    val lock: AppLock by lazy { AppLock(this) }

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        Cache.init(this)
        Net.init(this)
        SaleQueue.init(this)
    }
}
