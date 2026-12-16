package it.vfsfitvnm.innertube.models

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
data class PlayerResponse(
    val playabilityStatus: PlayabilityStatus?,
    val playerConfig: PlayerConfig?,
    val streamingData: StreamingData?,
    val videoDetails: VideoDetails?,
    @Transient val resolvedUserAgent: String? = null,
    @Transient val resolvedClientName: String? = null,
) {
    @Serializable
    data class PlayabilityStatus(
        val status: String?,
        val reason: String? = null,
    )

    @Serializable
    data class PlayerConfig(
        val audioConfig: AudioConfig?
    ) {
        @Serializable
        data class AudioConfig(
            private val loudnessDb: Double?
        ) {
            // For music clients only
            val normalizedLoudnessDb: Float?
                get() = loudnessDb?.plus(7)?.toFloat()
        }
    }

    @Serializable
    data class StreamingData(
        val expiresInSeconds: Long? = null,
        val adaptiveFormats: List<AdaptiveFormat>?
    ) {
        val highestQualityFormat: AdaptiveFormat?
            get() {
                val playableAudio = adaptiveFormats
                    ?.filter { !it.url.isNullOrBlank() && it.mimeType.startsWith("audio/") }
                    .orEmpty()

                if (playableAudio.isEmpty()) return null

                for (preferredItag in PREFERRED_AUDIO_ITAGS) {
                    playableAudio.findLast { it.itag == preferredItag }?.let { return it }
                }

                return playableAudio.maxByOrNull { it.bitrate ?: it.averageBitrate ?: 0L }
            }

        @Serializable
        data class AdaptiveFormat(
            val itag: Int,
            val mimeType: String,
            val bitrate: Long? = null,
            val averageBitrate: Long? = null,
            val contentLength: Long? = null,
            val audioQuality: String? = null,
            val approxDurationMs: Long? = null,
            val lastModified: Long? = null,
            val loudnessDb: Double? = null,
            val audioSampleRate: Int? = null,
            val url: String? = null,
            val signatureCipher: String? = null,
            val cipher: String? = null,
        )

        private companion object {
            // Prefer Opus 160k (251), AAC 128k (140), Opus 70k (250), Opus 50k (249), AAC 48k (139)
            val PREFERRED_AUDIO_ITAGS = intArrayOf(251, 140, 250, 249, 139)
        }
    }

    @Serializable
    data class VideoDetails(
        val videoId: String?
    )
}
