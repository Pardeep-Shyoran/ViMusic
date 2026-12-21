import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.extractor.YoutubeJavaScriptChallenge
import com.pardeepshyoran.innertube.models.BrowseResponse
import com.pardeepshyoran.innertube.models.Context
import com.pardeepshyoran.innertube.models.ContinuationResponse
import com.pardeepshyoran.innertube.models.MusicResponsiveListItemRenderer
import com.pardeepshyoran.innertube.models.MusicShelfRenderer
import com.pardeepshyoran.innertube.models.MusicTwoRowItemRenderer
import com.pardeepshyoran.innertube.models.NavigationEndpoint
import com.pardeepshyoran.innertube.models.NextResponse
import com.pardeepshyoran.innertube.models.PlayerResponse
import com.pardeepshyoran.innertube.models.PlaylistPanelVideoRenderer
import com.pardeepshyoran.innertube.models.Runs
import com.pardeepshyoran.innertube.models.SearchResponse
import com.pardeepshyoran.innertube.models.Thumbnail
import com.pardeepshyoran.innertube.models.bodies.BrowseBody
import com.pardeepshyoran.innertube.models.bodies.PlayerBody
import com.pardeepshyoran.innertube.models.maxResolutionOrNull
import com.pardeepshyoran.innertube.requests.albumPage
import com.pardeepshyoran.innertube.requests.buildPlayerHeaders
import com.pardeepshyoran.innertube.requests.buildPlayerQueryParams
import com.pardeepshyoran.innertube.requests.extractAutomixEndpoint
import com.pardeepshyoran.innertube.requests.extractPlaylistIdFromAlbumUrl
import com.pardeepshyoran.innertube.requests.findTabBrowseId
import com.pardeepshyoran.innertube.requests.isComplete
import com.pardeepshyoran.innertube.requests.mergeMissingFrom
import com.pardeepshyoran.innertube.requests.player
import com.pardeepshyoran.innertube.requests.playlistBrowseFieldMask
import com.pardeepshyoran.innertube.requests.playlistContinuationFieldMask
import com.pardeepshyoran.innertube.requests.resolveFallbackPlayerConfig
import com.pardeepshyoran.innertube.requests.searchContinuationFieldMask
import com.pardeepshyoran.innertube.requests.searchPageFieldMask
import com.pardeepshyoran.innertube.requests.toArtistPage
import com.pardeepshyoran.innertube.requests.toItemsPage
import com.pardeepshyoran.innertube.requests.toLyricsText
import com.pardeepshyoran.innertube.requests.toPlaylistOrAlbumPage
import com.pardeepshyoran.innertube.requests.toPlaylistSongsPage
import com.pardeepshyoran.innertube.requests.toRelatedPage
import com.pardeepshyoran.innertube.requests.toSearchItemsPage
import com.pardeepshyoran.innertube.requests.withClientAudioMetadata
import com.pardeepshyoran.innertube.utils.alignedArtistNamesAndIds
import com.pardeepshyoran.innertube.utils.from
import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.net.InetSocketAddress
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test

class Test {
    @OptIn(ExperimentalSerializationApi::class)
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    private fun songItemJson(videoId: String, title: String, artist: String): String = """
        {
          "musicResponsiveListItemRenderer": {
            "flexColumns": [
              {
                "musicResponsiveListItemFlexColumnRenderer": {
                  "text": {
                    "runs": [
                      {
                        "text": "$title",
                        "navigationEndpoint": {
                          "watchEndpoint": { "videoId": "$videoId" }
                        }
                      }
                    ]
                  }
                }
              },
              {
                "musicResponsiveListItemFlexColumnRenderer": {
                  "text": {
                    "runs": [
                      {
                        "text": "$artist",
                        "navigationEndpoint": {
                          "browseEndpoint": { "browseId": "UC_ARTIST_1" }
                        }
                      }
                    ]
                  }
                }
              }
            ],
            "fixedColumns": [
              {
                "musicResponsiveListItemFlexColumnRenderer": {
                  "text": { "runs": [{ "text": "3:30" }] }
                }
              }
            ],
            "thumbnail": {
              "musicThumbnailRenderer": {
                "thumbnail": {
                  "thumbnails": [
                    { "url": "https://lh3.googleusercontent.com/song_$videoId=w60-h60-l90-rj", "width": 60, "height": 60 },
                    { "url": "https://lh3.googleusercontent.com/song_$videoId=w544-h544-l90-rj", "width": 544, "height": 544 }
                  ]
                }
              }
            }
          }
        }
    """.trimIndent()

    private fun twoRowAlbumJson(browseId: String, title: String, year: String): String = """
        {
          "musicTwoRowItemRenderer": {
            "title": {
              "runs": [
                {
                  "text": "$title",
                  "navigationEndpoint": {
                    "browseEndpoint": { "browseId": "$browseId" }
                  }
                }
              ]
            },
            "subtitle": {
              "runs": [
                { "text": "Album" },
                { "text": " • " },
                { "text": "$year" }
              ]
            },
            "thumbnailRenderer": {
              "musicThumbnailRenderer": {
                "thumbnail": {
                  "thumbnails": [
                    { "url": "https://lh3.googleusercontent.com/album_$browseId=w120-h120-l90-rj", "width": 120, "height": 120 },
                    { "url": "https://lh3.googleusercontent.com/album_$browseId=w544-h544-l90-rj", "width": 544, "height": 544 }
                  ]
                }
              }
            }
          }
        }
    """.trimIndent()

    @Test
    fun `relatedPage and lyrics select tabs semantically even with Comments tab inserted`() {
        val nextWithCommentsJson = """
            {
              "contents": {
                "singleColumnMusicWatchNextResultsRenderer": {
                  "tabbedRenderer": {
                    "watchNextTabbedResultsRenderer": {
                      "tabs": [
                        { "tabRenderer": { "title": "Up next" } },
                        {
                          "tabRenderer": {
                            "title": "Lyrics",
                            "endpoint": {
                              "browseEndpoint": {
                                "browseId": "MPLYt_123",
                                "browseEndpointContextSupportedConfigs": {
                                  "browseEndpointContextMusicConfig": { "pageType": "MUSIC_PAGE_TYPE_TRACK_LYRICS" }
                                }
                              }
                            }
                          }
                        },
                        { "tabRenderer": { "title": "Comments" } },
                        {
                          "tabRenderer": {
                            "title": "Related",
                            "endpoint": {
                              "browseEndpoint": {
                                "browseId": "MPTRt_999",
                                "browseEndpointContextSupportedConfigs": {
                                  "browseEndpointContextMusicConfig": { "pageType": "MUSIC_PAGE_TYPE_TRACK_RELATED" }
                                }
                              }
                            }
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val nextResponse = json.decodeFromString<NextResponse>(nextWithCommentsJson)
        assertEquals(
            "MPTRt_999",
            nextResponse.findTabBrowseId(
                pageType = "MUSIC_PAGE_TYPE_TRACK_RELATED",
                fallbackTitle = "Related",
                fallbackBrowseIdPrefix = "MPTR",
            )
        )
        assertEquals(
            "MPLYt_123",
            nextResponse.findTabBrowseId(
                pageType = "MUSIC_PAGE_TYPE_TRACK_LYRICS",
                fallbackTitle = "Lyrics",
                fallbackBrowseIdPrefix = "MPLY",
            )
        )

        val fallbackOnlyJson = """
            {
              "contents": {
                "singleColumnMusicWatchNextResultsRenderer": {
                  "tabbedRenderer": {
                    "watchNextTabbedResultsRenderer": {
                      "tabs": [
                        { "tabRenderer": { "title": "Up next" } },
                        {
                          "tabRenderer": {
                            "title": "Paroles",
                            "endpoint": { "browseEndpoint": { "browseId": "MPLYt_fallback" } }
                          }
                        },
                        {
                          "tabRenderer": {
                            "title": "related",
                            "endpoint": { "browseEndpoint": { "browseId": "OTHER_ID" } }
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val fallbackResponse = json.decodeFromString<NextResponse>(fallbackOnlyJson)
        assertEquals(
            "OTHER_ID",
            fallbackResponse.findTabBrowseId(
                pageType = "MUSIC_PAGE_TYPE_TRACK_RELATED",
                fallbackTitle = "Related",
                fallbackBrowseIdPrefix = "MPTR",
            )
        )
        assertEquals(
            "MPLYt_fallback",
            fallbackResponse.findTabBrowseId(
                pageType = "MUSIC_PAGE_TYPE_TRACK_LYRICS",
                fallbackTitle = "Lyrics",
                fallbackBrowseIdPrefix = "MPLY",
            )
        )
    }

    @Test
    fun `relatedPage and lyrics BrowseResponse parsers extract sections and max-res thumbnails`() {
        val relatedBrowseJson = """
            {
              "contents": {
                "sectionListRenderer": {
                  "contents": [
                    {
                      "musicCarouselShelfRenderer": {
                        "header": {
                          "musicCarouselShelfBasicHeaderRenderer": {
                            "title": { "runs": [{ "text": "You might also like" }] }
                          }
                        },
                        "contents": [${songItemJson("vid1", "Song One", "Artist One")}]
                      }
                    },
                    {
                      "musicCarouselShelfRenderer": {
                        "header": {
                          "musicCarouselShelfBasicHeaderRenderer": {
                            "title": { "runs": [{ "text": "Recommended playlists" }] }
                          }
                        },
                        "contents": [
                          {
                            "musicTwoRowItemRenderer": {
                              "title": {
                                "runs": [{
                                  "text": "Chill Mix",
                                  "navigationEndpoint": { "browseEndpoint": { "browseId": "VLPL_1" } }
                                }]
                              },
                              "subtitle": {
                                "runs": [
                                  { "text": "Playlist" },
                                  { "text": " • " },
                                  { "text": "YouTube Music" },
                                  { "text": " • " },
                                  { "text": "25 songs" }
                                ]
                              },
                              "thumbnailRenderer": {
                                "musicThumbnailRenderer": {
                                  "thumbnail": {
                                    "thumbnails": [
                                      { "url": "https://lh3.googleusercontent.com/pl=w60-h60-l90-rj", "width": 60, "height": 60 },
                                      { "url": "https://lh3.googleusercontent.com/pl=w544-h544-l90-rj", "width": 544, "height": 544 }
                                    ]
                                  }
                                }
                              }
                            }
                          }
                        ]
                      }
                    },
                    {
                      "musicCarouselShelfRenderer": {
                        "header": {
                          "musicCarouselShelfBasicHeaderRenderer": {
                            "title": { "runs": [{ "text": "Artist Name" }] },
                            "strapline": { "runs": [{ "text": "MORE FROM" }] }
                          }
                        },
                        "contents": [${twoRowAlbumJson("MPREb_1", "Album One", "2024")}]
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val relatedPage = json.decodeFromString<BrowseResponse>(relatedBrowseJson).toRelatedPage()
        assertEquals(1, relatedPage.songs?.size)
        assertEquals(544, relatedPage.songs?.first()?.thumbnail?.width)
        assertEquals(1, relatedPage.playlists?.size)
        assertEquals(544, relatedPage.playlists?.first()?.thumbnail?.width)
        assertEquals(1, relatedPage.albums?.size)
        assertEquals(544, relatedPage.albums?.first()?.thumbnail?.width)

        val lyricsBrowseJson = """
            {
              "contents": {
                "sectionListRenderer": {
                  "contents": [
                    {
                      "musicDescriptionShelfRenderer": {
                        "description": { "runs": [{ "text": "Line 1\nLine 2" }] }
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        assertEquals("Line 1\nLine 2", json.decodeFromString<BrowseResponse>(lyricsBrowseJson).toLyricsText())
    }

    @Test
    fun `playlistPage parses twoColumnBrowseResultsRenderer and singleColumnBrowseResultsRenderer plus continuations`() {
        val twoColumnAlbumJson = """
            {
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "content": {
                          "sectionListRenderer": {
                            "contents": [
                              {
                                "musicResponsiveHeaderRenderer": {
                                  "title": { "runs": [{ "text": "Midnight Album" }] },
                                  "subtitle": {
                                    "runs": [
                                      { "text": "Album" },
                                      { "text": " • " },
                                      { "text": "2024" }
                                    ]
                                  },
                                  "straplineTextOne": {
                                    "runs": [
                                      {
                                        "text": "The Artist",
                                        "navigationEndpoint": { "browseEndpoint": { "browseId": "UC_ARTIST" } }
                                      }
                                    ]
                                  },
                                  "thumbnail": {
                                    "musicThumbnailRenderer": {
                                      "thumbnail": {
                                        "thumbnails": [
                                          { "url": "https://lh3.googleusercontent.com/hdr=w60-h60-l90-rj", "width": 60, "height": 60 },
                                          { "url": "https://lh3.googleusercontent.com/hdr=w544-h544-l90-rj", "width": 544, "height": 544 }
                                        ]
                                      }
                                    }
                                  }
                                }
                              }
                            ]
                          }
                        }
                      }
                    }
                  ],
                  "secondaryContents": {
                    "sectionListRenderer": {
                      "contents": [
                        {
                          "musicPlaylistShelfRenderer": {
                            "contents": [
                              ${songItemJson("track1", "Track One", "The Artist")},
                              {
                                "continuationItemRenderer": {
                                  "continuationEndpoint": {
                                    "continuationCommand": { "token": "CONT_TOKEN_2COL" }
                                  }
                                }
                              }
                            ]
                          }
                        },
                        {
                          "musicCarouselShelfRenderer": {
                            "contents": [${twoRowAlbumJson("MPREb_ALT", "Deluxe Edition", "2025")}]
                          }
                        }
                      ]
                    }
                  }
                }
              },
              "microformat": {
                "microformatDataRenderer": { "urlCanonical": "https://music.youtube.com/playlist?list=OLAK5uy_abc" }
              }
            }
        """.trimIndent()

        val twoColumnPage = json.decodeFromString<BrowseResponse>(twoColumnAlbumJson).toPlaylistOrAlbumPage()
        assertEquals("Midnight Album", twoColumnPage.title)
        assertEquals("The Artist", twoColumnPage.authors?.firstOrNull()?.name)
        assertEquals("2024", twoColumnPage.year)
        assertEquals(544, twoColumnPage.thumbnail?.width)
        assertEquals(1, twoColumnPage.songsPage?.items?.size)
        assertEquals("CONT_TOKEN_2COL", twoColumnPage.songsPage?.continuation)
        assertEquals(1, twoColumnPage.otherVersions?.size)
        assertEquals("Deluxe Edition", twoColumnPage.otherVersions?.firstOrNull()?.info?.name)

        val singleColumnPlaylistJson = """
            {
              "header": {
                "musicDetailHeaderRenderer": {
                  "title": { "runs": [{ "text": "Legacy Playlist" }] },
                  "subtitle": {
                    "runs": [
                      { "text": "Playlist" },
                      { "text": " • " },
                      { "text": "Curator", "navigationEndpoint": { "browseEndpoint": { "browseId": "UC_CURATOR" } } },
                      { "text": " • " },
                      { "text": "2022" }
                    ]
                  },
                  "thumbnail": {
                    "musicThumbnailRenderer": {
                      "thumbnail": {
                        "thumbnails": [
                          { "url": "https://lh3.googleusercontent.com/legacy=w60-h60-l90-rj", "width": 60, "height": 60 },
                          { "url": "https://lh3.googleusercontent.com/legacy=w544-h544-l90-rj", "width": 544, "height": 544 }
                        ]
                      }
                    }
                  }
                }
              },
              "contents": {
                "singleColumnBrowseResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "content": {
                          "sectionListRenderer": {
                            "contents": [
                              {
                                "musicPlaylistShelfRenderer": {
                                  "contents": [${songItemJson("track2", "Track Two", "Curator")}],
                                  "continuations": [
                                    { "nextContinuationData": { "continuation": "LEGACY_CONT" } }
                                  ]
                                }
                              }
                            ]
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val singleColumnPage = json.decodeFromString<BrowseResponse>(singleColumnPlaylistJson).toPlaylistOrAlbumPage()
        assertEquals("Legacy Playlist", singleColumnPage.title)
        assertEquals("Curator", singleColumnPage.authors?.firstOrNull()?.name)
        assertEquals("2022", singleColumnPage.year)
        assertEquals(544, singleColumnPage.thumbnail?.width)
        assertEquals("LEGACY_CONT", singleColumnPage.songsPage?.continuation)

        val continuationActionJson = """
            {
              "onResponseReceivedActions": [
                {
                  "appendContinuationItemsAction": {
                    "continuationItems": [
                      ${songItemJson("track3", "Track Three", "The Artist")},
                      {
                        "continuationItemRenderer": {
                          "continuationEndpoint": {
                            "continuationCommand": { "token": "NEXT_ACTION_TOKEN" }
                          }
                        }
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        val continuationSongs = json.decodeFromString<ContinuationResponse>(continuationActionJson).toPlaylistSongsPage()
        assertEquals(1, continuationSongs?.items?.size)
        assertEquals("Track Three", continuationSongs?.items?.firstOrNull()?.info?.name)
        assertEquals("NEXT_ACTION_TOKEN", continuationSongs?.continuation)
    }

    @Test
    fun `playlist field masks omit invalid protobuf paths`() {
        assertFalse(playlistBrowseFieldMask.contains("musicShelfRenderer(continuations,contents("))
        assertTrue(
            playlistBrowseFieldMask.contains(
                "musicShelfRenderer(continuations,contents.${Innertube.musicResponsiveListItemRendererMask})"
            )
        )
        assertTrue(
            playlistBrowseFieldMask.contains(
                "musicPlaylistShelfRenderer(continuations,contents(${Innertube.musicResponsiveListItemRendererMask},continuationItemRenderer))"
            )
        )

        val twoColumnSection = playlistBrowseFieldMask
            .substringAfter("twoColumnBrowseResultsRenderer(")
            .substringBefore("),header.")
        assertFalse(twoColumnSection.contains("musicDetailHeaderRenderer"))

        assertFalse(playlistBrowseFieldMask.contains(",header("))
        assertFalse(playlistBrowseFieldMask.startsWith("header("))
        assertTrue(playlistBrowseFieldMask.contains("header.musicDetailHeaderRenderer(title,subtitle,thumbnail)"))
        val topLevelHeaderSection = playlistBrowseFieldMask.substringAfter("),header.")
        assertFalse(topLevelHeaderSection.contains("musicResponsiveHeaderRenderer"))

        assertFalse(playlistContinuationFieldMask.contains("musicShelfContinuation(continuations,contents("))
        assertTrue(
            playlistContinuationFieldMask.contains(
                "musicShelfContinuation(continuations,contents.${Innertube.musicResponsiveListItemRendererMask})"
            )
        )
        assertTrue(
            playlistContinuationFieldMask.contains(
                "musicPlaylistShelfContinuation(continuations,contents(${Innertube.musicResponsiveListItemRendererMask},continuationItemRenderer))"
            )
        )
        assertTrue(
            playlistContinuationFieldMask.contains(
                "onResponseReceivedActions.appendContinuationItemsAction.continuationItems(${Innertube.musicResponsiveListItemRendererMask},continuationItemRenderer)"
            )
        )
    }

    @Test
    fun `artistPage matches Top songs and Singles & EPs with legacy fallback`() {
        fun artistJson(songsTitle: String, singlesTitle: String) = """
            {
              "header": {
                "musicImmersiveHeaderRenderer": {
                  "title": { "runs": [{ "text": "Sample Artist" }] },
                  "thumbnail": {
                    "musicThumbnailRenderer": {
                      "thumbnail": {
                        "thumbnails": [
                          { "url": "https://lh3.googleusercontent.com/artist=w60-h60-l90-rj", "width": 60, "height": 60 },
                          { "url": "https://lh3.googleusercontent.com/artist=w1080-h1080-l90-rj", "width": 1080, "height": 1080 }
                        ]
                      }
                    }
                  }
                }
              },
              "contents": {
                "singleColumnBrowseResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "content": {
                          "sectionListRenderer": {
                            "contents": [
                              {
                                "musicShelfRenderer": {
                                  "title": { "runs": [{ "text": "$songsTitle" }] },
                                  "contents": [${songItemJson("s1", "Hit Song", "Sample Artist")}],
                                  "bottomEndpoint": {
                                    "browseEndpoint": { "browseId": "VLOLAK5uy_songs" }
                                  }
                                }
                              },
                              {
                                "musicCarouselShelfRenderer": {
                                  "header": {
                                    "musicCarouselShelfBasicHeaderRenderer": {
                                      "title": { "runs": [{ "text": "Albums" }] }
                                    }
                                  },
                                  "contents": [${twoRowAlbumJson("MPREb_A1", "Studio Album", "2023")}]
                                }
                              },
                              {
                                "musicCarouselShelfRenderer": {
                                  "header": {
                                    "musicCarouselShelfBasicHeaderRenderer": {
                                      "title": { "runs": [{ "text": "$singlesTitle" }] }
                                    }
                                  },
                                  "contents": [${twoRowAlbumJson("MPREb_S1", "Lead Single", "2024")}]
                                }
                              }
                            ]
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val modernArtist = json.decodeFromString<BrowseResponse>(artistJson("Top songs", "Singles & EPs")).toArtistPage()
        assertEquals("Sample Artist", modernArtist.name)
        assertEquals(1080, modernArtist.thumbnail?.width)
        assertEquals("Hit Song", modernArtist.songs?.firstOrNull()?.info?.name)
        assertEquals("VLOLAK5uy_songs", modernArtist.songsEndpoint?.browseId)
        assertEquals("Studio Album", modernArtist.albums?.firstOrNull()?.info?.name)
        assertEquals("Lead Single", modernArtist.singles?.firstOrNull()?.info?.name)

        val legacyArtist = json.decodeFromString<BrowseResponse>(artistJson("Songs", "Singles")).toArtistPage()
        assertEquals("Hit Song", legacyArtist.songs?.firstOrNull()?.info?.name)
        assertEquals("Lead Single", legacyArtist.singles?.firstOrNull()?.info?.name)
    }

    @Test
    fun `thumbnail size replaces params and upgrades ytimg while maxResolutionOrNull picks largest`() {
        val lh3 = Thumbnail(
            url = "https://lh3.googleusercontent.com/abc123=w60-h60-l90-rj",
            width = 60,
            height = 60,
        )
        assertEquals(
            "https://lh3.googleusercontent.com/abc123=w1080-h1080-l90-rj",
            lh3.size(1080)
        )

        val yt3User = Thumbnail(
            url = "https://yt3.googleusercontent.com/avatar=w120-h120-l90-rj",
            width = 120,
            height = 120,
        )
        assertEquals(
            "https://yt3.googleusercontent.com/avatar=w512-h512-l90-rj",
            yt3User.size(512)
        )

        val yt3Ggpht = Thumbnail(
            url = "https://yt3.ggpht.com/channel=s60-c-k-c0x00ffffff-no-rj",
            width = 60,
            height = 60,
        )
        assertEquals(
            "https://yt3.ggpht.com/channel=s512",
            yt3Ggpht.size(512)
        )

        val ytimgDefault = Thumbnail(
            url = "https://i.ytimg.com/vi/dQw4w9WgXcQ/default.jpg?sqp=-oaymwEc&rs=AOn4CL",
            width = 120,
            height = 90,
        )
        assertFalse(ytimgDefault.isResizable)
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg", ytimgDefault.size(512))

        val ytimgMq = Thumbnail(
            url = "https://i9.ytimg.com/vi/dQw4w9WgXcQ/mqdefault.jpg?sqp=-abc&rs=xyz",
            width = 320,
            height = 180,
        )
        assertFalse(ytimgMq.isResizable)
        assertEquals("https://i9.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg", ytimgMq.size(512))

        val ytimgSd = Thumbnail(
            url = "https://i.ytimg.com/vi/dQw4w9WgXcQ/sddefault.jpg?sqp=-abc",
            width = 640,
            height = 480,
        )
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/sddefault.jpg", ytimgSd.size(512))

        assertEquals(
            544,
            listOf(
                Thumbnail("https://example.com/60", height = 60, width = 60),
                Thumbnail("https://example.com/544", height = 544, width = 544),
                Thumbnail("https://example.com/120", height = 120, width = 120),
            ).maxResolutionOrNull()?.width
        )
        assertEquals(
            "https://example.com/last",
            listOf(
                Thumbnail("https://example.com/first", height = null, width = null),
                Thumbnail("https://example.com/last", height = null, width = null),
            ).maxResolutionOrNull()?.url
        )
        assertNull(emptyList<Thumbnail>().maxResolutionOrNull())
    }

    @Test
    fun `highestQualityFormat ignores ciphered formats without url and prefers 251 then 140`() {
        val cipheredOnly = PlayerResponse.StreamingData(
            adaptiveFormats = listOf(
                PlayerResponse.StreamingData.AdaptiveFormat(
                    itag = 251,
                    mimeType = "audio/webm; codecs=\"opus\"",
                    bitrate = 160000,
                    signatureCipher = "s=abc&sp=sig&url=https://example.com"
                ),
                PlayerResponse.StreamingData.AdaptiveFormat(
                    itag = 140,
                    mimeType = "audio/mp4; codecs=\"mp4a.40.2\"",
                    bitrate = 128000,
                    url = "https://example.com/140"
                ),
            )
        )
        assertEquals(140, cipheredOnly.highestQualityFormat?.itag)

        val bothPlayable = PlayerResponse.StreamingData(
            adaptiveFormats = listOf(
                PlayerResponse.StreamingData.AdaptiveFormat(
                    itag = 140,
                    mimeType = "audio/mp4; codecs=\"mp4a.40.2\"",
                    bitrate = 128000,
                    url = "https://example.com/140"
                ),
                PlayerResponse.StreamingData.AdaptiveFormat(
                    itag = 251,
                    mimeType = "audio/webm; codecs=\"opus\"",
                    bitrate = 160000,
                    url = "https://example.com/251"
                ),
            )
        )
        assertEquals(251, bothPlayable.highestQualityFormat?.itag)

        val noPlayableUrl = PlayerResponse.StreamingData(
            adaptiveFormats = listOf(
                PlayerResponse.StreamingData.AdaptiveFormat(
                    itag = 251,
                    mimeType = "audio/webm; codecs=\"opus\"",
                    signatureCipher = "s=abc"
                )
            )
        )
        assertNull(noPlayableUrl.highestQualityFormat)
    }

    @Test
    fun `playerBody serializes modern context without transient clientId`() {
        val body = PlayerBody(
            context = Context.DefaultAndroidVR.withVisitorData("TEST_VISITOR"),
            videoId = "dQw4w9WgXcQ",
            cpn = Innertube.generateCpn(),
        )
        val encoded = json.encodeToString(body)
        assertTrue(encoded.contains("\"clientName\":\"ANDROID_VR\""))
        assertTrue(encoded.contains("\"visitorData\":\"TEST_VISITOR\""))
        assertTrue(encoded.contains("\"contentCheckOk\":true"))
        assertFalse(encoded.contains("clientId"))
        assertEquals(16, body.cpn?.length)
    }

    @Test
    fun `YoutubeJavaScriptChallenge extracts signatureTimestamp and decodes signatureCipher with Rhino`() {
        val iframeApi = """
            var scriptUrl = 'https:\/\/www.youtube.com\/s\/player\/a1b2c3d4\/www-widgetapi.vflset\/www-widgetapi.js';
        """.trimIndent()
        assertEquals("a1b2c3d4", YoutubeJavaScriptChallenge.extractPlayerId(iframeApi))

        val samplePlayerJs = """
            var _yt_player={};
            var Xy={
                aa:function(a,b){var c=a[0];a[0]=a[b%a.length];a[b%a.length]=c},
                bb:function(a){a.reverse()},
                cc:function(a,b){a.splice(0,b)}
            };
            var decipher=function(a){a=a.split("");Xy.cc(a,1);Xy.bb(a);Xy.aa(a,2);return a.join("")};
            var cfg={signatureTimestamp:20145};
            c&&(c=decipher(decodeURIComponent(c)),a.set(b,encodeURIComponent(c)));
        """.trimIndent()

        assertEquals(20145L, YoutubeJavaScriptChallenge.extractSignatureTimestamp(samplePlayerJs))

        // Input "ABCDEF" -> splice(0,1) => "BCDEF" -> reverse => "FEDCB" -> swap(0,2) => "DEFCD" wait: F,E,D,C,B -> swap 0 and 2 => "DEFCB"
        assertEquals("DEFCB", YoutubeJavaScriptChallenge.decodeSignature(samplePlayerJs, "ABCDEF"))

        val cipher = "s=ABCDEF&sp=sig&url=https%3A%2F%2Frr1.googlevideo.com%2Fvideoplayback%3Fid%3D123%26itag%3D251"
        val decodedUrl = YoutubeJavaScriptChallenge.decodeSignatureCipher(cipher, samplePlayerJs)
        assertEquals("https://rr1.googlevideo.com/videoplayback?id=123&itag=251&sig=DEFCB", decodedUrl)

        // Sandbox check: Java reflection inside JS must fail safely and return null
        val maliciousScript = """
            var __decodeSig = function(a) { return java.lang.System.getenv("PATH"); };
        """.trimIndent()
        assertNull(YoutubeJavaScriptChallenge.evaluateSignatureWithRhino(maliciousScript, "test"))
    }

    @Test
    fun `normalizedLoudnessDb applies +7 offset only for ANDROID_MUSIC and WEB_REMIX`() {
        val raw = PlayerResponse(
            playerConfig = PlayerResponse.PlayerConfig(
                audioConfig = PlayerResponse.PlayerConfig.AudioConfig(loudnessDb = -5.0)
            )
        )

        // Default / non-music clients must NOT add +7
        assertEquals(-5.0f, raw.playerConfig?.audioConfig?.normalizedLoudnessDb!!, 0.001f)
        assertEquals(-5.0f, raw.withClientAudioMetadata(false).playerConfig?.audioConfig?.normalizedLoudnessDb!!, 0.001f)
        assertEquals(-5.0f, raw.playerConfig.audioConfig.normalizedLoudnessDb("ANDROID_VR")!!, 0.001f)
        assertEquals(-5.0f, raw.playerConfig.audioConfig.normalizedLoudnessDb("IOS")!!, 0.001f)
        assertEquals(-5.0f, raw.playerConfig.audioConfig.normalizedLoudnessDb("TVHTML5_SIMPLY_EMBEDDED_PLAYER")!!, 0.001f)

        // Music clients MUST add +7
        assertEquals(2.0f, raw.withClientAudioMetadata(true).playerConfig?.audioConfig?.normalizedLoudnessDb!!, 0.001f)
        assertEquals(2.0f, raw.playerConfig.audioConfig.normalizedLoudnessDb("ANDROID_MUSIC")!!, 0.001f)
        assertEquals(2.0f, raw.playerConfig.audioConfig.normalizedLoudnessDb("WEB_REMIX")!!, 0.001f)
    }

    @Test
    fun `IOS player request adds t, id, cpn query params and X-Goog-Api-Format-Version 2 header`() {
        val iosParams = buildPlayerQueryParams(
            clientName = Context.DefaultIOS.client.clientName,
            videoId = "dQw4w9WgXcQ",
            cpn = "1234567890abcdef",
            iosNonceProvider = { "nonce1234567" },
        )
        assertEquals("nonce1234567", iosParams["t"])
        assertEquals("dQw4w9WgXcQ", iosParams["id"])
        assertEquals("1234567890abcdef", iosParams["cpn"])

        val iosHeaders = buildPlayerHeaders(Context.DefaultIOS)
        assertEquals("2", iosHeaders["X-Goog-Api-Format-Version"])

        val okRequest = Innertube.buildPostRequest(
            pathOrUrl = Innertube.youtubePlayer,
            jsonBody = "{}",
            context = Context.DefaultIOS,
            queryParams = iosParams,
            extraHeaders = iosHeaders,
            omitMusicOrigin = true,
        )
        assertEquals("2", okRequest.header("X-Goog-Api-Format-Version"))
        assertNull(okRequest.header("Origin"))
        assertEquals("dQw4w9WgXcQ", okRequest.url.queryParameter("id"))
        assertEquals("1234567890abcdef", okRequest.url.queryParameter("cpn"))
        assertEquals("nonce1234567", okRequest.url.queryParameter("t"))
        assertEquals("false", okRequest.url.queryParameter("prettyPrint"))

        val bodyWithSts = PlayerBody(videoId = "dQw4w9WgXcQ").withSignatureTimestampIfMissing(20145L)
        assertEquals(20145L, bodyWithSts.playbackContext?.contentPlaybackContext?.signatureTimestamp)
    }

    @Test
    fun `item keys, album URL parsing, nextPage automix guard, artistItem empty runs, and artist alignment are crash-safe`() {
        // Safe Item.key without !! NPE
        val nullSong = Innertube.SongItem(null, null, null, null, null)
        val nullVideo = Innertube.VideoItem(null, null, null, null, null)
        val nullAlbum = Innertube.AlbumItem(null, null, null, null)
        val nullArtist = Innertube.ArtistItem(null, null, null)
        val nullPlaylist = Innertube.PlaylistItem(null, null, null, null)
        assertEquals("", nullSong.key)
        assertEquals("", nullVideo.key)
        assertEquals("", nullAlbum.key)
        assertEquals("", nullArtist.key)
        assertEquals("", nullPlaylist.key)

        // Album URL parsing safely handles valid, relative, malformed, and null URLs
        assertEquals(
            "OLAK5uy_abc",
            extractPlaylistIdFromAlbumUrl("https://music.youtube.com/playlist?list=OLAK5uy_abc")
        )
        assertEquals(
            "OLAK5uy_rel",
            extractPlaylistIdFromAlbumUrl("/playlist?list=OLAK5uy_rel")
        )
        assertNull(extractPlaylistIdFromAlbumUrl("http://[::1"))
        assertNull(extractPlaylistIdFromAlbumUrl("   "))
        assertNull(extractPlaylistIdFromAlbumUrl(null))

        // NextPage automix guard ignores null/blank playlistId
        val nullAutomixPanel = NextResponse.MusicQueueRenderer.Content.PlaylistPanelRenderer(
            contents = listOf(
                NextResponse.MusicQueueRenderer.Content.PlaylistPanelRenderer.Content(
                    playlistPanelVideoRenderer = null,
                    automixPreviewVideoRenderer = NextResponse.MusicQueueRenderer.Content.PlaylistPanelRenderer.Content.AutomixPreviewVideoRenderer(
                        content = NextResponse.MusicQueueRenderer.Content.PlaylistPanelRenderer.Content.AutomixPreviewVideoRenderer.Content(
                            automixPlaylistVideoRenderer = NextResponse.MusicQueueRenderer.Content.PlaylistPanelRenderer.Content.AutomixPreviewVideoRenderer.Content.AutomixPlaylistVideoRenderer(
                                navigationEndpoint = NavigationEndpoint(
                                    watchEndpoint = null,
                                    watchPlaylistEndpoint = NavigationEndpoint.Endpoint.WatchPlaylist(
                                        params = "p",
                                        playlistId = null,
                                    ),
                                    browseEndpoint = null,
                                    searchEndpoint = null,
                                )
                            )
                        )
                    ),
                )
            ),
            continuations = null,
        )
        assertNull(nullAutomixPanel.extractAutomixEndpoint())

        // ArtistItem.from handles empty otherRuns without NoSuchElementException
        val artistContentJson = """
            {
              "musicResponsiveListItemRenderer": {
                "navigationEndpoint": { "browseEndpoint": { "browseId": "UC_ARTIST" } },
                "flexColumns": [
                  {
                    "musicResponsiveListItemFlexColumnRenderer": {
                      "text": { "runs": [{ "text": "Artist Name" }] }
                    }
                  },
                  {
                    "musicResponsiveListItemFlexColumnRenderer": {
                      "text": { "runs": [] }
                    }
                  }
                ]
              }
            }
        """.trimIndent()
        val artistContent = json.decodeFromString<MusicShelfRenderer.Content>(artistContentJson)
        val parsedArtist = Innertube.ArtistItem.from(artistContent)
        assertNotNull(parsedArtist)
        assertNull(parsedArtist?.subscribersCountText)

        // alignedArtistNamesAndIds aligns names and browseIds even when an endpoint has null browseId
        val authors = listOf(
            Innertube.Info("Artist A", NavigationEndpoint.Endpoint.Browse(browseId = "UC_A")),
            Innertube.Info(" & ", null),
            Innertube.Info("No BrowseId", NavigationEndpoint.Endpoint.Browse(browseId = null)),
            Innertube.Info("Artist B", NavigationEndpoint.Endpoint.Browse(browseId = "UC_B")),
        )
        val (names, ids) = authors.alignedArtistNamesAndIds()!!
        assertEquals(listOf("Artist A", "Artist B"), names)
        assertEquals(listOf("UC_A", "UC_B"), ids)
    }

    @Test
    fun `Rhino aborts infinite loop via instruction budget and findMatchingBrace handles regex literals`() {
        val infiniteLoopScript = """
            var __decodeSig = function(a) {
                try {
                    while (true) {}
                } catch (e) {
                    return "escaped";
                }
                return a;
            };
        """.trimIndent()
        val startMs = System.currentTimeMillis()
        assertNull(YoutubeJavaScriptChallenge.evaluateSignatureWithRhino(infiniteLoopScript, "test"))
        val elapsedMs = System.currentTimeMillis() - startMs
        assertTrue("Expected Rhino timeout under 2500ms, took ${elapsedMs}ms", elapsedMs < 2_500L)

        val jsWithRegexes = """
            function fn(a){var r=/{}/;var q=/'/;var c=[/}/];var x=10/2;return /{[']}/.test(a)?a.slice(1):a}
        """.trimIndent()
        val openBrace = jsWithRegexes.indexOf('{')
        val closeBrace = YoutubeJavaScriptChallenge.findMatchingBrace(jsWithRegexes, openBrace)
        assertEquals(jsWithRegexes.lastIndexOf('}'), closeBrace)

        val playerJsWithRegex = """
            var Xy={
                aa:function(a){var r=/{[']}/;return r.test(a.join(""))?a.reverse():a.reverse()}
            };
            var decipher=function(a){a=a.split("");var z=/{}/;Xy.aa(a);return a.join("")};
            c&&(c=decipher(decodeURIComponent(c)),a.set(b,encodeURIComponent(c)));
        """.trimIndent()
        assertEquals("CBA", YoutubeJavaScriptChallenge.decodeSignature(playerJsWithRegex, "ABC"))
    }

    @Test
    fun `Innertube redirect allowlist accepts YouTube-Google HTTPS hosts and rejects untrusted targets`() {
        assertTrue(Innertube.isAllowedRedirectUrl("https://music.youtube.com/browse".toHttpUrl()))
        assertTrue(Innertube.isAllowedRedirectUrl("https://www.youtube.com/watch?v=1".toHttpUrl()))
        assertTrue(Innertube.isAllowedRedirectUrl("https://rr1---sn.googlevideo.com/videoplayback".toHttpUrl()))
        assertTrue(Innertube.isAllowedRedirectUrl("https://www.gstatic.com/player.js".toHttpUrl()))
        assertTrue(Innertube.isAllowedRedirectUrl("https://youtubei.googleapis.com/youtubei/v1/player".toHttpUrl()))

        assertFalse(Innertube.isAllowedRedirectUrl("http://music.youtube.com/browse".toHttpUrl()))
        assertFalse(Innertube.isAllowedRedirectUrl("https://notyoutube.com/browse".toHttpUrl()))
        assertFalse(Innertube.isAllowedRedirectUrl("https://youtube.com.evil.com/browse".toHttpUrl()))
        assertFalse(Innertube.isAllowedRedirectUrl("https://evil.example/steal".toHttpUrl()))

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/evil") { exchange ->
            exchange.responseHeaders.add("Location", "https://evil.example/steal")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.createContext("/downgrade") { exchange ->
            exchange.responseHeaders.add("Location", "http://music.youtube.com/insecure")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.start()
        try {
            val port = server.address.port
            for (path in listOf("/evil", "/downgrade")) {
                val request = Request.Builder().url("http://127.0.0.1:$port$path").get().build()
                val thrown = runCatching { Innertube.okHttpClient.newCall(request).execute().close() }.exceptionOrNull()
                assertTrue("Expected IOException for $path, got $thrown", thrown is IOException)
            }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `fallback playerConfig preserves source client loudness offset consistently`() {
        val vrConfig = PlayerResponse(
            playerConfig = PlayerResponse.PlayerConfig(
                audioConfig = PlayerResponse.PlayerConfig.AudioConfig(loudnessDb = -5.0)
            )
        ).withClientAudioMetadata(false).playerConfig

        val musicFallbackResponse = PlayerResponse(
            playerConfig = null,
            resolvedClientName = "ANDROID_MUSIC",
        ).copy(
            playerConfig = resolveFallbackPlayerConfig(null, vrConfig)
        )
        assertEquals(-5.0f, musicFallbackResponse.playerConfig?.audioConfig?.normalizedLoudnessDb!!, 0.001f)
        assertEquals(-5.0f, musicFallbackResponse.normalizedLoudnessDb!!, 0.001f)

        val musicConfig = PlayerResponse(
            playerConfig = PlayerResponse.PlayerConfig(
                audioConfig = PlayerResponse.PlayerConfig.AudioConfig(loudnessDb = -5.0)
            )
        ).withClientAudioMetadata(true).playerConfig

        val vrFallbackResponse = PlayerResponse(
            playerConfig = null,
            resolvedClientName = "ANDROID_VR",
        ).copy(
            playerConfig = resolveFallbackPlayerConfig(null, musicConfig)
        )
        assertEquals(2.0f, vrFallbackResponse.playerConfig?.audioConfig?.normalizedLoudnessDb!!, 0.001f)
        assertEquals(2.0f, vrFallbackResponse.normalizedLoudnessDb!!, 0.001f)
    }

    @Test
    fun `Innertube Info from checks endpoint types safely without ClassCastException`() {
        val watchRun = Runs.Run(
            text = "Watch Only",
            navigationEndpoint = NavigationEndpoint(
                watchEndpoint = NavigationEndpoint.Endpoint.Watch(videoId = "vid_123")
            )
        )
        val browseRun = Runs.Run(
            text = "Browse Only",
            navigationEndpoint = NavigationEndpoint(
                browseEndpoint = NavigationEndpoint.Endpoint.Browse(browseId = "UC_123")
            )
        )

        val mismatchedBrowse: Innertube.Info<NavigationEndpoint.Endpoint.Browse> = Innertube.Info.fromBrowse(watchRun)
        assertEquals("Watch Only", mismatchedBrowse.name)
        assertNull(mismatchedBrowse.endpoint)
        assertNull(mismatchedBrowse.endpoint?.browseId)

        val mismatchedWatch: Innertube.Info<NavigationEndpoint.Endpoint.Watch> = Innertube.Info.fromWatch(browseRun)
        assertEquals("Browse Only", mismatchedWatch.name)
        assertNull(mismatchedWatch.endpoint)
        assertNull(mismatchedWatch.endpoint?.videoId)

        // End-to-end renderer parsing when YouTube returns a watchEndpoint inside an artist/author column
        val rendererWithMismatchedAuthor = MusicResponsiveListItemRenderer(
            flexColumns = listOf(
                MusicResponsiveListItemRenderer.FlexColumn(
                    MusicResponsiveListItemRenderer.FlexColumn.MusicResponsiveListItemFlexColumnRenderer(
                        Runs(listOf(watchRun))
                    )
                ),
                MusicResponsiveListItemRenderer.FlexColumn(
                    MusicResponsiveListItemRenderer.FlexColumn.MusicResponsiveListItemFlexColumnRenderer(
                        Runs(listOf(watchRun, browseRun))
                    )
                ),
            )
        )
        val song = Innertube.SongItem.from(rendererWithMismatchedAuthor)
        assertNotNull(song)
        assertEquals("vid_123", song?.info?.endpoint?.videoId)
        assertNull(song?.authors?.getOrNull(0)?.endpoint?.browseId)
        assertEquals(listOf("Browse Only") to listOf("UC_123"), song?.authors.alignedArtistNamesAndIds())

        val twoRowWithWatchInTitle = MusicTwoRowItemRenderer(
            title = Runs(listOf(watchRun)),
            subtitle = null,
            thumbnailRenderer = null,
            navigationEndpoint = null,
        )
        assertNull(Innertube.AlbumItem.from(twoRowWithWatchInTitle))

        val panelWithWatchInAuthor = PlaylistPanelVideoRenderer(
            title = Runs(listOf(Runs.Run("Panel Song", null))),
            longBylineText = Runs(listOf(watchRun)),
            shortBylineText = null,
            lengthText = null,
            thumbnail = null,
            navigationEndpoint = NavigationEndpoint(watchEndpoint = NavigationEndpoint.Endpoint.Watch(videoId = "panel_vid")),
        )
        val panelSong = Innertube.SongItem.from(panelWithWatchInAuthor)
        assertNotNull(panelSong)
        assertNull(panelSong?.authors?.firstOrNull()?.endpoint?.browseId)
    }

    @Test
    fun `innertube DTOs deserialize safely when optional or defaulted fields are missing`() {
        val listItem = json.decodeFromString<MusicResponsiveListItemRenderer>("""{"flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{}}]}""")
        assertEquals(1, listItem.flexColumns.size)
        assertNull(listItem.flexColumns.first().musicResponsiveListItemFlexColumnRenderer?.text)
        assertTrue(json.decodeFromString<MusicResponsiveListItemRenderer>("{}").flexColumns.isEmpty())

        val browseNoMusicConfig = json.decodeFromString<NavigationEndpoint>(
            """{"browseEndpoint":{"browseId":"UC_1","browseEndpointContextSupportedConfigs":{}}}"""
        )
        assertEquals("UC_1", browseNoMusicConfig.browseEndpoint?.browseId)
        assertNull(browseNoMusicConfig.browseEndpoint?.type)

        val browseNoPageType = json.decodeFromString<NavigationEndpoint>(
            """{"browseEndpoint":{"browseEndpointContextSupportedConfigs":{"browseEndpointContextMusicConfig":{}}}}"""
        )
        assertEquals("", browseNoPageType.browseEndpoint?.type)

        val searchNoQuery = json.decodeFromString<NavigationEndpoint>("""{"searchEndpoint":{}}""")
        assertEquals("", searchNoQuery.searchEndpoint?.query)

        val formatEmpty = json.decodeFromString<PlayerResponse.StreamingData.AdaptiveFormat>("{}")
        assertEquals(0, formatEmpty.itag)
        assertEquals("", formatEmpty.mimeType)

        val emptyThumb = json.decodeFromString<Thumbnail>("{}")
        assertEquals("", emptyThumb.url)
        assertNull(emptyThumb.width)
        assertNull(emptyThumb.height)
    }

    @Test
    fun `Thumbnail size preserves query parameters with equals and upgrades http or protocol-relative URLs`() {
        val lh3WithQuery = Thumbnail(
            url = "https://lh3.googleusercontent.com/abc123=w60-h60-l90-rj?foo=bar&token=a=b",
            width = 60,
            height = 60,
        )
        assertEquals(
            "https://lh3.googleusercontent.com/abc123=w512-h512-l90-rj?foo=bar&token=a=b",
            lh3WithQuery.size(512)
        )

        val lh3QueryOnly = Thumbnail(
            url = "https://lh3.googleusercontent.com/abc123?sqp=123&rs=456",
            width = 60,
            height = 60,
        )
        assertEquals(
            "https://lh3.googleusercontent.com/abc123=w512-h512-l90-rj?sqp=123&rs=456",
            lh3QueryOnly.size(512)
        )

        val httpLh3 = Thumbnail(
            url = "http://lh3.googleusercontent.com/abc123=w60-h60",
            width = 60,
            height = 60,
        )
        assertEquals(
            "https://lh3.googleusercontent.com/abc123=w256-h256-l90-rj",
            httpLh3.size(256)
        )

        val protoRelativeGgpht = Thumbnail(
            url = "//yt3.ggpht.com/channel=s60-c-k?sz=60",
            width = 60,
            height = 60,
        )
        assertEquals(
            "https://yt3.ggpht.com/channel=s512?sz=60",
            protoRelativeGgpht.size(512)
        )

        val httpYtimg = Thumbnail(
            url = "http://i.ytimg.com/vi/dQw4w9WgXcQ/default.jpg?sqp=123",
            width = 120,
            height = 90,
        )
        assertFalse(httpYtimg.isResizable)
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg", httpYtimg.size(512))

        val protoYtimg = Thumbnail(
            url = "//i9.ytimg.com/vi/dQw4w9WgXcQ/mqdefault.jpg",
            width = 320,
            height = 180,
        )
        assertFalse(protoYtimg.isResizable)
        assertEquals("https://i9.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg", protoYtimg.size(512))

        assertEquals("https://example.com/cover.jpg", Thumbnail("http://example.com/cover.jpg").size(512))
        assertEquals("https://example.com/cover.jpg", Thumbnail("//example.com/cover.jpg").size(512))
    }

    @Test
    fun `SearchPage and ItemsPage match non-edge musicShelfRenderer and extract continuationItemRenderer`() {
        assertFalse(searchPageFieldMask.contains("continuationItemRenderer"))
        assertTrue(
            searchPageFieldMask.contains(
                "musicShelfRenderer(continuations,contents.${Innertube.musicResponsiveListItemRendererMask})"
            )
        )
        assertFalse(searchContinuationFieldMask.contains("continuationItemRenderer"))
        assertTrue(
            searchContinuationFieldMask.contains(
                "musicShelfContinuation(continuations,contents.${Innertube.musicResponsiveListItemRendererMask})"
            )
        )

        val searchJson = """
            {
              "contents": {
                "tabbedSearchResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "content": {
                          "sectionListRenderer": {
                            "contents": [
                              {
                                "musicShelfRenderer": {
                                  "contents": [
                                    ${songItemJson("s1", "Search Song", "Search Artist")},
                                    {
                                      "continuationItemRenderer": {
                                        "continuationEndpoint": {
                                          "continuationCommand": { "token": "SEARCH_CONT_1" }
                                        }
                                      }
                                    }
                                  ]
                                }
                              },
                              {
                                "musicCarouselShelfRenderer": {
                                  "contents": []
                                }
                              }
                            ]
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val searchItems = json.decodeFromString<SearchResponse>(searchJson).toItemsPage(Innertube.SongItem::from)
        assertEquals(1, searchItems?.items?.size)
        assertEquals("Search Song", searchItems?.items?.firstOrNull()?.info?.name)
        assertEquals("SEARCH_CONT_1", searchItems?.continuation)

        val searchContJson = """
            {
              "continuationContents": {
                "musicShelfContinuation": {
                  "contents": [
                    ${songItemJson("s2", "Search Song 2", "Search Artist")},
                    {
                      "continuationItemRenderer": {
                        "continuationEndpoint": {
                          "continuationCommand": { "token": "SEARCH_CONT_2" }
                        }
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val searchContItems = json.decodeFromString<ContinuationResponse>(searchContJson).toSearchItemsPage(Innertube.SongItem::from)
        assertEquals(1, searchContItems?.items?.size)
        assertEquals("Search Song 2", searchContItems?.items?.firstOrNull()?.info?.name)
        assertEquals("SEARCH_CONT_2", searchContItems?.continuation)

        val browseItemsJson = """
            {
              "contents": {
                "singleColumnBrowseResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "content": {
                          "sectionListRenderer": {
                            "contents": [
                              {
                                "musicDescriptionShelfRenderer": {
                                  "description": { "runs": [{ "text": "Header banner" }] }
                                }
                              },
                              {
                                "musicShelfRenderer": {
                                  "contents": [
                                    ${songItemJson("i1", "Browse Item", "Browse Artist")},
                                    {
                                      "continuationItemRenderer": {
                                        "continuationEndpoint": {
                                          "continuationCommand": { "token": "ITEMS_CONT_1" }
                                        }
                                      }
                                    }
                                  ]
                                }
                              }
                            ]
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val browseItems = json.decodeFromString<BrowseResponse>(browseItemsJson).toItemsPage(
            fromMusicResponsiveListItemRenderer = Innertube.SongItem::from
        )
        assertEquals(1, browseItems?.items?.size)
        assertEquals("Browse Item", browseItems?.items?.firstOrNull()?.info?.name)
        assertEquals("ITEMS_CONT_1", browseItems?.continuation)
    }

    @Test
    fun `albumPage propagates VL playlist failure when initialAlbum has no songs and falls back if initialAlbum has songs`() = runBlocking {
        val sampleSong = Innertube.SongItem(
            info = Innertube.Info("Track 1", NavigationEndpoint.Endpoint.Watch(videoId = "v1")),
            authors = null,
            album = null,
            durationText = "3:00",
            thumbnail = null,
        )

        val initialNoSongs = Innertube.PlaylistOrAlbumPage(
            title = "Album Title",
            authors = null,
            year = "2024",
            thumbnail = null,
            url = "https://music.youtube.com/playlist?list=OLAK5uy_fail",
            songsPage = null,
            otherVersions = null,
        )

        val failureWhenNoSongs = albumPage(BrowseBody(browseId = "MPREb_1")) { body ->
            when (body.browseId) {
                "MPREb_1" -> Result.success(initialNoSongs)
                else -> Result.failure(IOException("VL fetch failed"))
            }
        }
        assertNotNull(failureWhenNoSongs)
        assertTrue(failureWhenNoSongs!!.isFailure)

        val initialWithSongs = initialNoSongs.copy(
            songsPage = Innertube.ItemsPage(items = listOf(sampleSong), continuation = null)
        )
        val fallbackWhenInitialHasSongs = albumPage(BrowseBody(browseId = "MPREb_2")) { body ->
            when (body.browseId) {
                "MPREb_2" -> Result.success(initialWithSongs)
                else -> Result.failure(IOException("VL fetch failed"))
            }
        }
        assertNotNull(fallbackWhenInitialHasSongs)
        assertTrue(fallbackWhenInitialHasSongs!!.isSuccess)
        assertEquals(1, fallbackWhenInitialHasSongs.getOrNull()?.songsPage?.items?.size)
    }

    @Test
    fun `player retries same client once with refreshed visitorData on LOGIN_REQUIRED`() = runBlocking {
        val calls = mutableListOf<Pair<String, String?>>()
        var invalidatedYoutube = 0
        var youtubeVisitorToken = "OLD_YT_VD"

        val result = Innertube.player(
            body = PlayerBody(videoId = "vid_login"),
            getVisitorDataFn = { isWebRemix, forceRefresh ->
                if (isWebRemix) "WEB_VD" else {
                    if (forceRefresh) youtubeVisitorToken = "FRESH_YT_VD"
                    youtubeVisitorToken
                }
            },
            invalidateVisitorDataFn = { isWebRemix ->
                if (!isWebRemix) invalidatedYoutube++
            },
            postPlayerFn = { _, reqBody, ctx, _, _, _ ->
                calls.add(ctx.client.clientName to ctx.client.visitorData)
                if (ctx.client.clientName == Context.DefaultAndroidVR.client.clientName &&
                    ctx.client.visitorData == "OLD_YT_VD"
                ) {
                    PlayerResponse(
                        playabilityStatus = PlayerResponse.PlayabilityStatus(status = "LOGIN_REQUIRED"),
                        videoDetails = PlayerResponse.VideoDetails(videoId = reqBody.videoId),
                    )
                } else {
                    PlayerResponse(
                        playabilityStatus = PlayerResponse.PlayabilityStatus(status = "OK"),
                        streamingData = PlayerResponse.StreamingData(
                            adaptiveFormats = listOf(
                                PlayerResponse.StreamingData.AdaptiveFormat(
                                    itag = 251,
                                    mimeType = "audio/webm; codecs=\"opus\"",
                                    url = "https://example.com/audio.webm",
                                )
                            )
                        ),
                        videoDetails = PlayerResponse.VideoDetails(videoId = reqBody.videoId),
                    )
                }
            },
        )

        val response = result!!.getOrThrow()
        assertEquals("OK", response.playabilityStatus?.status)
        assertEquals(Context.DefaultAndroidVR.client.clientName, response.resolvedClientName)
        assertEquals(1, invalidatedYoutube)
        assertEquals(
            listOf(
                Context.DefaultAndroidVR.client.clientName to "OLD_YT_VD",
                Context.DefaultAndroidVR.client.clientName to "FRESH_YT_VD",
            ),
            calls,
        )
    }

    @Test
    fun `relatedPage falls back to top-level navigationEndpoint and matches headers case-insensitively`() {
        val relatedBrowseJson = """
            {
              "contents": {
                "sectionListRenderer": {
                  "contents": [
                    {
                      "musicCarouselShelfRenderer": {
                        "header": {
                          "musicCarouselShelfBasicHeaderRenderer": {
                            "title": { "runs": [{ "text": " recommended playlists " }] }
                          }
                        },
                        "contents": [
                          {
                            "musicTwoRowItemRenderer": {
                              "navigationEndpoint": {
                                "browseEndpoint": { "browseId": "VLPL_TOP" }
                              },
                              "title": {
                                "runs": [{ "text": "Top-Level Mix" }]
                              },
                              "subtitle": {
                                "runs": [
                                  { "text": "Playlist" },
                                  { "text": " • " },
                                  { "text": "YouTube Music" },
                                  { "text": " • " },
                                  { "text": "10 songs" }
                                ]
                              }
                            }
                          }
                        ]
                      }
                    },
                    {
                      "musicCarouselShelfRenderer": {
                        "header": {
                          "musicCarouselShelfBasicHeaderRenderer": {
                            "title": { "runs": [{ "text": "Artist Name" }] },
                            "strapline": { "runs": [{ "text": "More from" }] }
                          }
                        },
                        "contents": [
                          {
                            "musicTwoRowItemRenderer": {
                              "navigationEndpoint": {
                                "browseEndpoint": { "browseId": "MPREb_TOP" }
                              },
                              "title": {
                                "runs": [{ "text": "Top-Level Album" }]
                              },
                              "subtitle": {
                                "runs": [
                                  { "text": "Album" },
                                  { "text": " • " },
                                  { "text": "2025" }
                                ]
                              }
                            }
                          }
                        ]
                      }
                    },
                    {
                      "musicCarouselShelfRenderer": {
                        "header": {
                          "musicCarouselShelfBasicHeaderRenderer": {
                            "title": { "runs": [{ "text": "similar artists" }] }
                          }
                        },
                        "contents": [
                          {
                            "musicTwoRowItemRenderer": {
                              "navigationEndpoint": {
                                "browseEndpoint": { "browseId": "UC_TOP" }
                              },
                              "title": {
                                "runs": [{ "text": "Top-Level Artist" }]
                              },
                              "subtitle": {
                                "runs": [{ "text": "1M subscribers" }]
                              }
                            }
                          }
                        ]
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val relatedPage = json.decodeFromString<BrowseResponse>(relatedBrowseJson).toRelatedPage()
        assertEquals(listOf("VLPL_TOP"), relatedPage.playlists?.map { it.key })
        assertEquals(listOf("Top-Level Mix"), relatedPage.playlists?.map { it.info?.name })
        assertEquals(listOf("MPREb_TOP"), relatedPage.albums?.map { it.key })
        assertEquals(listOf("Top-Level Album"), relatedPage.albums?.map { it.info?.name })
        assertEquals(listOf("UC_TOP"), relatedPage.artists?.map { it.key })
        assertEquals(listOf("Top-Level Artist"), relatedPage.artists?.map { it.info?.name })
    }

    @Test
    fun `relatedPage falls back to Other performances, aggregates multiple MORE FROM sections, and merges missing sections`() {
        val relatedBrowseJson = """
            {
              "contents": {
                "sectionListRenderer": {
                  "contents": [
                    {
                      "musicCarouselShelfRenderer": {
                        "header": {
                          "musicCarouselShelfBasicHeaderRenderer": {
                            "title": { "runs": [{ "text": "Other performances" }] }
                          }
                        },
                        "contents": [${songItemJson("perf1", "Live Version", "Artist A")}]
                      }
                    },
                    {
                      "musicCarouselShelfRenderer": {
                        "header": {
                          "musicCarouselShelfBasicHeaderRenderer": {
                            "title": { "runs": [{ "text": "Artist A" }] },
                            "strapline": { "runs": [{ "text": "MORE FROM" }] }
                          }
                        },
                        "contents": [
                          ${twoRowAlbumJson("MPREb_A1", "Album A1", "2024")},
                          ${twoRowAlbumJson("MPREb_SHARED", "Shared Collab", "2025")}
                        ]
                      }
                    },
                    {
                      "musicCarouselShelfRenderer": {
                        "header": {
                          "musicCarouselShelfBasicHeaderRenderer": {
                            "title": { "runs": [{ "text": "Artist B" }] },
                            "strapline": { "runs": [{ "text": "More from" }] }
                          }
                        },
                        "contents": [
                          ${twoRowAlbumJson("MPREb_SHARED", "Shared Collab", "2025")},
                          ${twoRowAlbumJson("MPREb_B1", "Album B1", "2023")}
                        ]
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val primary = json.decodeFromString<BrowseResponse>(relatedBrowseJson).toRelatedPage()
        assertEquals(listOf("perf1"), primary.songs?.map { it.key })
        assertEquals(
            listOf("MPREb_A1", "MPREb_SHARED", "MPREb_B1"),
            primary.albums?.map { it.key }
        )
        assertNull(primary.playlists)
        assertNull(primary.artists)
        assertFalse(primary.isComplete())

        val fallback = Innertube.RelatedPage(
            songs = listOf(
                Innertube.SongItem(
                    info = Innertube.Info("Fallback Song", NavigationEndpoint.Endpoint.Watch(videoId = "fb_song")),
                    authors = null,
                    album = null,
                    durationText = "3:00",
                    thumbnail = null,
                )
            ),
            playlists = listOf(
                Innertube.PlaylistItem(
                    info = Innertube.Info("Fallback Playlist", NavigationEndpoint.Endpoint.Browse(browseId = "VLPL_FB")),
                    channel = Innertube.Info("YouTube Music", null),
                    songCount = null,
                    thumbnail = null,
                )
            ),
            albums = listOf(
                Innertube.AlbumItem(
                    info = Innertube.Info("Fallback Album", NavigationEndpoint.Endpoint.Browse(browseId = "MPREb_FB")),
                    authors = null,
                    year = "2022",
                    thumbnail = null,
                )
            ),
            artists = listOf(
                Innertube.ArtistItem(
                    info = Innertube.Info("Fallback Artist", NavigationEndpoint.Endpoint.Browse(browseId = "UC_FB")),
                    subscribersCountText = "1M subscribers",
                    thumbnail = null,
                )
            ),
        )

        val merged = primary.mergeMissingFrom(fallback)
        assertTrue(merged.isComplete())
        assertEquals(listOf("perf1"), merged.songs?.map { it.key })
        assertEquals(listOf("MPREb_A1", "MPREb_SHARED", "MPREb_B1"), merged.albums?.map { it.key })
        assertEquals(listOf("VLPL_FB"), merged.playlists?.map { it.key })
        assertEquals(listOf("UC_FB"), merged.artists?.map { it.key })
    }

    @Test
    fun `PlaylistItem from MusicTwoRowItemRenderer parses song counts only and ignores view counts`() {
        fun playlistRenderer(vararg subtitleParts: String): MusicTwoRowItemRenderer {
            val runs = mutableListOf<Runs.Run>()
            subtitleParts.forEachIndexed { idx, text ->
                if (idx > 0) runs.add(Runs.Run(" • ", null))
                runs.add(Runs.Run(text, null))
            }
            return MusicTwoRowItemRenderer(
                navigationEndpoint = NavigationEndpoint(
                    browseEndpoint = NavigationEndpoint.Endpoint.Browse(browseId = "VLPL_TEST")
                ),
                thumbnailRenderer = null,
                title = Runs(listOf(Runs.Run("Test Playlist", null))),
                subtitle = Runs(runs),
            )
        }

        val withSongs = Innertube.PlaylistItem.from(playlistRenderer("Playlist", "Curator", "25 songs"))
        assertEquals("Curator", withSongs?.channel?.name)
        assertEquals(25, withSongs?.songCount)

        val withTrackSingular = Innertube.PlaylistItem.from(playlistRenderer("Playlist", "Curator", "1 track"))
        assertEquals(1, withTrackSingular?.songCount)

        val withNumericViews = Innertube.PlaylistItem.from(playlistRenderer("Playlist", "Curator", "50 views"))
        assertEquals("Curator", withNumericViews?.channel?.name)
        assertNull(withNumericViews?.songCount)

        val withKViews = Innertube.PlaylistItem.from(playlistRenderer("Playlist", "Curator", "1K views"))
        assertNull(withKViews?.songCount)

        val ytMusicPlaylist = Innertube.PlaylistItem.from(playlistRenderer("Playlist", "YouTube Music"))
        assertEquals("YouTube Music", ytMusicPlaylist?.channel?.name)
        assertNull(ytMusicPlaylist?.songCount)
    }

    @Ignore("Live network smoke test - run manually with internet access")
    @Test
    fun `live stream resolution succeeds`() = runBlocking {
        val result = Innertube.player(PlayerBody(videoId = "J7p4bzqLvCw"))
        assertNotNull(result)
        val response = result!!.getOrThrow()
        assertEquals("OK", response.playabilityStatus?.status)
        assertNotNull(response.streamingData?.highestQualityFormat?.url)
    }
}
