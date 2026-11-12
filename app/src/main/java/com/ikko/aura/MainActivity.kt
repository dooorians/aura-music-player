package com.ikko.aura

import android.os.Bundle
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.hilt.navigation.compose.hiltViewModel
import com.ikko.aura.startup.FirstFrame
import com.ikko.aura.ui.theme.AuraTheme
import com.ikko.aura.viewmodel.SettingsViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Both bars fully transparent with light icons, whatever the system theme: the app is dark
        // throughout. Contrast enforcement is off too, or a 3-button navigation bar gets a
        // translucent scrim painted over the bottom of every page.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        window.isNavigationBarContrastEnforced = false
        val appCtx = applicationContext
        val preloadScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default)
        listOf("new", "daily", "fav").forEach { id ->
            com.ikko.aura.ui.components.mixCoverRes(id)?.let { res ->
                preloadScope.launch {
                    com.ikko.aura.ui.components.MixCoverCache.get(appCtx, res)
                }
            }
        }
        // Opens the gate the deferred start-up work waits on (see FirstFrame) once this window has drawn.
        FirstFrame.watch(this)
        setContent {
            AuraApp()
        }
    }
}

@Composable
private fun AuraApp() {
    // Still created here, as before: building it creates the playback connection (SleepTimer -> PlayerController),
    // which itself waits for the first frame before it binds to the service (see PlayerController.init).
    hiltViewModel<SettingsViewModel>()
    AuraTheme {
        MainLayout()
    }
}
