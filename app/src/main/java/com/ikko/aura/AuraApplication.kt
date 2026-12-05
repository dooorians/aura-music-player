package com.ikko.aura

import android.app.Application
import com.ikko.aura.source.jiosaavn.JioSaavnClient
import com.ikko.aura.source.ytm.YtmClient
import com.ikko.aura.startup.FirstFrame
import com.ikko.aura.startup.atBackgroundPriority
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@HiltAndroidApp
class AuraApplication : Application() {
    // Lazy: nothing of the sources is built while the process starts, only when the warm-up below runs.
    @Inject lateinit var ytm: Lazy<YtmClient>
    @Inject lateinit var jioSaavn: Lazy<JioSaavnClient>
    @Inject lateinit var network: com.ikko.aura.net.NetworkMonitor
    @Inject lateinit var uriAccessGuard: Lazy<com.ikko.aura.data.UriAccessGuard>

    private val appScope = CoroutineScope(SupervisorJob() + com.ikko.aura.startup.StartupBackground.dispatcher)

    override fun onCreate() {
        super.onCreate()
        // Before anything asks the network: from here every metadata request knows whether there is one, and keeps its answers.
        network.start()
        // Defer extractor set-up, DNS/TLS warm-up, and grant pruning past the initial interactive startup window
        // and run them on low-priority background threads so the first seconds after launch stay 100% fluid.
        appScope.launch {
            FirstFrame.await()
            kotlinx.coroutines.delay(com.ikko.aura.startup.StartupBackground.WARMUP_DELAY_MS)
            launch { runCatching { uriAccessGuard.get().pruneLostGrants() } }
            if (!network.state.value.online) return@launch
            launch { runCatching { ytm.get().warmUp() } }
            launch { runCatching { jioSaavn.get().warmUp() } }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        com.ikko.aura.util.MemoryTrim.dispatch(level)
    }
}
