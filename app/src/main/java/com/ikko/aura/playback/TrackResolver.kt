package com.ikko.aura.playback

import com.ikko.aura.source.PlayableSource
import com.ikko.aura.source.SourceId
import com.ikko.aura.source.SourceProvider
import com.ikko.aura.source.SourceTrackRef
import com.ikko.aura.source.TrackBindings
import com.ikko.aura.source.TrackKey
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class TrackResolver(
    private val bindings: TrackBindings,
    private val providerFor: (SourceId) -> SourceProvider?,
    private val order: (List<SourceTrackRef>) -> List<SourceTrackRef> = { it },
    private val dynamicFallback: (suspend (String, String) -> List<PlayableSource>)? = null,
    private val resolveContext: CoroutineContext = Dispatchers.IO,
) {
    constructor(
        bindings: TrackBindings,
        providers: Map<SourceId, SourceProvider>,
        order: (List<SourceTrackRef>) -> List<SourceTrackRef> = { it },
        dynamicFallback: (suspend (String, String) -> List<PlayableSource>)? = null,
        resolveContext: CoroutineContext = Dispatchers.IO,
    ) : this(bindings, { id: SourceId -> providers[id] }, order, dynamicFallback, resolveContext)

    suspend fun candidates(key: TrackKey, title: String? = null, artist: String? = null, exclude: Set<SourceTrackRef> = emptySet()): List<PlayableSource> =
        withContext(resolveContext) {
            val direct = order(bindings.bindingsFor(key).filterNot { it in exclude })
                .mapNotNull { ref -> providerFor(ref.source)?.playable(ref.itemId) }
                .filter { it.mimeType == null || it.mimeType.startsWith("audio/") }
            if (direct.isNotEmpty()) return@withContext direct

            if (title != null && artist != null && dynamicFallback != null) {
                val fallbackCandidates = dynamicFallback.invoke(title, artist).filterNot { it.ref in exclude }
                if (fallbackCandidates.isNotEmpty()) return@withContext fallbackCandidates
            }

            emptyList()
        }

    suspend fun candidatesForAll(keys: List<TrackKey>): Map<TrackKey, List<PlayableSource>> =
        withContext(resolveContext) {
            if (keys.isEmpty()) return@withContext emptyMap()
            val allBindings = bindings.bindingsForAll(keys)
            keys.associateWith { key ->
                order(allBindings[key].orEmpty())
                    .mapNotNull { ref -> providerFor(ref.source)?.playable(ref.itemId) }
                    .filter { it.mimeType == null || it.mimeType.startsWith("audio/") }
            }
        }
}
