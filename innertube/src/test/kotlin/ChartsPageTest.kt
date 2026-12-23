import com.pardeepshyoran.innertube.models.BrowseResponse
import com.pardeepshyoran.innertube.models.MusicCarouselShelfRenderer
import com.pardeepshyoran.innertube.models.MusicResponsiveListItemRenderer
import com.pardeepshyoran.innertube.models.MusicShelfRenderer
import com.pardeepshyoran.innertube.models.MusicTwoRowItemRenderer
import com.pardeepshyoran.innertube.models.NavigationEndpoint
import com.pardeepshyoran.innertube.models.Runs
import com.pardeepshyoran.innertube.models.SectionListRenderer
import com.pardeepshyoran.innertube.models.Tabs
import com.pardeepshyoran.innertube.requests.ChartRank
import com.pardeepshyoran.innertube.requests.ChartTrend
import com.pardeepshyoran.innertube.requests.ChartsPage
import com.pardeepshyoran.innertube.requests.buildChartsBrowseBody
import com.pardeepshyoran.innertube.requests.toChartPlaylistSongsAndRanks
import com.pardeepshyoran.innertube.requests.toChartsPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartsPageTest {

    private fun runText(text: String) = Runs.Run(text = text, navigationEndpoint = null)

    private fun carouselSection(
        title: String,
        items: List<MusicCarouselShelfRenderer.Content>,
    ) = SectionListRenderer.Content(
        musicCarouselShelfRenderer = MusicCarouselShelfRenderer(
            header = MusicCarouselShelfRenderer.Header(
                musicTwoRowItemRenderer = null,
                musicResponsiveListItemRenderer = null,
                musicCarouselShelfBasicHeaderRenderer = MusicCarouselShelfRenderer.Header.MusicCarouselShelfBasicHeaderRenderer(
                    moreContentButton = null,
                    title = Runs(listOf(runText(title))),
                    strapline = null,
                ),
            ),
            contents = items,
        ),
        musicShelfRenderer = null,
        gridRenderer = null,
        musicDescriptionShelfRenderer = null,
    )

    private fun twoRowContent(renderer: MusicTwoRowItemRenderer) =
        MusicCarouselShelfRenderer.Content(
            musicTwoRowItemRenderer = renderer,
            musicResponsiveListItemRenderer = null,
        )

    private fun responsiveContent(renderer: MusicResponsiveListItemRenderer) =
        MusicCarouselShelfRenderer.Content(
            musicTwoRowItemRenderer = null,
            musicResponsiveListItemRenderer = renderer,
        )

    private fun wrapSections(sections: List<SectionListRenderer.Content>) = BrowseResponse(
        contents = BrowseResponse.Contents(
            singleColumnBrowseResultsRenderer = Tabs(
                tabs = listOf(
                    Tabs.Tab(
                        tabRenderer = Tabs.Tab.TabRenderer(
                            content = Tabs.Tab.TabRenderer.Content(
                                sectionListRenderer = SectionListRenderer(
                                    contents = sections,
                                    continuations = null,
                                )
                            ),
                            title = "Charts",
                            tabIdentifier = "FEmusic_charts",
                        )
                    )
                )
            ),
            sectionListRenderer = null,
        ),
        header = null,
        microformat = null,
    )

    private fun browseEndpoint(browseId: String, pageType: String) = NavigationEndpoint(
        browseEndpoint = NavigationEndpoint.Endpoint.Browse(
            browseId = browseId,
            browseEndpointContextSupportedConfigs = NavigationEndpoint.Endpoint.Browse.BrowseEndpointContextSupportedConfigs(
                NavigationEndpoint.Endpoint.Browse.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig(
                    pageType = pageType
                )
            )
        )
    )

    @Test
    fun `empty charts page reports isEmpty true`() {
        assertTrue(ChartsPage().isEmpty())
    }

    @Test
    fun `toChartsPage handles null contents gracefully`() {
        val response = BrowseResponse(contents = null, header = null, microformat = null)
        assertTrue(response.toChartsPage().isEmpty())
    }

    @Test
    fun `toChartsPage parses singleColumn artists playlists and video songs`() {
        val songRenderer = MusicTwoRowItemRenderer(
            navigationEndpoint = NavigationEndpoint(
                watchEndpoint = NavigationEndpoint.Endpoint.Watch(videoId = "abc12345678")
            ),
            thumbnailRenderer = null,
            title = Runs(listOf(runText("Trending Track"))),
            subtitle = Runs(listOf(runText("Artist One"))),
        )
        val artistRenderer = MusicTwoRowItemRenderer(
            navigationEndpoint = browseEndpoint("UC123", "MUSIC_PAGE_TYPE_ARTIST"),
            thumbnailRenderer = null,
            title = Runs(listOf(runText("Top Artist"))),
            subtitle = null,
        )
        val playlistRenderer = MusicTwoRowItemRenderer(
            navigationEndpoint = browseEndpoint("VLPL123", "MUSIC_PAGE_TYPE_PLAYLIST"),
            thumbnailRenderer = null,
            title = Runs(listOf(runText("Top 100 Songs"))),
            subtitle = null,
        )

        val response = wrapSections(
            listOf(
                carouselSection("Daily top music videos", listOf(twoRowContent(songRenderer), twoRowContent(songRenderer))),
                carouselSection("Top artists", listOf(twoRowContent(artistRenderer))),
                carouselSection("Top 100 playlists", listOf(twoRowContent(playlistRenderer))),
            )
        )

        val charts = response.toChartsPage()
        assertFalse(charts.isEmpty())
        assertEquals(1, charts.trendingSongs.size)
        assertEquals("abc12345678", charts.trendingSongs.first().key)
        assertEquals(1, charts.artists.size)
        assertEquals("UC123", charts.artists.first().key)
        assertEquals(1, charts.playlists.size)
        assertEquals("VLPL123", charts.playlists.first().key)
    }

    @Test
    fun `toChartsPage parses responsive list artists and separates language playlists`() {
        val chartPlaylist = MusicTwoRowItemRenderer(
            navigationEndpoint = browseEndpoint("VLOLAK123", "MUSIC_PAGE_TYPE_PLAYLIST"),
            thumbnailRenderer = null,
            title = Runs(listOf(runText("Trending 20 India"))),
            subtitle = null,
        )
        val languagePlaylist = MusicTwoRowItemRenderer(
            navigationEndpoint = browseEndpoint("VLPL_TAMIL", "MUSIC_PAGE_TYPE_PLAYLIST"),
            thumbnailRenderer = null,
            title = Runs(listOf(runText("Top Weekly Videos Tamil"))),
            subtitle = null,
        )
        val responsiveArtist = MusicResponsiveListItemRenderer(
            flexColumns = listOf(
                MusicResponsiveListItemRenderer.FlexColumn(
                    MusicResponsiveListItemRenderer.FlexColumn.MusicResponsiveListItemFlexColumnRenderer(
                        text = Runs(listOf(runText("Alka Yagnik")))
                    )
                ),
                MusicResponsiveListItemRenderer.FlexColumn(
                    MusicResponsiveListItemRenderer.FlexColumn.MusicResponsiveListItemFlexColumnRenderer(
                        text = Runs(listOf(runText("2.38M subscribers")))
                    )
                ),
            ),
            navigationEndpoint = browseEndpoint("UCptBkLZ6XRxoyn8SkUMc_Iw", "MUSIC_PAGE_TYPE_ARTIST"),
        )

        val response = wrapSections(
            listOf(
                carouselSection("Video charts", listOf(twoRowContent(chartPlaylist))),
                carouselSection("Languages", listOf(twoRowContent(languagePlaylist))),
                carouselSection("Top artists", listOf(responsiveContent(responsiveArtist))),
            )
        )

        val charts = response.toChartsPage()
        assertFalse(charts.isEmpty())
        assertEquals(1, charts.playlists.size)
        assertEquals("VLOLAK123", charts.playlists.first().key)
        assertEquals(1, charts.languagePlaylists.size)
        assertEquals("VLPL_TAMIL", charts.languagePlaylists.first().key)
        assertEquals(1, charts.artists.size)
        assertEquals("UCptBkLZ6XRxoyn8SkUMc_Iw", charts.artists.first().key)
        assertEquals("Alka Yagnik", charts.artists.first().info?.name)
        assertEquals("2.38M subscribers", charts.artists.first().subscribersCountText)
    }

    @Test
    fun `buildChartsBrowseBody uses formData for Global without invalid gl ZZ`() {
        val body = buildChartsBrowseBody("ZZ")
        assertEquals("FEmusic_charts", body.browseId)
        assertEquals("US", body.context.client.gl)
        assertEquals(listOf("ZZ"), body.formData?.selectedValues)
    }

    @Test
    fun `buildChartsBrowseBody normalizes country code into gl and formData`() {
        val body = buildChartsBrowseBody("in")
        assertEquals("IN", body.context.client.gl)
        assertEquals(listOf("IN"), body.formData?.selectedValues)

        val defaultBody = buildChartsBrowseBody(null)
        assertEquals("US", defaultBody.context.client.gl)
        assertEquals(null, defaultBody.formData)
    }

    @Test
    fun `toChartsPage parses artist rank numbers and trend arrows`() {
        fun rankedArtist(name: String, id: String, rank: String, iconType: String) =
            MusicResponsiveListItemRenderer(
                flexColumns = listOf(
                    MusicResponsiveListItemRenderer.FlexColumn(
                        MusicResponsiveListItemRenderer.FlexColumn.MusicResponsiveListItemFlexColumnRenderer(
                            text = Runs(listOf(runText(name)))
                        )
                    )
                ),
                navigationEndpoint = browseEndpoint(id, "MUSIC_PAGE_TYPE_ARTIST"),
                customIndexColumn = MusicResponsiveListItemRenderer.CustomIndexColumn(
                    musicCustomIndexColumnRenderer = MusicResponsiveListItemRenderer.CustomIndexColumn.MusicCustomIndexColumnRenderer(
                        text = Runs(listOf(runText(rank))),
                        icon = MusicResponsiveListItemRenderer.CustomIndexColumn.MusicCustomIndexColumnRenderer.Icon(
                            iconType = iconType
                        ),
                    )
                ),
            )

        val response = wrapSections(
            listOf(
                carouselSection(
                    "Top artists",
                    listOf(
                        responsiveContent(rankedArtist("One", "UC1", "1", "ARROW_CHART_NEUTRAL")),
                        responsiveContent(rankedArtist("Two", "UC2", "2", "ARROW_DROP_UP")),
                        responsiveContent(rankedArtist("Three", "UC3", "3", "ARROW_DROP_DOWN")),
                    ),
                )
            )
        )

        val charts = response.toChartsPage()
        assertEquals(ChartRank(1, ChartTrend.NEUTRAL), charts.artistRanks["UC1"])
        assertEquals(ChartRank(2, ChartTrend.UP), charts.artistRanks["UC2"])
        assertEquals(ChartRank(3, ChartTrend.DOWN), charts.artistRanks["UC3"])
    }

    @Test
    fun `toChartPlaylistSongsAndRanks parses playlist song ranks with sequential fallback`() {
        fun watchRun(title: String, videoId: String) = Runs.Run(
            text = title,
            navigationEndpoint = NavigationEndpoint(
                watchEndpoint = NavigationEndpoint.Endpoint.Watch(videoId = videoId)
            ),
        )

        fun songItem(title: String, videoId: String, rank: String?) =
            MusicShelfRenderer.Content(
                musicResponsiveListItemRenderer = MusicResponsiveListItemRenderer(
                    flexColumns = listOf(
                        MusicResponsiveListItemRenderer.FlexColumn(
                            MusicResponsiveListItemRenderer.FlexColumn.MusicResponsiveListItemFlexColumnRenderer(
                                text = Runs(listOf(watchRun(title, videoId)))
                            )
                        )
                    ),
                    customIndexColumn = rank?.let {
                        MusicResponsiveListItemRenderer.CustomIndexColumn(
                            musicCustomIndexColumnRenderer = MusicResponsiveListItemRenderer.CustomIndexColumn.MusicCustomIndexColumnRenderer(
                                text = Runs(listOf(runText(it)))
                            )
                        )
                    },
                )
            )

        val response = BrowseResponse(
            contents = BrowseResponse.Contents(
                singleColumnBrowseResultsRenderer = null,
                twoColumnBrowseResultsRenderer = BrowseResponse.Contents.TwoColumnBrowseResultsRenderer(
                    secondaryContents = BrowseResponse.Contents.TwoColumnBrowseResultsRenderer.SecondaryContents(
                        sectionListRenderer = SectionListRenderer(
                            contents = listOf(
                                SectionListRenderer.Content(
                                    musicCarouselShelfRenderer = null,
                                    musicShelfRenderer = MusicShelfRenderer(
                                        bottomEndpoint = null,
                                        contents = listOf(
                                            songItem("Track A", "vidA", "1"),
                                            songItem("Track B", "vidB", null),
                                        ),
                                        continuations = null,
                                        title = null,
                                    ),
                                    gridRenderer = null,
                                    musicDescriptionShelfRenderer = null,
                                )
                            ),
                            continuations = null,
                        )
                    )
                ),
                sectionListRenderer = null,
            ),
            header = null,
            microformat = null,
        )

        val (songs, ranks) = response.toChartPlaylistSongsAndRanks()
        assertEquals(2, songs.size)
        assertEquals(ChartRank(1, ChartTrend.NONE), ranks["vidA"])
        assertEquals(ChartRank(2, ChartTrend.NONE), ranks["vidB"])
    }
}
