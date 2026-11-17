package com.ikko.aura.catalog

import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * The queries an album's page opens with, on a real SQLite built from Room's own exported schema: they must read one album's rows
 * and return what the whole-catalogue read ([CatalogDao.observeStreamed]) would have returned for it.
 */
class CatalogAlbumSqlTest {

    private lateinit var db: Connection

    @Before
    fun open() {
        db = DriverManager.getConnection("jdbc:sqlite::memory:")
        val dir = listOf("schemas", "app/schemas").map(::File).first { it.isDirectory }
        val schema = JSONObject(File(dir, "com.ikko.aura.data.playlist.AuraDatabase/22.json").readText()).getJSONObject("database")
        val entities = schema.getJSONArray("entities")
        val wanted = setOf("catalog_tracks", "playlist_tracks", "ytm_downloads", "track_bindings")
        for (i in 0 until entities.length()) {
            val e = entities.getJSONObject(i)
            val name = e.getString("tableName")
            if (name in wanted) exec(e.getString("createSql").replace("\${TABLE_NAME}", name))
        }
    }

    @After
    fun close() = db.close()

    private fun exec(sql: String) = db.createStatement().use { it.execute(sql) }

    private fun song(key: String, albumRef: String, inLibrary: Int = 0, artwork: String = "") = exec(
        "INSERT INTO catalog_tracks (`key`, title, artist, album, durationMs, artworkUrl, inLibrary, albumRef) " +
            "VALUES ('$key', 't', 'a', 'al', 1000, '$artwork', $inLibrary, '$albumRef')",
    )

    private fun download(key: String, state: String, at: Long = 0L) = exec(
        "INSERT INTO ytm_downloads (`key`, state, filePath, mime, bytes, totalBytes, updatedAt) VALUES ('$key', '$state', '', '', 0, 0, $at)",
    )

    private fun binding(source: String, item: String, trackKey: String, seenAt: Long) = exec(
        "INSERT INTO track_bindings (sourceId, itemId, trackKey, fingerprint, availability, lastSeenAt) " +
            "VALUES ('$source', '$item', '$trackKey', '', 'AVAILABLE', $seenAt)",
    )

    private fun strings(sql: String, vararg args: String): List<String> = db.prepareStatement(sql).use { st ->
        args.forEachIndexed { i, a -> st.setString(i + 1, a) }
        st.executeQuery().use { rs -> generateSequence { if (rs.next()) rs.getString(1) else null }.toList() }
    }

    /** Room expands `IN (:keys)` to one placeholder per key. */
    private fun withKeys(sql: String, keys: List<String>) = sql.replace(":keys", keys.joinToString(",") { "?" })

    @Test
    fun `only the streamed songs of the album come back`() {
        song("ytm:1", "ALB"); song("ytm:2", "ALB"); song("ytm:3", "OTHER"); song("jiosaavn:9", "ALB")
        song("1234", "ALB") // a device file's key has no ":" — never part of the streamed songs
        assertEquals(setOf("ytm:1", "ytm:2", "jiosaavn:9"), strings(CatalogAlbumSql.STREAMED_OF_ALBUM, "ALB").toSet())
    }

    @Test
    fun `the songs something keeps come first, then the newest, as the whole-catalogue read lists them`() {
        song("ytm:a", "ALB")
        song("ytm:b", "ALB", inLibrary = 1)
        song("ytm:c", "ALB"); download("ytm:c", "DONE")
        song("ytm:d", "ALB")
        assertEquals(listOf("ytm:c", "ytm:b", "ytm:d", "ytm:a"), strings(CatalogAlbumSql.STREAMED_OF_ALBUM, "ALB"))
    }

    @Test
    fun `a picture's address is cut at 1024 characters`() {
        song("ytm:a", "ALB", artwork = "x".repeat(5_000))
        val cut = db.createStatement().use { st ->
            st.executeQuery(CatalogAlbumSql.STREAMED_OF_ALBUM.replace(":albumRef", "'ALB'")).use { rs -> rs.next(); rs.getString("artworkUrl") }
        }
        assertEquals(1_024, cut.length)
    }

    @Test
    fun `a song's last sighting is its latest binding of a source, the device's own never counting`() {
        binding("ytm", "v1", "ytm:v1", 5); binding("jiosaavn", "v1b", "ytm:v1", 9); binding("local", "7", "ytm:v1", 99)
        binding("ytm", "v2", "ytm:v2", 3)
        val keys = listOf("ytm:v1")
        val sql = withKeys(CatalogAlbumSql.SEEN_TIMES_OF, keys)
        val seen = db.prepareStatement(sql).use { st ->
            keys.forEachIndexed { i, k -> st.setString(i + 1, k) }
            st.executeQuery().use { rs -> generateSequence { if (rs.next()) rs.getString("trackKey") to rs.getLong("seenAtMs") else null }.toList() }
        }
        assertEquals(listOf("ytm:v1" to 9L), seen)
    }

    @Test
    fun `only the finished downloads of the asked songs have a time`() {
        download("ytm:a", "DONE", 10); download("ytm:b", "DOWNLOADING", 20); download("ytm:c", "DONE", 30)
        val keys = listOf("ytm:a", "ytm:b")
        val sql = withKeys(CatalogAlbumSql.DONE_TIMES_OF, keys)
        val done = db.prepareStatement(sql).use { st ->
            keys.forEachIndexed { i, k -> st.setString(i + 1, k) }
            st.executeQuery().use { rs -> generateSequence { if (rs.next()) rs.getString("key") to rs.getLong("updatedAt") else null }.toList() }
        }
        assertEquals(listOf("ytm:a" to 10L), done)
    }
}
