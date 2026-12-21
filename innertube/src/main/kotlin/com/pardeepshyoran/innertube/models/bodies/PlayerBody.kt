package com.pardeepshyoran.innertube.models.bodies

import com.pardeepshyoran.innertube.models.Context
import kotlinx.serialization.Serializable

@Serializable
data class PlayerBody(
    val context: Context = Context.DefaultAndroidVR,
    val videoId: String,
    val playlistId: String? = null,
    val cpn: String? = null,
    val contentCheckOk: Boolean = true,
    val racyCheckOk: Boolean = true,
    val playbackContext: PlaybackContext? = null,
) {
    fun withSignatureTimestampIfMissing(signatureTimestamp: Long?): PlayerBody {
        if (signatureTimestamp == null || playbackContext?.contentPlaybackContext?.signatureTimestamp != null) {
            return this
        }
        val updatedContentContext = playbackContext?.contentPlaybackContext?.copy(
            signatureTimestamp = signatureTimestamp
        ) ?: PlaybackContext.ContentPlaybackContext(signatureTimestamp = signatureTimestamp)

        return copy(
            playbackContext = PlaybackContext(contentPlaybackContext = updatedContentContext)
        )
    }

    @Serializable
    data class PlaybackContext(
        val contentPlaybackContext: ContentPlaybackContext,
    ) {
        @Serializable
        data class ContentPlaybackContext(
            val signatureTimestamp: Long? = null,
            val html5Preference: String = "HTML5_PREF_WANTS",
        )
    }
}
