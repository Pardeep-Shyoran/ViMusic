package it.vfsfitvnm.vimusic.service

import androidx.media3.common.PlaybackException

class PlayableFormatNotFoundException(
    message: String? = null,
    cause: Throwable? = null
) : PlaybackException(message, cause, ERROR_CODE_REMOTE_ERROR)

class UnplayableException(
    message: String? = null,
    cause: Throwable? = null
) : PlaybackException(message, cause, ERROR_CODE_REMOTE_ERROR)

class LoginRequiredException(
    message: String? = null,
    cause: Throwable? = null
) : PlaybackException(message, cause, ERROR_CODE_REMOTE_ERROR)

class VideoIdMismatchException(
    message: String? = null,
    cause: Throwable? = null
) : PlaybackException(message, cause, ERROR_CODE_REMOTE_ERROR)

class RemotePlaybackException(
    message: String? = null,
    cause: Throwable? = null
) : PlaybackException(message, cause, ERROR_CODE_REMOTE_ERROR)
