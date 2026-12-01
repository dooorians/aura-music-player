# La page Favoris — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The Library's Favoris tile opens a Favoris page:
- Play and Shuffle play every favourite (the favourite albums' songs, then the favourite songs);
- a row of favourite albums, whose title opens the full favourite albums page, which gets Play and Shuffle too;
- a "Morceaux favoris" line that opens the Favoris playlist.

**Architecture:**
- A pure function builds the "everything" queue.
- `FavoritesViewModel` combines:
  - the favourite albums, worked out as `AlbumListViewModel` does in its `"favorites"` mode;
  - the Favoris playlist.
- `FavoritesScreen` is built from existing pieces: `PageHeader`, `ActionBar` (source off), the album row card style of the artist page, and `LibraryListRow`.
- It is registered as route `favorites`. The Library's Favoris tile navigates there.

**Tech Stack:** Kotlin, Jetpack Compose, Hilt, coroutines, JUnit 4.

**Spec:** `docs/superpowers/specs/2026-12-01-favorites-page-design.md`

## Global Constraints

- **Where:** worktree `aura-ink`, branch `exp/no-page-recede`. Never push.
- **Build and tests:** build with `./gradlew.bat :app:assembleRelease -q`; run tests apart with `./gradlew.bat :app:testDebugUnitTest -q`.
- **Play "everything":**
  - first the favourite albums, in the favourite albums page's order, each in track order (`rememberAlbumTracks`' order);
  - then the Favoris playlist's songs, in its order;
  - no song twice (by `Track.id`).
- **Only what Wisp already knows** is played: no fetch for streamed albums whose songs are not known.
- **Visuals:** sections that are empty are not shown. With no favourite at all, the page shows « Aucun favori pour l'instant » under its title.
- **Unchanged:** the Favoris playlist page itself, Home's favourites row, and the tile's own hero trip.
- **Device:** announce the install, check that the screen is not in use, and never start playback.
- **Commits** end with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Review Focus

1. A favourite album that is also the album of a favourite song: its songs come once.
2. A favourite streamed album with no known songs: skipped, and the rest still plays.
3. No Favoris playlist yet (no heart given): the page shows albums only, and the « Morceaux favoris » line is absent.

---

### Task 1: The "everything" queue

**Files:**
- Create: `app/src/main/java/com/ikko/aura/viewmodel/FavoritesQueue.kt`
- Test: `app/src/test/java/com/ikko/aura/viewmodel/FavoritesQueueTest.kt`

**Interfaces — produces:** `internal fun favoritesQueue(albums: List<Album>, tracksOf: (Long) -> List<Track>, favoriteTracks: List<Track>): List<Track>`.

- [ ] **Step 1: Write the failing tests:**
  - `albumsFirstThenSongs`: two albums with 2 songs each, and 1 other favourite song → the 5 songs in order.
  - `noSongTwice`: a favourite song that is on a favourite album → it appears once, at its album's place.
  - `albumWithNoKnownSongsIsSkipped`: `tracksOf` returns empty for one album → the others still come.
- [ ] **Step 2: Run, expect FAIL.**
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run, expect PASS.**
- [ ] **Step 5: Commit** — `feat(favorites): the queue of every favourite, albums first`.

### Task 2: The Favoris page

**Files:**
- Create: `app/src/main/java/com/ikko/aura/viewmodel/FavoritesViewModel.kt`
- Create: `app/src/main/java/com/ikko/aura/ui/screens/favorites/FavoritesScreen.kt`
- Modify: `app/src/main/java/com/ikko/aura/navigation/AuraDestination.kt` (`data object Favorites : AuraDestination("favorites")`)
- Modify: `MainLayout.kt` (register the composable like `AlbumListPattern`, inside `UnderSheet`)
- Modify: `ui/screens/library/LibraryScreen.kt` (both `onOpenFavorites`, ~546 and ~574: navigate to `AuraDestination.Favorites.route`)

**Interfaces:**
- **Consumes:** Task 1.
- **Produces:** `FavoritesUiState(albums: List<Album>, favoriteTracks: List<Track>, favoritesPlaylistId: Long?)`.

- [ ] **Step 1: The view model.**
  - The albums are the favourite albums, worked out as `AlbumListViewModel`'s `"favorites"` mode does (move that expression into a shared `internal fun favoriteAlbumsOf(...)` and use it from both).
  - The tracks are the Favoris playlist's songs, resolved as Home's favourites do (`playlists.first { isFavorites }.trackIds` against the library and the kept streams).
- [ ] **Step 2: The screen, from top to bottom:**
  1. `PageHeader("Favoris")`, with the subtitle « N albums · M titres ».
  2. `ActionBar(source = false, playback = true, onPlay = playQueue(favoritesQueue(...), 0), onShuffle = playShuffled(favoritesQueue(...)))`.
  3. The section title « Albums » with a chevron, which navigates to `AlbumListPattern.route("favorites")`.
  4. A `LazyRow` of album cards (cover 140 dp, title, artist), each opening `album.route()` with the same hero trip as `AlbumListScreen`.
  5. A `LibraryListRow` « Morceaux favoris » with « M titres » and the first song's cover, opening `PlaylistPattern.route(favoritesPlaylistId)`.
- [ ] **Step 3:** Register the route, and point the Library's Favoris tile to it.
- [ ] **Step 4:** Build, then run all unit tests.
- [ ] **Step 5: Commit** — `feat(favorites): a Favoris page with every favourite to play, the favourite albums and the favourite songs`.

### Task 3: Play and Shuffle on the favourite albums page

**Files:**
- Modify: `ui/screens/album/AlbumListScreen.kt`

- [ ] **Step 1:** When `mode == "favorites"`, show an `ActionBar(source = false)` under the `PageHeader`. Play runs `favoritesQueue(uiState.albums, tracksOf, emptyList())`, and Shuffle the same, shuffled.
- [ ] **Step 2:** Build, then run all unit tests.
- [ ] **Step 3: Commit** — `feat(favorites): play or shuffle every favourite album`.

### Task 4: Check on the iKKO

- [ ] **Step 1:**
  - Announce the install, check the screen, then install.
  - Open Bibliothèque › Favoris: the page shows the album row and the « Morceaux favoris » line.
  - The « Albums » chevron opens all favourite albums, with Play and Shuffle.
  - The line opens the Favoris playlist.
  - Do not press Play.
- [ ] **Step 2:** Fix what the check shows, then commit.
