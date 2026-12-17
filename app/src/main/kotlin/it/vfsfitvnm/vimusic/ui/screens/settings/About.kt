package it.vfsfitvnm.vimusic.ui.screens.settings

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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import it.vfsfitvnm.vimusic.BuildConfig
import it.vfsfitvnm.vimusic.LocalPlayerAwareWindowInsets
import it.vfsfitvnm.vimusic.ui.components.themed.DefaultDialog
import it.vfsfitvnm.vimusic.ui.components.themed.DialogTextButton
import it.vfsfitvnm.vimusic.ui.components.themed.Header
import it.vfsfitvnm.vimusic.ui.styling.LocalAppearance
import it.vfsfitvnm.vimusic.utils.medium
import it.vfsfitvnm.vimusic.utils.secondary
import it.vfsfitvnm.vimusic.utils.semiBold
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private const val LATEST_RELEASE_API_URL =
    "https://api.github.com/repos/Pardeep-Shyoran/ViMusic/releases/latest"
private const val RELEASES_FALLBACK_URL =
    "https://github.com/Pardeep-Shyoran/ViMusic/releases"

private data class GitHubRelease(
    val version: String,
    val name: String,
    val body: String,
    val downloadUrl: String,
    val hasApkAsset: Boolean
)

private suspend fun fetchLatestRelease(): GitHubRelease = withContext(Dispatchers.IO) {
    val connection = (URL(LATEST_RELEASE_API_URL).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        setRequestProperty("Accept", "application/vnd.github+json")
        setRequestProperty("User-Agent", "ViMusic-Android")
        connectTimeout = 10_000
        readTimeout = 10_000
    }

    try {
        val responseCode = connection.responseCode
        if (responseCode !in 200..299) {
            throw IOException("HTTP $responseCode")
        }

        val responseText = connection.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(responseText)

        val tagName = json.optString("tag_name").trim()
        if (tagName.isEmpty()) {
            throw IOException("Missing release version")
        }

        val normalizedVersion = tagName.removePrefix("v").removePrefix("V")
        val name = json.optString("name").trim().ifEmpty { "v$normalizedVersion" }
        val body = json.optString("body").trim().ifEmpty { "No release notes provided." }
        val htmlUrl = json.optString("html_url").trim().ifEmpty { RELEASES_FALLBACK_URL }

        var apkDownloadUrl: String? = null
        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val assetName = asset.optString("name").trim()
                val browserDownloadUrl = asset.optString("browser_download_url").trim()
                if (browserDownloadUrl.isNotEmpty() &&
                    (assetName.endsWith(".apk", ignoreCase = true) ||
                        browserDownloadUrl.endsWith(".apk", ignoreCase = true))
                ) {
                    apkDownloadUrl = browserDownloadUrl
                    break
                }
            }
        }

        GitHubRelease(
            version = normalizedVersion,
            name = name,
            body = body,
            downloadUrl = apkDownloadUrl ?: htmlUrl,
            hasApkAsset = apkDownloadUrl != null
        )
    } finally {
        connection.disconnect()
    }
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
    val uriHandler = LocalUriHandler.current
    val coroutineScope = rememberCoroutineScope()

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
                    BasicText(
                        text = release.body,
                        style = typography.xs.secondary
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
                        text = if (release.hasApkAsset) "Download" else "View Release",
                        primary = true,
                        onClick = {
                            showUpdateDialog = false
                            uriHandler.openUri(release.downloadUrl)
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
                uriHandler.openUri("https://github.com/Pardeep-Shyoran")
            }
        )

        SettingsDescription(
            text = "Maintainer of this ViMusic fork • Android & Compose UI"
        )

        SettingsEntry(
            title = "GitHub Repository",
            text = "View the source code and releases",
            onClick = {
                uriHandler.openUri("https://github.com/Pardeep-Shyoran/ViMusic")
            }
        )

        SettingsGroupSpacer()

        SettingsEntryGroupText(title = "CREDITS")

        SettingsEntry(
            title = "Upstream ViMusic",
            text = "Original app created by vfsfitvnm",
            onClick = {
                uriHandler.openUri("https://github.com/vfsfitvnm/ViMusic")
            }
        )

        SettingsEntry(
            title = "Modern Player UI",
            text = "UI design inspired by haturatu/ViMusic",
            onClick = {
                uriHandler.openUri("https://github.com/haturatu/ViMusic")
            }
        )

        SettingsGroupSpacer()

        SettingsEntryGroupText(title = "TROUBLESHOOTING")

        SettingsEntry(
            title = "Report an issue",
            text = "You will be redirected to GitHub",
            onClick = {
                uriHandler.openUri("https://github.com/Pardeep-Shyoran/ViMusic/issues/new?assignees=&labels=bug&template=bug_report.yaml")
            }
        )

        SettingsEntry(
            title = "Request a feature or suggest an idea",
            text = "You will be redirected to GitHub",
            onClick = {
                uriHandler.openUri("https://github.com/Pardeep-Shyoran/ViMusic/issues/new?assignees=&labels=enhancement&template=feature_request.yaml")
            }
        )
    }
}
