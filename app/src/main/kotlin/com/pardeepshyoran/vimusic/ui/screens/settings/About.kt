package com.pardeepshyoran.vimusic.ui.screens.settings

import android.content.ActivityNotFoundException
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.pardeepshyoran.vimusic.BuildConfig
import com.pardeepshyoran.vimusic.LocalPlayerAwareWindowInsets
import com.pardeepshyoran.vimusic.ui.components.themed.DefaultDialog
import com.pardeepshyoran.vimusic.ui.components.themed.DialogTextButton
import com.pardeepshyoran.vimusic.ui.components.themed.Header
import com.pardeepshyoran.vimusic.ui.components.themed.MarkdownText
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.utils.medium
import com.pardeepshyoran.vimusic.utils.secondary
import com.pardeepshyoran.vimusic.utils.semiBold
import com.pardeepshyoran.vimusic.utils.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.brotli.BrotliInterceptor
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private val updateHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .addInterceptor(BrotliInterceptor)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()
}

private const val LATEST_RELEASE_API_URL =
    "https://api.github.com/repos/Pardeep-Shyoran/ViMusic/releases/latest"
private const val RELEASES_FALLBACK_URL =
    "https://github.com/Pardeep-Shyoran/ViMusic/releases"

internal fun validateGitHubReleaseUrl(rawUrl: String?): String {
    val trimmed = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return RELEASES_FALLBACK_URL
    val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return RELEASES_FALLBACK_URL
    if (!parsed.scheme.equals("https", ignoreCase = true)) return RELEASES_FALLBACK_URL
    if (parsed.rawUserInfo != null) return RELEASES_FALLBACK_URL
    val host = parsed.host?.lowercase() ?: return RELEASES_FALLBACK_URL
    if (host != "github.com") return RELEASES_FALLBACK_URL
    val path = parsed.path ?: return RELEASES_FALLBACK_URL
    if (!path.startsWith("/Pardeep-Shyoran/ViMusic/")) return RELEASES_FALLBACK_URL
    if (path.endsWith(".apk", ignoreCase = true)) return RELEASES_FALLBACK_URL
    return parsed.toASCIIString()
}

private data class GitHubRelease(
    val version: String,
    val name: String,
    val body: String,
    val releaseUrl: String
)

private suspend fun fetchLatestRelease(): GitHubRelease {
    val request = Request.Builder()
        .url(LATEST_RELEASE_API_URL)
        .header("Accept", "application/vnd.github+json")
        .header("User-Agent", "ViMusic-Android")
        .get()
        .build()

    val responseText = suspendCancellableCoroutine<String> { continuation ->
        val call = updateHttpClient.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!continuation.isCancelled) {
                    continuation.resumeWithException(e)
                }
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { res ->
                    if (!res.isSuccessful) {
                        if (!continuation.isCancelled) {
                            continuation.resumeWithException(IOException("HTTP ${res.code}"))
                        }
                        return
                    }
                    try {
                        val body = res.body.string()
                        if (!continuation.isCancelled) {
                            continuation.resume(body)
                        }
                    } catch (e: IOException) {
                        if (!continuation.isCancelled) {
                            continuation.resumeWithException(e)
                        }
                    }
                }
            }
        })
    }

    val json = JSONObject(responseText)
    val tagName = if (json.isNull("tag_name")) "" else json.optString("tag_name").trim()
    if (tagName.isEmpty()) {
        throw IOException("Missing release version")
    }

    val normalizedVersion = tagName.removePrefix("v").removePrefix("V")
    val name = (if (json.isNull("name")) "" else json.optString("name"))
        .trim()
        .ifEmpty { "v$normalizedVersion" }
    val body = (if (json.isNull("body")) "" else json.optString("body"))
        .trim()
        .ifEmpty { "No release notes provided." }
    val releaseUrl = validateGitHubReleaseUrl(
        if (json.isNull("html_url")) null else json.optString("html_url")
    )

    return GitHubRelease(
        version = normalizedVersion,
        name = name,
        body = body,
        releaseUrl = releaseUrl
    )
}

private fun parseVersionSegments(version: String): List<Int> {
    val cleaned = version
        .trim()
        .removePrefix("v")
        .removePrefix("V")
        .substringBefore('-')
        .substringBefore('+')
    if (cleaned.isEmpty()) return emptyList()

    return cleaned.split('.').map { segment ->
        segment.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
    }
}

private fun isNewerVersion(latest: String, current: String): Boolean {
    val latestSegments = parseVersionSegments(latest)
    val currentSegments = parseVersionSegments(current)
    if (latestSegments.isEmpty()) return false

    val maxLength = maxOf(latestSegments.size, currentSegments.size)
    for (index in 0 until maxLength) {
        val latestValue = latestSegments.getOrElse(index) { 0 }
        val currentValue = currentSegments.getOrElse(index) { 0 }
        if (latestValue != currentValue) {
            return latestValue > currentValue
        }
    }

    val latestHasPreRelease = latest.substringBefore('+').contains('-')
    val currentHasPreRelease = current.substringBefore('+').contains('-')
    return !latestHasPreRelease && currentHasPreRelease
}

@ExperimentalAnimationApi
@Composable
fun About() {
    val (colorPalette, typography) = LocalAppearance.current
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val coroutineScope = rememberCoroutineScope()
    val openUriSafely: (String) -> Unit = { url ->
        try {
            uriHandler.openUri(url)
        } catch (_: ActivityNotFoundException) {
            context.toast("Couldn't find an application to open link")
        }
    }

    var isChecking by remember { mutableStateOf(false) }
    var updateStatus by remember {
        mutableStateOf("Current version: v${BuildConfig.VERSION_NAME} • Tap to check")
    }
    var availableRelease by remember { mutableStateOf<GitHubRelease?>(null) }
    var showUpdateDialog by remember { mutableStateOf(false) }

    if (showUpdateDialog) {
        availableRelease?.let { release ->
            DefaultDialog(
                onDismiss = { showUpdateDialog = false },
                horizontalAlignment = Alignment.Start,
                modifier = Modifier.fillMaxWidth()
            ) {
                BasicText(
                    text = "Update available: v${release.version}",
                    style = typography.s.semiBold
                )

                if (release.name.isNotBlank() &&
                    !release.name.equals(release.version, ignoreCase = true) &&
                    !release.name.equals("v${release.version}", ignoreCase = true)
                ) {
                    Spacer(modifier = Modifier.height(4.dp))
                    BasicText(
                        text = release.name,
                        style = typography.xs.medium.secondary
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    MarkdownText(
                        markdown = release.body,
                        onLinkClick = openUriSafely,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    DialogTextButton(
                        text = "Dismiss",
                        onClick = { showUpdateDialog = false }
                    )

                    DialogTextButton(
                        text = "View Release",
                        primary = true,
                        onClick = {
                            showUpdateDialog = false
                            openUriSafely(validateGitHubReleaseUrl(release.releaseUrl))
                        }
                    )
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .background(colorPalette.background0)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                LocalPlayerAwareWindowInsets.current
                    .only(WindowInsetsSides.Vertical + WindowInsetsSides.End)
                    .asPaddingValues()
            )
    ) {
        Header(title = "About") {
            BasicText(
                text = "v${BuildConfig.VERSION_NAME} • Maintainer: @Pardeep-Shyoran",
                style = typography.s.secondary
            )
        }

        SettingsEntryGroupText(title = "UPDATES")

        SettingsEntry(
            title = "Check for updates",
            text = updateStatus,
            isEnabled = !isChecking,
            onClick = {
                if (isChecking) return@SettingsEntry
                isChecking = true
                updateStatus = "Checking for updates..."

                coroutineScope.launch {
                    try {
                        val release = fetchLatestRelease()
                        if (isNewerVersion(release.version, BuildConfig.VERSION_NAME)) {
                            availableRelease = release
                            updateStatus = "Update available: v${release.version}"
                            showUpdateDialog = true
                        } else {
                            availableRelease = null
                            showUpdateDialog = false
                            updateStatus = "You are on the latest version"
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        updateStatus = "Failed to check for updates: ${e.message ?: "Network error"}"
                    } finally {
                        isChecking = false
                    }
                }
            }
        )

        SettingsGroupSpacer()

        SettingsEntryGroupText(title = "MAINTAINER")

        SettingsEntry(
            title = "Pardeep Shyoran (@Pardeep-Shyoran)",
            text = "GitHub profile",
            onClick = {
                openUriSafely("https://github.com/Pardeep-Shyoran")
            }
        )

        SettingsDescription(
            text = "Maintainer of this ViMusic fork • Android & Compose UI"
        )

        SettingsEntry(
            title = "GitHub Repository",
            text = "View the source code and releases",
            onClick = {
                openUriSafely("https://github.com/Pardeep-Shyoran/ViMusic")
            }
        )

        SettingsGroupSpacer()

        SettingsEntryGroupText(title = "CREDITS")

        SettingsEntry(
            title = "Upstream ViMusic",
            text = "Original app created by vfsfitvnm",
            onClick = {
                openUriSafely("https://github.com/vfsfitvnm/ViMusic")
            }
        )

        SettingsEntry(
            title = "Modern Player UI",
            text = "UI design inspired by haturatu/ViMusic",
            onClick = {
                openUriSafely("https://github.com/haturatu/ViMusic")
            }
        )

        SettingsGroupSpacer()

        SettingsEntryGroupText(title = "TROUBLESHOOTING")

        SettingsEntry(
            title = "Report an issue",
            text = "You will be redirected to GitHub",
            onClick = {
                openUriSafely("https://github.com/Pardeep-Shyoran/ViMusic/issues/new?assignees=&labels=bug&template=bug_report.yaml")
            }
        )

        SettingsEntry(
            title = "Request a feature or suggest an idea",
            text = "You will be redirected to GitHub",
            onClick = {
                openUriSafely("https://github.com/Pardeep-Shyoran/ViMusic/issues/new?assignees=&labels=enhancement&template=feature_request.yaml")
            }
        )
    }
}
