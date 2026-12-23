package com.pardeepshyoran.vimusic.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchTabMigrationTest {

    @Test
    fun `constants match expected indices and migration key`() {
        assertEquals(0, SEARCH_TAB_SONGS)
        assertEquals(1, SEARCH_TAB_ALBUMS)
        assertEquals(2, SEARCH_TAB_ARTISTS)
        assertEquals(3, SEARCH_TAB_PLAYLISTS)
        assertEquals(4, SEARCH_TAB_FEATURED)
        assertEquals("searchResultTabsMigrated", SEARCH_RESULT_TABS_MIGRATED_KEY)
    }

    @Test
    fun `normalizeSearchResultTabIndex keeps songs albums and artists unchanged`() {
        assertEquals(SEARCH_TAB_SONGS, normalizeSearchResultTabIndex(0))
        assertEquals(SEARCH_TAB_ALBUMS, normalizeSearchResultTabIndex(1))
        assertEquals(SEARCH_TAB_ARTISTS, normalizeSearchResultTabIndex(2))
    }

    @Test
    fun `normalizeSearchResultTabIndex remaps legacy videos playlists and featured tabs`() {
        assertEquals(SEARCH_TAB_SONGS, normalizeSearchResultTabIndex(3))
        assertEquals(SEARCH_TAB_PLAYLISTS, normalizeSearchResultTabIndex(4))
        assertEquals(SEARCH_TAB_FEATURED, normalizeSearchResultTabIndex(5))
    }

    @Test
    fun `normalizeSearchResultTabIndex falls back to songs for negative and out of range values`() {
        assertEquals(SEARCH_TAB_SONGS, normalizeSearchResultTabIndex(-1))
        assertEquals(SEARCH_TAB_SONGS, normalizeSearchResultTabIndex(Int.MIN_VALUE))
        assertEquals(SEARCH_TAB_SONGS, normalizeSearchResultTabIndex(6))
        assertEquals(SEARCH_TAB_SONGS, normalizeSearchResultTabIndex(99))
        assertEquals(SEARCH_TAB_SONGS, normalizeSearchResultTabIndex(Int.MAX_VALUE))
    }

    @Test
    fun `clampSearchResultTabIndex preserves valid post-migration indices including playlists and featured`() {
        assertEquals(SEARCH_TAB_SONGS, clampSearchResultTabIndex(0))
        assertEquals(SEARCH_TAB_ALBUMS, clampSearchResultTabIndex(1))
        assertEquals(SEARCH_TAB_ARTISTS, clampSearchResultTabIndex(2))
        assertEquals(SEARCH_TAB_PLAYLISTS, clampSearchResultTabIndex(3))
        assertEquals(SEARCH_TAB_FEATURED, clampSearchResultTabIndex(4))
    }

    @Test
    fun `clampSearchResultTabIndex clamps negative and indices greater than or equal to five to songs`() {
        assertEquals(SEARCH_TAB_SONGS, clampSearchResultTabIndex(-1))
        assertEquals(SEARCH_TAB_SONGS, clampSearchResultTabIndex(Int.MIN_VALUE))
        assertEquals(SEARCH_TAB_SONGS, clampSearchResultTabIndex(5))
        assertEquals(SEARCH_TAB_SONGS, clampSearchResultTabIndex(6))
        assertEquals(SEARCH_TAB_SONGS, clampSearchResultTabIndex(42))
        assertEquals(SEARCH_TAB_SONGS, clampSearchResultTabIndex(Int.MAX_VALUE))
    }
}
