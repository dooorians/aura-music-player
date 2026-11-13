package com.ikko.aura.ai.playlist

import android.content.Context
import com.ikko.aura.ai.slm.LlamaBridge
import com.ikko.aura.ai.slm.SlmModelStore
import com.ikko.aura.data.MusicRepository
import com.ikko.aura.data.model.Track
import com.ikko.aura.data.playlist.AuraDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/** What the assistant is doing, for the sheet's indicator. */
enum class AiStage { READING, SELECTING }

sealed interface AiPlaylistResult {
    data object EmptyRequest : AiPlaylistResult
    data object LibraryEmpty : AiPlaylistResult
    data class NoMatch(val interpretation: Interpretation) : AiPlaylistResult
    data class Ready(
        val tracks: List<Track>,
        val totalDurationMs: Long,
        val interpretation: Interpretation,
        val relaxation: Relaxation,
    ) : AiPlaylistResult
}

/**
 * The whole feature in one call: a request in, a playlist of the listener's songs out. Reads the request (the local
 * model, or the rules), plans, queries and sequences ([AiPlaylistGenerator]). Stateless between calls: the model is
 * loaded and freed within [compose].
 */
class AiPlaylistAssistant(
    private val interpreter: PlaylistIntentInterpreter,
    private val generator: AiPlaylistGenerator,
) {
    suspend fun compose(request: String, includeRecommended: Boolean = false, onStage: (AiStage) -> Unit = {}): AiPlaylistResult {
        val text = request.trim()
        if (text.isEmpty()) return AiPlaylistResult.EmptyRequest
        onStage(AiStage.READING)
        val interpretation = interpreter.interpret(text)
        onStage(AiStage.SELECTING)
        return when (val outcome = generator.generate(interpretation.intent, seed = text.lowercase(), includeRecommended = includeRecommended)) {
            AiPlaylistOutcome.LibraryEmpty -> AiPlaylistResult.LibraryEmpty
            is AiPlaylistOutcome.NoMatch -> AiPlaylistResult.NoMatch(interpretation)
            is AiPlaylistOutcome.Ready -> AiPlaylistResult.Ready(outcome.tracks, outcome.totalDurationMs, interpretation, outcome.plan.relaxation)
        }
    }
}

/** The library as Room and the media index know it. */
class RoomAiTrackSource @Inject constructor(
    private val dao: AiPlaylistDao,
    private val smartDao: com.ikko.aura.reco.SmartDao,
    private val metaDao: com.ikko.aura.reco.TrackMetaDao,
    private val localGenres: com.ikko.aura.reco.LocalGenres,
    private val acoustics: com.ikko.aura.reco.AcousticBridge,
    private val enricher: com.ikko.aura.reco.LastFmEnricher,
    private val music: MusicRepository,
    private val streamed: com.ikko.aura.source.ytm.YtmLibrary,
    private val recommendations: com.ikko.aura.reco.RecommendationEngine,
) : AiTrackSource {
    /**
     * The songs on the device, and the ones downloaded from a source and kept (files of the app's own folder, as much the listener's as
     * the rest): the assistant used to see only what the media index lists.
     */
    override suspend fun library(): List<Track> {
        val local = music.tracks.value
        val done = runCatching { streamed.observeDoneKeys().first().toHashSet() }.getOrDefault(hashSetOf())
        if (done.isEmpty()) return local
        val downloaded = runCatching { streamed.observeKept().first() }.getOrDefault(emptyList()).filter { it.id in done }
        return (local + downloaded).distinctBy { it.id }
    }
    override suspend fun recommended(): List<Track> = runCatching {
        recommendations.items.first().values.flatten().distinctBy { it.trackId }
            .map { with(com.ikko.aura.reco.RecoItemTracks) { it.toTrack() } }
    }.getOrDefault(emptyList())
    /**
     * What one request reads, kept for [SNAPSHOT_MS]: a request reads the artists' styles and every song's measures once, not again at
     * each loosening of its plan (each read went through the whole database, and asked Last.fm about 25 more artists).
     */
    private class Snapshot<T>(val atMs: Long, val value: T)
    @Volatile private var genresSnapshot: Snapshot<Map<String, String>>? = null
    @Volatile private var rowsSnapshot: Snapshot<List<AiTrackRow>>? = null

    private fun <T> Snapshot<T>?.fresh(): T? = this?.takeIf { System.currentTimeMillis() - it.atMs < SNAPSHOT_MS }?.value

    override suspend fun artistGenres(): Map<String, String> {
        genresSnapshot.fresh()?.let { return it }
        return readArtistGenres().also { genresSnapshot = Snapshot(System.currentTimeMillis(), it) }
    }

    private suspend fun readArtistGenres(): Map<String, String> {
        val out = HashMap<String, LinkedHashSet<String>>()
        for (row in runCatching { dao.artistGenres() }.getOrDefault(emptyList())) {
            val arr = runCatching { org.json.JSONArray(row.genresJson) }.getOrNull() ?: continue
            val set = out.getOrPut(row.artistKey) { LinkedHashSet() }
            for (i in 0 until arr.length()) {
                val g = arr.optString(i).trim()
                if (g.isNotEmpty()) set += g
            }
        }
        for ((key, rawTags) in runCatching { enricher.cachedTagsSnapshot() }.getOrDefault(emptyMap())) {
            val normalized = rawTags.mapNotNull { com.ikko.aura.reco.GenreNormalizer.normalize(it) }
                .filterNot { it.lowercase() in com.ikko.aura.reco.TasteGate.NOISE }
            if (normalized.isNotEmpty()) {
                val set = out.getOrPut(key) { LinkedHashSet() }
                set.addAll(normalized)
            }
        }
        val lib = library()
        var triggered = 0
        for (t in lib) {
            if (triggered >= 25) break
            val pKey = com.ikko.aura.reco.ArtistNames.primaryKey(t.artist)
            if (pKey.isNotEmpty() && pKey !in out) {
                triggered++
                enricher.listened(com.ikko.aura.reco.ArtistNames.primary(t.artist))
            }
        }
        return out.filterValues { it.isNotEmpty() }.mapValues { (_, v) -> org.json.JSONArray(v.toList()).toString() }
    }
    override suspend fun rows(query: TrackQuery): List<AiTrackRow> {
        val lib = library()
        if (lib.isEmpty()) {
            return dao.candidates(query.anyTempo, query.lo, query.hi, query.halfLo, query.halfHi, query.doubleLo, query.doubleHi, query.limit)
        }
        // Every song read once for the request; each loosening of its plan only filters them again by its tempo.
        val all = rowsSnapshot.fresh() ?: readRows(lib).also { rowsSnapshot = Snapshot(System.currentTimeMillis(), it) }
        return all.filter { query.admits(it.bpm) }.take(query.limit)
    }

    private suspend fun readRows(lib: List<Track>): List<AiTrackRow> {
        val tagsById = runCatching { metaDao.allTags() }.getOrDefault(emptyList()).associateBy { it.trackId }
        val canonById = lib.associate { it.id to com.ikko.aura.reco.TrackIdentity.canonicalKey(it.artist, it.title) }
        val statsIndex = com.ikko.aura.reco.StatsIndex(runCatching { smartDao.allStats() }.getOrDefault(emptyList()), canonById)
        val mediaGenres = runCatching { localGenres.byTrackId() }.getOrDefault(emptyMap())
        val sound = runCatching { acoustics.of(lib.map { it.id }) }.getOrDefault(emptyMap())
        val artistMap = artistGenres()
        val blockedArtists = runCatching { smartDao.allArtists() }.getOrDefault(emptyList())
            .filter { it.isBlocked }.mapTo(HashSet()) { it.artistKey }
        val featuresByKey = lib.map { com.ikko.aura.reco.TrackIdentity.key(it.title, it.artist) }.distinct()
            .chunked(400)
            .flatMap { runCatching { metaDao.songFeatures(it) }.getOrDefault(emptyList()) }
            .associateBy { it.identity }

        return lib.mapNotNull { t ->
            val pKey = com.ikko.aura.reco.ArtistNames.primaryKey(t.artist)
            val stat = statsIndex.of(t.id, canonById[t.id])
            if (stat?.isDisliked == true || pKey in blockedArtists) return@mapNotNull null

            val tag = tagsById[t.id]
            val ac = sound[t.id]
            val feat = featuresByKey[com.ikko.aura.reco.TrackIdentity.key(t.title, t.artist)]

            val rawBpm = tag?.bpm?.takeIf { it > 0.0 }
                ?: ac?.bpm?.takeIf { it > 0.0 }
                ?: feat?.bpm?.takeIf { it > 0.0 }
                ?: feat?.probeBpm?.takeIf { it > 0.0 }
                ?: feat?.feelTempo?.takeIf { it > 0.0 }
                ?: 0.0

            // The energy, carried on the loudness scale the generator reads (see AiPlaylistGenerator.energyOf). A model's energy of the
            // music (FreqBlog, ReccoBeats: 0..1 on one scale for every song) comes first; the loudness of the file (its ReplayGain) only
            // when there is none: it says how loud the master is, and a compressed ballad is as loud as a dance song. Automix's mean
            // energy last, as before: its scale is its own.
            val gainDb = feat?.takeIf { it.felt == 1 && it.feelEnergy > 0.0 }?.let { -1.0 - it.feelEnergy.coerceIn(0.0, 1.0) * 11.0 }
                ?: tag?.replayGainDb
                ?: feat?.gainDb
                ?: ac?.energy?.takeIf { it > 0.0 }?.let { -1.0 - it.coerceIn(0.0, 1.0) * 11.0 }

            val ownGenres = LinkedHashSet<String>()
            tag?.genres?.split('\u0000')?.filter { it.isNotBlank() }?.let { ownGenres.addAll(it) }
            mediaGenres[t.id]?.takeIf { it.isNotBlank() }?.let { ownGenres.add(it) }
            feat?.trackTags?.split('\u0000')
                ?.mapNotNull { com.ikko.aura.reco.GenreNormalizer.normalize(it) }
                ?.filterNot { it.lowercase() in com.ikko.aura.reco.TasteGate.NOISE }
                ?.let { ownGenres.addAll(it) }

            val creditKeys = (listOf(pKey) + com.ikko.aura.reco.ArtistNames.split(t.artist).map { com.ikko.aura.reco.ArtistNames.key(it) })
                .filter { it.isNotEmpty() }.distinct()
            val artistGenresJson = if (creditKeys.size <= 1) {
                artistMap[pKey] ?: "[]"
            } else {
                val merged = LinkedHashSet<String>()
                for (ck in creditKeys) {
                    val json = artistMap[ck] ?: continue
                    val arr = runCatching { org.json.JSONArray(json) }.getOrNull() ?: continue
                    for (i in 0 until arr.length()) {
                        val g = arr.optString(i).trim()
                        if (g.isNotEmpty()) merged += g
                    }
                }
                if (merged.isEmpty()) "[]" else org.json.JSONArray(merged.toList()).toString()
            }

            AiTrackRow(
                trackId = t.id,
                bpm = rawBpm,
                tagGenres = ownGenres.joinToString("\u0000"),
                replayGainDb = gainDb,
                statGenres = stat?.genres.orEmpty(),
                artistGenres = artistGenresJson,
                affinity = stat?.affinityScore ?: 0.0,
                liked = stat?.isLiked ?: false,
                playCount = stat?.playCount ?: 0,
            )
        }
    }
    override suspend fun refused(): Set<String> = dao.refusedIds().toSet()
    override suspend fun tagged(): Set<String> {
        val libIds = library().map { it.id }
        return if (libIds.isNotEmpty()) (dao.taggedIds() + libIds).toSet() else dao.taggedIds().toSet()
    }
}

/** How long what a request read is reused: the loosenings of one request, not the next request a minute later. */
private const val SNAPSHOT_MS = 30_000L

/** The prompt files, read once from the APK's assets. */
@Singleton
class PromptAssetsLoader @Inject constructor(@ApplicationContext private val context: Context) {
    val assets: PromptAssets? by lazy {
        runCatching {
            val grammar = context.assets.open("slm/playlist_intent.gbnf").bufferedReader().use { it.readText() }
            val prompt = context.assets.open("slm/playlist_intent_prompt.txt").bufferedReader().use { it.readText() }
            PromptAssets.of(grammar, prompt)
        }.getOrNull()
    }
}

@Module
@InstallIn(SingletonComponent::class)
object AiPlaylistModule {

    @Provides
    fun provideAiPlaylistDao(database: AuraDatabase): AiPlaylistDao = database.aiPlaylistDao()

    @Provides
    @Singleton
    fun provideAiPlaylistAssistant(
        source: RoomAiTrackSource,
        models: SlmModelStore,
        prompts: PromptAssetsLoader,
    ): AiPlaylistAssistant = AiPlaylistAssistant(
        interpreter = PlaylistIntentInterpreter(
            engine = LlamaBridge,
            modelPath = { models.modelFile.absolutePath.takeIf { models.isInstalled() && LlamaBridge.available } },
            assets = { prompts.assets },
            prefixCachePath = { key -> models.prefixCacheFile(key).also { it.parentFile?.mkdirs() }.absolutePath },
        ),
        generator = AiPlaylistGenerator(source),
    )
}
