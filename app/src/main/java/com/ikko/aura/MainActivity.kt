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
    /** Who is on each YouTube Music song: given to every screen (see LocalTrackCredits). */
    @javax.inject.Inject lateinit var trackCredits: com.ikko.aura.data.credits.TrackCreditsStore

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
        // The other mixes' covers and themes, deferred past initial startup on low-priority efficiency-core
        // threads with brief yields so decoding 13 large WebPs + HCT quantization never causes startup jank or GC pauses.
        val bgPreloadScope = kotlinx.coroutines.CoroutineScope(com.ikko.aura.startup.StartupBackground.dispatcher)
        // The glass of the first page opened: an album's bar of buttons has half a dozen panes (see RuntimeShaderPool).
        bgPreloadScope.launch {
            com.ikko.aura.startup.FirstFrame.await()
            kotlinx.coroutines.delay(2_500L)
            com.ikko.aura.ui.components.backdrop.RuntimeShaderPool.prepare(com.ikko.aura.ui.components.WispGlassShader, 8)
        }
        // The menus' shaders and blurs, compiled once the user is idle so the 80-125ms GPU shader compilation
        // never hits the first seconds after launch or a live gesture.
        bgPreloadScope.launch {
            com.ikko.aura.startup.FirstFrame.await()
            kotlinx.coroutines.delay(4_500L)
            while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 1_000L) {
                kotlinx.coroutines.delay(300L)
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                if (!isFinishing && !isDestroyed) {
                    com.ikko.aura.ui.wispmenu.overlay.GlassMenuWarmup.start(this@MainActivity)
                }
            }
        }
        bgPreloadScope.launch {
            com.ikko.aura.startup.FirstFrame.await()
            kotlinx.coroutines.delay(com.ikko.aura.startup.StartupBackground.WARMUP_DELAY_MS)
            listOf("style", "disc", "energy", "night", "chill").forEach { id ->
                com.ikko.aura.ui.components.mixCoverRes(id)?.let { com.ikko.aura.ui.components.MixCoverCache.get(appCtx, it) }
                kotlinx.coroutines.delay(60)
            }
            // The same covers as their own page draws them (see MixPageArtCache), and their themes.
            listOf("new", "daily", "fav", "style", "disc", "energy", "night", "chill").forEach { id ->
                com.ikko.aura.ui.components.mixCoverRes(id)?.let { res ->
                    com.ikko.aura.ui.components.MixPageArtCache.get(appCtx, res)?.let { cover ->
                        val seed = (com.ikko.aura.ui.screens.home.cardAmbienceOf(id)?.ordinal ?: 0) * 31 + 7
                        com.ikko.aura.ui.components.PictureThemes.of(cover, seed = seed)
                    }
                }
                kotlinx.coroutines.delay(80)
            }
        }
        // L'écran de lancement reste tant que l'appli n'est pas prête, au plus StartupGate.MAX_HOLD_MS : la fenêtre ne dessine pas
        // avant (la méthode d'Android pour le garder), et s'ouvre sur un Accueil chargé.
        val createdAt = android.os.SystemClock.uptimeMillis()
        val content = findViewById<android.view.View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                // Prête à dessiner : le travail différé peut commencer derrière l'écran de lancement (voir FirstFrame).
                FirstFrame.openBehindLaunchScreen()
                val held = android.os.SystemClock.uptimeMillis() - createdAt
                if (!com.ikko.aura.startup.StartupGate.ready(held)) return false
                content.viewTreeObserver.removeOnPreDrawListener(this)
                com.ikko.aura.startup.StartupGate.holding = false
                return true
            }
        })
        // Opens the gate the deferred start-up work waits on (see FirstFrame) once this window has drawn.
        FirstFrame.watch(this)
        setContent {
            androidx.compose.runtime.CompositionLocalProvider(com.ikko.aura.ui.components.LocalTrackCredits provides trackCredits) {
                AuraApp()
            }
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
