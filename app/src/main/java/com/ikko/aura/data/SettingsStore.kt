package com.ikko.aura.data

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Shared with [FavoritesStore]: one store for everything small the app has to remember. */
// A corrupted file is replaced by empty settings (every one at its default) instead of failing every read.
internal val Context.settingsDataStore by preferencesDataStore(
    name = "aura_settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

data class EqualizerSettings(
    val enabled: Boolean = false,
    val bandLevels: List<Short> = emptyList(),
    val presetIndex: Int = -1,
    val bassBoostEnabled: Boolean = false,
    val bassBoostStrength: Int = 0,
)

enum class AlbumLayoutMode(val label: String) {
    GRID_2("Grille 2 colonnes"),
    GRID_3("Grille 3 colonnes"),
    LIST("Liste"),
}

enum class TrackLayoutMode(val label: String) {
    LIST("Liste"),
    GRID_2("Grille 2 colonnes"),
}

/** The artists' page: one artist a row, or two side by side (as it always was). */
enum class ArtistLayoutMode(val label: String) {
    LIST("Liste"),
    GRID_2("Grille 2 colonnes"),
}

@Singleton
class SettingsStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    private val albumLayoutKey = stringPreferencesKey("library_album_layout")
    private val trackLayoutKey = stringPreferencesKey("library_track_layout")
    private val artistLayoutKey = stringPreferencesKey("library_artist_layout")
    private val playlistLayoutKey = stringPreferencesKey("library_playlist_layout")
    private val onlineLyricsKey = booleanPreferencesKey("online_lyrics")
    private val automixKey = booleanPreferencesKey("automix")
    private val smoothSkipKey = booleanPreferencesKey("smooth_skip")
    private val smoothSkipSecondsKey = intPreferencesKey("smooth_skip_seconds")
    private val ytmKey = booleanPreferencesKey("ytm_enabled")
    // The stored name is the first one the assistant had: renamed, it would forget whether it was on.
    private val wispDeckKey = booleanPreferencesKey("opal_deck_enabled")
    private val trimSilenceKey = booleanPreferencesKey("trimSilenceEnabled")
    private val profileImageUriKey = stringPreferencesKey("profile_image_uri")
    private val profileFirstNameKey = stringPreferencesKey("profile_first_name")
    private val amoledBackgroundKey = booleanPreferencesKey("amoled_background")
    private val shuffleKey = booleanPreferencesKey("playback_shuffle_enabled")

    /**
     * One setting, read from the shared DataStore, emitting only when its own value changes. The store re-emits every
     * mapped value on any write to the file — the queue snapshot included, every few seconds while music plays — and
     * without this each write woke every collector: the queue writer (which then wrote again, a loop for as long as
     * music played), the library re-sort, the Home widgets.
     */
    private fun <T> setting(read: (Preferences) -> T): Flow<T> = context.settingsDataStore.data.orEmptyOnReadError().map(read).distinctUntilChanged()

    val profileImageUri = setting { prefs -> prefs[profileImageUriKey] }
    val profileFirstName = setting { prefs -> prefs[profileFirstNameKey].orEmpty() }
    val amoledBackgroundEnabled = setting { prefs -> prefs[amoledBackgroundKey] ?: false }
    val shuffleEnabled = setting { prefs -> prefs[shuffleKey] ?: false }

    /**
     * How Home and Bibliothèque are told apart: with a button beside the mini player (true, the default: the switch is
     * immediate), or without one — the player at its full width and the two pages swiped between (false).
     */
    val pageSwitchButton = setting { prefs -> prefs[booleanPreferencesKey("nav_page_switch_button")] ?: true }

    /**
     * The mini player: the docked black bar (false, the default) or the floating pastille of liquid glass it used to be
     * (true). Only its look and place change: the player opens from it in the same way.
     */
    val miniPlayerGlass = setting { prefs -> prefs[booleanPreferencesKey("mini_player_glass")] ?: false }

    /** The Home cards' order (ids, comma-separated; the ones not listed follow in their usual order) and the hidden ones. */
    val homeCardOrder = setting { prefs -> prefs[stringPreferencesKey("home_card_order")].orEmpty().split(',').filter { it.isNotBlank() } }
    val homeCardHidden = setting { prefs -> prefs[stringPreferencesKey("home_card_hidden")].orEmpty().split(',').filter { it.isNotBlank() }.toSet() }

    suspend fun setHomeCardOrder(ids: List<String>) {
        context.settingsDataStore.edit { it[stringPreferencesKey("home_card_order")] = ids.joinToString(",") }
    }

    suspend fun setHomeCardHidden(ids: Set<String>) {
        context.settingsDataStore.edit { it[stringPreferencesKey("home_card_hidden")] = ids.joinToString(",") }
    }

    /** The playlists songs were last added to, most recent first. */
    val recentPlaylistIds = setting { prefs ->
        prefs[stringPreferencesKey("recent_playlists")].orEmpty().split(',').mapNotNull { it.toLongOrNull() }
    }

    suspend fun markPlaylistUsed(id: Long) {
        context.settingsDataStore.edit { prefs ->
            val key = stringPreferencesKey("recent_playlists")
            val now = (listOf(id) + prefs[key].orEmpty().split(',').mapNotNull { it.toLongOrNull() }.filter { it != id }).take(6)
            prefs[key] = now.joinToString(",")
        }
    }

    /** The playlist Aura made for [key] ("Découverte"…) and when it last filled it: `id:atMs`, or null if never. */
    suspend fun autoPlaylist(key: String): Pair<Long, Long>? =
        context.settingsDataStore.data.first()[stringPreferencesKey("auto_playlist_$key")]
            ?.split(':')?.takeIf { it.size == 2 }
            ?.let { (id, at) -> (id.toLongOrNull() ?: return null) to (at.toLongOrNull() ?: return null) }

    suspend fun setAutoPlaylist(key: String, playlistId: Long, atMs: Long) {
        context.settingsDataStore.edit { it[stringPreferencesKey("auto_playlist_$key")] = "$playlistId:$atMs" }
    }

    suspend fun setProfileImageUri(uri: String?) {
        context.settingsDataStore.edit { prefs ->
            if (uri == null) prefs.remove(profileImageUriKey) else prefs[profileImageUriKey] = uri
        }
    }

    suspend fun setProfileFirstName(name: String) {
        context.settingsDataStore.edit { it[profileFirstNameKey] = name.trim() }
    }

    suspend fun setMiniPlayerGlass(enabled: Boolean) {
        context.settingsDataStore.edit { it[booleanPreferencesKey("mini_player_glass")] = enabled }
    }

    suspend fun setPageSwitchButton(enabled: Boolean) {
        context.settingsDataStore.edit { it[booleanPreferencesKey("nav_page_switch_button")] = enabled }
    }

    suspend fun setAmoledBackgroundEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[amoledBackgroundKey] = enabled }
    }

    suspend fun setShuffleEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[shuffleKey] = enabled }
    }

    val albumLayoutMode = setting { prefs ->
        prefs[albumLayoutKey]?.let { name ->
            runCatching { AlbumLayoutMode.valueOf(name) }.getOrNull()
        } ?: AlbumLayoutMode.GRID_3
    }

    val trackLayoutMode = setting { prefs ->
        prefs[trackLayoutKey]?.let { name ->
            runCatching { TrackLayoutMode.valueOf(name) }.getOrNull()
        } ?: TrackLayoutMode.GRID_2
    }

    val artistLayoutMode = setting { prefs ->
        prefs[artistLayoutKey]?.let { name ->
            runCatching { ArtistLayoutMode.valueOf(name) }.getOrNull()
        } ?: ArtistLayoutMode.GRID_2
    }

    val playlistLayoutMode = setting { prefs ->
        prefs[playlistLayoutKey]?.let { name ->
            runCatching { AlbumLayoutMode.valueOf(name) }.getOrNull()
        } ?: AlbumLayoutMode.GRID_3
    }
    val currentPlaylistLayoutMode: kotlinx.coroutines.flow.StateFlow<AlbumLayoutMode> =
        playlistLayoutMode.stateIn(scope, kotlinx.coroutines.flow.SharingStarted.Eagerly, AlbumLayoutMode.GRID_3)

    suspend fun setArtistLayoutMode(mode: ArtistLayoutMode) {
        context.settingsDataStore.edit { it[artistLayoutKey] = mode.name }
    }

    suspend fun setPlaylistLayoutMode(mode: AlbumLayoutMode) {
        context.settingsDataStore.edit { it[playlistLayoutKey] = mode.name }
    }

    /** The library's sort (by name, artist or date added), kept across launches. Read as a name: the enum lives with the library's view model. */
    val librarySortName = setting { prefs -> prefs[stringPreferencesKey("library_sort")] }
    val currentLibrarySortName: kotlinx.coroutines.flow.StateFlow<String?> =
        librarySortName.stateIn(scope, kotlinx.coroutines.flow.SharingStarted.Eagerly, null)

    suspend fun setLibrarySortName(name: String) {
        context.settingsDataStore.edit { it[stringPreferencesKey("library_sort")] = name }
    }

    suspend fun setAlbumLayoutMode(mode: AlbumLayoutMode) {
        context.settingsDataStore.edit { it[albumLayoutKey] = mode.name }
    }

    suspend fun setTrackLayoutMode(mode: TrackLayoutMode) {
        context.settingsDataStore.edit { it[trackLayoutKey] = mode.name }
    }

    /**
     * Whether a track with no `.lrc` beside it may be looked up online. On by default —
     * it is what makes the feature work — but this is a local player reaching out to
     * three third-party hosts with a song title, so it is a switch and not a given.
     */
    val onlineLyricsEnabled = setting { prefs ->
        prefs[onlineLyricsKey] ?: true
    }

    val automixEnabled = setting { prefs ->
        prefs[automixKey] ?: false
    }

    private val autoplaySimilarKey = booleanPreferencesKey("autoplay_similar")

    /**
     * Whether the queue keeps itself going with similar music when few songs are left to come. It used to ride on the Automix
     * switch; until the listener chooses, it follows that switch, so nobody's playback changes on update.
     */
    val autoplaySimilarEnabled = setting { prefs ->
        prefs[autoplaySimilarKey] ?: (prefs[automixKey] ?: false)
    }

    suspend fun setAutoplaySimilarEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[autoplaySimilarKey] = enabled }
    }

    /** Skips the silence at the start and end of local tracks. On by default. */
    val trimSilenceEnabled = setting { prefs -> prefs[trimSilenceKey] ?: true }

    /**
     * The YouTube Music source. Off by default and unofficial: it is a switch the user turns on knowing what it is,
     * and the way to stop it at once.
     */
    val ytmEnabled = setting { prefs -> prefs[ytmKey] ?: false }

    /** Wisp Deck (the playlist assistant): off until the listener turns it on in the settings, which is also what fetches its model. */
    val wispDeckEnabled = setting { prefs -> prefs[wispDeckKey] ?: false }

    private val searchRecentsKey = stringPreferencesKey("search_recents")

    /** The last tapped search results (albums, artists, tracks — plus any legacy text queries), most recent first. */
    val searchRecents = setting { prefs ->
        RecentSearchItem.decodeList(prefs[searchRecentsKey])
    }

    suspend fun addSearchRecent(item: RecentSearchItem) {
        if (item is RecentSearchItem.Query && item.query.trim().length < 2) return
        context.settingsDataStore.edit { prefs ->
            val current = RecentSearchItem.decodeList(prefs[searchRecentsKey])
            val updated = RecentSearchItem.upsert(current, item, SEARCH_RECENTS_MAX)
            prefs[searchRecentsKey] = RecentSearchItem.encodeList(updated)
        }
    }

    suspend fun removeSearchRecent(dedupKey: String) {
        context.settingsDataStore.edit { prefs ->
            val current = RecentSearchItem.decodeList(prefs[searchRecentsKey])
            val updated = current.filterNot { it.dedupKey == dedupKey }
            if (updated.isEmpty()) prefs.remove(searchRecentsKey)
            else prefs[searchRecentsKey] = RecentSearchItem.encodeList(updated)
        }
    }

    suspend fun clearSearchRecents() {
        context.settingsDataStore.edit { it.remove(searchRecentsKey) }
    }

    suspend fun setWispDeckEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[wispDeckKey] = enabled }
    }

    suspend fun setYtmEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[ytmKey] = enabled }
    }

    suspend fun setOnlineLyricsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[onlineLyricsKey] = enabled }
    }

    /** A manual change of track (next, previous, a song of the queue) fades the old one out and the new one in, instead of cutting: on by default. */
    val smoothSkipEnabled = setting { prefs -> prefs[smoothSkipKey] ?: true }

    /** How long the whole change takes, in seconds: half to fade out, half to fade in. */
    val smoothSkipSeconds = setting { prefs -> (prefs[smoothSkipSecondsKey] ?: DEFAULT_SMOOTH_SKIP_SECONDS).coerceIn(MIN_SMOOTH_SKIP_SECONDS, MAX_SMOOTH_SKIP_SECONDS) }

    suspend fun setSmoothSkipEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[smoothSkipKey] = enabled }
    }

    suspend fun setSmoothSkipSeconds(seconds: Int) {
        context.settingsDataStore.edit { it[smoothSkipSecondsKey] = seconds.coerceIn(MIN_SMOOTH_SKIP_SECONDS, MAX_SMOOTH_SKIP_SECONDS) }
    }

    suspend fun setAutomixEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[automixKey] = enabled }
    }

    suspend fun setTrimSilenceEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[trimSilenceKey] = enabled }
    }

    fun playlistCustomArtwork(id: Long): Flow<String?> = setting { prefs ->
        prefs[stringPreferencesKey("playlist_custom_cover_$id")]
    }

    val playlistCustomArtworks: Flow<Map<Long, String>> = setting { prefs ->
        prefs.asMap().entries.mapNotNull { (key, value) ->
            if (key.name.startsWith("playlist_custom_cover_") && value is String) {
                val id = key.name.removePrefix("playlist_custom_cover_").toLongOrNull() ?: return@mapNotNull null
                id to value
            } else null
        }.toMap()
    }

    suspend fun setPlaylistCustomArtwork(id: Long, uri: String?) {
        context.settingsDataStore.edit { prefs ->
            val key = stringPreferencesKey("playlist_custom_cover_$id")
            if (uri.isNullOrBlank()) prefs.remove(key) else prefs[key] = uri
        }
    }

    private val eqEnabledKey = booleanPreferencesKey("eq_enabled")
    private val eqBandLevelsKey = stringPreferencesKey("eq_band_levels")
    private val eqPresetKey = intPreferencesKey("eq_preset_index")
    private val eqBassBoostEnabledKey = booleanPreferencesKey("eq_bass_boost_enabled")
    private val eqBassBoostStrengthKey = intPreferencesKey("eq_bass_boost_strength")

    val equalizerSettings = setting { prefs ->
        EqualizerSettings(
            enabled = prefs[eqEnabledKey] ?: false,
            bandLevels = prefs[eqBandLevelsKey]
                ?.takeIf { it.isNotBlank() }
                ?.split(",")
                ?.mapNotNull { it.toShortOrNull() }
                ?: emptyList(),
            presetIndex = prefs[eqPresetKey] ?: -1,
            bassBoostEnabled = prefs[eqBassBoostEnabledKey] ?: false,
            bassBoostStrength = prefs[eqBassBoostStrengthKey] ?: 0,
        )
    }

    suspend fun saveEqualizerSettings(settings: EqualizerSettings) {
        context.settingsDataStore.edit { prefs ->
            prefs[eqEnabledKey] = settings.enabled
            prefs[eqBandLevelsKey] = settings.bandLevels.joinToString(",")
            prefs[eqPresetKey] = settings.presetIndex
            prefs[eqBassBoostEnabledKey] = settings.bassBoostEnabled
            prefs[eqBassBoostStrengthKey] = settings.bassBoostStrength
        }
    }
}

private const val SEARCH_RECENTS_MAX = 10

const val MIN_SMOOTH_SKIP_SECONDS = 1
const val MAX_SMOOTH_SKIP_SECONDS = 10
const val DEFAULT_SMOOTH_SKIP_SECONDS = 1
