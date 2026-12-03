# Statistiques Page — Aura Ink Native Design (v2)

## Design Principles
Strictly aligned with Aura Ink's native visual grammar:
- Real `GlassSegmentedSwitch` (iOS 26 liquid glass lens) for all segmented choices (`7J · 30J · Tout`, `Activité · 24h`, `Artistes · Albums · Titres`).
- Bare typography over `EctoMesh` for hero numbers and section headings; native `SettingsGroup` (`darkGlass`) + `SettingsDivider` for editorial rows.
- Zero generic KPI mini-boxes, zero green/red delta badges, zero rank stickers on artist portraits, zero custom borders stacked over `wispGlass`.

## Sections
1. **Header + Native `GlassSegmentedSwitch` (`7J · 30J · Tout`)**.
2. **Hero Translucent Animated Bar Chart** (`Activité` / `24h` Last.fm Listening Clock):
   - Bare tabular headline (`14h 32`) + live scrub subtitle.
   - Sculpted translucent frosted vertical bar capsules rising in a staggered spring wave, letting `EctoMesh` breathe through every bar, with tactile finger scrub + haptic ticks.
3. **Les plus écoutés**: switched via native `GlassSegmentedSwitch("Artistes", "Albums", "Titres")` using native circular artist avatars, `ArtistAlbumCard`, and `LibraryListRow` (`16 dp` depth-synced press bounce + live waveform).
4. **Habitudes** (`SettingsGroup`): En boucle (Wrapped obsession, tap to play), Découvertes (Last.fm % new listens/artists), Jour record, Série d'écoute (+ all-time record), Écoutés en entier.
5. **Époques** (ListenBrainz Era + Wrapped average release year): compact translucent animated bar chart by decade.
6. **Origines & Son** (`SettingsGroup`): Pays d'origine (MusicBrainz `artist_identity.country`), Styles, Profil sonore (`BPM` + energy/valence mood).
