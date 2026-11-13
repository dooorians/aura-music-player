package com.ikko.aura.ai.deck

import com.ikko.aura.ai.slm.LlamaBridge
import com.ikko.aura.ai.slm.SlmModelState
import com.ikko.aura.ai.slm.SlmModelStore
import com.ikko.aura.data.SettingsStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Wisp Deck, the playlist assistant: off by default. Turning it on in the settings fetches its model (the download goes on whatever page the listener is on)
 * and, once the model is there, the assistant's button appears on the Playlists. Turning it off takes the button away at once and deletes the model.
 */
@Singleton
class WispDeck @Inject constructor(
    private val settings: SettingsStore,
    private val models: SlmModelStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var download: Job? = null

    /** What the switch says. */
    val enabled: StateFlow<Boolean> = settings.wispDeckEnabled.stateIn(scope, SharingStarted.Eagerly, false)

    val model: StateFlow<SlmModelState> = models.state

    /** Whether the button is shown: wanted, and the model is on the phone. */
    val ready: StateFlow<Boolean> = combine(enabled, models.state) { on, m -> on && m is SlmModelState.Installed }
        .stateIn(scope, SharingStarted.Eagerly, false)

    private val _engine = MutableStateFlow<Boolean?>(null)

    /** Null until known: loading the native engine happens off the main thread. */
    val engineAvailable: StateFlow<Boolean?> = _engine.asStateFlow()

    val modelName: String get() = models.spec.displayName
    val modelSizeMb: Int get() = (models.spec.sizeBytes / 1_000_000L).toInt()

    init {
        scope.launch { _engine.value = withContext(Dispatchers.Default) { LlamaBridge.available } }
    }

    /** Turns it on and starts fetching the model. */
    fun enable() {
        scope.launch { settings.setWispDeckEnabled(true) }
        fetch()
    }

    /** Fetches the model again (a failed or interrupted attempt resumes from its partial file). */
    fun fetch() {
        if (download?.isActive == true) return
        download = scope.launch { models.download() }
    }

    /** Turns it off: the download stops, the button goes, the model is deleted to give back its space. */
    fun disable() {
        download?.cancel()
        download = null
        scope.launch {
            settings.setWispDeckEnabled(false)
            models.delete()
        }
    }
}
