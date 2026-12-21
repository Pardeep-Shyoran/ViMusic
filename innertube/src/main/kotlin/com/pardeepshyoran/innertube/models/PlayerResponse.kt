package com.pardeepshyoran.innertube.models

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
data class PlayerResponse(
    val playabilityStatus: PlayabilityStatus? = null,
    val playerConfig: PlayerConfig? = null,
    val streamingData: StreamingData? = null,
    val videoDetails: VideoDetails? = null,
    @Transient val resolvedUserAgent: String? = null,
    @Transient val resolvedClientName: String? = null,
) {
    val normalizedLoudnessDb: Float?
        get() = playerConfig?.audioConfig?.let { config ->
            if (config.hasClientMetadata || resolvedClientName == null) {
                config.normalizedLoudnessDb
            } else {
                config.normalizedLoudnessDb(resolvedClientName)
            }
        }

    @Serializable
    data class PlayabilityStatus(
        val status: String? = null,
        val reason: String? = null,
    )

    @Serializable
    data class PlayerConfig(
        val audioConfig: AudioConfig? = null,
    ) {
        @Serializable
        data class AudioConfig(
            private val loudnessDb: Double? = null,
            @Transient internal val isMusicClient: Boolean = false,
            @Transient internal val hasClientMetadata: Boolean = false,
        ) {
            // Apply +7 dB offset only for music clients (ANDROID_MUSIC, WEB_REMIX)
            val normalizedLoudnessDb: Float?
                get() = normalizedLoudnessDb(isMusicClient)

            fun normalizedLoudnessDb(clientName: String?): Float? =
                normalizedLoudnessDb(clientName in Context.MUSIC_CLIENT_NAMES)

            private fun normalizedLoudnessDb(applyMusicOffset: Boolean): Float? =
                loudnessDb?.let { if (applyMusicOffset) it + 7.0 else it }?.toFloat()
        }
    }

    @Serializable
    data class StreamingData(
        val expiresInSeconds: Long? = null,
        val adaptiveFormats: List<AdaptiveFormat>? = null,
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
            val itag: Int = 0,
            val mimeType: String = "",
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

        companion object {
            // Prefer Opus 160k (251), AAC 128k (140), Opus 70k (250), Opus 50k (249), AAC 48k (139)
            private val PREFERRED_AUDIO_ITAGS = intArrayOf(251, 140, 250, 249, 139)
        }
    }

    @Serializable
    data class VideoDetails(
        val videoId: String? = null,
    )
}
