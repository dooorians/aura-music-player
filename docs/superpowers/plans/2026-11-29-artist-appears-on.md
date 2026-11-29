# « Apparaît sur » Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** An « Apparaît sur » section on the artist page (online and local): other artists' albums, EPs and singles the artist is credited on, and soundtracks, without commercial compilations.

**Architecture:** Pure rules (who is credited, what a compilation or a soundtrack is) live in one tested object, `AppearsOn`. MusicBrainz gets a new browse (releases by track artist), parsed and tested on a stub. The online page keeps the album-search results it dropped as candidates, verifies them on YouTube Music, then has MusicBrainz sort and complete them in the background. The local page derives the same from the library. The screen adds one section that reuses the album row.

**Tech Stack:** Kotlin, Jetpack Compose, coroutines/StateFlow, Hilt, JUnit 4 (`:app:testDebugUnitTest`), org.json.

**Spec:** `docs/superpowers/specs/2026-11-29-artist-appears-on-design.md`

## Global Constraints

- Work in the `aura-ink` worktree (Wisp), branch `exp/no-page-recede`. Never build or install from `aura-music-player`. Never push.
- Build: `$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'; ./gradlew.bat :app:assembleRelease -q`. Tests: `./gradlew.bat :app:testDebugUnitTest -q` (the timing test `TrackSearchDatabaseTest` is flaky when run with the build: run tests on their own).
- Nothing delays the rest of the artist page: all appears-on work runs in the background, after the existing sections are shown.
- MusicBrainz: at most one request a second (already enforced by `MusicBrainzClient.fetch`), at most 2 pages of 100 releases.
- YouTube Music: at most 20 candidate albums opened (`client.album`) per artist.
- Existing visuals unchanged: the album and singles rows, the similar artists, the release pages look as before.
- Section title: exactly `Apparaît sur`. Placed after « Singles & EP », before « Artistes similaires ». Hidden when empty. No skeleton.
- Every commit ends with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Review Focus

1. An artist unknown to MusicBrainz (or MusicBrainz failing): the section still shows the YouTube Music candidates verified, minus « Various Artists » albums that are not soundtracks.
2. Namesakes: « Ariana » must not get « Ariana Grande »'s features. Credits are compared with `ArtistNames.anyCompatible` on split credits, never a substring.
3. An album credited « A & Artist » is the artist's own (already in Albums by `byName`), not an appearance: no album in both sections.
4. The same appearance found by YouTube Music and by MusicBrainz shows once (matched by normalised title and main artist).
5. Reopening the artist (online page cache) does not run the requests again, and leaving the page mid-way cancels them (page scope).

---

### Task 1: The rules — `AppearsOn`

**Files:**
- Create: `app/src/main/java/com/ikko/aura/reco/authority/AppearsOn.kt`
- Test: `app/src/test/java/com/ikko/aura/reco/authority/AppearsOnTest.kt`

**Interfaces:**
- Produces:
  - `object AppearsOn`
  - `fun credits(artist: String, credit: String): Boolean` — the artist is one of the credits of `credit` (split, compatible).
  - `fun isOtherArtist(artist: String, albumArtist: String): Boolean` — the album's main artist is not the artist (by `ArtistNames.primaryKey`) and the artist is not one of its credits.
  - `fun isSoundtrackTitle(title: String): Boolean`
  - `fun keepsByTitle(title: String, albumArtist: String): Boolean` — the fallback without MusicBrainz.
  - `fun keepsByTypes(primaryType: String?, secondaryTypes: List<String>): Boolean` — the MusicBrainz rule.

- [ ] **Step 1: Write the failing tests**

```kotlin
class AppearsOnTest {
    @Test fun creditedOnAFeature() = assertTrue(AppearsOn.credits("Rina Sawayama", "Charli xcx feat. Rina Sawayama"))
    @Test fun notANamesake() = assertFalse(AppearsOn.credits("Ariana", "Someone feat. Ariana Grande"))
    @Test fun anotherArtistsAlbum() = assertTrue(AppearsOn.isOtherArtist("Rina Sawayama", "Charli xcx"))
    @Test fun ownDuoIsNotOther() = assertFalse(AppearsOn.isOtherArtist("Rina Sawayama", "Rina Sawayama & Elton John"))
    @Test fun soundtrackTitles() {
        listOf("John Wick: Chapter 4 (Original Motion Picture Soundtrack)", "Arcane League of Legends (Soundtrack from the Animated Series)",
            "Bande originale du film", "Dune OST", "Interstellar (Original Score)").forEach { assertTrue(it, AppearsOn.isSoundtrackTitle(it)) }
        assertFalse(AppearsOn.isSoundtrackTitle("Grand Theft Auto VI: The Album"))
        assertFalse(AppearsOn.isSoundtrackTitle("Lost in the Host"))
    }
    @Test fun fallbackDropsCommercialCompilations() {
        assertFalse(AppearsOn.keepsByTitle("NRJ Hits 2024", "Various Artists"))
        assertFalse(AppearsOn.keepsByTitle("Summer Hits", "Charli xcx"))
        assertTrue(AppearsOn.keepsByTitle("John Wick: Chapter 4 (Original Motion Picture Soundtrack)", "Various Artists"))
        assertTrue(AppearsOn.keepsByTitle("BRAT", "Charli xcx"))
        assertFalse(AppearsOn.keepsByTitle("Karaoke Hits", "Charli xcx"))
    }
    @Test fun musicBrainzTypes() {
        assertTrue(AppearsOn.keepsByTypes("Album", emptyList()))
        assertTrue(AppearsOn.keepsByTypes("Single", emptyList()))
        assertTrue(AppearsOn.keepsByTypes("Album", listOf("Soundtrack")))
        assertTrue(AppearsOn.keepsByTypes("Album", listOf("Compilation", "Soundtrack")))
        assertFalse(AppearsOn.keepsByTypes("Album", listOf("Compilation")))
        assertFalse(AppearsOn.keepsByTypes("Album", listOf("DJ-mix")))
        assertFalse(AppearsOn.keepsByTypes("Broadcast", emptyList()))
        assertFalse(AppearsOn.keepsByTypes(null, emptyList()))
    }
}
```

(The GTA title holds no soundtrack word: MusicBrainz is what files it as one. « Host » must not read as « ost »: a whole word only.)

- [ ] **Step 2: Run, expect FAIL** — `./gradlew.bat :app:testDebugUnitTest -q --tests "*AppearsOnTest*"` → unresolved `AppearsOn`.

- [ ] **Step 3: Implement `AppearsOn`.** Credits are `ArtistNames.anyCompatible(ArtistNames.split(artist), ArtistNames.split(credit))`. Soundtrack words (case-insensitive): `soundtrack`, `original score`, `ost` (as a whole word), `bande originale`, `from the motion picture`, `from the series`, `from the game`, `music from`. `keepsByTitle`: false when `CompilationTitles.matches(title)` (unless a soundtrack title) or the title holds one of the page's unwanted words (`tribute`, `karaoke`, `cover`, `instrumental`, `parody`, `lullaby`); a « Various Artists » artist (`various artists`, `multi-interprètes`, `artistes divers`) is kept only for a soundtrack title. `keepsByTypes`: the primary type is Album, EP or Single; `DJ-mix` excludes; `Compilation` excludes unless `Soundtrack` is also there.

- [ ] **Step 4: Run, expect PASS.**

- [ ] **Step 5: Commit** — `feat(reco): the rules of "Apparaît sur": who is credited, what is a soundtrack, what is a commercial compilation`.

### Task 2: MusicBrainz — the releases an artist appears on

**Files:**
- Modify: `app/src/main/java/com/ikko/aura/data/musicbrainz/MusicBrainzClient.kt`
- Modify: `app/src/main/java/com/ikko/aura/reco/authority/ArtistDiscographies.kt`
- Test: `app/src/test/java/com/ikko/aura/data/musicbrainz/MusicBrainzClientTest.kt`

**Interfaces:**
- Consumes: `AppearsOn.keepsByTypes`, `AppearsOn.isOtherArtist`.
- Produces:
  - `data class MusicBrainzAppearance(val releaseGroupId: String, val title: String, val artist: String, val primaryType: String?, val secondaryTypes: List<String>, val year: Int)`
  - `suspend fun MusicBrainzClient.getArtistAppearances(mbid: String): List<MusicBrainzAppearance>` — browse `release?track_artist=<mbid>&inc=release-groups+artist-credits&limit=100&offset=<n>&fmt=json`, at most 2 pages, one entry per release group (the earliest year), `artist` = the release's joined artist credit. Cached per mbid like the release groups; empty on failure.
  - `suspend fun ArtistDiscographies.appearances(name: String): List<MusicBrainzAppearance>?` — null when the artist is not resolved to an mbid (through `of(name)`); otherwise the appearances kept by `AppearsOn.keepsByTypes` and `AppearsOn.isOtherArtist(name, it.artist)`.

- [ ] **Step 1: Write the failing test** `parsesAppearancesOnePerReleaseGroup`: a stub `httpGet` returns a JSON with 3 releases. Two share release group `rg1` ("Hold The Girl", "Album", [], dates 2022-09-16 and 2023-01-01). One is `rg2` ("John Wick: Chapter 4", "Album", ["Soundtrack"], 2023-03-24, credit "Tyler Bates & Joel J. Richard"). Assert two appearances, `rg1` with year 2022, `rg2` with `secondaryTypes == listOf("Soundtrack")` and `artist == "Tyler Bates & Joel J. Richard"`. Also assert the requested URL contains `track_artist=<mbid>` and `inc=release-groups+artist-credits`.
- [ ] **Step 2: Run, expect FAIL** (unresolved `getArtistAppearances`).
- [ ] **Step 3: Implement** both functions as specified.
- [ ] **Step 4: Run, expect PASS**, and the whole `MusicBrainzClientTest` still passes.
- [ ] **Step 5: Commit** — `feat(musicbrainz): the releases an artist appears on, by track artist`.

### Task 3: Online — candidates, verification, sorting

**Files:**
- Modify: `app/src/main/java/com/ikko/aura/viewmodel/OnlineArtistPage.kt`
- Modify: `app/src/main/java/com/ikko/aura/viewmodel/YtmBrowseViewModels.kt` (`YtmArtistState`, `artistUiStateOf`)
- Modify: `app/src/main/java/com/ikko/aura/viewmodel/ArtistViewModel.kt` (`ArtistUiState`)
- Create: `app/src/main/java/com/ikko/aura/viewmodel/Appearances.kt`
- Test: `app/src/test/java/com/ikko/aura/viewmodel/AppearancesTest.kt`

**Interfaces:**
- Consumes: Task 1, Task 2.
- Produces:
  - `YtmArtistState.appearsOn: List<YtmAlbumRef> = emptyList()` and `YtmArtistState.appearsYears: Map<String, Int> = emptyMap()`.
  - `ArtistUiState.appearsOn: List<Album> = emptyList()`, filled by `artistUiStateOf` (same `Album` mapping as the albums, year from `appearsYears`, newest first, no year last).
  - In `Appearances.kt`, pure:
    `fun sortAppearances(verified: List<YtmAlbumRef>, mb: List<MusicBrainzAppearance>?, matchOf: (MusicBrainzAppearance) -> YtmAlbumRef?): Pair<List<YtmAlbumRef>, Map<String, Int>>`.
    - `mb == null`: `verified` filtered by `AppearsOn.keepsByTitle`.
    - Otherwise:
      - A verified album matching a MusicBrainz appearance (normalised title via `TrackIdentity.titleKey`, and main artist by `ArtistNames.primaryKey`) is kept, with that appearance's year.
      - A verified album MusicBrainz does not list is kept only if `keepsByTitle`.
      - A MusicBrainz appearance with no verified match is added through `matchOf` when that returns a ref.
      - The result has one entry per album id.

- [ ] **Step 1: Write the failing tests** for `sortAppearances`:
  - `withoutMusicBrainzDropsVariousArtists`: a « Various Artists » compilation is dropped, a « Charli xcx » album is kept.
  - `musicBrainzGivesYearsAndCompletes`: one verified album matches (year 2022 given), and one MusicBrainz-only appearance is added via `matchOf`.
  - `musicBrainzOnlyWithoutMatchIsDropped`: `matchOf` returns null, so nothing is added.
  - `noDuplicates`: the same album, found both ways, appears once.
- [ ] **Step 2: Run, expect FAIL.**
- [ ] **Step 3: Implement `sortAppearances`.**
- [ ] **Step 4: Run, expect PASS.**
- [ ] **Step 5: Wire the page.** In `OnlineArtistPage`, once `present(...)` has published the page, launch `findAppearances()` in the page scope:
  - Candidates are `client.searchAlbums(name)` (memoised: the album search already ran), kept when `AppearsOn.isOtherArtist(name, ref.artist)`, at most 20.
  - Each candidate is opened with `client.album(ref.id)` and verified when a song has `AppearsOn.credits(name, song.artist)`.
  - Then call `discographies.appearances(name)`.
  - `matchOf` searches `client.searchAlbums("${a.title} ${a.artist}")` and takes the first ref whose `TrackIdentity.titleKey` of the title is the same.
  - Publish the verified albums first (sorted with `mb = null`), then the result of `sortAppearances` once MusicBrainz answers.
  - Everything is wrapped in `runCatching`, and the result is kept in the page cache like the rest of the state.
- [ ] **Step 6: Run all unit tests, expect PASS.**
- [ ] **Step 7: Commit** — `feat(artist): the online page finds the albums the artist appears on`.

### Task 4: Local — from the library

**Files:**
- Modify: `app/src/main/java/com/ikko/aura/viewmodel/ArtistViewModel.kt` (`localArtistUiState`, `ArtistViewModel`)
- Test: `app/src/test/java/com/ikko/aura/viewmodel/LocalAppearancesTest.kt`

**Interfaces:**
- Consumes: Task 1, `MusicBrainzAppearance` and `ArtistDiscographies.appearances` (Task 2).
- Produces: `internal fun localAppearances(artistName: String, artistId: Long, tracks: List<Track>, albums: List<Album>, mb: List<MusicBrainzAppearance>?): List<Album>`.
  - It keeps the albums with `album.artistId != artistId`, `AppearsOn.isOtherArtist(artistName, album.artist)` and at least one track of that album with `AppearsOn.credits(artistName, track.artist)`.
  - It sorts them by the same rule as `sortAppearances` (MusicBrainz types when listed, else `keepsByTitle`), newest first.
  - `localArtistUiState` fills `appearsOn` with it. The view model fetches `discographies.appearances(name)` beside the discography and feeds it into the combine.

- [ ] **Step 1: Write the failing tests:**
  - `featureOnAnotherAlbum`: kept.
  - `ownAlbumNotAppearance`: excluded.
  - `variousArtistsWithoutSoundtrackDropped`: dropped.
  - `soundtrackKept`: kept.
- [ ] **Step 2: Run, expect FAIL.**
- [ ] **Step 3: Implement**, and wire it into the view model.
- [ ] **Step 4: Run all unit tests, expect PASS.**
- [ ] **Step 5: Commit** — `feat(artist): the library's artist page finds the albums the artist appears on`.

### Task 5: The section on the page

**Files:**
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/artist/ArtistScreen.kt`

**Interfaces:**
- Consumes: `ArtistUiState.appearsOn`.

- [ ] **Step 1: Card subtitle.** `ArtistAlbumCard` gets `subtitle: String? = null`. When it is set, it shows instead of the year, in the same style. Existing calls are unchanged.
- [ ] **Step 2: The section.**
  - Add the items `artist_appears_title`, `artist_appears_row` and `artist_appears_gap` after the singles' gap, only when `!loading && uiState.appearsOn.isNotEmpty()`.
  - The title uses `ReleasesTitle("Apparaît sur", "appears", uiState.appearsOn, 5, first = <no section above>)`.
  - The row is the singles row with `subtitle = album.artist`, arriving with `softArrival` as the similar artists do when late.
  - Update the `first` argument of the similar artists' title so it counts the new section.
- [ ] **Step 3: Build**, expect success.
- [ ] **Step 4: Device check.**
  - Install on the iKKO (announce it to the user first, and check the screen is not in use).
  - Open « Rina Sawayama » online: the section shows, among others, the GTA VI and John Wick albums, and no NRJ-style compilation. The title opens the full list.
  - Open an artist from the library with a feature on someone else's album: the section shows in Local.
  - Open an artist with no appearance: no section.
- [ ] **Step 5: Commit** — `feat(artist): "Apparaît sur", after the singles`.
