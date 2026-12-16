package it.vfsfitvnm.innertube.requests

import io.ktor.client.call.body
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import it.vfsfitvnm.innertube.Innertube
import it.vfsfitvnm.innertube.Innertube.applyClientContext
import it.vfsfitvnm.innertube.extractor.NewPipeBridge
import it.vfsfitvnm.innertube.models.Context
import it.vfsfitvnm.innertube.models.PlayerResponse
import it.vfsfitvnm.innertube.models.bodies.PlayerBody
import it.vfsfitvnm.innertube.utils.runCatchingNonCancellable

private val SPECIFIC_PLAYABILITY_STATUSES = setOf("LOGIN_REQUIRED", "UNPLAYABLE")
private const val NEWPIPE_CLIENT_NAME = "NEWPIPE"

private sealed interface PlayerCandidate {
    val clientName: String

    data class InnertubeClient(val context: Context) : PlayerCandidate {
        override val clientName: String get() = context.client.clientName
    }

    data object NewPipe : PlayerCandidate {
        override val clientName: String get() = NEWPIPE_CLIENT_NAME
    }
}

suspend fun Innertube.player(
    body: PlayerBody,
    skipClients: Set<String> = emptySet(),
): Result<PlayerResponse>? = runCatchingNonCancellable {
    val cpn = body.cpn ?: generateCpn()

    val candidates = listOf(
        PlayerCandidate.InnertubeClient(Context.DefaultAndroidVR),
        PlayerCandidate.NewPipe,
        PlayerCandidate.InnertubeClient(
            Context.DefaultAgeRestrictionBypass.copy(
                thirdParty = Context.ThirdParty(
                    embedUrl = "https://www.youtube.com/watch?v=${body.videoId}"
                )
            )
        ),
        PlayerCandidate.InnertubeClient(Context.DefaultIOS),
    ).filterNot { it.clientName in skipClients }

    var playabilityErrorResponse: PlayerResponse? = null
    var lastPlayerConfig: PlayerResponse.PlayerConfig? = null
    var lastError: Throwable? = null

    for (candidate in candidates) {
        when (candidate) {
            is PlayerCandidate.NewPipe -> {
                val attempt = runCatchingNonCancellable {
                    NewPipeBridge.resolveAudioPlayerResponse(body.videoId)
                }
                val response = attempt?.getOrNull()
                if (response == null) {
                    lastError = attempt?.exceptionOrNull() ?: lastError
                    continue
                }
                val videoIdMatches = response.videoDetails?.videoId == body.videoId
                val hasPlayableStream = response.playabilityStatus?.status == "OK" &&
                    videoIdMatches &&
                    response.streamingData?.highestQualityFormat?.url != null
                if (hasPlayableStream) {
                    return@runCatchingNonCancellable response.copy(
                        playerConfig = lastPlayerConfig,
                        resolvedClientName = NEWPIPE_CLIENT_NAME,
                    )
                }
                if (lastError == null) {
                    lastError = when {
                        !videoIdMatches ->
                            IllegalStateException("Mismatched videoId in NewPipe response for ${body.videoId}: ${response.videoDetails?.videoId}")
                        else ->
                            IllegalStateException("No playable audio stream in NewPipe response for ${body.videoId}")
                    }
                }
            }

            is PlayerCandidate.InnertubeClient -> {
                val baseContext = candidate.context
                val isWebRemix = baseContext.client.clientName == Context.DefaultWeb.client.clientName
                val visitorData = if (isWebRemix) getVisitorData() else getYoutubeVisitorData()
                val effectiveContext = baseContext.withVisitorData(visitorData)
                val endpoint = if (isWebRemix) player else youtubePlayer

                val attempt = runCatchingNonCancellable {
                    client.post(endpoint) {
                        if ("prettyPrint" !in url.parameters) {
                            url.parameters.append("prettyPrint", "false")
                        }
                        applyClientContext(effectiveContext)
                        setBody(
                            body.copy(
                                context = effectiveContext,
                                cpn = cpn,
                                contentCheckOk = true,
                                racyCheckOk = true,
                            )
                        )
                        mask("playabilityStatus,playerConfig.audioConfig,streamingData(expiresInSeconds,adaptiveFormats),videoDetails.videoId")
                    }.body<PlayerResponse>()
                }

                val response = attempt?.getOrNull()
                if (response == null) {
                    lastError = attempt?.exceptionOrNull() ?: lastError
                    continue
                }

                if (response.playerConfig != null) {
                    lastPlayerConfig = response.playerConfig
                }

                val status = response.playabilityStatus?.status
                val videoIdMatches = response.videoDetails?.videoId == body.videoId
                val hasPlayableStream = status == "OK" &&
                    videoIdMatches &&
                    response.streamingData?.highestQualityFormat?.url != null

                if (hasPlayableStream) {
                    return@runCatchingNonCancellable response.copy(
                        resolvedUserAgent = effectiveContext.client.userAgent,
                        resolvedClientName = effectiveContext.client.clientName,
                    )
                }

                if (status == "LOGIN_REQUIRED" && !isWebRemix) {
                    invalidateYoutubeVisitorData()
                }

                if (status != null && status != "OK") {
                    val currentErrorStatus = playabilityErrorResponse?.playabilityStatus?.status
                    if (playabilityErrorResponse == null ||
                        (currentErrorStatus !in SPECIFIC_PLAYABILITY_STATUSES && status in SPECIFIC_PLAYABILITY_STATUSES)
                    ) {
                        playabilityErrorResponse = response
                    }
                } else if (lastError == null) {
                    lastError = when {
                        status == "OK" && !videoIdMatches ->
                            IllegalStateException("Mismatched videoId in player response for ${body.videoId}: ${response.videoDetails?.videoId}")
                        status == "OK" ->
                            IllegalStateException("No playable audio stream in player response for ${body.videoId}")
                        else ->
                            IllegalStateException("Missing playability status in player response for ${body.videoId}")
                    }
                }
            }
        }
    }

    playabilityErrorResponse ?: throw (lastError ?: IllegalStateException("Failed to resolve player response for ${body.videoId}"))
}
