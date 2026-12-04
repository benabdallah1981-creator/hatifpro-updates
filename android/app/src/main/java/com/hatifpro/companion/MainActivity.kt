package com.hatifpro.companion

import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.fragment.app.FragmentActivity
import com.hatifpro.companion.data.AppLock
import com.hatifpro.companion.data.Repo
import com.hatifpro.companion.data.Supabase
import com.hatifpro.companion.ui.HatifApp
import com.hatifpro.companion.ui.HatifTheme
import com.hatifpro.companion.ui.HP
import com.hatifpro.companion.ui.UiPrefs

// FragmentActivity (still a ComponentActivity) because the fingerprint prompt needs it.
class MainActivity : FragmentActivity() {
    private lateinit var lock: AppLock

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Hide the app's content in the recent-apps preview (screenshots stay allowed).
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        lock = (application as? HatifApplication)?.lock ?: AppLock(applicationContext)
        UiPrefs.init(this)
        val repo = Repo(Supabase(applicationContext))
        setContent {
            // Arabic right-to-left, French/English left-to-right, whatever the phone's language.
            CompositionLocalProvider(LocalLayoutDirection provides if (UiPrefs.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                HatifTheme { HatifApp(repo, lock) }
            }
            // System bars follow the light/dark choice.
            val dark = UiPrefs.dark
            val bg = HP.Bg.toArgb()
            SideEffect {
                window.navigationBarColor = bg
                window.statusBarColor = HP.Side.toArgb()
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightNavigationBars = !dark
                    isAppearanceLightStatusBars = false
                }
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
