// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.google.android.gms.ads.MobileAds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.lemonn.android.ui.theme.LemonnTheme
import org.lemonn.android.update.UpdateManager
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        // Initialize AdMob off the main thread using applicationContext so cold launch stays fast.
        val appCtx = applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { MobileAds.initialize(appCtx) {} }
        }
        handleUpdateInstallIntent(intent)
        setContent {
            LemonnTheme {
                MainNavigation()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleUpdateInstallIntent(intent)
    }

    private fun handleUpdateInstallIntent(intent: Intent?) {
        val path = intent?.getStringExtra(UpdateManager.EXTRA_INSTALL_UPDATE_PATH) ?: return
        intent.removeExtra(UpdateManager.EXTRA_INSTALL_UPDATE_PATH)
        UpdateManager.installUpdate(this, File(path))
    }
}
