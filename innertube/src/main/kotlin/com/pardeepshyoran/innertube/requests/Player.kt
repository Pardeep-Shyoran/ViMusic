package com.pardeepshyoran.innertube.requests

import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.extractor.YoutubeJavaScriptChallenge
import com.pardeepshyoran.innertube.models.Context
import com.pardeepshyoran.innertube.models.PlayerResponse
import com.pardeepshyoran.innertube.models.bodies.PlayerBody
import com.pardeepshyoran.innertube.utils.runCatchingNonCancellable

private val SPECIFIC_PLAYABILITY_STATUSES = setOf("LOGIN_REQUIRED", "UNPLAYABLE")
private const val PLAYER_FIELD_MASK =
    "playabilityStatus,playerConfig.audioConfig,streamingData(expiresInSeconds,adaptiveFormats),videoDetails.videoId"

suspend fun Innertube.player(
    body: PlayerBody,
    skipClients: Set<String> = emptySet(),
): Result<PlayerResponse>? = player(
    body = body,
    skipClients = skipClients,
    getVisitorDataFn = { isWebRemix, forceRefresh ->
        if (isWebRemix) getVisitorData(forceRefresh) else getYoutubeVisitorData(forceRefresh)
    },
    invalidateVisitorDataFn = { isWebRemix ->
        if (isWebRemix) invalidateVisitorData() else invalidateYoutubeVisitorData()
    },
    postPlayerFn = { endpoint, requestBody, effectiveContext, queryParams, extraHeaders, omitMusicOrigin ->
        post(
            pathOrUrl = endpoint,
            body = requestBody,
            context = effectiveContext,
            mask = PLAYER_FIELD_MASK,
            queryParams = queryParams,
            extraHeaders = extraHeaders,
            omitMusicOrigin = omitMusicOrigin,
        )
    },
)

internal suspend fun Innertube.player(
    body: PlayerBody,
    skipClients: Set<String> = emptySet(),
    getVisitorDataFn: suspend (isWebRemix: Boolean, forceRefresh: Boolean) -> String?,
    invalidateVisitorDataFn: (isWebRemix: Boolean) -> Unit,
    postPlayerFn: suspend (
        endpoint: String,
        body: PlayerBody,
        context: Context,
        queryParams: Map<String, String>,
        extraHeaders: Map<String, String>,
        omitMusicOrigin: Boolean,
    ) -> PlayerResponse,
): Result<PlayerResponse>? = runCatchingNonCancellable {
    require(body.videoId.isNotBlank()) { "videoId must not be blank" }

    val cpn = body.cpn ?: generateCpn()
    val defaultCandidates = listOf(
        Context.DefaultAndroidVR,
        Context.DefaultIOS,
        Context.DefaultAndroid,
        Context.DefaultAgeRestrictionBypass.copy(
            thirdParty = Context.ThirdParty(
                embedUrl = "https://www.youtube.com/watch?v=${body.videoId}"
            )
        ),
        Context.DefaultWeb,
    )

    val orderedCandidates = buildList {
        if (body.context != Context.DefaultAndroidVR) {
            add(body.context)
        }
        addAll(defaultCandidates)
    }
        .distinctBy { it.client.clientName }
        .filterNot { it.client.clientName in skipClients }

    var playabilityErrorResponse: PlayerResponse? = null
    var lastPlayerConfig: PlayerResponse.PlayerConfig? = null
    var lastError: Throwable? = null

    for (baseContext in orderedCandidates) {
        val clientName = baseContext.client.clientName
        val isWebRemix = clientName == Context.DefaultWeb.client.clientName
        val usesWebPlayer = clientName == Context.DefaultWeb.client.clientName ||
            clientName == Context.DefaultAgeRestrictionBypass.client.clientName

        val endpoint = if (isWebRemix) player else youtubePlayer
        val signatureTimestamp = if (
            usesWebPlayer &&
            body.playbackContext?.contentPlaybackContext?.signatureTimestamp == null
        ) {
            YoutubeJavaScriptChallenge.getSignatureTimestamp()
        } else {
            null
        }
        val queryParams = buildPlayerQueryParams(
            clientName = clientName,
            videoId = body.videoId,
            cpn = cpn,
        )

        var visitorData = getVisitorDataFn(isWebRemix, false)
        for (attemptNumber in 0..1) {
            val effectiveContext = baseContext.withVisitorData(visitorData)
            val requestBody = body
                .withSignatureTimestampIfMissing(signatureTimestamp)
                .copy(
                    context = effectiveContext,
                    cpn = cpn,
                    contentCheckOk = true,
                    racyCheckOk = true,
                )
            val extraHeaders = buildPlayerHeaders(effectiveContext)

            val attempt = runCatchingNonCancellable {
                postPlayerFn(
                    endpoint,
                    requestBody,
                    effectiveContext,
                    queryParams,
                    extraHeaders,
                    !isWebRemix,
                )
            }

            val rawResponse = attempt?.getOrNull()
            if (rawResponse == null) {
                lastError = attempt?.exceptionOrNull() ?: lastError
                break
            }

            val response = rawResponse
                .withClientAudioMetadata(effectiveContext.isMusicClient)
                .resolveCipheredFormatsIfNeeded()

            if (response.playerConfig?.audioConfig != null) {
                lastPlayerConfig = response.playerConfig
            }

            val status = response.playabilityStatus?.status
            val videoIdMatches = response.videoDetails?.videoId == body.videoId
            val hasPlayableStream = status == "OK" &&
                videoIdMatches &&
                response.streamingData?.highestQualityFormat?.url != null

            if (hasPlayableStream) {
                return@runCatchingNonCancellable response.copy(
                    playerConfig = resolveFallbackPlayerConfig(response.playerConfig, lastPlayerConfig),
                    resolvedUserAgent = effectiveContext.client.userAgent,
                    resolvedClientName = effectiveContext.client.clientName,
                )
            }

            if (status != null && status != "OK") {
                val currentErrorStatus = playabilityErrorResponse?.playabilityStatus?.status
                if (playabilityErrorResponse == null ||
                    (currentErrorStatus !in SPECIFIC_PLAYABILITY_STATUSES && status in SPECIFIC_PLAYABILITY_STATUSES)
                ) {
                    playabilityErrorResponse = response.copy(
                        playerConfig = resolveFallbackPlayerConfig(response.playerConfig, lastPlayerConfig),
                        resolvedUserAgent = effectiveContext.client.userAgent,
                        resolvedClientName = effectiveContext.client.clientName,
                    )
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

            if (status == "LOGIN_REQUIRED") {
                invalidateVisitorDataFn(isWebRemix)
                if (attemptNumber == 0) {
                    val refreshedVisitorData = getVisitorDataFn(isWebRemix, true)
                    if (!refreshedVisitorData.isNullOrBlank() && refreshedVisitorData != visitorData) {
                        visitorData = refreshedVisitorData
                        continue
                    }
                }
            }

            break
        }
    }

    playabilityErrorResponse
        ?: throw (lastError ?: IllegalStateException("Failed to resolve player response for ${body.videoId}"))
}

internal fun buildPlayerQueryParams(
    clientName: String,
    videoId: String,
    cpn: String,
    iosNonceProvider: () -> String = { Innertube.generateCpn().take(12) },
): Map<String, String> = if (clientName == Context.DefaultIOS.client.clientName) {
    mapOf(
        "t" to iosNonceProvider(),
        "id" to videoId,
        "cpn" to cpn,
    )
} else {
    emptyMap()
}

internal fun buildPlayerHeaders(context: Context): Map<String, String> =
    if (context.client.clientName == Context.DefaultIOS.client.clientName) {
        mapOf("X-Goog-Api-Format-Version" to (context.client.apiFormatVersion ?: 2).toString())
    } else {
        emptyMap()
    }

internal fun resolveFallbackPlayerConfig(
    responseConfig: PlayerResponse.PlayerConfig?,
    fallbackConfig: PlayerResponse.PlayerConfig?,
): PlayerResponse.PlayerConfig? =
    if (responseConfig?.audioConfig != null) responseConfig else (fallbackConfig ?: responseConfig)

internal fun PlayerResponse.withClientAudioMetadata(isMusicClient: Boolean): PlayerResponse {
    val updatedConfig = playerConfig?.let { config ->
        config.copy(
            audioConfig = config.audioConfig?.copy(
                isMusicClient = isMusicClient,
                hasClientMetadata = true,
            )
        )
    }
    return copy(playerConfig = updatedConfig)
}

private suspend fun PlayerResponse.resolveCipheredFormatsIfNeeded(): PlayerResponse {
    val formats = streamingData?.adaptiveFormats ?: return this
    if (formats.none { it.url.isNullOrBlank() && !(it.signatureCipher ?: it.cipher).isNullOrBlank() }) {
        return this
    }
    val updatedFormats = formats.map { format ->
        if (!format.url.isNullOrBlank()) {
            format
        } else {
            val rawCipher = format.signatureCipher ?: format.cipher
            val decodedUrl = rawCipher
                ?.takeIf { it.isNotBlank() }
                ?.let { YoutubeJavaScriptChallenge.decodeSignatureCipher(it) }
            if (decodedUrl != null) format.copy(url = decodedUrl) else format
        }
    }
    return copy(streamingData = streamingData.copy(adaptiveFormats = updatedFormats))
}
