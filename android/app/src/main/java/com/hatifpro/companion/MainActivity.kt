package com.hatifpro.companion

import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.fragment.app.FragmentActivity
import com.hatifpro.companion.data.AppLock
import com.hatifpro.companion.data.Repo
import com.hatifpro.companion.data.Supabase
import com.hatifpro.companion.ui.HatifApp
import com.hatifpro.companion.ui.HatifTheme

// FragmentActivity (still a ComponentActivity) because the fingerprint prompt needs it.
class MainActivity : FragmentActivity() {
    private lateinit var lock: AppLock

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Hide the app's content in the recent-apps preview (screenshots stay allowed).
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        lock = (application as? HatifApplication)?.lock ?: AppLock(applicationContext)
        val repo = Repo(Supabase(applicationContext))
        setContent {
            // Arabic-first UI, right-to-left regardless of the phone's language.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                HatifTheme { HatifApp(repo, lock) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        lock.onForeground()
    }

    override fun onStop() {
        super.onStop()
        lock.onBackground()
    }
}
