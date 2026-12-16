import it.vfsfitvnm.innertube.Innertube
import it.vfsfitvnm.innertube.models.BrowseResponse
import it.vfsfitvnm.innertube.models.Context
import it.vfsfitvnm.innertube.models.ContinuationResponse
import it.vfsfitvnm.innertube.models.NextResponse
import it.vfsfitvnm.innertube.models.PlayerResponse
import it.vfsfitvnm.innertube.models.Thumbnail
import it.vfsfitvnm.innertube.models.bodies.PlayerBody
import it.vfsfitvnm.innertube.models.maxResolutionOrNull
import it.vfsfitvnm.innertube.requests.findTabBrowseId
import it.vfsfitvnm.innertube.requests.player
import it.vfsfitvnm.innertube.requests.playlistBrowseFieldMask
import it.vfsfitvnm.innertube.requests.playlistContinuationFieldMask
import it.vfsfitvnm.innertube.requests.toArtistPage
import it.vfsfitvnm.innertube.requests.toLyricsText
import it.vfsfitvnm.innertube.requests.toPlaylistOrAlbumPage
import it.vfsfitvnm.innertube.requests.toPlaylistSongsPage
import it.vfsfitvnm.innertube.requests.toRelatedPage
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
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
