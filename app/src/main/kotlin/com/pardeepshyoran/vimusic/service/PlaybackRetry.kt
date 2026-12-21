package com.pardeepshyoran.vimusic.service

import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.ParsingException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException

data class PlaybackRetryPlan(val delayMs: Long)

class PlaybackRetryController(
    private val retryDelaysMs: LongArray = DEFAULT_RETRY_DELAYS_MS
) {
    private val retryCounts = HashMap<String, Int>()

    @Synchronized
    fun reset(mediaId: String) {
        retryCounts.remove(mediaId)
    }

    fun nextPlanOrNull(mediaId: String, error: PlaybackException): PlaybackRetryPlan? =
        nextPlanOrNull(
            mediaId = mediaId,
            error = error,
            errorCode = error.errorCode,
            message = error.message
        )

    @Synchronized
    internal fun nextPlanOrNull(
        mediaId: String,
        error: Throwable?,
        errorCode: Int,
        message: String? = error?.message
    ): PlaybackRetryPlan? {
        if (!isRecoverablePlaybackFailure(error, errorCode, message)) return null

        val retryIndex = retryCounts[mediaId] ?: 0
        if (retryIndex >= retryDelaysMs.size) return null

        retryCounts[mediaId] = retryIndex + 1
        return PlaybackRetryPlan(delayMs = retryDelaysMs[retryIndex])
    }

    companion object {
        val DEFAULT_RETRY_DELAYS_MS = longArrayOf(500L, 1500L, 3000L)
    }
}

inline fun <reified T : Throwable> Throwable.findCause(): T? =
    generateSequence<Throwable>(this) { it.cause }
        .filterIsInstance<T>()
        .firstOrNull()

fun Throwable.isDnsResolutionError(): Boolean =
    findCause<UnknownHostException>() != null ||
        findCause<UnresolvedAddressException>() != null

fun PlaybackException.isRecoverablePlaybackError(): Boolean =
    isRecoverablePlaybackFailure(this, errorCode, message)

@OptIn(UnstableApi::class)
internal fun isRecoverablePlaybackFailure(
    error: Throwable?,
    errorCode: Int,
    message: String? = error?.message
): Boolean {
    if (error != null) {
        if (error.findCause<ContentNotAvailableException>() != null ||
            error.findCause<ReCaptchaException>() != null ||
            error.findCause<AgeRestrictedContentException>() != null ||
            error.findCause<GeographicRestrictionException>() != null ||
            error.findCause<PaidContentException>() != null ||
            error.findCause<PrivateContentException>() != null ||
            error.findCause<VideoIdMismatchException>() != null ||
            error.findCause<LoginRequiredException>() != null
        ) {
            return false
        }

        if (error.isDnsResolutionError()) return true

        error.findCause<InvalidResponseCodeException>()?.responseCode?.let { status ->
            return isRecoverableHttpStatus(status)
        }

        if (error.findCause<ParsingException>() != null ||
            error.findCause<ExtractionException>() != null
        ) {
            return true
        }

        if (error.findCause<UnplayableException>() != null) return true
    }

    return when (errorCode) {
        PlaybackException.ERROR_CODE_TIMEOUT,
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE -> true

        PlaybackException.ERROR_CODE_UNSPECIFIED ->
            message?.contains("Unknown playback error", ignoreCase = true) == true

        else -> false
    }
}

internal fun isRecoverableHttpStatus(status: Int): Boolean =
    status == HTTP_FORBIDDEN ||
        status == HTTP_REQUEST_TIMEOUT ||
        status == HTTP_RANGE_NOT_SATISFIABLE ||
        status == HTTP_TOO_MANY_REQUESTS ||
        status >= HTTP_INTERNAL_SERVER_ERROR

private const val HTTP_FORBIDDEN = 403
private const val HTTP_REQUEST_TIMEOUT = 408
private const val HTTP_RANGE_NOT_SATISFIABLE = 416
private const val HTTP_TOO_MANY_REQUESTS = 429
private const val HTTP_INTERNAL_SERVER_ERROR = 500
