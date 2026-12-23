package com.pardeepshyoran.vimusic.ui.screens.settings

import android.text.format.Formatter
import android.util.Log
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.util.UnstableApi
import coil3.SingletonImageLoader
import coil3.annotation.ExperimentalCoilApi
import com.pardeepshyoran.vimusic.LocalPlayerAwareWindowInsets
import com.pardeepshyoran.vimusic.LocalPlayerServiceBinder
import com.pardeepshyoran.vimusic.enums.CoilDiskCacheMaxSize
import com.pardeepshyoran.vimusic.enums.ExoPlayerDiskCacheMaxSize
import com.pardeepshyoran.vimusic.service.OfflineDownloadService
import com.pardeepshyoran.vimusic.service.OfflineDownloadStore
import com.pardeepshyoran.vimusic.ui.components.themed.ConfirmationDialog
import com.pardeepshyoran.vimusic.ui.components.themed.Header
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.utils.coilDiskCacheMaxSizeKey
import com.pardeepshyoran.vimusic.utils.downloadOnMobileDataKey
import com.pardeepshyoran.vimusic.utils.exoPlayerDiskCacheMaxSizeKey
import com.pardeepshyoran.vimusic.utils.rememberPreference
import com.pardeepshyoran.vimusic.utils.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@kotlin.OptIn(ExperimentalCoilApi::class)
@androidx.annotation.OptIn(UnstableApi::class)
@ExperimentalAnimationApi
@Composable
fun CacheSettings() {
    val context = LocalContext.current
    val (colorPalette) = LocalAppearance.current
    val binder = LocalPlayerServiceBinder.current

    var coilDiskCacheMaxSize by rememberPreference(
        coilDiskCacheMaxSizeKey,
        CoilDiskCacheMaxSize.`128MB`
    )
    var exoPlayerDiskCacheMaxSize by rememberPreference(
        exoPlayerDiskCacheMaxSizeKey,
        ExoPlayerDiskCacheMaxSize.`2GB`
    )

    val diskCache = remember(context) { SingletonImageLoader.get(context).diskCache }
    val cache = binder?.cache
    val coroutineScope = rememberCoroutineScope()

    var diskCacheSize by remember(diskCache) { mutableLongStateOf(0L) }
    var exoPlayerCacheSize by remember(cache) { mutableLongStateOf(0L) }
    var downloadsBytesUsed by remember { mutableLongStateOf(0L) }
    var refreshTrigger by remember { mutableIntStateOf(0) }

    var downloadOnMobileData by rememberPreference(downloadOnMobileDataKey, false)
    val downloadsMap by OfflineDownloadStore.downloads.collectAsState()
    val completedDownloadsCount = remember(downloadsMap) {
        downloadsMap.values.count { it.isCompleted }
    }

    var isClearingImageCache by remember { mutableStateOf(false) }
    var isClearingSongCache by remember { mutableStateOf(false) }
    var isDeletingDownloads by remember { mutableStateOf(false) }

    LaunchedEffect(diskCache, coilDiskCacheMaxSize, refreshTrigger) {
        if (diskCache != null) {
            diskCacheSize = withContext(Dispatchers.IO) { diskCache.size }
        }
    }

    LaunchedEffect(cache, exoPlayerDiskCacheMaxSize, refreshTrigger) {
        if (cache != null) {
            exoPlayerCacheSize = withContext(Dispatchers.IO) { cache.cacheSpace }
        }
    }

    LaunchedEffect(completedDownloadsCount, refreshTrigger) {
        downloadsBytesUsed = withContext(Dispatchers.IO) {
            OfflineDownloadStore.totalBytesUsed(context)
        }
    }

    if (isClearingImageCache && diskCache != null) {
        ConfirmationDialog(
            text = "Clear all cached images?",
            onDismiss = { isClearingImageCache = false },
            onConfirm = {
                isClearingImageCache = false
                coroutineScope.launch {
                    withContext(Dispatchers.IO) { diskCache.clear() }
                    refreshTrigger++
                    context.toast("Image cache cleared")
                }
            }
        )
    }

    if (isClearingSongCache && cache != null) {
        ConfirmationDialog(
            text = "Clear the streaming song cache? Permanent offline downloads will not be deleted.",
            onDismiss = { isClearingSongCache = false },
            onConfirm = {
                isClearingSongCache = false
                coroutineScope.launch {
                    withContext(Dispatchers.IO) {
                        cache.keys.toList().forEach { key ->
                            runCatching { cache.removeResource(key) }
                                .onFailure { error ->
                                    Log.w("CacheSettings", "Failed to remove cached resource", error)
                                }
                        }
                    }
                    refreshTrigger++
                    context.toast("Song cache cleared")
                }
            }
        )
    }

    if (isDeletingDownloads) {
        ConfirmationDialog(
            text = "Delete all permanently downloaded songs? This cannot be undone.",
            onDismiss = { isDeletingDownloads = false },
            onConfirm = {
                isDeletingDownloads = false
                OfflineDownloadService.removeAllDownloads(context)
                refreshTrigger++
                context.toast("Deleting all downloads")
            }
        )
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
        Header(title = "Cache")

        SettingsDescription(text = "When the cache runs out of space, the resources that haven't been accessed for the longest time are cleared")

        diskCache?.let {
            SettingsGroupSpacer()

            SettingsEntryGroupText(title = "IMAGE CACHE")

            SettingsDescription(
                text = "${
                    Formatter.formatShortFileSize(
                        context,
                        diskCacheSize
                    )
                } used (${diskCacheSize * 100 / coilDiskCacheMaxSize.bytes.coerceAtLeast(1)}%)"
            )

            EnumValueSelectorSettingsEntry(
                title = "Max size",
                selectedValue = coilDiskCacheMaxSize,
                onValueSelected = { coilDiskCacheMaxSize = it }
            )

            SettingsEntry(
                title = "Clear image cache",
                text = "Delete cached artwork thumbnails",
                isEnabled = diskCacheSize > 0L,
                onClick = { isClearingImageCache = true }
            )
        }

        cache?.let {
            SettingsGroupSpacer()

            SettingsEntryGroupText(title = "SONG CACHE")

            SettingsDescription(
                text = buildString {
                    append(Formatter.formatShortFileSize(context, exoPlayerCacheSize))
                    append(" used")
                    when (val size = exoPlayerDiskCacheMaxSize) {
                        ExoPlayerDiskCacheMaxSize.Unlimited -> {}
                        else -> append(" (${exoPlayerCacheSize * 100 / size.bytes.coerceAtLeast(1)}%)")
                    }
                }
            )

            EnumValueSelectorSettingsEntry(
                title = "Max size",
                selectedValue = exoPlayerDiskCacheMaxSize,
                onValueSelected = { exoPlayerDiskCacheMaxSize = it }
            )

            SettingsEntry(
                title = "Clear song cache",
                text = "Free streaming cache (keeps permanent downloads)",
                isEnabled = exoPlayerCacheSize > 0L,
                onClick = { isClearingSongCache = true }
            )
        }

        SettingsGroupSpacer()

        SettingsEntryGroupText(title = "OFFLINE DOWNLOADS")

        SettingsDescription(
            text = "$completedDownloadsCount downloaded • ${
                Formatter.formatShortFileSize(context, downloadsBytesUsed)
            } stored permanently in app files"
        )

        SwitchSettingEntry(
            title = "Download on mobile data",
            text = "Allow offline downloads over metered or cellular networks",
            isChecked = downloadOnMobileData,
            onCheckedChange = { downloadOnMobileData = it }
        )

        SettingsEntry(
            title = "Delete all downloads",
            text = if (downloadsMap.isNotEmpty()) {
                "Remove all saved offline songs"
            } else {
                "No offline downloads"
            },
            isEnabled = downloadsMap.isNotEmpty(),
            onClick = { isDeletingDownloads = true }
        )
    }
}
