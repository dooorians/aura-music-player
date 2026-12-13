package com.ikko.aura.catalog

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "catalog_tracks",
    indices = [Index("albumRef")],
)
data class CatalogTrackEntity(
    @PrimaryKey val key: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    /** A remote cover; empty for a local track, whose cover is its file. */
    val artworkUrl: String = "",
    /** A streamed song is known (to a playlist, the queue) without being in the library; local files always are. */
    val inLibrary: Boolean = true,
    /** A streamed song's album on its source (a playlist id), if it was met through one. */
    val albumRef: String = "",
    /** Original release year of the album/track, persisted for offline/Local display. */
    val year: Int = 0,
    /** 1-based track number on the album so Local album view preserves the real tracklist order. */
    val trackNumber: Int = 0,
    /** Normalized genre name (e.g. from Deezer/MusicBrainz), persisted for offline/Local display. */
    val genre: String = "",
)

@Entity(
    tableName = "track_bindings",
    primaryKeys = ["sourceId", "itemId"],
    indices = [Index("trackKey")],
)
data class TrackBindingEntity(
    val sourceId: String,
    val itemId: String,
    val trackKey: String,
    val fingerprint: String,
    val availability: String,
    val lastSeenAt: Long,
)

data class StreamedTrackSeen(val trackKey: String, val seenAtMs: Long)

/**
 * What an album's page opens with: one album's rows, not the catalogue's. Reading the whole catalogue (up to 1 500 songs, a join on every
 * binding and on every download, each song built into a track) to pick a dozen of them, six times in a row, was what an album's page waited
 * for before it knew whether the album was all downloaded: the check, or the source switch.
 */
object CatalogAlbumSql {
    /**
     * The streamed songs met through the album `:albumRef`, in the order [CatalogDao.observeStreamed] lists them (what something keeps first,
     * then the newest) and cut the same way, so the album's songs are the very rows that read would have given for it.
     */
    const val STREAMED_OF_ALBUM =
        "SELECT `key`, title, artist, album, durationMs, substr(artworkUrl, 1, 1024) AS artworkUrl, inLibrary, albumRef, year, trackNumber, genre " +
            "FROM catalog_tracks WHERE albumRef = :albumRef AND `key` LIKE '%:%' " +
            "ORDER BY (inLibrary = 1 OR `key` IN (SELECT trackId FROM playlist_tracks) OR `key` IN (SELECT `key` FROM ytm_downloads)) DESC, rowid DESC"

    /** When these songs were last seen on a source, as [CatalogDao.observeStreamedSeenTimes] says it for all of them. */
    const val SEEN_TIMES_OF =
        "SELECT trackKey, MAX(lastSeenAt) AS seenAtMs FROM track_bindings WHERE sourceId != 'local' AND trackKey IN (:keys) GROUP BY trackKey"

    /** When these songs finished downloading, as [DownloadDao.observeDoneTimes] says it for all of them. */
    const val DONE_TIMES_OF = "SELECT `key`, updatedAt FROM ytm_downloads WHERE state = 'DONE' AND `key` IN (:keys)"
}

@Dao
interface CatalogDao {
    @Query(CatalogAlbumSql.STREAMED_OF_ALBUM)
    suspend fun streamedOfAlbum(albumRef: String): List<CatalogTrackEntity>

    @Query(CatalogAlbumSql.SEEN_TIMES_OF)
    suspend fun seenTimesOf(keys: List<String>): List<StreamedTrackSeen>

    @Query("SELECT * FROM track_bindings WHERE sourceId = :sourceId")
    suspend fun bindingsOf(sourceId: String): List<TrackBindingEntity>

    @Query("SELECT trackKey, MAX(lastSeenAt) AS seenAtMs FROM track_bindings WHERE sourceId != 'local' GROUP BY trackKey")
    fun observeStreamedSeenTimes(): Flow<List<StreamedTrackSeen>>

    @Query("SELECT * FROM track_bindings WHERE trackKey = :key")
    suspend fun bindingsFor(key: String): List<TrackBindingEntity>

    @Query("SELECT * FROM track_bindings WHERE trackKey IN (:keys)")
    suspend fun bindingsForBatch(keys: List<String>): List<TrackBindingEntity>

    /**
     * The catalogue rows of one playlist's entries only, joined on the primary key, for naming the ones that can no
     * longer play. Reading the whole table there meant every row of the catalogue, decoded again at each write to it.
     */
    @Query(
        "SELECT c.* FROM playlist_tracks p INNER JOIN catalog_tracks c ON c.`key` = p.trackId " +
            "WHERE p.playlistId = :playlistId",
    )
    fun observeTracksOfPlaylist(playlistId: Long): Flow<List<CatalogTrackEntity>>

    /** The device's files as the catalogue knows them: their keys are MediaStore ids, with no source prefix. */
    @Query("SELECT * FROM catalog_tracks WHERE `key` NOT LIKE '%:%'")
    suspend fun localTracks(): List<CatalogTrackEntity>

    @Query("SELECT * FROM catalog_tracks WHERE `key` LIKE '%:%' AND inLibrary = 1")
    fun observeSaved(): Flow<List<CatalogTrackEntity>>

    @Query(
        "SELECT `key`, title, artist, album, durationMs, substr(artworkUrl, 1, 1024) AS artworkUrl, inLibrary, albumRef, year, trackNumber, genre " +
            "FROM catalog_tracks WHERE `key` = :key LIMIT 1",
    )
    suspend fun trackByKey(key: String): CatalogTrackEntity?

    /**
     * Streamed songs the app keeps or still references (in the library, in a playlist, downloaded, in a recommendation,
     * or among the most recently met), bounded so the result never overflows Android's 2 MB CursorWindow.
     */
    @Query(
        "SELECT `key`, title, artist, album, durationMs, substr(artworkUrl, 1, 1024) AS artworkUrl, inLibrary, albumRef, year, trackNumber, genre " +
            "FROM catalog_tracks WHERE `key` LIKE '%:%' " +
            "ORDER BY (inLibrary = 1 OR `key` IN (SELECT trackId FROM playlist_tracks) OR `key` IN (SELECT `key` FROM ytm_downloads)) DESC, rowid DESC " +
            "LIMIT 1500",
    )
    fun observeStreamed(): Flow<List<CatalogTrackEntity>>

    @Query(
        "UPDATE catalog_tracks " +
            "SET year = CASE WHEN :year > 0 THEN :year ELSE year END, " +
            "genre = CASE WHEN :genre != '' THEN :genre ELSE genre END " +
            "WHERE albumRef = :albumRef",
    )
    suspend fun updateAlbumMeta(albumRef: String, year: Int, genre: String)

    /**
     * The YouTube Music and JioSaavn albums of songs the app keeps (in the library or downloaded), of more than one song, of which no song has
     * its place on the album yet.
     */
    @Query(
        "SELECT albumRef FROM catalog_tracks WHERE albumRef != '' " +
            "AND ((`key` LIKE 'ytm:%' AND albumRef NOT LIKE '%:%') OR (`key` LIKE 'jiosaavn:%' AND albumRef LIKE 'jiosaavn:%')) " +
            "AND (inLibrary = 1 OR `key` IN (SELECT `key` FROM ytm_downloads)) GROUP BY albumRef HAVING MAX(trackNumber) = 0 AND COUNT(*) > 1",
    )
    suspend fun albumsWithoutOrder(): List<String>

    /** A song's place on its album, as the source lists the album; a song met through another album is left alone. */
    @Query("UPDATE catalog_tracks SET trackNumber = :trackNumber WHERE `key` = :key AND albumRef = :albumRef AND trackNumber != :trackNumber")
    suspend fun setTrackNumber(key: String, albumRef: String, trackNumber: Int)

    @Query("SELECT genre FROM catalog_tracks WHERE albumRef = :albumRef AND genre != '' LIMIT 1")
    suspend fun genreOfAlbum(albumRef: String): String?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTracksIfAbsent(tracks: List<CatalogTrackEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBindingsIfAbsent(bindings: List<TrackBindingEntity>)

    /** The JioSaavn songs the user keeps or has downloaded that were saved with no album: what an album page and an artist's albums are made of. */
    @Query("SELECT * FROM catalog_tracks WHERE `key` LIKE 'jiosaavn:%' AND albumRef = '' AND (inLibrary = 1 OR `key` IN (SELECT `key` FROM ytm_downloads))")
    suspend fun jioSaavnWithoutAlbum(): List<CatalogTrackEntity>

    @Query("UPDATE catalog_tracks SET album = :album, albumRef = :ref WHERE `key` = :key AND albumRef = ''")
    suspend fun attachAlbum(key: String, album: String, ref: String)

    @Query("UPDATE catalog_tracks SET inLibrary = :inLibrary WHERE `key` = :key")
    suspend fun setInLibrary(key: String, inLibrary: Boolean)

    @Query("UPDATE catalog_tracks SET inLibrary = :inLibrary WHERE `key` IN (:keys)")
    suspend fun setInLibraryBatch(keys: Collection<String>, inLibrary: Boolean)

    @Transaction
    suspend fun setInLibraryChunked(keys: Collection<String>, inLibrary: Boolean) {
        keys.chunked(SQL_IN_CHUNK).forEach { setInLibraryBatch(it, inLibrary) }
    }

    /**
     * Streamed songs that are in no library and no playlist and have not been seen for a while: nothing refers to
     * them any more.
     */
    @Query(
        "DELETE FROM catalog_tracks WHERE `key` LIKE '%:%' AND inLibrary = 0 " +
            "AND `key` NOT IN (SELECT trackId FROM playlist_tracks) " +
            "AND `key` NOT IN (SELECT trackKey FROM track_bindings WHERE lastSeenAt > :since)",
    )
    suspend fun pruneStreamed(since: Long)

    @Query("DELETE FROM track_bindings WHERE sourceId != 'local' AND trackKey NOT IN (SELECT `key` FROM catalog_tracks)")
    suspend fun pruneOrphanBindings()

    /** Album pages attached in the past by looser matching, on songs nothing keeps: forgotten, so the strict resolver finds them again. */
    @Query(
        "UPDATE catalog_tracks SET albumRef = '' WHERE albumRef != '' AND inLibrary = 0 AND `key` LIKE '%:%' " +
            "AND `key` NOT IN (SELECT trackId FROM playlist_tracks)",
    )
    suspend fun clearLooseAlbumRefs(): Int

    /** JioSaavn matches made by the old automatic fallback, for songs nothing keeps. */
    @Query(
        "DELETE FROM track_bindings WHERE sourceId = 'jiosaavn' AND trackKey IN " +
            "(SELECT `key` FROM catalog_tracks WHERE inLibrary = 0 AND `key` NOT LIKE 'jiosaavn:%') " +
            "AND trackKey NOT IN (SELECT trackId FROM playlist_tracks)",
    )
    suspend fun deleteFallbackJioSaavnBindings(): Int

    /** Wipes the wrong associations of the past in one transaction; the number of rows touched. */
    @Transaction
    suspend fun purgeStaleLinks(): Int = clearLooseAlbumRefs() + deleteFallbackJioSaavnBindings()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTracks(tracks: List<CatalogTrackEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBindings(bindings: List<TrackBindingEntity>)

    @Query("DELETE FROM track_bindings WHERE sourceId = :sourceId")
    suspend fun clearBindings(sourceId: String)

    @Query("DELETE FROM track_bindings WHERE sourceId = :sourceId AND itemId IN (:itemIds)")
    suspend fun deleteBindings(sourceId: String, itemIds: Collection<String>)

    /** Applies a [CatalogSyncPlan] in one transaction: only the rows that changed are written. */
    @Transaction
    suspend fun applySync(sourceId: String, plan: CatalogSyncPlan) {
        plan.removedItemIds.chunked(SQL_IN_CHUNK).forEach { deleteBindings(sourceId, it) }
        if (plan.bindings.isNotEmpty()) insertBindings(plan.bindings)
        if (plan.tracks.isNotEmpty()) upsertTracks(plan.tracks)
    }

    @Query("DELETE FROM track_bindings WHERE trackKey IN (:keys)")
    suspend fun deleteBindingsOfKeys(keys: Collection<String>)

    @Query("DELETE FROM catalog_tracks WHERE `key` IN (:keys)")
    suspend fun deleteTracks(keys: Collection<String>)

    /** One transaction, so a crash half-way never leaves a key without its binding. */
    @Transaction
    suspend fun replaceBindings(sourceId: String, bindings: List<TrackBindingEntity>, tracks: List<CatalogTrackEntity>) {
        clearBindings(sourceId)
        insertBindings(bindings)
        upsertTracks(tracks)
    }

    @Transaction
    suspend fun rememberItems(tracks: List<CatalogTrackEntity>, bindings: List<TrackBindingEntity>) {
        insertTracksIfAbsent(tracks)
        insertBindingsIfAbsent(bindings)
    }

    /**
     * Les albums de ces morceaux, posés en une seule transaction. Un par un, chacun était sa propre transaction suivie d'une seconde
     * où Room cherche ce qui a changé et réveille les observateurs du catalogue : ~830 morceaux d'une file mélangée, ~1 660 transactions
     * à chaque « Aléatoire » (mesuré : ~5 s de CPU des fils de la base pour trois), pour des UPDATE qui ne changent presque jamais rien.
     */
    @Transaction
    suspend fun attachAlbums(items: List<AlbumAttachment>) {
        for (item in items) attachAlbum(item.key, item.album, item.ref)
    }

    @Transaction
    suspend fun saveItem(track: CatalogTrackEntity, binding: TrackBindingEntity) {
        upsertTracks(listOf(track))
        insertBindings(listOf(binding))
    }

    /** Batch-saves a whole album or selection in one Room transaction instead of N individual wakeups. */
    @Transaction
    suspend fun saveItems(tracks: List<CatalogTrackEntity>, bindings: List<TrackBindingEntity>) {
        if (tracks.isNotEmpty()) upsertTracks(tracks)
        if (bindings.isNotEmpty()) insertBindings(bindings)
    }

    @Transaction
    suspend fun forgetKeys(keys: Collection<String>) {
        keys.chunked(SQL_IN_CHUNK).forEach {
            deleteBindingsOfKeys(it)
            deleteTracks(it)
        }
    }
}

/** Well under SQLite's bound-parameter limit, whatever the size of the selection. */
private const val SQL_IN_CHUNK = 500

/** A song's album, to be set where it is not yet known (see [CatalogDao.attachAlbums]). */
data class AlbumAttachment(val key: String, val album: String, val ref: String)

/** Additive migration persisting release year, track number, and genre on external catalog tracks. */
val MIGRATION_22_23 = object : androidx.room.migration.Migration(22, 23) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE catalog_tracks ADD COLUMN year INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE catalog_tracks ADD COLUMN trackNumber INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE catalog_tracks ADD COLUMN genre TEXT NOT NULL DEFAULT ''")
    }
}

/** Additive migration adding an index on catalog_tracks.albumRef to eliminate full-table scans on album open/meta update. */
val MIGRATION_23_24 = object : androidx.room.migration.Migration(23, 24) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS index_catalog_tracks_albumRef ON catalog_tracks(albumRef)")
    }
}
