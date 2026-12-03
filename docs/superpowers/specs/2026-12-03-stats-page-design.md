# Statistiques Page — Design Spec

## Intent
Replace the revamped `FavoritesPage` in the top-left slot of Bibliothèque's 3×2 folder grid with a rich, translucent **Statistiques** screen driven by real on-device listening history (`reco_listens`, retaining up to 6,000 timestamped listens, plus `track_stats`).

## Placement & Cleanup (Option 1)
- **Bibliothèque 3×2 folder grid** ([LibraryFolders.kt](../../../app/src/main/java/com/ikko/aura/ui/screens/library/LibraryFolders.kt)): top-left folder becomes **Statistiques** (chart icon, dynamic 7-day listening time subtitle e.g. `14h 32 · 7j`, top listened covers peeking from the folder) opening `librarypage/stats`.
- **Favoris**: remains accessible in **Playlists → Favoris**; `FavoriteAlbumsPage` (`librarypage/favorite_albums`) stays intact for Home's *Mix Favoris* widget. `FavoritesPage` is no longer linked from the Library grid.

## Visual & Interaction Approach
- **Picked**: Native translucent `wispGlass(RoundedCornerShape(16.dp), backdrop = LocalMeshBackdrop.current)` cards over `EctoMesh` so the active track's aurora breathes subtly through the graph and KPI tiles, paired with an accent-tinted translucent vertical gradient fill (`32% → 0%`) beneath a smooth Catmull-Rom spline curve.
- **Rejected**: Flat dark semi-transparent rectangles without `wispGlass` (visually disconnected from Aura Ink's frosted glass system).

## Screen Layout (1080×1240 target)
1. **Header + Period Switch**: `SettingsHeader("Statistiques")` + glass segmented switch (`7J` · `30J` · `Tout`).
2. **Hero Translucent Graph Card** (`wispGlass`, `16 dp` radius):
   - Tabular headline total listening time (e.g. `14h 32`) + period-over-period delta badge (`+18 % ↗` on `7J`/`30J`) + listens & unique tracks subline.
   - Smooth animated spline curve (`500 ms` reveal on open/period change) with translucent accent gradient fill, faint horizontal gridlines, and day/month labels.
   - Interactive horizontal finger scrub with haptic tick per snapped bucket, luminous vertical guide line, glowing active point, and live header readout (`Mar 1 déc · 2h 14 · 34 écoutes`).
3. **3 Translucent KPI Mini-Cards** (`16 dp`):
   - **Série** (consecutive days listened up to today/yesterday)
   - **Pic horaire** (dominant time bucket Matin/Aprem/Soir/Nuit + peak hour)
   - **Complétion** (% of listens completed without skip)
4. **Top Artistes**: horizontal row of clickable circular artist photos (`ArtistScreen` / `YtmArtistScreen`) with listening time.
5. **Top Titres**: top 5 tracks rendered with native `LibraryListRow` (`16 dp` depth-synced press bounce + live 5-band waveform, tap plays the top-tracks queue) + play count / duration trailing.
6. **Top Albums**: horizontal row of clickable `ArtistAlbumCard` covers with listening time.
7. **Rythme & Genres**: translucent glass card with 4 time-of-day proportion bars (`Matin`, `Après-midi`, `Soir`, `Nuit`) + top 4 genres proportional bars.

## Verification
- Pure JVM unit tests (`ListeningStatsCalculatorTest`) covering `7J`/`30J`/`Tout` bucketing, delta computation, streaks, completion rate, peak hour, top artists/tracks/albums, and empty state.
- `:app:assembleRelease` + `:app:testDebugUnitTest` sequentially, installed on `IKMB0522000761` with ART `speed-profile`.
