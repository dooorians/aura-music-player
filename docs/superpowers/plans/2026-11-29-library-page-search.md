# Library Page Search Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** On the Morceaux / Albums / Artistes / Playlists pages, replace the big title with a glass search bar that filters that page's own list in place.

**Architecture:** Approach B. A pure matcher (`LibrarySearch.kt`) decides whether an item matches. `LibraryScreen` holds the query, filters each page's list with `remember(list, query)`, and passes the filtered list to the existing `TrackList` / `AlbumGrid` / `ArtistList` / `PlaylistsList`. `LibraryPageHeader` draws a `LibraryPageSearchBar` where the title was, and drops the pill's search button.

**Tech Stack:** Kotlin, Jetpack Compose (`BasicTextField`), JUnit4 unit tests.

**Spec:** `docs/superpowers/specs/2026-11-29-library-page-search-design.md`

## Global Constraints
- Search only the library's items on the current page; never online, never other kinds.
- Fields matched: Track `title` + `artist`; Album `title` + `artist`; Artist `name`; PlaylistSummary `name`. Case and accents ignored.
- Bar: CommonHeader's glass (`wispGlass`, `RoundedCornerShape(16.dp)`, `LocalAuraBackdrop`), top `PageHeader.BAR_TOP` (112), height `PageHeader.BAR_HEIGHT` (96), left at `PageHeader.MARGIN` (40), right edge 20 design px left of the pill.
- Placeholders: "Rechercher dans tes morceaux", "… tes albums", "… tes artistes", "… tes playlists".
- Empty result line: "Aucun résultat".
- The pill's other buttons (shuffle, sort, +, IA) stay as they are.
- Every other visual stays pixel-identical.
- Build: `$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'; .\gradlew.bat :app:assembleRelease -q`; tests: `.\gradlew.bat :app:testDebugUnitTest -q`.

## Review Focus
1. Tapping a song in a filtered Morceaux list plays the song tapped, with the filtered list as the queue (the click handler today indexes `uiState.tracks`).
2. A query of only spaces shows the whole list.
3. Back with the keyboard open closes the keyboard first; a second back closes the page, and the query is empty when the page is opened again.
4. Each change of the query brings the list back to its top (the sort's keep-in-place logic must not apply to the query).
5. Typing in Morceaux with the whole library does not stutter on the iKKO (measured in Task 3).

---

### Task 1: The matcher

**Files:**
- Create: `app/src/main/java/com/ikko/aura/ui/screens/library/LibrarySearch.kt`
- Test: `app/src/test/java/com/ikko/aura/ui/screens/library/LibrarySearchTest.kt`

**Interfaces:**
- Produces: `internal fun searchKey(text: String): String` (lower case, accents stripped via `java.text.Normalizer` NFD + removal of `\p{Mn}`, trimmed);
  `internal fun matchesLibraryQuery(query: String, vararg fields: String): Boolean` (true when `searchKey(query)` is empty, or when any field's `searchKey` contains it).

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun blankQueryMatchesAll() { assertTrue(matchesLibraryQuery("   ", "Anything")) }
@Test fun ignoresCase() { assertTrue(matchesLibraryQuery("daft", "Daft Punk")) }
@Test fun ignoresAccents() { assertTrue(matchesLibraryQuery("helene", "Hélène Ségara")); assertTrue(matchesLibraryQuery("Élo", "elodie")) }
@Test fun anyFieldMatches() { assertTrue(matchesLibraryQuery("punk", "Around the World", "Daft Punk")) }
@Test fun noMatch() { assertFalse(matchesLibraryQuery("zz", "Daft Punk", "Discovery")) }
@Test fun trimsQuery() { assertTrue(matchesLibraryQuery(" daft ", "Daft Punk")) }
```

- [ ] **Step 2: Run, expect FAIL** (unresolved reference): `.\gradlew.bat :app:testDebugUnitTest -q --tests "*LibrarySearchTest"`
- [ ] **Step 3: Implement both functions** in `LibrarySearch.kt`.
- [ ] **Step 4: Run, expect PASS** (same command).
- [ ] **Step 5: Commit** `feat(library): a matcher for the page search, blind to case and accents`

### Task 2: The bar and the filtered lists

**Files:**
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/library/LibraryMenu.kt` (`LibraryPageHeader`, ~387-520)
- Modify: `app/src/main/java/com/ikko/aura/ui/screens/library/LibraryScreen.kt` (page block ~620-720, `closePage` ~384)

**Interfaces:**
- Consumes: `matchesLibraryQuery` (Task 1).
- Produces: `@Composable internal fun LibraryPageSearchBar(query: String, onQueryChange: (String) -> Unit, placeholder: String, modifier: Modifier)` in `LibraryMenu.kt`. `LibraryPageHeader` gains `query: String, onQueryChange: (String) -> Unit` and loses `onSearch`.

- [ ] **Step 1: Build `LibraryPageSearchBar`.** Glass as in Global Constraints. Inside: a `CupertinoIcons.Search` icon (48 design px, white), a 22 px gap, a single-line `BasicTextField` (CommonHeader's phrase style: SemiBold, `designSp(40f)`, white 0.88, accent cursor), the placeholder drawn when the query is empty. When the query is not empty, a clear button with `CupertinoIcons.Close` empties it. IME action Search hides the keyboard. A `BackHandler(enabled = focused)` clears focus.
- [ ] **Step 2: Swap the title for the bar** in `LibraryPageHeader`. The bar goes in the `buttons` slot lambda (drawn by the root, like the pill, so its glass sees the page) with `.heroRise(4)` and the title's `translationY = -titleScroll()`. The title `Text` is removed. The search `GroupButton` and the `GroupDivider` after it are removed; the playlists page's IA divider stays correct.
- [ ] **Step 3: Hold and apply the query** in `LibraryScreen`.
  - `var pageQuery by rememberSaveable { mutableStateOf("") }`, emptied in `closePage()` and whenever `page` changes.
  - `remember(list, pageQuery) { list.filter { matchesLibraryQuery(pageQuery, …fields) } }` for each of the four lists; pass the filtered lists to the list composables and to `pageCount`.
  - `onTrackClick` plays `filteredTracks` at the tapped index.
  - On each query change, `requestScrollToItem(0)` on the current page's list state. This is separate from the sort block, which stays as it is.
  - When the query is non-blank and the filtered list is empty, draw "Aucun résultat" (`rememberListInk().title` at 0.6 alpha, `designSp(40f)`) at the top of the list area.
- [ ] **Step 4: Build and run the unit tests**; expect both to succeed.
- [ ] **Step 5: Commit** `feat(library): each page searches its own list, in a bar where its title was`

### Task 3: On the iKKO

- [ ] **Step 1:** Announce the build swap, install `-r` on `com.ikko.aura.debug`, then `cmd package compile -m speed -f`.
- [ ] **Step 2:** On each of the four pages, check: the bar is in place beside the pill; typing filters the list; the cross clears it; back closes the keyboard and then the page; reopening shows an empty bar. Screenshot each.
- [ ] **Step 3:** In Morceaux, type one letter at a time over the whole library while `ohit.py` records. Report the missed frames. If typing stutters, tell the user that approach A is the fix; don't switch on our own.
- [ ] **Step 4:** Check Review Focus 1 (the tapped song plays) and 4 (the list goes back to the top).
