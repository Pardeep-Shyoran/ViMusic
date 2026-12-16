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

suspend fun Innertube.player(
    body: PlayerBody,
    skipClients: Set<String> = emptySet(),
): Result<PlayerResponse>? = runCatchingNonCancellable {
    val visitorData = getVisitorData()
    val cpn = body.cpn ?: generateCpn()

    val candidateContexts = buildList {
        add(Context.DefaultAndroidVR)
        add(Context.DefaultIOS)
        add(
            Context.DefaultAgeRestrictionBypass.copy(
                thirdParty = Context.ThirdParty(
                    embedUrl = "https://www.youtube.com/watch?v=${body.videoId}"
                )
            )
        )
    }.filterNot { it.client.clientName in skipClients }

    var lastResponse: PlayerResponse? = null
    var lastError: Throwable? = null

    for (baseContext in candidateContexts) {
        val effectiveContext = baseContext.withVisitorData(visitorData)
        val attempt = runCatchingNonCancellable {
            client.post(player) {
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

        lastResponse = response
        val hasPlayableStream = response.playabilityStatus?.status == "OK" &&
            response.videoDetails?.videoId == body.videoId &&
            response.streamingData?.highestQualityFormat?.url != null

        if (hasPlayableStream) {
            return@runCatchingNonCancellable response.copy(
                resolvedUserAgent = effectiveContext.client.userAgent,
                resolvedClientName = effectiveContext.client.clientName,
            )
        }
    }

    if ("NEWPIPE" !in skipClients) {
        val newPipeAttempt = runCatchingNonCancellable {
            NewPipeBridge.resolveAudioPlayerResponse(body.videoId)
        }
        val newPipeResponse = newPipeAttempt?.getOrNull()
        if (newPipeResponse?.streamingData?.highestQualityFormat?.url != null) {
            return@runCatchingNonCancellable newPipeResponse.copy(
                playerConfig = lastResponse?.playerConfig,
                resolvedUserAgent = Context.DefaultWeb.client.userAgent,
                resolvedClientName = "NEWPIPE",
            )
        }
        lastError = newPipeAttempt?.exceptionOrNull() ?: lastError
    }

    lastResponse ?: throw (lastError ?: IllegalStateException("Failed to resolve player response for ${body.videoId}"))
}
