// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.google.android.gms.ads.MobileAds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.lemonn.android.ui.theme.LemonnTheme
import org.lemonn.android.update.UpdateManager
import java.io.File

data class ShareToolHandoff(
    val actionName: String,
    val uris: List<Uri>,
    val token: Long = System.nanoTime(),
)

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_HANDOFF_ACTION = "org.lemonn.android.EXTRA_HANDOFF_ACTION"
        const val EXTRA_HANDOFF_URIS = "org.lemonn.android.EXTRA_HANDOFF_URIS"
    }

    private val pendingShortcutState = mutableStateOf<String?>(null)
    private val pendingHandoffState = mutableStateOf<ShareToolHandoff?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        val appCtx = applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { MobileAds.initialize(appCtx) {} }
        }
        handleUpdateInstallIntent(intent)
        handleShortcutIntent(intent)
        handleHandoffIntent(intent)
        setContent {
            LemonnTheme {
                MainNavigation(
                    pendingShortcut = pendingShortcutState.value,
                    onConsumeShortcut = { pendingShortcutState.value = null },
                    pendingHandoff = pendingHandoffState.value,
                    onConsumeHandoff = { pendingHandoffState.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleUpdateInstallIntent(intent)
        handleShortcutIntent(intent)
        handleHandoffIntent(intent)
    }

    private fun handleShortcutIntent(intent: Intent?) {
        val shortcut = intent?.getStringExtra("lemonn_shortcut") ?: return
        intent.removeExtra("lemonn_shortcut")
        pendingShortcutState.value = shortcut
    }

    @Suppress("DEPRECATION")
    private fun handleHandoffIntent(intent: Intent?) {
        val actionName = intent?.getStringExtra(EXTRA_HANDOFF_ACTION) ?: return
        val uris: List<Uri> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(EXTRA_HANDOFF_URIS, Uri::class.java).orEmpty()
        } else {
            intent.getParcelableArrayListExtra<Uri>(EXTRA_HANDOFF_URIS).orEmpty()
        }
        intent.removeExtra(EXTRA_HANDOFF_ACTION)
        intent.removeExtra(EXTRA_HANDOFF_URIS)
        pendingHandoffState.value = ShareToolHandoff(actionName, uris)
    }

    private fun handleUpdateInstallIntent(intent: Intent?) {
        val path = intent?.getStringExtra(UpdateManager.EXTRA_INSTALL_UPDATE_PATH) ?: return
        intent.removeExtra(UpdateManager.EXTRA_INSTALL_UPDATE_PATH)
        UpdateManager.installUpdate(this, File(path))
    }
}
