# Library page search — short design

**Size:** a small change.

## Intent
On the four library pages (Morceaux, Albums, Artistes, Playlists), the big title gives way to a search bar that searches only that page's own items, filtering its list in place. The user wants to try it out.

## Goals
- The title disappears; a glass search bar takes its place, left of the button pill, which stays apart on its own.
- Typing filters the page's list directly, keeping its layout (grid/list) and its sort.
- Artistes searches artists only, Albums albums only, and so on, and only in the library (nothing online).

## Non-goals / anti-goals
- No results page over the list, no online results.
- The pill's other buttons (shuffle, sort, +, IA) are unchanged.
- Typing must not make the page stutter on the iKKO (if it does, move to approach A).

## Approaches
- **A — the filter in LibraryViewModel**: the query joins the sort in the background flow, and filtered+sorted lists arrive together. Smooth with big lists, more wiring.
- **B — the filter in the screen** (**chosen, to try first**): each list is filtered with `remember(list, query)` as the page composes. Simpler; risk of dropped frames on Morceaux with thousands of songs, to measure.

## Decided
- The bar has CommonHeader's glass (`wispGlass`, 16 dp corners, same height), aligned with the pill. A search icon replaces the mascot, with a placeholder per page ("Rechercher dans tes albums"…).
- Tapping it opens the keyboard; a cross clears it. The query empties when the page is left.
- The pill's search button is removed: it opened the global search, a second, different search next to the bar.
- The bar scrolls away with the list, as the title does today.
- What matches: the title or name, plus the artist for songs and albums; case and accents ignored.

## Left to the builder
- The exact bar width beside the pill, and how the page-switching trips (hero, ripple) carry the bar instead of the title.
- What an empty result shows (a short line "Aucun résultat").
