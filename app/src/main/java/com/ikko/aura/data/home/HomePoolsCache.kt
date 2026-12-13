package com.ikko.aura.data.home

import android.content.Context
import android.net.Uri
import com.ikko.aura.data.deezer.DeezerChartAlbum
import com.ikko.aura.data.model.Album
import com.ikko.aura.reco.Reason
import com.ikko.aura.reco.RecoItem
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import org.json.JSONArray
import org.json.JSONObject

/**
 * Keeps the online pools of Home (Deezer's genre charts, the albums of the listener's artists, the artists' Last.fm tags,
 * and the YouTube Music album references and covers already resolved) on disk between launches so that Home has its full
 * stock at once on cold start without waiting on the network.
 */
@Singleton
class HomePoolsCache @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    data class CachedCard(
        val id: String,
        val ambience: String,
        val heading: String,
        val kicker: String,
        val artists: String,
        val openRoute: String?,
        val artworkUris: List<String> = emptyList(),
    )

    data class UiSnapshot(
        val resumeAlbums: List<Album> = emptyList(),
        val cards: List<CachedCard> = emptyList(),
        val sections: List<HomeSection> = emptyList(),
    )

    data class Snapshot(
        val chartAlbums: Map<Int, List<DeezerChartAlbum>> = emptyMap(),
        val chosenAlbums: List<DeezerChartAlbum> = emptyList(),
        val externalTags: Map<String, Set<String>> = emptyMap(),
        val albumRefs: Map<String, String> = emptyMap(),
        val albumCovers: Map<String, String> = emptyMap(),
        val openedKeys: Set<String> = emptySet(),
        val tasteTags: Map<String, Double> = emptyMap(),
        val slowBpms: Map<String, Double> = emptyMap(),
        val relatedArtistKeys: Set<String> = emptySet(),
    )

    private val file by lazy { File(context.filesDir, "home_pools_v1.json") }
    private val uiFile by lazy { File(context.filesDir, "home_ui_v1.json") }
    private val lock = Any()
    private val uiLock = Any()

    val albumRefs = ConcurrentHashMap<String, String>()
    val albumCovers = ConcurrentHashMap<String, String>()
    val openedKeys: MutableSet<String> = ConcurrentHashMap.newKeySet()

    @Volatile private var loadedSnapshot: Snapshot? = null

    /** What the file was last written from (see [write]). */
    private class Written(val inputs: List<Any>, val refs: Map<String, String>, val covers: Map<String, String>, val opened: Set<String>)
    private var lastWritten: Written? = null

    fun read(): Snapshot {
        loadedSnapshot?.let { return it }
        synchronized(lock) {
            loadedSnapshot?.let { return it }
            val snap = runCatching {
                if (!file.exists()) return@runCatching Snapshot()
                val root = JSONObject(file.readText())
                val charts = HashMap<Int, List<DeezerChartAlbum>>()
                root.optJSONObject("charts")?.let { obj ->
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val genreId = k.toIntOrNull() ?: continue
                        charts[genreId] = parseAlbums(obj.optJSONArray(k))
                    }
                }
                val chosen = parseAlbums(root.optJSONArray("chosen"))
                val tags = HashMap<String, Set<String>>()
                root.optJSONObject("tags")?.let { obj ->
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val arr = obj.optJSONArray(k) ?: continue
                        val set = LinkedHashSet<String>(arr.length())
                        for (i in 0 until arr.length()) {
                            val t = arr.optString(i).trim()
                            if (t.isNotEmpty()) set += t
                        }
                        if (set.isNotEmpty()) tags[k] = set
                    }
                }
                val refs = HashMap<String, String>()
                root.optJSONObject("refs")?.let { obj ->
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = obj.optString(k)
                        if (v.isNotEmpty()) refs[k] = v
                    }
                }
                val covers = HashMap<String, String>()
                root.optJSONObject("covers")?.let { obj ->
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = obj.optString(k)
                        if (v.isNotEmpty()) covers[k] = v
                    }
                }
                val opened = HashSet<String>()
                root.optJSONArray("opened")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val v = arr.optString(i)
                        if (v.isNotEmpty()) opened += v
                    }
                }
                val taste = HashMap<String, Double>()
                root.optJSONObject("taste")?.let { obj ->
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = obj.optDouble(k, 0.0)
                        if (v > 0.0) taste[k] = v
                    }
                }
                val bpms = HashMap<String, Double>()
                root.optJSONObject("bpms")?.let { obj ->
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = obj.optDouble(k, 0.0)
                        if (v > 0.0) bpms[k] = v
                    }
                }
                val related = HashSet<String>()
                root.optJSONArray("related")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val v = arr.optString(i)
                        if (v.isNotEmpty()) related += v
                    }
                }
                Snapshot(charts, chosen, tags, refs, covers, opened, taste, bpms, related)
            }.getOrDefault(Snapshot())
            albumRefs.putAll(snap.albumRefs)
            albumCovers.putAll(snap.albumCovers)
            openedKeys.addAll(snap.openedKeys)
            loadedSnapshot = snap
            return snap
        }
    }

    fun write(
        chartAlbums: Map<Int, List<DeezerChartAlbum>>,
        chosenAlbums: List<DeezerChartAlbum>,
        externalTags: Map<String, Set<String>>,
        resolverRefs: Map<String, String>,
        tasteTags: Map<String, Double> = emptyMap(),
        slowBpms: Map<String, Double> = emptyMap(),
        relatedArtistKeys: Set<String> = emptySet(),
    ) {
        synchronized(lock) {
            runCatching {
                albumRefs.putAll(resolverRefs)
                // Asked again with nothing new (the same snapshots of the flows, the same maps of its own): the file already holds
                // exactly this, so it is not encoded again. The flows' values are compared by identity, since a set of tags with
                // the same members in another order would write other tags first; this cache's own maps, which only grow, by content.
                val inputs = listOf<Any>(chartAlbums, chosenAlbums, externalTags, tasteTags, slowBpms, relatedArtistKeys)
                val written = lastWritten
                if (written != null && written.inputs.size == inputs.size && written.inputs.indices.all { written.inputs[it] === inputs[it] } &&
                    written.refs == albumRefs && written.covers == albumCovers && written.opened == openedKeys
                ) return@runCatching
                val root = JSONObject()
                val chartsObj = JSONObject()
                for ((genreId, list) in chartAlbums) {
                    if (list.isNotEmpty()) chartsObj.put(genreId.toString(), encodeAlbums(list.take(40)))
                }
                root.put("charts", chartsObj)
                root.put("chosen", encodeAlbums(chosenAlbums.distinctBy { "${it.id}:${it.title}:${it.artist}" }.take(1200)))
                val tagsObj = JSONObject()
                for ((k, set) in externalTags) {
                    if (k.isNotEmpty() && set.isNotEmpty()) tagsObj.put(k, JSONArray(set.take(10)))
                }
                root.put("tags", tagsObj)
                val refsObj = JSONObject()
                for ((k, v) in albumRefs.entries.take(1500)) {
                    if (k.isNotEmpty() && v.isNotEmpty()) refsObj.put(k, v)
                }
                root.put("refs", refsObj)
                val coversObj = JSONObject()
                for ((k, v) in albumCovers.entries.take(1500)) {
                    if (k.isNotEmpty() && v.isNotEmpty()) coversObj.put(k, v)
                }
                root.put("covers", coversObj)
                root.put("opened", JSONArray(openedKeys.take(2000)))
                val tasteObj = JSONObject()
                for ((k, v) in tasteTags) {
                    if (k.isNotEmpty() && v > 0.0) tasteObj.put(k, v)
                }
                root.put("taste", tasteObj)
                val bpmsObj = JSONObject()
                for ((k, v) in slowBpms) {
                    if (k.isNotEmpty() && v > 0.0) bpmsObj.put(k, v)
                }
                root.put("bpms", bpmsObj)
                root.put("related", JSONArray(relatedArtistKeys.filter { it.isNotEmpty() }.take(1000)))

                val part = File(file.parentFile, file.name + ".part")
                part.writeText(root.toString())
                if (!part.renameTo(file)) {
                    file.delete()
                    part.renameTo(file)
                }
                lastWritten = Written(inputs, HashMap(albumRefs), HashMap(albumCovers), HashSet(openedKeys))
                loadedSnapshot = Snapshot(
                    chartAlbums = chartAlbums,
                    chosenAlbums = chosenAlbums,
                    externalTags = externalTags,
                    albumRefs = HashMap(albumRefs),
                    albumCovers = HashMap(albumCovers),
                    openedKeys = HashSet(openedKeys),
                    tasteTags = tasteTags,
                    slowBpms = slowBpms,
                    relatedArtistKeys = relatedArtistKeys,
                )
            }
        }
    }

    private fun parseAlbums(arr: JSONArray?): List<DeezerChartAlbum> {
        if (arr == null) return emptyList()
        val out = ArrayList<DeezerChartAlbum>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optLong("id")
            val title = o.optString("t")
            val artist = o.optString("a")
            val cover = o.optString("c")
            if (title.isNotEmpty() && artist.isNotEmpty()) {
                out += DeezerChartAlbum(id, title, artist, cover)
            }
        }
        return out
    }

    private fun encodeAlbums(list: List<DeezerChartAlbum>): JSONArray {
        val arr = JSONArray()
        for (a in list) {
            arr.put(
                JSONObject()
                    .put("id", a.id)
                    .put("t", a.title)
                    .put("a", a.artist)
                    .put("c", a.coverXl),
            )
        }
        return arr
    }

    @Volatile private var loadedUiSnapshot: UiSnapshot? = null

    fun readUiSnapshot(): UiSnapshot? {
        loadedUiSnapshot?.let { return it }
        synchronized(uiLock) {
            loadedUiSnapshot?.let { return it }
            val snap = runCatching {
                if (!uiFile.exists()) return null
                val root = JSONObject(uiFile.readText())
                val recents = parseLocalAlbums(root.optJSONArray("recents"))
                val cardsArr = root.optJSONArray("cards")
                val cards = ArrayList<CachedCard>()
                if (cardsArr != null) {
                    for (i in 0 until cardsArr.length()) {
                        val o = cardsArr.optJSONObject(i) ?: continue
                        val id = o.optString("id")
                        val heading = o.optString("h")
                        if (id.isNotEmpty() && heading.isNotEmpty()) {
                            val awArr = o.optJSONArray("aw")
                            val awList = if (awArr != null) {
                                buildList(awArr.length()) {
                                    for (j in 0 until awArr.length()) {
                                        val u = awArr.optString(j)
                                        if (u.isNotEmpty()) add(u)
                                    }
                                }
                            } else emptyList()
                            cards += CachedCard(
                                id = id,
                                ambience = o.optString("amb", "DEFAULT"),
                                heading = heading,
                                kicker = o.optString("k"),
                                artists = o.optString("art"),
                                openRoute = o.optString("r").takeIf { it.isNotEmpty() },
                                artworkUris = awList,
                            )
                        }
                    }
                }
                val sectionsArr = root.optJSONArray("sections")
                val sections = ArrayList<HomeSection>()
                if (sectionsArr != null) {
                    for (i in 0 until sectionsArr.length()) {
                        val o = sectionsArr.optJSONObject(i) ?: continue
                        val id = o.optString("id")
                        val title = o.optString("t")
                        val albums = parseSectionAlbums(o.optJSONArray("a"))
                        if (id.isNotEmpty() && title.isNotEmpty() && albums.isNotEmpty()) {
                            sections += HomeSection(
                                id = id,
                                kicker = o.optString("k").takeIf { it.isNotEmpty() },
                                title = title,
                                albums = albums,
                                subtitle = o.optString("s").takeIf { it.isNotEmpty() },
                                spare = parseSectionAlbums(o.optJSONArray("sp")),
                            )
                        }
                    }
                }
                if (recents.isEmpty() && cards.isEmpty() && sections.isEmpty()) null
                else UiSnapshot(recents, cards, sections)
            }.getOrNull()
            loadedUiSnapshot = snap
            return snap
        }
    }

    fun writeUiSnapshot(
        resumeAlbums: List<Album>,
        cards: List<CachedCard>,
        sections: List<HomeSection>,
    ) {
        if (resumeAlbums.isEmpty() && cards.isEmpty() && sections.isEmpty()) return
        synchronized(uiLock) {
            runCatching {
                val root = JSONObject()
                root.put("recents", encodeLocalAlbums(resumeAlbums.take(4)))
                val cardsArr = JSONArray()
                for (c in cards) {
                    cardsArr.put(
                        JSONObject()
                            .put("id", c.id)
                            .put("amb", c.ambience)
                            .put("h", c.heading)
                            .put("k", c.kicker)
                            .put("art", c.artists)
                            .put("r", c.openRoute.orEmpty())
                            .put("aw", JSONArray(c.artworkUris.take(3))),
                    )
                }
                root.put("cards", cardsArr)
                val sectionsArr = JSONArray()
                for (s in sections) {
                    sectionsArr.put(
                        JSONObject()
                            .put("id", s.id)
                            .put("k", s.kicker.orEmpty())
                            .put("t", s.title)
                            .put("s", s.subtitle.orEmpty())
                            .put("a", encodeSectionAlbums(s.albums))
                            .put("sp", encodeSectionAlbums(s.spare.take(6))),
                    )
                }
                root.put("sections", sectionsArr)
                val part = File(uiFile.parentFile, uiFile.name + ".part")
                part.writeText(root.toString())
                if (!part.renameTo(uiFile)) {
                    uiFile.delete()
                    part.renameTo(uiFile)
                }
                loadedUiSnapshot = UiSnapshot(resumeAlbums, cards, sections)
            }
        }
    }

    private fun encodeLocalAlbums(list: List<Album>): JSONArray {
        val arr = JSONArray()
        for (a in list) {
            arr.put(encodeLocalAlbum(a))
        }
        return arr
    }

    private fun encodeLocalAlbum(a: Album): JSONObject =
        JSONObject()
            .put("id", a.id)
            .put("t", a.title)
            .put("a", a.artist)
            .put("aid", a.artistId)
            .put("u", a.artworkUri?.toString().orEmpty())
            .put("tc", a.trackCount)
            .put("y", a.year)
            .put("rid", a.remoteId.orEmpty())

    private fun parseLocalAlbums(arr: JSONArray?): List<Album> {
        if (arr == null) return emptyList()
        val out = ArrayList<Album>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            parseLocalAlbum(o)?.let { out += it }
        }
        return out
    }

    private fun parseLocalAlbum(o: JSONObject?): Album? {
        if (o == null) return null
        val title = o.optString("t")
        if (title.isEmpty()) return null
        return Album(
            id = o.optLong("id"),
            title = title,
            artist = o.optString("a"),
            artistId = o.optLong("aid"),
            artworkUri = o.optString("u").takeIf { it.isNotEmpty() }?.let(Uri::parse),
            trackCount = o.optInt("tc"),
            year = o.optInt("y"),
            remoteId = o.optString("rid").takeIf { it.isNotEmpty() },
        )
    }

    private fun encodeSectionAlbums(list: List<SectionAlbum>): JSONArray {
        val arr = JSONArray()
        for (sa in list) {
            val o = JSONObject()
                .put("t", sa.title)
                .put("a", sa.artist)
                .put("ref", sa.ref.orEmpty())
                .put("art", sa.artworkUrl)
                .put("cov", sa.albumCoverUrl.orEmpty())
                .put("pi", sa.playsItems)
                .put("ia", sa.isArtist)
                .put("ba", sa.blockableArtist.orEmpty())
            sa.album?.let { o.put("alb", encodeLocalAlbum(it)) }
            if (sa.items.isNotEmpty() && (sa.playsItems || sa.ref.isNullOrEmpty())) {
                val itemsArr = JSONArray()
                for (it in sa.items.take(35)) {
                    itemsArr.put(
                        JSONObject()
                            .put("id", it.trackId)
                            .put("t", it.title)
                            .put("a", it.artist)
                            .put("al", it.album)
                            .put("d", it.durationMs)
                            .put("u", it.artworkUrl)
                            .put("r", it.albumRef)
                            .put("sid", it.sourceId)
                            .put("sn", it.sourceName)
                            .put("rs", it.reason?.encode().orEmpty())
                            .put("v", it.verified),
                    )
                }
                o.put("it", itemsArr)
            }
            arr.put(o)
        }
        return arr
    }

    private fun parseSectionAlbums(arr: JSONArray?): List<SectionAlbum> {
        if (arr == null) return emptyList()
        val out = ArrayList<SectionAlbum>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val title = o.optString("t")
            val artist = o.optString("a")
            if (title.isEmpty() && artist.isEmpty()) continue
            val itemsArr = o.optJSONArray("it")
            val items = ArrayList<RecoItem>()
            if (itemsArr != null) {
                for (j in 0 until itemsArr.length()) {
                    val io = itemsArr.optJSONObject(j) ?: continue
                    items += RecoItem(
                        trackId = io.optString("id"),
                        title = io.optString("t"),
                        artist = io.optString("a"),
                        album = io.optString("al"),
                        durationMs = io.optLong("d"),
                        artworkUrl = io.optString("u"),
                        albumRef = io.optString("r"),
                        sourceId = io.optString("sid"),
                        sourceName = io.optString("sn"),
                        reason = io.optString("rs").takeIf { it.isNotEmpty() }?.let(Reason::decode),
                        verified = io.optBoolean("v"),
                    )
                }
            }
            out += SectionAlbum(
                title = title,
                artist = artist,
                ref = o.optString("ref").takeIf { it.isNotEmpty() },
                artworkUrl = o.optString("art"),
                albumCoverUrl = o.optString("cov").takeIf { it.isNotEmpty() },
                album = parseLocalAlbum(o.optJSONObject("alb")),
                items = items,
                playsItems = o.optBoolean("pi"),
                isArtist = o.optBoolean("ia"),
                blockableArtist = o.optString("ba").takeIf { it.isNotEmpty() },
            )
        }
        return out
    }
}
