package com.hatifpro.companion

import android.app.Application
import com.hatifpro.companion.data.AppLock

/** Keeps the lock state across activity re-creation (rotation), so turning the phone does not re-lock. */
class HatifApplication : Application() {
    val lock: AppLock by lazy { AppLock(this) }
}
