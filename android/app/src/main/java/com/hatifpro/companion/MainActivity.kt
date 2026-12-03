package com.hatifpro.companion

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.hatifpro.companion.data.Repo
import com.hatifpro.companion.data.Supabase
import com.hatifpro.companion.ui.HatifApp
import com.hatifpro.companion.ui.HatifTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repo = Repo(Supabase(applicationContext))
        setContent {
            // Arabic-first UI, right-to-left regardless of the phone's language.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                HatifTheme { HatifApp(repo) }
            }
        }
    }
}
