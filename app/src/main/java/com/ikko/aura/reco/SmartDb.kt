package com.ikko.aura.reco

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** What is learned about one song of the library, kept up to date at every listen. */
@Entity(tableName = "track_stats")
data class TrackStatsEntity(
    @PrimaryKey val trackId: String,
    val playCount: Int = 0,
    val completedCount: Int = 0,
    val earlySkipCount: Int = 0,
    val consecutiveSkips: Int = 0,
    /** Started by the listener (a tap), as opposed to reached through the queue. */
    val manualStartCount: Int = 0,
    /** Rewound to its start, or played again at once. */
    val replayCount: Int = 0,
    val isLiked: Boolean = false,
    val isDisliked: Boolean = false,
    val affinityScore: Double = 0.0,
    val lastPlayedTimestamp: Long = 0L,
    val addedTimestamp: Long = 0L,
    /** Plays by time of day: 05:00-11:59, 12:00-17:59, 18:00-22:59, 23:00-04:59. */
    val playsMorning: Int = 0,
    val playsAfternoon: Int = 0,
    val playsEvening: Int = 0,
    val playsNight: Int = 0,
    /** Plays on weekdays (Mon-Fri) and weekends (Sat-Sun). */
    val playsWeekday: Int = 0,
    val playsWeekend: Int = 0,
    /** The artist's key (see [ArtistNames.key]) and the song's genres, so a candidate is scored without joining. */
    val artistKey: String = "",
    val albumKey: String = "",
    val genres: String = "",
    /** [TrackIdentity.canonicalKey] of the song: the same recording under another id (a file, a stream) shares it. */
    val canonicalKey: String = "",
    /** When [affinityScore] was last set or updated; 0 means it fades from [lastPlayedTimestamp]. */
    val affinityAtMs: Long = 0L,
) {
    val scoreClock: Long get() = if (affinityAtMs > 0L) affinityAtMs else lastPlayedTimestamp
}

/** What is known of an artist: the listener's affinity, and what Last.fm says of the sound (kept for 30 days). */
@Entity(tableName = "artist_meta")
data class ArtistMetaEntity(
    @PrimaryKey val artistKey: String,
    val name: String,
    val isBlocked: Boolean = false,
    val affinityScore: Double = 0.0,
    /** The tags, cleaned, as a JSON array of strings. */
    val genresJson: String = "[]",
    val lastFmFetchedTimestamp: Long = 0L,
    /** When [affinityScore] was last fed, for its fading; 0 for a score kept from before. */
    val affinityUpdatedAt: Long = 0L,
)

/** The graph of artists Last.fm lists as close, restricted to those of the library: a row is "target is close to source". */
@Entity(
    tableName = "artist_similarity",
    // No index of its own on sourceArtistKey: the primary key starts with it and already serves "WHERE sourceArtistKey = ?".
    primaryKeys = ["sourceArtistKey", "targetArtistKey"],
)
data class ArtistSimilarityEntity(
    val sourceArtistKey: String,
    val targetArtistKey: String,
    /** 0.0 to 1.0. */
    val similarityScore: Double,
)

/** How many playlists hold both songs, and in how many of them they stand next to each other. */
data class Cooccurrence(val trackId: String, val shared: Int, val adjacent: Int)

@Entity(tableName = "listen_transitions", primaryKeys = ["fromTrackId", "toTrackId"])
data class ListenTransitionEntity(val fromTrackId: String, val toTrackId: String, val count: Int, val lastAtMs: Long)

data class TransitionCount(val trackId: String, val count: Int)

@Dao
interface SmartDao {
    @Query("SELECT * FROM track_stats WHERE trackId = :trackId")
    suspend fun stats(trackId: String): TrackStatsEntity?

    @Query("SELECT * FROM track_stats")
    suspend fun allStats(): List<TrackStatsEntity>

    @Query("SELECT * FROM track_stats")
    fun observeAllStats(): kotlinx.coroutines.flow.Flow<List<TrackStatsEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putStats(stats: TrackStatsEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putAllStats(stats: List<TrackStatsEntity>)

    @Query("DELETE FROM track_stats WHERE trackId IN (:ids)")
    suspend fun forgetStats(ids: List<String>)

    @Query("SELECT * FROM artist_meta WHERE artistKey = :key")
    suspend fun artist(key: String): ArtistMetaEntity?

    @Query("SELECT * FROM artist_meta")
    suspend fun allArtists(): List<ArtistMetaEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putArtist(meta: ArtistMetaEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putArtists(meta: List<ArtistMetaEntity>)

    @Query("SELECT * FROM artist_similarity")
    suspend fun allSimilarities(): List<ArtistSimilarityEntity>

    @Query("SELECT * FROM artist_similarity WHERE sourceArtistKey = :key ORDER BY similarityScore DESC")
    suspend fun similarTo(key: String): List<ArtistSimilarityEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putSimilarities(rows: List<ArtistSimilarityEntity>)

    @Query("DELETE FROM artist_similarity WHERE sourceArtistKey = :key")
    suspend fun clearSimilarities(key: String)

    /** Creates the artist's row when it has none; never touches an existing one. */
    @Query(
        "INSERT OR IGNORE INTO artist_meta (artistKey, name, isBlocked, affinityScore, genresJson, lastFmFetchedTimestamp, affinityUpdatedAt) " +
            "VALUES (:key, :name, 0, 0, '[]', 0, 0)",
    )
    suspend fun ensureArtist(key: String, name: String)

    /** Column-level: what was learned from listening (affinity, block) is left alone. */
    @Query("UPDATE artist_meta SET genresJson = :genresJson, lastFmFetchedTimestamp = :fetchedAtMs WHERE artistKey = :key")
    suspend fun setArtistLastFm(key: String, genresJson: String, fetchedAtMs: Long)

    /** Read, change, write in one transaction: Room lets one writer in at a time, so no change is lost between two classes. */
    @Transaction
    suspend fun updateArtist(key: String, name: String, change: (ArtistMetaEntity) -> ArtistMetaEntity) {
        ensureArtist(key, name)
        putArtist(change(artist(key) ?: ArtistMetaEntity(key, name)))
    }

    @Transaction
    suspend fun updateStats(fresh: TrackStatsEntity, change: (TrackStatsEntity) -> TrackStatsEntity): TrackStatsEntity {
        val after = change(stats(fresh.trackId) ?: fresh)
        putStats(after)
        return after
    }

    /**
     * What Last.fm said of an artist, written in one transaction: before, a crash between clearing the artist's graph and
     * writing the new one left it with no neighbours until the next fetch, 30 days later.
     */
    @Transaction
    suspend fun replaceArtistGraph(key: String, name: String, genresJson: String, fetchedAtMs: Long, rows: List<ArtistSimilarityEntity>) {
        ensureArtist(key, name)
        setArtistLastFm(key, genresJson, fetchedAtMs)
        clearSimilarities(key)
        if (rows.isNotEmpty()) putSimilarities(rows)
    }

    /**
     * The songs that share a local playlist with [trackId], with how many playlists they share and in how many the two
     * stand directly one after the other: the raw material of the playlist co-occurrence score. One indexed join.
     */
    @Query(
        "SELECT b.trackId AS trackId, COUNT(DISTINCT a.playlistId) AS shared, " +
            "COUNT(DISTINCT CASE WHEN ABS(a.position - b.position) = 1 THEN a.playlistId END) AS adjacent " +
            "FROM playlist_tracks a JOIN playlist_tracks b ON a.playlistId = b.playlistId AND a.trackId != b.trackId " +
            "WHERE a.trackId = :trackId GROUP BY b.trackId",
    )
    suspend fun cooccurrence(trackId: String): List<Cooccurrence>

    @Query(
        "INSERT INTO listen_transitions (fromTrackId, toTrackId, count, lastAtMs) VALUES (:from, :to, 1, :atMs) " +
            "ON CONFLICT(fromTrackId, toTrackId) DO UPDATE SET count = count + 1, lastAtMs = :atMs",
    )
    suspend fun bumpTransition(from: String, to: String, atMs: Long)

    /** Prefix of the primary key: what the listener went on to after [trackId], most often first. */
    @Query("SELECT toTrackId AS trackId, count FROM listen_transitions WHERE fromTrackId = :trackId ORDER BY count DESC LIMIT :limit")
    suspend fun transitionsFrom(trackId: String, limit: Int): List<TransitionCount>

    /** One join instead of one query per blocked artist. */
    @Query(
        "SELECT DISTINCT s.targetArtistKey FROM artist_similarity s JOIN artist_meta m ON m.artistKey = s.sourceArtistKey " +
            "WHERE m.isBlocked = 1 AND s.similarityScore >= :min",
    )
    suspend fun blockedNeighbors(min: Double): List<String>
}

/** The smart recommendations' tables; additive only. */
val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS track_stats (trackId TEXT NOT NULL PRIMARY KEY, playCount INTEGER NOT NULL, " +
                "completedCount INTEGER NOT NULL, earlySkipCount INTEGER NOT NULL, consecutiveSkips INTEGER NOT NULL, " +
                "manualStartCount INTEGER NOT NULL, replayCount INTEGER NOT NULL, isLiked INTEGER NOT NULL, isDisliked INTEGER NOT NULL, " +
                "affinityScore REAL NOT NULL, lastPlayedTimestamp INTEGER NOT NULL, addedTimestamp INTEGER NOT NULL, " +
                "playsMorning INTEGER NOT NULL, playsAfternoon INTEGER NOT NULL, playsEvening INTEGER NOT NULL, playsNight INTEGER NOT NULL, " +
                "artistKey TEXT NOT NULL, albumKey TEXT NOT NULL, genres TEXT NOT NULL)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS artist_meta (artistKey TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, isBlocked INTEGER NOT NULL, " +
                "affinityScore REAL NOT NULL, genresJson TEXT NOT NULL, lastFmFetchedTimestamp INTEGER NOT NULL)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS artist_similarity (sourceArtistKey TEXT NOT NULL, targetArtistKey TEXT NOT NULL, " +
                "similarityScore REAL NOT NULL, PRIMARY KEY(sourceArtistKey, targetArtistKey))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_artist_similarity_sourceArtistKey ON artist_similarity(sourceArtistKey)")
        // The index of the playlists' own table that the co-occurrence join runs on.
        db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_tracks_trackId ON playlist_tracks(trackId)")
    }
}

/** The weekday/weekend play counts; additive only. */
val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE track_stats ADD COLUMN playsWeekday INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE track_stats ADD COLUMN playsWeekend INTEGER NOT NULL DEFAULT 0")
    }
}

internal val MIGRATION_21_22_SQL = listOf(
    "ALTER TABLE `track_stats` ADD COLUMN `affinityAtMs` INTEGER NOT NULL DEFAULT 0",
    "CREATE TABLE IF NOT EXISTS `listen_transitions` (`fromTrackId` TEXT NOT NULL, `toTrackId` TEXT NOT NULL, `count` INTEGER NOT NULL, `lastAtMs` INTEGER NOT NULL, PRIMARY KEY(`fromTrackId`, `toTrackId`))",
    "INSERT OR REPLACE INTO `listen_transitions` (`fromTrackId`, `toTrackId`, `count`, `lastAtMs`) " +
        "SELECT prevId, trackId, COUNT(*), MAX(endedAtMs) FROM (" +
        "SELECT trackId, endedAtMs, playedMs, outcome, " +
        "LAG(trackId) OVER (ORDER BY endedAtMs) AS prevId, " +
        "LAG(outcome) OVER (ORDER BY endedAtMs) AS prevOutcome, " +
        "LAG(endedAtMs) OVER (ORDER BY endedAtMs) AS prevEndedAtMs " +
        "FROM reco_listens) " +
        "WHERE prevId IS NOT NULL AND prevId != trackId " +
        "AND outcome IN ('COMPLETED', 'PARTIAL') AND prevOutcome IN ('COMPLETED', 'PARTIAL') " +
        "AND (endedAtMs - playedMs) - prevEndedAtMs < 1800000 " +
        "GROUP BY prevId, trackId",
)

val MIGRATION_21_22 = object : Migration(21, 22) {
    override fun migrate(db: SupportSQLiteDatabase) {
        MIGRATION_21_22_SQL.forEach(db::execSQL)
    }
}
