# Les feats sous le titre — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Every song row of the Morceaux list, the artist pages and the album pages, and the full-screen and mini players, say who else is on the song, under the title; the player's artist menu opens each artist's page.

**Architecture:**
- A pure object, `TrackCredits`, decides the title and the grey line of a row from three things: the song's title, its artist field, and the credits read from its YouTube page.
- A singleton store, `TrackCreditsStore`, reads those credits once per YouTube Music song (`YtmClient.details`) and keeps them in the existing `remote_cache` table. It reads one song at a time: what is on screen first, then the library in the background. It exposes them as a `StateFlow`.
- The three screens read the store through a CompositionLocal and use `TrackCredits` for their line.

**Tech Stack:** Kotlin, Jetpack Compose, coroutines/StateFlow, Hilt, Room (existing table only), JUnit 4.

**Spec:** `docs/superpowers/specs/2026-11-29-track-featurings-design.md`

## Global Constraints

- **Where to work:** in the `aura-ink` worktree (Wisp), branch `exp/no-page-recede`. Never push.
- **Build:** `$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'; ./gradlew.bat :app:assembleRelease -q`.
- **Tests:** `./gradlew.bat :app:testDebugUnitTest -q`, run apart from the build.
- **No Room schema change, no migration.** Credits live in `remote_cache`, under keys `credits:<videoId>`, as the names joined by `\n`. An empty value means "read, nobody else".
- **One read of a song page at a time for the whole app.** Rows on screen jump the queue. The library backlog waits 2 s between two reads.
- **Nothing on the main thread:** neither the page reads nor the work over the whole library.
- **Names compared name for name,** never by alias: reuse `AppearsOn.credits` / `ArtistNames.split`.
- **Rows keep their height** when a feat arrives: the grey line exists before and after.
- **Not changed:** the queue, the search, the notification, the widget, and the stored artist of a song.
- **Commits** end with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Review Focus

1. A local file whose artist tag is "Angèle feat. Dua Lipa", or whose title is "Fever (feat. Dua Lipa)", shows the feat with no network.
2. A song whose page names the same artist twice, or names only the main artist, shows no "feat.".
3. Namesakes: on Ariana's page, a song by "Ariana Grande" does not lose "Ariana Grande" from its line.
4. No network: rows look as today, nothing is cached, and the song is asked again later.
5. Scrolling a long Morceaux list quickly does not queue hundreds of reads ahead of what is on screen now: the queue for what is on screen keeps only the last ones asked.

---

### Task 1: The line under the title — `TrackCredits`

**Files:**
- Create: `app/src/main/java/com/ikko/aura/reco/TrackCredits.kt`
- Test: `app/src/test/java/com/ikko/aura/reco/TrackCreditsTest.kt`

**Interfaces:**
- Produces, in `object TrackCredits`:
  - `fun names(title: String, artist: String, read: List<String>?): List<String>` — every artist of the song, as written, the main one first, without duplicates (compared by `ArtistNames.key`). The names come from the artist field (split as `ArtistNames.split` cuts, but keeping the written names), the title's "feat.", and `read`.
  - `fun cleanTitle(title: String): String` — the title without a trailing "(feat. …)" / "[ft. …]".
  - `fun libraryLine(title: String, artist: String, read: List<String>?): String` — the main artist, then " feat. " and the others joined by ", ". Example: `"Angèle feat. Dua Lipa"`.
  - `fun albumLine(title: String, artist: String, read: List<String>?, albumArtist: String): String?`:
    - `"feat. …"` with the names other than `albumArtist`, when `albumArtist` is credited;
    - the artist line as tagged, when the song is someone else's;
    - null when the song is only the album artist's.
  - `fun artistLead(title: String, artist: String, read: List<String>?, pageArtist: String): String?`:
    - `"feat. …"` (the others) when `pageArtist` is the main artist;
    - the main artist (plus `" feat. …"` for the others, without `pageArtist`) when `pageArtist` is a guest;
    - null when the song is only `pageArtist`'s.

- [ ] **Step 1: Write the failing tests:**
  - `namesFromEverySource`: the field "Angèle feat. Dua Lipa", the title "Fever", read null → `["Angèle", "Dua Lipa"]`; the title "Fever (feat. Dua Lipa)", the field "Angèle" → the same; the field "Angèle", read `["Angèle", "Dua Lipa"]` → the same.
  - `noFeatWhenAlone`: `libraryLine("Balance ton quoi", "Angèle", listOf("Angèle"))` == `"Angèle"`.
  - `libraryLineNamesTheGuest`: `libraryLine("Fever", "Angèle", listOf("Angèle", "Dua Lipa"))` == `"Angèle feat. Dua Lipa"`.
  - `cleanTitleDropsTheFeat`: `"Fever (feat. Dua Lipa)"` → `"Fever"`, and `"Fever"` stays the same.
  - `albumLine`:
    - for Angèle's album, the song "Fever" read `[Angèle, Dua Lipa]` → `"feat. Dua Lipa"`;
    - for Angèle's album, "Balance ton quoi" read `[Angèle]` → null;
    - for a soundtrack by "Various Artists", a song by "Rina Sawayama" → `"Rina Sawayama"`.
  - `artistLeadOnOwnAndGuestPages`:
    - the page "Angèle" → `"feat. Dua Lipa"`;
    - the page "Dua Lipa" → `"Angèle"`;
    - the page "Angèle" for "Balance ton quoi" → null.
  - `namesakeKept`: on page "Ariana", `artistLead("7 rings", "Ariana Grande", null, "Ariana")` == `"Ariana Grande"`.
- [ ] **Step 2: Run, expect FAIL** — unresolved `TrackCredits`.
- [ ] **Step 3: Implement `TrackCredits`.** Split the field and the title credit with the separators `ArtistNames` uses, keeping each name as written. Find who is who with `ArtistNames.key` equality. Reuse the title regex of `AlbumScreen.splitFeaturing` (move it here).
- [ ] **Step 4: Run, expect PASS.**
- [ ] **Step 5: Commit** — `feat(reco): the line under a song's title names who else is on it`.

### Task 2: Reading and keeping the credits — `TrackCreditsStore`

**Files:**
- Create: `app/src/main/java/com/ikko/aura/data/credits/TrackCreditsStore.kt`
- Test: `app/src/test/java/com/ikko/aura/data/credits/TrackCreditsStoreTest.kt`

**Interfaces:**
- Consumes: `RemoteCacheDao` (`get`, `getByPrefix`, `put`), and `YtmClient.details(videoId).artists`.
- Produces: `@Singleton class TrackCreditsStore internal constructor(dao: RemoteCacheDao, read: (String) -> List<String>, scope: CoroutineScope, backlogPauseMs: Long = 2_000)`, plus an `@Inject` constructor that passes `{ ytm.details(it).artists }` and an IO scope.
  - `val credits: StateFlow<Map<String, List<String>>>` — by track id (`ytm:<videoId>`).
  - `fun want(trackId: String)` — a row on screen asks. Ids that are not `ytm:` are ignored, and so are ids already known. The on-screen queue keeps the last 40 asked, newest first.
  - `fun backlog(trackIds: List<String>)` — the library's songs, read after the on-screen queue is empty, with `backlogPauseMs` between two reads.
  - On start, all `credits:` rows are loaded into `credits` (with `getByPrefix`).
  - A read that throws stores nothing; the id may be asked again later. A read that returns names stores them, and an empty list is stored as an empty value.

- [ ] **Step 1: Write the failing tests** (with a fake `RemoteCacheDao` backed by a map, and `kotlinx.coroutines.test`):
  - `loadsWhatWasKept`: the dao has `credits:abc` = `"Angèle\nDua Lipa"` → `credits.value["ytm:abc"] == listOf("Angèle", "Dua Lipa")`, and nothing is read.
  - `readsOnceAndKeeps`: `want("ytm:x")` twice → one read; the dao then holds `credits:x`.
  - `failureKeepsNothing`: the read throws → nothing in the dao, nothing in `credits`.
  - `onScreenBeforeBacklog`: `backlog(listOf("ytm:a", "ytm:b"))` then `want("ytm:c")` → the reads run in the order c, a, b.
  - `onScreenQueueIsBounded`: `want` called for 100 ids while a read is held → at most 40 + 1 reads happen for them.
  - `ignoresLocalSongs`: `want("123")` → no read.
- [ ] **Step 2: Run, expect FAIL.**
- [ ] **Step 3: Implement** with one worker coroutine and a `Channel`/`Mutex` signal; nothing on Main.
- [ ] **Step 4: Run, expect PASS.**
- [ ] **Step 5: Commit** — `feat(data): the credits of each YouTube Music song, read once from its page and kept`.

### Task 3: The three screens

**Files:**
- Modify: `app/src/main/java/com/ikko/aura/MainLayout.kt` (or wherever the app's CompositionLocals are provided) — provide `LocalTrackCredits`
- Create: `app/src/main/java/com/ikko/aura/ui/components/TrackCreditsLocal.kt` — `val LocalTrackCredits = staticCompositionLocalOf<TrackCreditsStore?> { null }` and `@Composable fun rememberCredits(track: Track): List<String>?` (asks `want` in a `LaunchedEffect(track.id)` and reads the flow for that id)
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/library/LibraryScreen.kt` (`LibraryTrackRow`): title = `cleanTitle`, subtitle = `libraryLine`
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/album/AlbumScreen.kt` (the track row): title = `cleanTitle`, subtitle = `albumLine`. Remove the old `trackSubtitle`, `splitFeaturing` and `featuringIsInTitle`.
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/artist/ArtistScreen.kt` (`rankingSubtitle` and its row): the title is cleaned, the line is `artistLead + " · " + the current line` when the lead is not null, and the current line otherwise
- Modify: a place that already holds the library at start (`LibraryViewModel` init): `store.backlog(ytm ids of repository.tracks)` once the library is loaded

**Interfaces:**
- Consumes: Task 1 and Task 2.

- [ ] **Step 1: Wire it**, then build. Expect success.
- [ ] **Step 2: Run all unit tests.** Expect PASS.
- [ ] **Step 3: Device check.**
  - Announce the install, check that the screen is not in use, then install.
  - On Angèle's album « Nonante-Cinq », "Fever" shows "feat. Dua Lipa" under it.
  - In Morceaux, the same song shows "Angèle feat. Dua Lipa".
  - On Dua Lipa's page, if the song is there, it shows "Angèle · …".
  - A song with no guest shows as before.
- [ ] **Step 4: Commit** — `feat(ui): the featured artists under each title, in Morceaux, on artist and album pages`.

### Task 4: The players and the player's artist menu

**Files:**
- Modify: `app/src/main/java/com/ikko/aura/ui/components/GlassPlayerPill.kt` (~line 470) and `FloatingPlayerPill.kt` (~line 343): the title is `TrackCredits.cleanTitle`, the subtitle is `TrackCredits.libraryLine` with `rememberCredits(shown)`
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/nowplaying/NowPlayingScreen.kt` (~1520-1580):
  - the same title and subtitle;
  - the artist menu gets one `DesignMenuRow("Voir l'artiste", subtitle = name)` per name of `TrackCredits.names(...)`, the main one first;
  - the main one keeps `onOpenArtist(shown.artistId)`, and a guest calls a new `onOpenArtistNamed(name: String)`, wired at ~line 894 to navigate to `AuraDestination.YtmArtistPattern.route(name)` (closing the player as `onOpenArtist` does).

**Interfaces:**
- Consumes: Task 1 (`names`, `cleanTitle`, `libraryLine`), Task 3 (`rememberCredits`).

- [ ] **Step 1: Wire it**, then build. Expect success.
- [ ] **Step 2: Run all unit tests.** Expect PASS.
- [ ] **Step 3: Device check.**
  - Play a song with a guest: the mini and full players say "Angèle feat. Dua Lipa".
  - The artist menu lists Angèle and Dua Lipa. Each opens its page.
  - A song with no guest keeps one « Voir l'artiste » row.
- [ ] **Step 4: Commit** — `feat(player): the featured artists under the title, and a page for each in the artist menu`.
