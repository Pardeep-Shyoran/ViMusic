package com.pardeepshyoran.vimusic.service

import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi

@OptIn(UnstableApi::class)
class PlayableFormatNotFoundException(
    message: String? = null,
    cause: Throwable? = null
) : PlaybackException(message, cause, ERROR_CODE_REMOTE_ERROR)

@OptIn(UnstableApi::class)
class UnplayableException(
    message: String? = null,
    cause: Throwable? = null
) : PlaybackException(message, cause, ERROR_CODE_REMOTE_ERROR)

@OptIn(UnstableApi::class)
class LoginRequiredException(
    message: String? = null,
    cause: Throwable? = null
) : PlaybackException(message, cause, ERROR_CODE_REMOTE_ERROR)

@OptIn(UnstableApi::class)
class VideoIdMismatchException(
    message: String? = null,
    cause: Throwable? = null
) : PlaybackException(message, cause, ERROR_CODE_REMOTE_ERROR)

@OptIn(UnstableApi::class)
class RemotePlaybackException(
    message: String? = null,
    cause: Throwable? = null
) : PlaybackException(message, cause, ERROR_CODE_REMOTE_ERROR)
