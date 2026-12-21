package com.pardeepshyoran.vimusic.ui.screens.searchresult

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pardeepshyoran.compose.persist.persist
import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.utils.plus
import com.pardeepshyoran.vimusic.LocalPlayerAwareWindowInsets
import com.pardeepshyoran.vimusic.ui.components.ShimmerHost
import com.pardeepshyoran.vimusic.ui.components.themed.FloatingActionsContainerWithScrollToTop
import com.pardeepshyoran.vimusic.ui.components.themed.SecondaryTextButton
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.utils.center
import com.pardeepshyoran.vimusic.utils.secondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

@ExperimentalAnimationApi
@Composable
inline fun <T : Innertube.Item> ItemsPage(
    tag: String,
    crossinline headerContent: @Composable (textButton: (@Composable () -> Unit)?) -> Unit,
    crossinline itemContent: @Composable LazyItemScope.(T) -> Unit,
    noinline itemPlaceholderContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    initialPlaceholderCount: Int = 8,
    continuationPlaceholderCount: Int = 3,
    emptyItemsText: String = "No items found",
    noinline itemsPageProvider: (suspend (String?) -> Result<Innertube.ItemsPage<T>?>?)? = null,
    hasParentError: Boolean = false,
    noinline onRetryParent: (() -> Unit)? = null,
) {
    val (_, typography) = LocalAppearance.current

    val updatedItemsPageProvider = rememberUpdatedState(itemsPageProvider)
    val hasProvider = itemsPageProvider != null

    val lazyListState = rememberLazyListState()

    var itemsPage by persist<Innertube.ItemsPage<T>?>(tag)
    var isError by remember(tag) { mutableStateOf(false) }
    var retryCount by remember(tag) { mutableStateOf(0) }

    LaunchedEffect(tag, lazyListState, hasProvider, retryCount) {
        if (!hasProvider) return@LaunchedEffect
        isError = false

        snapshotFlow {
            val isLoadingVisible =
                lazyListState.layoutInfo.visibleItemsInfo.any { it.key == "loading" }
            isLoadingVisible to itemsPage?.continuation
        }
            .distinctUntilChanged()
            .collect { (shouldLoadMore, continuation) ->
                if (!shouldLoadMore || isError) return@collect
                if (itemsPage != null && continuation == null) return@collect

                val provider = updatedItemsPageProvider.value ?: return@collect
                val result = withContext(Dispatchers.IO) {
                    provider(continuation)
                }

                if (result == null) {
                    isError = true
                } else {
                    result.onSuccess { page ->
                        if (page == null) {
                            if (itemsPage == null) {
                                itemsPage = Innertube.ItemsPage(null, null)
                            } else {
                                isError = true
                            }
                        } else {
                            isError = false
                            itemsPage += page
                        }
                    }.onFailure {
                        isError = true
                    }
                }
            }
    }

    val showError = isError || (itemsPageProvider == null && hasParentError)
    val renderedItems = remember(itemsPage?.items) {
        itemsPage?.items
            ?.filter { it.key.isNotBlank() }
            ?.distinctBy(Innertube.Item::key)
            .orEmpty()
    }

    Box {
        LazyColumn(
            state = lazyListState,
            contentPadding = LocalPlayerAwareWindowInsets.current
                .only(WindowInsetsSides.Vertical + WindowInsetsSides.End).asPaddingValues(),
            modifier = modifier
                .fillMaxSize()
        ) {
            item(
                key = "header",
                contentType = "header",
            ) {
                headerContent(null)
            }

            items(
                items = renderedItems,
                key = Innertube.Item::key,
                itemContent = itemContent
            )

            if (itemsPage != null && renderedItems.isEmpty() && itemsPage?.continuation == null && !showError) {
                item(key = "empty") {
                    BasicText(
                        text = emptyItemsText,
                        style = typography.xs.secondary.center,
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 32.dp)
                            .fillMaxWidth()
                    )
                }
            }

            if (showError) {
                item(key = "error") {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 32.dp)
                    ) {
                        BasicText(
                            text = "An error has occurred",
                            style = typography.s.secondary.center,
                            modifier = Modifier
                                .padding(bottom = 12.dp)
                        )

                        SecondaryTextButton(
                            text = "Retry",
                            onClick = {
                                if (itemsPageProvider == null && hasParentError) {
                                    onRetryParent?.invoke()
                                } else {
                                    isError = false
                                    retryCount++
                                }
                            }
                        )
                    }
                }
            } else if (!(itemsPage != null && itemsPage?.continuation == null)) {
                item(key = "loading") {
                    val isFirstLoad = renderedItems.isEmpty()
                    ShimmerHost(
                        modifier = Modifier
                            .run {
                                if (isFirstLoad) fillParentMaxSize() else this
                            }
                    ) {
                        repeat(if (isFirstLoad) initialPlaceholderCount else continuationPlaceholderCount) {
                            itemPlaceholderContent()
                        }
                    }
                }
            }
        }

        FloatingActionsContainerWithScrollToTop(lazyListState = lazyListState)
    }
}
