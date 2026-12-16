package it.vfsfitvnm.innertube.models

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames

@Serializable
data class BrowseResponse(
    val contents: Contents?,
    val header: Header?,
    val microformat: Microformat?
) {
    @Serializable
    data class Contents(
        val singleColumnBrowseResultsRenderer: Tabs?,
        val twoColumnBrowseResultsRenderer: TwoColumnBrowseResultsRenderer? = null,
        val sectionListRenderer: SectionListRenderer?,
    ) {
        @Serializable
        data class TwoColumnBrowseResultsRenderer(
            val tabs: List<Tab>? = null,
            val secondaryContents: SecondaryContents? = null,
        ) {
            @Serializable
            data class Tab(
                val tabRenderer: TabRenderer? = null,
            ) {
                @Serializable
                data class TabRenderer(
                    val content: Content? = null,
                    val title: String? = null,
                    val tabIdentifier: String? = null,
                ) {
                    @Serializable
                    data class Content(
                        val sectionListRenderer: HeaderSectionListRenderer? = null,
                    ) {
                        @Serializable
                        data class HeaderSectionListRenderer(
                            val contents: List<SectionContent>? = null,
                        ) {
                            @Serializable
                            data class SectionContent(
                                val musicResponsiveHeaderRenderer: Header.MusicResponsiveHeaderRenderer? = null,
                                val musicDetailHeaderRenderer: Header.MusicDetailHeaderRenderer? = null,
                                val musicEditablePlaylistDetailHeaderRenderer: MusicEditablePlaylistDetailHeaderRenderer? = null,
                            ) {
                                @Serializable
                                data class MusicEditablePlaylistDetailHeaderRenderer(
                                    val header: Header? = null,
                                )
                            }
                        }
                    }
                }
            }

            @Serializable
            data class SecondaryContents(
                val sectionListRenderer: SectionListRenderer? = null,
            )
        }
    }

    @Serializable
    data class Header @OptIn(ExperimentalSerializationApi::class) constructor(
        @JsonNames("musicVisualHeaderRenderer")
        val musicImmersiveHeaderRenderer: MusicImmersiveHeaderRenderer?,
        val musicDetailHeaderRenderer: MusicDetailHeaderRenderer?,
        val musicResponsiveHeaderRenderer: MusicResponsiveHeaderRenderer? = null,
    ) {
        @Serializable
        data class MusicDetailHeaderRenderer(
            val title: Runs?,
            val subtitle: Runs?,
            val secondSubtitle: Runs?,
            val thumbnail: ThumbnailRenderer?,
        )

        @Serializable
        data class MusicResponsiveHeaderRenderer(
            val title: Runs? = null,
            val subtitle: Runs? = null,
            val secondSubtitle: Runs? = null,
            val straplineTextOne: Runs? = null,
            val thumbnail: ThumbnailRenderer? = null,
        )

        @Serializable
        data class MusicImmersiveHeaderRenderer(
            val description: Runs?,
            val playButton: PlayButton?,
            val startRadioButton: StartRadioButton?,
            val thumbnail: ThumbnailRenderer?,
            val foregroundThumbnail: ThumbnailRenderer?,
            val title: Runs?
        ) {
            @Serializable
            data class PlayButton(
                val buttonRenderer: ButtonRenderer?
            )

            @Serializable
            data class StartRadioButton(
                val buttonRenderer: ButtonRenderer?
            )
        }
    }

    @Serializable
    data class Microformat(
        val microformatDataRenderer: MicroformatDataRenderer?
    ) {
        @Serializable
        data class MicroformatDataRenderer(
            val urlCanonical: String?
        )
    }
}
