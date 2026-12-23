package com.pardeepshyoran.vimusic.utils

const val SEARCH_TAB_SONGS = 0
const val SEARCH_TAB_ALBUMS = 1
const val SEARCH_TAB_ARTISTS = 2
const val SEARCH_TAB_PLAYLISTS = 3
const val SEARCH_TAB_FEATURED = 4

const val SEARCH_RESULT_TABS_MIGRATED_KEY = "searchResultTabsMigrated"

private const val LEGACY_SEARCH_TAB_VIDEOS = 3
private const val LEGACY_SEARCH_TAB_PLAYLISTS = 4
private const val LEGACY_SEARCH_TAB_FEATURED = 5

/**
 * One-time remapping from the legacy 6-tab search layout (where Videos occupied index 3)
 * to the 5-tab layout without Videos:
 * - 0..2 (Songs, Albums, Artists) stay unchanged
 * - 3 (legacy Videos) -> 0 (Songs)
 * - 4 (legacy Playlists) -> 3 (Playlists)
 * - 5 (legacy Featured) -> 4 (Featured)
 * - anything else -> 0 (Songs)
 */
fun normalizeSearchResultTabIndex(savedIndex: Int): Int = when (savedIndex) {
    SEARCH_TAB_SONGS,
    SEARCH_TAB_ALBUMS,
    SEARCH_TAB_ARTISTS -> savedIndex
    LEGACY_SEARCH_TAB_VIDEOS -> SEARCH_TAB_SONGS
    LEGACY_SEARCH_TAB_PLAYLISTS -> SEARCH_TAB_PLAYLISTS
    LEGACY_SEARCH_TAB_FEATURED -> SEARCH_TAB_FEATURED
    else -> SEARCH_TAB_SONGS
}

/**
 * Clamps a tab index for the already-migrated 5-tab search layout (0..4).
 * Preserves 3 (Playlists) and 4 (Featured) and resets out-of-range values to 0 (Songs).
 */
fun clampSearchResultTabIndex(tabIndex: Int): Int =
    if (tabIndex in SEARCH_TAB_SONGS..SEARCH_TAB_FEATURED) tabIndex else SEARCH_TAB_SONGS
