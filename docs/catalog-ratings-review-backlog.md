# Catalog ratings, OMDb lookup, and synopsis repair — review backlog

Issues found during the feature review of the unified `developer` branch
(webOS/Tizen and Android TV). Tracked here for follow-up fixes and
regression tests.

## Bugs (Priority 1)

### 1. [webOS/Tizen] Accented synopsis repair via `loadCatalogRating` is dead code
- **Files:** `src/components/movies.ts`, `src/components/series.ts`, `src/services/catalog-ratings.ts`
- **Problem:** `loadCatalogRating(item, info, repairOverview = false)` defaults
  `repairOverview` to `false`, and neither `movies.ts` nor `series.ts` passes
  `true`. Meanwhile `repairPlot` only runs when `tmdbId` is already present,
  and `series.ts` only checks `info.tmdbId` (ignoring `series.tmdbId`).
- **Fix:** Pass `repairOverview = !tmdbId` (or pass `true` and consolidate
  with `repairPlot` so TMDB is not fetched twice), fall back to
  `series.tmdbId` in `series.ts`, and account for `repairOverview` in the
  `pending` deduplication map.

### 2. [webOS/Tizen] `.detail-meta > .catalog-rating-badge:only-child` always matches
- **Files:** `css/catalog-view.css`, `src/components/movies.ts`, `src/components/series.ts`
- **Problem:** Both detail views render
  `<div class="detail-meta">${meta.join('  ·  ')}${rating}</div>`. Because
  `:only-child` ignores bare text nodes, `.catalog-rating-badge` always
  matches `:only-child` and gets `margin-left: 0`, removing the spacing after
  the metadata text.
- **Fix:** Wrap the metadata string in a `<span>` when `meta.length > 0`.

### 3. [webOS/Tizen & Android TV] Poster card badges collide in corners
- **Files:** `css/catalog-view.css`, `src/components/catalog-view.ts`, `src/components/movies.ts`, `android-tv/feature/catalog/src/main/java/com/lennylxx/iptv/tv/feature/catalog/CatalogBrowse.kt`
- **Problem:**
  - On webOS/Tizen, `.catalog-watched-badge` (`top: 10px; left: 10px`)
    overlaps `.catalog-rating-badge` (`top: 6px; left: 6px`) on rated items
    marked as watched.
  - On Android TV, `CatalogBrowse.kt` places both `ParentalLockBadge` and
    the watched circle at `Alignment.TopEnd` with `padding(10.wdp)`, so
    locked + watched items overlap.
- **Fix:** Move the rating badge to a dedicated non-overlapping corner (for
  example bottom-left above the progress bar when present) or lay out corner
  badges in a non-overlapping row stack.

### 4. [Android TV] Home, Search, and Movie Detail "More like this" cards omit rating badges
- **Files:** `android-tv/feature/home/src/main/java/com/lennylxx/iptv/tv/feature/home/HomeScreen.kt`, `android-tv/feature/search/src/main/java/com/lennylxx/iptv/tv/feature/search/SearchScreen.kt`, `android-tv/feature/catalog/src/main/java/com/lennylxx/iptv/tv/feature/catalog/MovieDetailScreen.kt`, `android-tv/app/src/main/java/com/lennylxx/iptv/tv/MainActivity.kt`
- **Problem:** `CatalogRatingBadge` is `internal` to `:feature:catalog` and
  is only wired into catalog browse/grid and detail headers. Cards in Home,
  Search, and Movie Detail's related rail never display provider or cached
  IMDb ratings.
- **Fix:** Move `CatalogRatingBadge` and `ratingScore` to
  `:core:designsystem`, pass `shell.imdbRatings` from `MainActivity` to Home,
  Search, and Movie Detail's related rail, and render the badge on each card.

### 5. [Android TV] `JsonCatalogStreamParser` ignores `rating_5based`
- **Files:** `android-tv/core/parsers/src/main/kotlin/com/lennylxx/iptv/tv/core/parsers/JsonCatalogStreamParser.kt`
- **Problem:** `streamVodItems` and `streamSeriesItems` only read `rating`,
  ignoring `rating_5based`. Providers that return empty/`0` `rating` with a
  populated `rating_5based` show no badge on browse/grid cards until detail
  opens.
- **Fix:** Apply the same `rating` in `(0, 10]` else `rating_5based` in
  `(0, 5]` × 2 normalization used in `XtreamClient.ratingScore()`.

### 6. [webOS/Tizen] Returning to Search from detail leaves stale provider rating (and Home misses late updates)
- **Files:** `src/app.ts`, `src/components/movies.ts`, `src/components/series.ts`
- **Problem:** Returning from detail to Search only toggles view visibility
  without re-rendering Search results, leaving the old provider rating on
  screen after OMDb resolves. If the viewer presses Back to Home or Search
  before OMDb finishes, `refreshLocks()` only refreshes the hidden Movies or
  Series view.
- **Fix:** Refresh Search results when returning from detail and notify the
  active Home/Search view when an in-flight rating lookup resolves.

### 7. [webOS/Tizen] `cleanTitle` leaves bracketed tags (`[4K]`, `[L]`, `[HDR]`) and years before tags
- **Files:** `src/services/catalog-ratings.ts`
- **Problem:** Titles such as `"Alpha (2020) [4K]"` or `"Alpha [L] (2020)"`
  keep bracketed tags (and the year when followed by a tag), breaking TMDB
  search and OMDb `t=` / `titleKey` matching when IDs are absent.
- **Fix:** Reuse `cleanMovieTitle` from `src/utils/related-titles.ts`.

### 8. [Android TV] `OmdbClient` keeps punctuation when comparing titles
- **Files:** `android-tv/core/network/src/main/java/com/lennylxx/iptv/tv/core/network/OmdbClient.kt`
- **Problem:** `TextSearch.foldSearchText` preserves punctuation and does not
  normalize `&` vs `and` or apostrophes, rejecting valid OMDb title+year
  matches like `"Alpha Part Two"` vs `"Alpha: Part Two"` or
  `"Alpha and Bravo"` vs `"Alpha & Bravo"`.
- **Fix:** Compare normalized titles with `RelatedTitles.titleKey(...)`.

### 9. [Android TV] Cached IMDb ratings still trigger TMDB fetches on series open / version switch, and `switchMovieVersion` reads stale state
- **Files:** `android-tv/app/src/main/java/com/lennylxx/iptv/tv/AppViewModel.kt`
- **Problem:**
  - `needsImdbId` in `openSeriesDetailUnlocked` and `switchMovieVersion` does
    not check whether the item is already cached in `_shell.value.imdbRatings`,
    triggering redundant TMDB calls on every open.
  - `switchMovieVersion` reads `tmdbOverview` and `resolvedImdbId` from a
    snapshot captured before `fetchVodInfo` instead of the current
    `_shell.value.movieDetail`.
- **Fix:** Gate `needsImdbId` on cache absence and read
  `_shell.value.movieDetail` after `fetchVodInfo`.

### 10. [Android TV] Legacy Room `TmdbCacheEntity` rows lack `imdbId`, blocking OMDb resolution for up to 7 days
- **Files:** `android-tv/app/src/main/java/com/lennylxx/iptv/tv/AppViewModel.kt`
- **Problem:** Pre-feature `TmdbCacheEntity` rows store `picksJson` as a bare
  `JsonArray` without `imdbId`, so `fetchMovieTmdb` returns `imdbId = null`
  until the 7-day TTL expires.
- **Fix:** Treat legacy `JsonArray` entries as a cache miss when `omdbApiKey`
  is configured (or bump the cache key prefix).

### 11. [Android TV] `TmdbClient.resolveSeriesId` accepts blank `titleKey` and skips `adult` filter
- **Files:** `android-tv/core/network/src/main/java/com/lennylxx/iptv/tv/core/network/TmdbClient.kt`
- **Problem:** Unlike `resolveMovieId` and webOS `catalog-ratings.ts`,
  `resolveSeriesId` does not bail out when `titleKey` is blank and does not
  skip candidates with `adult == true`.
- **Fix:** Return `null` when `titleKey.isBlank()` and skip `adult == true`
  candidates.

## UX / Performance / Polish (Priorities 2–3)

### 12. [Android TV — UX/Perf] `PreferencesStore.imdbRatings` re-parses JSON on unrelated writes and loses `IOException` fallback
- **Files:** `android-tv/core/database/src/main/java/com/lennylxx/iptv/tv/core/database/prefs/PreferencesStore.kt`, `android-tv/app/src/main/java/com/lennylxx/iptv/tv/AppViewModel.kt`
- **Problem:** `imdbRatings` maps `context.iptvDataStore.data` without
  `.map { it[keyImdbRatings] }.distinctUntilChanged()`, deserializing up to
  1024 entries on every unrelated DataStore write and overwriting in-memory
  fallback ratings after an `IOException`.
- **Fix:** Add `.map { it[keyImdbRatings] }.distinctUntilChanged()` and merge
  session fallback ratings in `AppViewModel`.

### 13. [webOS/Tizen & Android TV — Polish] IMDb IDs with extra leading zeros fail verification
- **Files:** `src/services/catalog-ratings.ts`, `android-tv/core/network/src/main/java/com/lennylxx/iptv/tv/core/network/OmdbClient.kt`
- **Problem:** Values such as `"00001234"` normalize to `"tt00001234"` and
  fail identity comparison against OMDb's `"tt0001234"`. `OmdbClient` also
  compares `reply.imdbID` without trimming/normalizing.
- **Fix:** Strip leading zeros before padding to at least 7 digits and
  normalize `reply.imdbID` before comparing.

### 14. [webOS/Tizen — Polish] `tmdbMetadata` ignores known `imdbId` when repairing synopses without `tmdbId`
- **Files:** `src/services/catalog-ratings.ts`
- **Problem:** When Xtream provides `imdbId` without `tmdbId` and the plot
  needs accent repair, `tmdbMetadata` searches by title+year instead of
  querying `/find/{imdbId}?external_source=imdb_id` first.
- **Fix:** Resolve via `/find/${id}?external_source=imdb_id` before falling
  back to title+year search.

### 15. [Android TV — Polish] `XtreamClient.fetchSeriesInfo` omits `original_name`
- **Files:** `android-tv/core/network/src/main/java/com/lennylxx/iptv/tv/core/network/XtreamClient.kt`
- **Problem:** Only checks `o_name` and `original_title`, missing
  `original_name` (handled on webOS/Tizen).
- **Fix:** Fall back to `info.str("original_name").orEmpty()`.
